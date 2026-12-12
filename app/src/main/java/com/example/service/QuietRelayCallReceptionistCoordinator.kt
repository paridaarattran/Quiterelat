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
import com.example.data.AutoAnswerSimFilter
import com.example.data.CallReceptionistTurnResponse
import com.example.data.CallTranscriptLine
import com.example.data.IntentCategory
import com.example.data.InteractionAction
import com.example.data.InteractionChannel
import com.example.data.InteractionLogEntity
import com.example.data.QuietRelayRepository
import com.example.voice.VoiceAssistantManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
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
    val simLabel: String = "",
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
    private var prefetchedOpeningTurn: Deferred<Result<CallReceptionistTurnResponse>>? = null
    private var voiceManager: VoiceAssistantManager? = null
    private var previousMusicVolume: Int? = null
    private var changedAudioModeForCall = false

    @Volatile
    private var autoAnswerTriggeredForCurrentCall = false

    @Volatile
    private var activeRealCallRingLock = false

    @Volatile
    private var activeCallSubscriptionId: Int? = null

    private val _sessionState = MutableStateFlow(CallReceptionistSessionState())
    val sessionState: StateFlow<CallReceptionistSessionState> = _sessionState.asStateFlow()

    private fun getOrCreateVoiceManager(context: Context): VoiceAssistantManager {
        return voiceManager ?: VoiceAssistantManager(context.applicationContext).also {
            voiceManager = it
        }
    }

    /**
     * Triggered by DualSimCallMonitor, QuietRelayCallScreeningService, AND/OR
     * QuietRelayPhoneStateReceiver when a real incoming phone call rings on SIM 1 or SIM 2.
     * Deduplicates multiple RINGING events and tracks the ringing SIM subscription ID so an
     * IDLE event from the other SIM never cancels an active SIM 2 call.
     */
    fun onRealCallRinging(
        context: Context,
        incomingNumber: String?,
        callerDisplayName: String? = null,
        subscriptionId: Int? = null,
        simLabel: String? = null
    ) {
        val appContext = context.applicationContext
        val cleanPhone = incomingNumber?.trim()?.takeIf { it.isNotBlank() }
        val cleanName = callerDisplayName?.trim()?.takeIf { it.isNotBlank() }
        val resolvedSimLabel = simLabel?.trim()?.takeIf { it.isNotBlank() }
            ?: DualSimCallMonitor.resolveSimLabel(appContext, subscriptionId)

        // Deduplicate: Android fires PHONE_STATE=RINGING twice + DualSimCallMonitor + CallScreeningService
        val existing = _sessionState.value
        if (activeRealCallRingLock || (existing.isActive && existing.isRealPhoneCall)) {
            if (subscriptionId != null && activeCallSubscriptionId == null) {
                activeCallSubscriptionId = subscriptionId
            }
            var updated = existing
            if (cleanPhone != null && (existing.phoneNumber.isBlank() || existing.phoneNumber == "Incoming Caller")) {
                updated = updated.copy(
                    phoneNumber = cleanPhone,
                    callerName = cleanName ?: existing.callerName.takeIf { it != "Incoming Caller" } ?: cleanPhone
                )
            } else if (cleanName != null && (existing.callerName.isBlank() || existing.callerName == "Incoming Caller")) {
                updated = updated.copy(callerName = cleanName)
            }
            if (resolvedSimLabel != null && existing.simLabel.isBlank()) {
                updated = updated.copy(simLabel = resolvedSimLabel)
            }
            if (updated != existing) {
                _sessionState.value = updated
            }
            return
        }

        activeRealCallRingLock = true
        autoAnswerTriggeredForCurrentCall = false
        activeCallSubscriptionId = subscriptionId
        val phoneNumber = cleanPhone ?: "Incoming Caller"

        activeJob?.cancel()
        activeJob = scope.launch {
            val repository = QuietRelayRepository.getInstance(appContext)
            val settings = repository.getCurrentSettings()
            if (!settings.isBusyShieldActive || !settings.autoAnswerUnansweredCalls) {
                activeRealCallRingLock = false
                activeCallSubscriptionId = null
                return@launch
            }

            // Enforce SIM 1 / SIM 2 / Both SIMs filter
            val simSlotIndex = DualSimCallMonitor.resolveSimSlotIndex(
                context = appContext,
                subscriptionId = subscriptionId,
                simLabel = resolvedSimLabel
            )
            val blockedBySimFilter = when (settings.autoAnswerSimFilter) {
                AutoAnswerSimFilter.BOTH_SIMS -> false
                AutoAnswerSimFilter.SIM_1_ONLY -> simSlotIndex == 1
                AutoAnswerSimFilter.SIM_2_ONLY -> simSlotIndex == 0
            }
            if (blockedBySimFilter) {
                Log.d(
                    TAG,
                    "Skipping auto-answer for SIM slot ${simSlotIndex?.plus(1)} due to filter ${settings.autoAnswerSimFilter}."
                )
                activeRealCallRingLock = false
                activeCallSubscriptionId = null
                return@launch
            }

            val finalSimLabel = resolvedSimLabel ?: when (simSlotIndex) {
                0 -> "SIM 1"
                1 -> "SIM 2"
                else -> null
            }

            val vip = repository.findMatchingVip(cleanName ?: phoneNumber, phoneNumber)
            if (vip != null && vip.allowCallBypass) {
                Log.d(TAG, "VIP caller $phoneNumber — skipping auto-answer receptionist.")
                activeRealCallRingLock = false
                activeCallSubscriptionId = null
                return@launch
            }

            // Pre-initialize Firebase, TTS, and Foreground Service while ringing so AI answers smoothly
            configureAppCheck(appContext, null)
            getOrCreateVoiceManager(appContext)

            val resolvedName = vip?.name ?: cleanName ?: phoneNumber
            val delaySec = settings.autoAnswerDelaySeconds.coerceIn(5, 25)
            val simPrefix = finalSimLabel?.let { "$it • " }.orEmpty()

            // Pre-generate the real Gemini opening greeting DURING the ringing countdown only if
            // internet is currently reachable; if SIM 1 call already suspended mobile data, we will
            // immediately speak the cached Gemini greeting on pickup with zero network timeout!
            prefetchedOpeningTurn?.cancel()
            prefetchedOpeningTurn = if (DualSimCallMonitor.isInternetAvailable(appContext)) {
                scope.async {
                    runCatching {
                        QuietRelayAiEngine.conductCallReceptionistTurn(
                            callerName = resolvedName,
                            phoneNumber = phoneNumber,
                            transcriptHistory = emptyList(),
                            latestCallerUtterance = null,
                            settings = settings
                        )
                    }
                }
            } else {
                null
            }

            QuietRelayCallReceptionistService.startOrUpdate(
                context = appContext,
                title = "QuietRelay AI • ${simPrefix}Incoming Call",
                text = "Will auto-answer $resolvedName in ${delaySec}s (${settings.preferredLanguage.displayName})"
            )

            _sessionState.value = CallReceptionistSessionState(
                isActive = true,
                phase = CallReceptionistPhase.RINGING_COUNTDOWN,
                isRealPhoneCall = true,
                callerName = resolvedName,
                phoneNumber = phoneNumber,
                simLabel = finalSimLabel.orEmpty(),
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
            var answered = tryAcceptRingingCall(appContext)
            if (answered) {
                // On some dual-SIM OEMs, SIM 2 ringing takes a moment to accept; retry once if still ringing
                delay(450L)
                if (DualSimCallMonitor.isAnySimRinging(appContext)) {
                    Log.d(TAG, "Call still ringing on secondary SIM after first accept; retrying acceptRingingCall.")
                    answered = tryAcceptRingingCall(appContext)
                }
            }
            if (!answered) {
                autoAnswerTriggeredForCurrentCall = false
                activeRealCallRingLock = false
                activeCallSubscriptionId = null
                prefetchedOpeningTurn?.cancel()
                prefetchedOpeningTurn = null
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
                title = "QuietRelay AI • ${simPrefix}On Call with $latestCaller",
                text = "Speaking in ${settings.preferredLanguage.displayName} & detecting call purpose..."
            )

            delay(650L) // Allow telecom audio path to connect before routing speakerphone
            enableSpeakerphone(appContext, true)
            delay(350L)
            runOpeningAiTurn(appContext, autoListenAfterSpeech = true)
        }
    }

    fun onRealCallOffHook(context: Context? = null, subscriptionId: Int? = null) {
        val activeSub = activeCallSubscriptionId
        if (subscriptionId != null && activeSub != null && subscriptionId != activeSub) {
            Log.d(TAG, "Ignoring OFFHOOK for other SIM (subId=$subscriptionId, active=$activeSub)")
            return
        }
        // If the user picked up manually before our countdown ended, cancel the receptionist cleanly
        if (!autoAnswerTriggeredForCurrentCall) {
            Log.d(TAG, "User answered call manually — canceling AI receptionist countdown.")
            activeRealCallRingLock = false
            activeCallSubscriptionId = null
            activeJob?.cancel()
            prefetchedOpeningTurn?.cancel()
            prefetchedOpeningTurn = null
            context?.let { QuietRelayCallReceptionistService.stop(it) }
            _sessionState.value = CallReceptionistSessionState()
        } else {
            Log.d(TAG, "Call transitioned to OFFHOOK via QuietRelay AI auto-answer.")
        }
    }

    fun onRealCallIdle(context: Context, subscriptionId: Int? = null) {
        val appContext = context.applicationContext
        val activeSub = activeCallSubscriptionId

        // CRITICAL DUAL-SIM GUARD #1: Ignore IDLE events belonging to the OTHER SIM slot
        if (subscriptionId != null && activeSub != null && subscriptionId != activeSub) {
            Log.d(TAG, "Ignoring IDLE from non-active SIM (subId=$subscriptionId, active=$activeSub)")
            return
        }

        // CRITICAL DUAL-SIM GUARD #2: Even when Android omits subscriptionId on PHONE_STATE=IDLE
        // broadcasts, check across ALL active SIM slots — if SIM 2 (or SIM 1) is STILL ringing or
        // in a call, do NOT cancel the active AI receptionist!
        if ((activeRealCallRingLock || _sessionState.value.isActive) &&
            DualSimCallMonitor.isAnySimRingingOrOffHook(appContext)
        ) {
            Log.d(TAG, "Ignoring spurious IDLE event because another SIM is still ringing/off-hook.")
            return
        }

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
            prefetchedOpeningTurn?.cancel()
            prefetchedOpeningTurn = null
            _sessionState.value = CallReceptionistSessionState()
        }
        autoAnswerTriggeredForCurrentCall = false
        activeRealCallRingLock = false
        activeCallSubscriptionId = null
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

            prefetchedOpeningTurn?.cancel()
            prefetchedOpeningTurn = scope.async {
                runCatching {
                    QuietRelayAiEngine.conductCallReceptionistTurn(
                        callerName = cleanName,
                        phoneNumber = cleanPhone,
                        transcriptHistory = emptyList(),
                        latestCallerUtterance = null,
                        settings = settings
                    )
                }
            }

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

    fun retryOpeningTurn(context: Context) {
        val current = _sessionState.value
        if (!current.isActive) return
        val appContext = context.applicationContext
        activeJob?.cancel()
        prefetchedOpeningTurn?.cancel()
        prefetchedOpeningTurn = null
        activeJob = scope.launch {
            configureAppCheck(appContext, null)
            if (current.isRealPhoneCall) {
                enableSpeakerphone(appContext, true)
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
            // 1. Consume the Gemini greeting pre-generated during the ringing countdown if ready
            val prefetchedDeferred = prefetchedOpeningTurn
            prefetchedOpeningTurn = null
            val prefetchedTurn = try {
                prefetchedDeferred?.await()?.getOrNull()?.takeIf { it.aiSpokenReply.isNotBlank() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Prefetched opening greeting was unavailable; checking live/cached", e)
                null
            }

            val hasInternet = DualSimCallMonitor.isInternetAvailable(appContext)
            var usedOfflineCachedKit = false

            // 2. If not pre-fetched: call live Gemini when internet is active; if Dual-SIM paused
            // mobile data (or live Gemini hits a network drop), seamlessly speak the genuine
            // Gemini-generated greeting cached in DataStore while online!
            val turn = when {
                prefetchedTurn != null -> prefetchedTurn

                !hasInternet && settings.cachedOpeningGreeting.isNotBlank() -> {
                    usedOfflineCachedKit = true
                    Log.d(TAG, "Mobile data paused during call — using cached Gemini opening greeting.")
                    CallReceptionistTurnResponse(
                        aiSpokenReply = settings.cachedOpeningGreeting,
                        callPurpose = "Waiting for caller to explain why they called.",
                        notificationHeadline = "Call answered by QuietRelay AI",
                        intentCategory = IntentCategory.FOLLOW_UP,
                        urgencyScore = 5,
                        shouldEscalate = false,
                        conversationComplete = false
                    )
                }

                else -> try {
                    QuietRelayAiEngine.conductCallReceptionistTurn(
                        callerName = current.callerName,
                        phoneNumber = current.phoneNumber,
                        transcriptHistory = emptyList(),
                        latestCallerUtterance = null,
                        settings = settings
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (firstError: Exception) {
                    Log.w(TAG, "First live opening turn failed; checking network/cached Gemini kit", firstError)
                    if (DualSimCallMonitor.isInternetAvailable(appContext)) {
                        try {
                            delay(1000L)
                            QuietRelayAiEngine.conductCallReceptionistTurn(
                                callerName = current.callerName,
                                phoneNumber = current.phoneNumber,
                                transcriptHistory = emptyList(),
                                latestCallerUtterance = null,
                                settings = settings
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (retryError: Exception) {
                            if (settings.cachedOpeningGreeting.isNotBlank()) {
                                usedOfflineCachedKit = true
                                CallReceptionistTurnResponse(
                                    aiSpokenReply = settings.cachedOpeningGreeting,
                                    callPurpose = "Waiting for caller to explain why they called.",
                                    notificationHeadline = "Call answered by QuietRelay AI",
                                    intentCategory = IntentCategory.FOLLOW_UP,
                                    urgencyScore = 5,
                                    shouldEscalate = false,
                                    conversationComplete = false
                                )
                            } else {
                                throw retryError
                            }
                        }
                    } else if (settings.cachedOpeningGreeting.isNotBlank()) {
                        usedOfflineCachedKit = true
                        CallReceptionistTurnResponse(
                            aiSpokenReply = settings.cachedOpeningGreeting,
                            callPurpose = "Waiting for caller to explain why they called.",
                            notificationHeadline = "Call answered by QuietRelay AI",
                            intentCategory = IntentCategory.FOLLOW_UP,
                            urgencyScore = 5,
                            shouldEscalate = false,
                            conversationComplete = false
                        )
                    } else {
                        throw firstError
                    }
                }
            }

            // Refresh cached opening greeting whenever live Gemini succeeds
            if (!usedOfflineCachedKit && turn.aiSpokenReply.isNotBlank()) {
                repository.settingsStore.saveCachedOfflineCallKit(
                    openingGreeting = turn.aiSpokenReply,
                    closingReply = settings.cachedClosingReply,
                    fingerprint = settings.callKitFingerprint
                )
            }

            val aiLine = CallTranscriptLine(isAi = true, text = turn.aiSpokenReply)
            _sessionState.value = _sessionState.value.copy(
                phase = CallReceptionistPhase.AI_SPEAKING,
                transcript = listOf(aiLine),
                extractedPurpose = turn.callPurpose,
                notificationHeadline = turn.notificationHeadline,
                intentCategory = turn.intentCategory,
                urgencyScore = turn.urgencyScore,
                shouldEscalate = turn.shouldEscalate,
                errorMessage = if (usedOfflineCachedKit) {
                    "Mobile data paused by SIM call — speaking saved Gemini greeting"
                } else {
                    null
                }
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
                            scope.launch {
                                delay(350L) // Brief acoustic guard so loudspeaker tail doesn't echo into mic
                                if (_sessionState.value.isActive &&
                                    _sessionState.value.phase == CallReceptionistPhase.LISTENING_FOR_CALLER
                                ) {
                                    listenForCallerVoice(appContext)
                                }
                            }
                        }
                    }
                }
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Opening receptionist turn timed out", e)
            _sessionState.value = _sessionState.value.copy(
                phase = CallReceptionistPhase.ERROR,
                errorMessage = "AI receptionist timed out. Tap Retry AI."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Opening receptionist turn failed", e)
            _sessionState.value = _sessionState.value.copy(
                phase = CallReceptionistPhase.ERROR,
                errorMessage = QuietRelayAiEngine.describeError(e, "Failed to start AI receptionist.")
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

                val hasInternet = DualSimCallMonitor.isInternetAvailable(appContext)
                val turn = if (!hasInternet && settings.cachedClosingReply.isNotBlank()) {
                    Log.d(TAG, "Mobile data paused during caller reply — using cached Gemini closing reply.")
                    CallReceptionistTurnResponse(
                        aiSpokenReply = settings.cachedClosingReply,
                        callPurpose = cleanText,
                        notificationHeadline = "${current.callerName}: ${cleanText.take(44)}",
                        intentCategory = IntentCategory.FOLLOW_UP,
                        urgencyScore = 6,
                        shouldEscalate = false,
                        conversationComplete = true
                    )
                } else {
                    try {
                        QuietRelayAiEngine.conductCallReceptionistTurn(
                            callerName = current.callerName,
                            phoneNumber = current.phoneNumber,
                            transcriptHistory = updatedTranscript,
                            latestCallerUtterance = cleanText,
                            settings = settings
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (networkErr: Exception) {
                        if (settings.cachedClosingReply.isNotBlank()) {
                            Log.w(TAG, "Live reply failed during call; speaking cached Gemini closing", networkErr)
                            CallReceptionistTurnResponse(
                                aiSpokenReply = settings.cachedClosingReply,
                                callPurpose = cleanText,
                                notificationHeadline = "${current.callerName}: ${cleanText.take(44)}",
                                intentCategory = IntentCategory.FOLLOW_UP,
                                urgencyScore = 6,
                                shouldEscalate = false,
                                conversationComplete = true
                            )
                        } else {
                            throw networkErr
                        }
                    }
                }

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
                                scope.launch {
                                    delay(350L)
                                    if (_sessionState.value.isActive &&
                                        _sessionState.value.phase == CallReceptionistPhase.LISTENING_FOR_CALLER
                                    ) {
                                        listenForCallerVoice(appContext)
                                    }
                                }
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
                    errorMessage = QuietRelayAiEngine.describeError(e, "Couldn't generate AI response.")
                )
            }
        }
    }

    fun endCallAndNotifyNow(context: Context) {
        val appContext = context.applicationContext
        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()
        activeJob?.cancel()
        prefetchedOpeningTurn?.cancel()
        prefetchedOpeningTurn = null
        QuietRelayCallReceptionistService.stop(appContext)
        scope.launch {
            finalizeCallAndNotifyUser(appContext)
        }
    }

    fun dismissCompletedSession() {
        voiceManager?.stopListening()
        voiceManager?.stopSpeaking()
        activeJob?.cancel()
        prefetchedOpeningTurn?.cancel()
        prefetchedOpeningTurn = null
        activeRealCallRingLock = false
        autoAnswerTriggeredForCurrentCall = false
        activeCallSubscriptionId = null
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
        activeCallSubscriptionId = null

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
                // Respect Telecom's MODE_IN_CALL during real cellular calls; only switch to
                // MODE_IN_COMMUNICATION if the audio system is still in MODE_NORMAL.
                if (audioManager.mode == AudioManager.MODE_NORMAL) {
                    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                    changedAudioModeForCall = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        audioManager.setCommunicationDevice(speaker)
                    }
                }
                audioManager.isSpeakerphoneOn = true

                // Boost loudspeaker TTS (STREAM_MUSIC) and caller downlink (STREAM_VOICE_CALL)
                val maxMusic = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val currentMusic = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (previousMusicVolume == null) {
                    previousMusicVolume = currentMusic
                }
                val targetMusic = (maxMusic * 0.90f).toInt().coerceAtLeast(1)
                if (currentMusic < targetMusic) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetMusic, 0)
                }

                val maxCall = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                val targetCall = (maxCall * 0.85f).toInt().coerceAtLeast(1)
                if (audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL) < targetCall) {
                    audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, targetCall, 0)
                }
            } else {
                previousMusicVolume?.let { prev ->
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, prev, 0)
                    previousMusicVolume = null
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                }
                audioManager.isSpeakerphoneOn = false
                if (changedAudioModeForCall) {
                    audioManager.mode = AudioManager.MODE_NORMAL
                    changedAudioModeForCall = false
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not adjust speakerphone", e)
        }
    }
}
