package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ai.QuietRelayAiEngine
import com.example.data.AssistantLanguage
import com.example.data.CallTranscriptLine
import com.example.data.IntentCategory
import com.example.data.InteractionAction
import com.example.data.InteractionChannel
import com.example.data.InteractionLogEntity
import com.example.data.QuietRelayRepository
import com.example.voice.VoiceAssistantManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "CallReceptionistCoord"

enum class CallReceptionistPhase {
    IDLE,
    RINGING_COUNTDOWN,
    AI_SPEAKING,
    LISTENING_FOR_CALLER,
    AI_THINKING,
    CALL_ENDED,
    ERROR
}

data class CallReceptionistSessionState(
    val isActive: Boolean = false,
    val phase: CallReceptionistPhase = CallReceptionistPhase.IDLE,
    val isRealPhoneCall: Boolean = false,
    val callerName: String = "",
    val phoneNumber: String = "",
    val language: AssistantLanguage = AssistantLanguage.ENGLISH,
    val countdownSecondsRemaining: Int = 0,
    val transcript: List<CallTranscriptLine> = emptyList(),
    val extractedPurpose: String = "",
    val notificationHeadline: String = "",
    val intentCategory: IntentCategory = IntentCategory.FOLLOW_UP,
    val urgencyScore: Int = 5,
    val shouldEscalate: Boolean = false,
    val notificationSent: Boolean = false,
    val errorMessage: String? = null
)

object QuietRelayCallReceptionistCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var voiceManager: VoiceAssistantManager? = null
    private var callerAnsweredManually = false
    private var autoAnswerTriggeredForCurrentCall = false

    private val _sessionState = MutableStateFlow(CallReceptionistSessionState())
    val sessionState: StateFlow<CallReceptionistSessionState> = _sessionState.asStateFlow()

    private fun getOrCreateVoiceManager(context: Context): VoiceAssistantManager {
        return voiceManager ?: VoiceAssistantManager(context.applicationContext).also {
            voiceManager = it
        }
    }

    /**
     * Triggered by QuietRelayPhoneStateReceiver when a real incoming phone call rings.
     * Waits the configured autoAnswerDelaySeconds; if still unanswered, automatically answers
     * the call via TelecomManager, activates speakerphone, speaks with the caller in the chosen
     * language, extracts the purpose of the call, and notifies the user.
     */
    fun onRealCallRinging(context: Context, incomingNumber: String?) {
        val appContext = context.applicationContext
        val phoneNumber = incomingNumber?.takeIf { it.isNotBlank() } ?: "Incoming Caller"
        callerAnsweredManually = false
        autoAnswerTriggeredForCurrentCall = false

        activeJob?.cancel()
        activeJob = scope.launch {
            val repository = QuietRelayRepository.getInstance(appContext)
            val settings = repository.getCurrentSettings()
            if (!settings.isBusyShieldActive || !settings.autoAnswerUnansweredCalls) {
                return@launch
            }

            val vip = repository.findMatchingVip(phoneNumber, phoneNumber)
            if (vip != null && vip.allowCallBypass) {
                Log.d(TAG, "VIP caller $phoneNumber — skipping auto-answer receptionist.")
                return@launch
            }

            val delaySec = settings.autoAnswerDelaySeconds.coerceIn(5, 25)
            _sessionState.value = CallReceptionistSessionState(
                isActive = true,
                phase = CallReceptionistPhase.RINGING_COUNTDOWN,
                isRealPhoneCall = true,
                callerName = vip?.name ?: phoneNumber,
                phoneNumber = phoneNumber,
                language = settings.preferredLanguage,
                countdownSecondsRemaining = delaySec
            )

            for (sec in delaySec downTo 1) {
                _sessionState.value = _sessionState.value.copy(countdownSecondsRemaining = sec)
                delay(1000L)
            }

            // Still unanswered after countdown -> auto-pick up the call!
            val answered = tryAcceptRingingCall(appContext)
            if (!answered) {
                _sessionState.value = _sessionState.value.copy(
                    phase = CallReceptionistPhase.ERROR,
                    errorMessage = "Auto-answer requires Answer Phone Calls permission."
                )
                return@launch
            }

            autoAnswerTriggeredForCurrentCall = true
            enableSpeakerphone(appContext, true)
            delay(800L) // Brief audio settle after telecom pickup
            runOpeningAiTurn(appContext, autoListenAfterSpeech = true)
        }
    }

    fun onRealCallOffHook() {
        // If the user picked up manually before our countdown ended, cancel the receptionist
        if (!autoAnswerTriggeredForCurrentCall) {
            callerAnsweredManually = true
            activeJob?.cancel()
            _sessionState.value = CallReceptionistSessionState()
        }
    }

    fun onRealCallIdle(context: Context) {
        val appContext = context.applicationContext
        val current = _sessionState.value
        enableSpeakerphone(appContext, false)
        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()

        if (current.isRealPhoneCall && current.isActive && !current.notificationSent &&
            current.phase != CallReceptionistPhase.RINGING_COUNTDOWN
        ) {
            scope.launch {
                finalizeCallAndNotifyUser(appContext)
            }
        } else {
            activeJob?.cancel()
            _sessionState.value = CallReceptionistSessionState()
        }
        autoAnswerTriggeredForCurrentCall = false
    }

    /**
     * Launches a live interactive AI Call Receptionist session inside the app
     * so the user can watch and test the exact pickup -> speak in chosen language ->
     * listen to caller -> extract purpose -> send notification pipeline anytime.
     */
    fun startInteractiveCallSession(
        context: Context,
        callerName: String,
        phoneNumber: String,
        countdownSeconds: Int = 3
    ) {
        val appContext = context.applicationContext
        activeJob?.cancel()
        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()

        activeJob = scope.launch {
            val repository = QuietRelayRepository.getInstance(appContext)
            val settings = repository.getCurrentSettings()
            val cleanName = callerName.trim().ifBlank { "Incoming Caller" }
            val cleanPhone = phoneNumber.trim().ifBlank { "+1 555-0188" }

            _sessionState.value = CallReceptionistSessionState(
                isActive = true,
                phase = CallReceptionistPhase.RINGING_COUNTDOWN,
                isRealPhoneCall = false,
                callerName = cleanName,
                phoneNumber = cleanPhone,
                language = settings.preferredLanguage,
                countdownSecondsRemaining = countdownSeconds
            )

            for (sec in countdownSeconds downTo 1) {
                _sessionState.value = _sessionState.value.copy(countdownSecondsRemaining = sec)
                delay(1000L)
            }

            runOpeningAiTurn(appContext, autoListenAfterSpeech = false)
        }
    }

    fun answerNowDuringCountdown(context: Context) {
        val current = _sessionState.value
        if (!current.isActive || current.phase != CallReceptionistPhase.RINGING_COUNTDOWN) return
        val appContext = context.applicationContext
        activeJob?.cancel()
        activeJob = scope.launch {
            if (current.isRealPhoneCall) {
                if (tryAcceptRingingCall(appContext)) {
                    autoAnswerTriggeredForCurrentCall = true
                    enableSpeakerphone(appContext, true)
                    delay(600L)
                }
            }
            runOpeningAiTurn(appContext, autoListenAfterSpeech = current.isRealPhoneCall)
        }
    }

    private suspend fun runOpeningAiTurn(
        appContext: Context,
        autoListenAfterSpeech: Boolean
    ) {
        val current = _sessionState.value
        val repository = QuietRelayRepository.getInstance(appContext)
        val settings = repository.getCurrentSettings()

        _sessionState.value = current.copy(
            phase = CallReceptionistPhase.AI_THINKING,
            countdownSecondsRemaining = 0,
            errorMessage = null
        )

        try {
            val turn = QuietRelayAiEngine.conductCallReceptionistTurn(
                callerName = current.callerName,
                phoneNumber = current.phoneNumber,
                transcriptHistory = emptyList(),
                latestCallerUtterance = null,
                settings = settings
            )

            val aiLine = CallTranscriptLine(isAi = true, text = turn.aiSpokenReply)
            _sessionState.value = _sessionState.value.copy(
                phase = CallReceptionistPhase.AI_SPEAKING,
                transcript = listOf(aiLine),
                extractedPurpose = turn.callPurpose,
                notificationHeadline = turn.notificationHeadline,
                intentCategory = turn.intentCategory,
                urgencyScore = turn.urgencyScore,
                shouldEscalate = turn.shouldEscalate
            )

            val vm = getOrCreateVoiceManager(appContext)
            vm.speak(
                text = turn.aiSpokenReply,
                language = settings.preferredLanguage,
                voiceStyle = settings.voiceStyle,
                preferredVoiceName = settings.selectedVoiceName,
                onComplete = {
                    val latest = _sessionState.value
                    if (latest.isActive && latest.phase == CallReceptionistPhase.AI_SPEAKING) {
                        _sessionState.value = latest.copy(
                            phase = CallReceptionistPhase.LISTENING_FOR_CALLER
                        )
                        if (autoListenAfterSpeech) {
                            listenForCallerVoice(appContext)
                        }
                    }
                }
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Opening receptionist turn timed out", e)
            _sessionState.value = _sessionState.value.copy(
                phase = CallReceptionistPhase.ERROR,
                errorMessage = "AI receptionist timed out. Try again."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Opening receptionist turn failed", e)
            _sessionState.value = _sessionState.value.copy(
                phase = CallReceptionistPhase.ERROR,
                errorMessage = e.localizedMessage ?: "Failed to start AI receptionist."
            )
        }
    }

    fun listenForCallerVoice(context: Context) {
        val appContext = context.applicationContext
        val current = _sessionState.value
        if (!current.isActive) return

        val hasAudio = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasAudio) {
            _sessionState.value = current.copy(
                errorMessage = "Grant Microphone permission to listen to caller voice, or type what the caller says below."
            )
            return
        }

        val vm = getOrCreateVoiceManager(appContext)
        _sessionState.value = current.copy(
            phase = CallReceptionistPhase.LISTENING_FOR_CALLER,
            errorMessage = null
        )

        vm.startListening(
            language = current.language,
            onFinalResult = { spoken ->
                submitCallerUtterance(appContext, spoken)
            },
            onError = { err ->
                if (_sessionState.value.isActive) {
                    _sessionState.value = _sessionState.value.copy(errorMessage = err)
                }
            }
        )
    }

    fun submitCallerUtterance(context: Context, callerSpeech: String) {
        val cleanText = callerSpeech.trim()
        if (cleanText.isEmpty()) return
        val appContext = context.applicationContext

        val current = _sessionState.value
        if (!current.isActive) return

        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()

        val updatedTranscript = current.transcript + CallTranscriptLine(isAi = false, text = cleanText)
        _sessionState.value = current.copy(
            phase = CallReceptionistPhase.AI_THINKING,
            transcript = updatedTranscript,
            errorMessage = null
        )

        scope.launch {
            try {
                val repository = QuietRelayRepository.getInstance(appContext)
                val settings = repository.getCurrentSettings()

                val turn = QuietRelayAiEngine.conductCallReceptionistTurn(
                    callerName = current.callerName,
                    phoneNumber = current.phoneNumber,
                    transcriptHistory = updatedTranscript,
                    latestCallerUtterance = cleanText,
                    settings = settings
                )

                val nextTranscript = updatedTranscript + CallTranscriptLine(
                    isAi = true,
                    text = turn.aiSpokenReply
                )

                _sessionState.value = _sessionState.value.copy(
                    phase = CallReceptionistPhase.AI_SPEAKING,
                    transcript = nextTranscript,
                    extractedPurpose = turn.callPurpose,
                    notificationHeadline = turn.notificationHeadline,
                    intentCategory = turn.intentCategory,
                    urgencyScore = turn.urgencyScore,
                    shouldEscalate = turn.shouldEscalate
                )

                val callerTurns = nextTranscript.count { !it.isAi }
                val shouldFinish = turn.conversationComplete || callerTurns >= 3

                val vm = getOrCreateVoiceManager(appContext)
                vm.speak(
                    text = turn.aiSpokenReply,
                    language = settings.preferredLanguage,
                    voiceStyle = settings.voiceStyle,
                    preferredVoiceName = settings.selectedVoiceName,
                    onComplete = {
                        if (!_sessionState.value.isActive) return@speak
                        if (shouldFinish) {
                            scope.launch {
                                finalizeCallAndNotifyUser(appContext)
                            }
                        } else {
                            _sessionState.value = _sessionState.value.copy(
                                phase = CallReceptionistPhase.LISTENING_FOR_CALLER
                            )
                            if (_sessionState.value.isRealPhoneCall) {
                                listenForCallerVoice(appContext)
                            }
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Receptionist turn timed out", e)
                _sessionState.value = _sessionState.value.copy(
                    phase = CallReceptionistPhase.LISTENING_FOR_CALLER,
                    errorMessage = "AI reply timed out. Try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Receptionist turn failed", e)
                _sessionState.value = _sessionState.value.copy(
                    phase = CallReceptionistPhase.LISTENING_FOR_CALLER,
                    errorMessage = e.localizedMessage ?: "Couldn't generate AI response."
                )
            }
        }
    }

    fun endCallAndNotifyNow(context: Context) {
        val appContext = context.applicationContext
        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()
        activeJob?.cancel()
        scope.launch {
            finalizeCallAndNotifyUser(appContext)
        }
    }

    fun dismissCompletedSession() {
        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()
        activeJob?.cancel()
        _sessionState.value = CallReceptionistSessionState()
    }

    private suspend fun finalizeCallAndNotifyUser(appContext: Context) {
        val current = _sessionState.value
        if (!current.isActive || current.notificationSent) {
            _sessionState.value = current.copy(phase = CallReceptionistPhase.CALL_ENDED)
            return
        }

        if (current.isRealPhoneCall) {
            tryEndCall(appContext)
            enableSpeakerphone(appContext, false)
        }

        val repository = QuietRelayRepository.getInstance(appContext)
        val settings = repository.getCurrentSettings()

        val purposeText = current.extractedPurpose.ifBlank {
            current.transcript.filter { !it.isAi }.joinToString(" ") { it.text }
                .ifBlank { "Caller disconnected before stating their purpose." }
        }
        val headline = current.notificationHeadline.ifBlank {
            "Call answered by QuietRelay AI"
        }
        val fullTranscript = current.transcript.joinToString("\n") { line ->
            val prefix = if (line.isAi) "AI" else current.callerName
            "$prefix: ${line.text}"
        }
        val lastAiReply = current.transcript.lastOrNull { it.isAi }?.text.orEmpty()

        repository.insertLog(
            InteractionLogEntity(
                senderName = current.callerName,
                contactIdentifier = current.phoneNumber,
                channel = InteractionChannel.CALL.name,
                sourceApp = "AI Call Receptionist (${settings.preferredLanguage.displayName})",
                incomingContent = fullTranscript.ifBlank { "AI picked up unanswered call." },
                intentCategory = current.intentCategory.name,
                urgencyScore = current.urgencyScore,
                intentSummary = "Purpose: $purposeText",
                replySent = lastAiReply,
                alternateRepliesJoined = "",
                actionTaken = if (current.shouldEscalate) {
                    InteractionAction.ESCALATED.name
                } else {
                    InteractionAction.AI_ANSWERED_CALL.name
                },
                busyModeUsed = settings.activeMode.title,
                isEscalated = current.shouldEscalate,
                isSimulated = !current.isRealPhoneCall
            )
        )

        NotificationHelper.notifyCallPurposeReport(
            context = appContext,
            callerName = current.callerName,
            phoneNumber = current.phoneNumber,
            headline = headline,
            callPurpose = purposeText,
            languageName = settings.preferredLanguage.displayName,
            urgencyScore = current.urgencyScore,
            isUrgent = current.shouldEscalate
        )

        _sessionState.value = _sessionState.value.copy(
            phase = CallReceptionistPhase.CALL_ENDED,
            extractedPurpose = purposeText,
            notificationHeadline = headline,
            notificationSent = true
        )
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun tryAcceptRingingCall(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false
        return try {
            val telecom = context.getSystemService(TelecomManager::class.java) ?: return false
            telecom.acceptRingingCall()
            Log.d(TAG, "Auto-answered ringing call via TelecomManager.")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to auto-answer ringing call", e)
            false
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun tryEndCall(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            telecom?.endCall()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to end call programmatically", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun enableSpeakerphone(context: Context, enabled: Boolean) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (enabled) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                audioManager.isSpeakerphoneOn = true
            } else {
                audioManager.isSpeakerphoneOn = false
                audioManager.mode = AudioManager.MODE_NORMAL
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not adjust speakerphone", e)
        }
    }
}
