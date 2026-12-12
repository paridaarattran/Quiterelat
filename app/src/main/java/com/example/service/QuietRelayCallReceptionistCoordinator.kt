package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ai.QuietRelayAiEngine
import com.example.ai.configureAppCheck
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

    @Volatile
    private var autoAnswerTriggeredForCurrentCall = false

    @Volatile
    private var activeRealCallRingLock = false

    private val _sessionState = MutableStateFlow(CallReceptionistSessionState())
    val sessionState: StateFlow<CallReceptionistSessionState> = _sessionState.asStateFlow()

    private fun getOrCreateVoiceManager(context: Context): VoiceAssistantManager {
        return voiceManager ?: VoiceAssistantManager(context.applicationContext).also {
            voiceManager = it
        }
    }

    /**
     * Triggered by QuietRelayCallScreeningService AND/OR QuietRelayPhoneStateReceiver when a
     * real incoming phone call rings. Deduplicates multiple RINGING events so Android's duplicate
     * broadcasts never reset or cancel the active pickup countdown.
     */
    fun onRealCallRinging(
        context: Context,
        incomingNumber: String?,
        callerDisplayName: String? = null
    ) {
        val appContext = context.applicationContext
        val cleanPhone = incomingNumber?.trim()?.takeIf { it.isNotBlank() }
        val cleanName = callerDisplayName?.trim()?.takeIf { it.isNotBlank() }

        // Deduplicate: Android fires PHONE_STATE=RINGING twice and CallScreeningService also calls this
        val existing = _sessionState.value
        if (activeRealCallRingLock || (existing.isActive && existing.isRealPhoneCall)) {
            if (cleanPhone != null && (existing.phoneNumber.isBlank() || existing.phoneNumber == "Incoming Caller")) {
                _sessionState.value = existing.copy(
                    phoneNumber = cleanPhone,
                    callerName = cleanName ?: existing.callerName.takeIf { it != "Incoming Caller" } ?: cleanPhone
                )
            } else if (cleanName != null && (existing.callerName.isBlank() || existing.callerName == "Incoming Caller")) {
                _sessionState.value = existing.copy(callerName = cleanName)
            }
            return
        }

        activeRealCallRingLock = true
        autoAnswerTriggeredForCurrentCall = false
        val phoneNumber = cleanPhone ?: "Incoming Caller"

        activeJob?.cancel()
        activeJob = scope.launch {
            val repository = QuietRelayRepository.getInstance(appContext)
            val settings = repository.getCurrentSettings()
            if (!settings.isBusyShieldActive || !settings.autoAnswerUnansweredCalls) {
                activeRealCallRingLock = false
                return@launch
            }

            val vip = repository.findMatchingVip(cleanName ?: phoneNumber, phoneNumber)
            if (vip != null && vip.allowCallBypass) {
                Log.d(TAG, "VIP caller $phoneNumber — skipping auto-answer receptionist.")
                activeRealCallRingLock = false
                return@launch
            }

            // Pre-initialize Firebase, TTS, and Foreground Service while ringing so AI answers smoothly
            configureAppCheck(appContext, null)
            getOrCreateVoiceManager(appContext)

            val resolvedName = vip?.name ?: cleanName ?: phoneNumber
            val delaySec = settings.autoAnswerDelaySeconds.coerceIn(5, 25)

            QuietRelayCallReceptionistService.startOrUpdate(
                context = appContext,
                title = "QuietRelay AI • Incoming Call",
                text = "Will auto-answer $resolvedName in ${delaySec}s (${settings.preferredLanguage.displayName})"
            )

            _sessionState.value = CallReceptionistSessionState(
                isActive = true,
                phase = CallReceptionistPhase.RINGING_COUNTDOWN,
                isRealPhoneCall = true,
                callerName = resolvedName,
                phoneNumber = phoneNumber,
                language = settings.preferredLanguage,
                countdownSecondsRemaining = delaySec
            )

            for (sec in delaySec downTo 1) {
                _sessionState.value = _sessionState.value.copy(countdownSecondsRemaining = sec)
                delay(1000L)
            }

            // CRITICAL: Set flag BEFORE acceptRingingCall() so the immediate OFFHOOK broadcast
            // does NOT mistake our AI pickup for the user manually answering the call!
            autoAnswerTriggeredForCurrentCall = true
            val answered = tryAcceptRingingCall(appContext)
            if (!answered) {
                autoAnswerTriggeredForCurrentCall = false
                activeRealCallRingLock = false
                QuietRelayCallReceptionistService.stop(appContext)
                _sessionState.value = _sessionState.value.copy(
                    phase = CallReceptionistPhase.ERROR,
                    errorMessage = "Auto-answer requires Answer Phone Calls permission."
                )
                return@launch
            }

            val latestCaller = _sessionState.value.callerName
            QuietRelayCallReceptionistService.startOrUpdate(
                context = appContext,
                title = "QuietRelay AI • On Call with $latestCaller",
                text = "Speaking in ${settings.preferredLanguage.displayName} & detecting call purpose..."
            )

            delay(900L) // Allow telecom audio path to connect before routing speakerphone
            enableSpeakerphone(appContext, true)
            delay(400L)
            runOpeningAiTurn(appContext, autoListenAfterSpeech = true)
        }
    }

    fun onRealCallOffHook(context: Context? = null) {
        // If the user picked up manually before our countdown ended, cancel the receptionist cleanly
        if (!autoAnswerTriggeredForCurrentCall) {
            Log.d(TAG, "User answered call manually — canceling AI receptionist countdown.")
            activeRealCallRingLock = false
            activeJob?.cancel()
            context?.let { QuietRelayCallReceptionistService.stop(it) }
            _sessionState.value = CallReceptionistSessionState()
        } else {
            Log.d(TAG, "Call transitioned to OFFHOOK via QuietRelay AI auto-answer.")
        }
    }

    fun onRealCallIdle(context: Context) {
        val appContext = context.applicationContext
        val current = _sessionState.value
        enableSpeakerphone(appContext, false)
        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()
        QuietRelayCallReceptionistService.stop(appContext)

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
        activeRealCallRingLock = false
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
        activeRealCallRingLock = false
        autoAnswerTriggeredForCurrentCall = false

        activeJob = scope.launch {
            configureAppCheck(appContext, null)
            getOrCreateVoiceManager(appContext)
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
            configureAppCheck(appContext, null)
            if (current.isRealPhoneCall) {
                autoAnswerTriggeredForCurrentCall = true
                if (tryAcceptRingingCall(appContext)) {
                    delay(800L)
                    enableSpeakerphone(appContext, true)
                    delay(300L)
                } else {
                    autoAnswerTriggeredForCurrentCall = false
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

            if (current.isRealPhoneCall) {
                enableSpeakerphone(appContext, true)
            }

            val vm = getOrCreateVoiceManager(appContext)
            vm.speak(
                text = turn.aiSpokenReply,
                language = settings.preferredLanguage,
                voiceStyle = settings.voiceStyle,
                preferredVoiceName = settings.selectedVoiceName,
                forPhoneCall = current.isRealPhoneCall,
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
                configureAppCheck(appContext, null)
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
                    forPhoneCall = current.isRealPhoneCall,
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
        QuietRelayCallReceptionistService.stop(appContext)
        scope.launch {
            finalizeCallAndNotifyUser(appContext)
        }
    }

    fun dismissCompletedSession() {
        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()
        activeJob?.cancel()
        activeRealCallRingLock = false
        autoAnswerTriggeredForCurrentCall = false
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
            QuietRelayCallReceptionistService.stop(appContext)
        }
        activeRealCallRingLock = false
        autoAnswerTriggeredForCurrentCall = false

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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        audioManager.setCommunicationDevice(speaker)
                    }
                }
                audioManager.isSpeakerphoneOn = true
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                val targetVol = (maxVol * 0.85f).toInt().coerceAtLeast(1)
                if (audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL) < targetVol) {
                    audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, targetVol, 0)
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                }
                audioManager.isSpeakerphoneOn = false
                audioManager.mode = AudioManager.MODE_NORMAL
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not adjust speakerphone", e)
        }
    }
}
