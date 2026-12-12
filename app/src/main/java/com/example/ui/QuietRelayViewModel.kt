package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.QuietRelayAiEngine
import com.example.data.AssistantLanguage
import com.example.data.AssistantSettings
import com.example.data.AutoAnswerSimFilter
import com.example.data.BusyMode
import com.example.data.CallForwardingCondition
import com.example.data.CallerIntentAnalysis
import com.example.data.InteractionAction
import com.example.data.InteractionChannel
import com.example.data.InteractionLogEntity
import com.example.data.QuietRelayRepository
import com.example.data.ReplyTone
import com.example.data.VipContactEntity
import com.example.data.VoiceChatTurn
import com.example.data.VoiceOptionItem
import com.example.data.VoiceStyle
import com.example.service.CallReceptionistSessionState
import com.example.service.CloudCallForwardingManager
import com.example.service.DualSimCallMonitor
import com.example.service.NotificationHelper
import com.example.service.QuietRelayCallReceptionistCoordinator
import com.example.service.SystemAccessChecker
import com.example.service.SystemAccessStatus
import com.example.voice.VoiceAssistantManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "QuietRelayViewModel"

sealed interface SimulatorUiState {
    data object Idle : SimulatorUiState
    data object Analyzing : SimulatorUiState
    data class Success(
        val analysis: CallerIntentAnalysis,
        val senderName: String,
        val contactIdentifier: String,
        val channel: InteractionChannel,
        val sourceApp: String,
        val incomingContent: String,
        val savedToLog: Boolean = false
    ) : SimulatorUiState

    data class Error(val message: String) : SimulatorUiState
}

sealed interface VoiceAssistantUiState {
    data object Idle : VoiceAssistantUiState
    data class Listening(val partialTranscript: String) : VoiceAssistantUiState
    data class Thinking(val userTranscript: String) : VoiceAssistantUiState
    data class Responded(
        val userTranscript: String,
        val assistantReply: String,
        val actionLabel: String
    ) : VoiceAssistantUiState

    data class Error(val message: String) : VoiceAssistantUiState
}

class QuietRelayViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = QuietRelayRepository.getInstance(application)
    private val voiceManager = VoiceAssistantManager(application)

    val settings: StateFlow<AssistantSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AssistantSettings()
    )

    val logs: StateFlow<List<InteractionLogEntity>> = repository.allLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val vips: StateFlow<List<VipContactEntity>> = repository.allVips.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val audioLevel: StateFlow<Float> = voiceManager.audioLevel
    val availableVoices: StateFlow<List<VoiceOptionItem>> = voiceManager.availableVoices
    val callReceptionistState: StateFlow<CallReceptionistSessionState> =
        QuietRelayCallReceptionistCoordinator.sessionState

    private val _voiceHistory = MutableStateFlow<List<VoiceChatTurn>>(emptyList())
    val voiceHistory: StateFlow<List<VoiceChatTurn>> = _voiceHistory.asStateFlow()

    private val _voiceState = MutableStateFlow<VoiceAssistantUiState>(VoiceAssistantUiState.Idle)
    val voiceState: StateFlow<VoiceAssistantUiState> = _voiceState.asStateFlow()

    private val _isSyncingOfflineCallKit = MutableStateFlow(false)
    val isSyncingOfflineCallKit: StateFlow<Boolean> = _isSyncingOfflineCallKit.asStateFlow()

    private val _isCloudSyncing = MutableStateFlow(false)
    val isCloudSyncing: StateFlow<Boolean> = _isCloudSyncing.asStateFlow()

    private val _cloudSyncStatus = MutableStateFlow<String?>(null)
    val cloudSyncStatus: StateFlow<String?> = _cloudSyncStatus.asStateFlow()

    private var offlineKitSyncJob: Job? = null
    private var cloudConfigPushJob: Job? = null
    private var lastSyncedKitFingerprint: String? = null
    private var lastPushedCloudConfigFingerprint: String? = null

    init {
        viewModelScope.launch {
            repository.settingsFlow.collect { latest ->
                voiceManager.refreshVoicesForLanguage(latest.preferredLanguage)
                val fp = latest.callKitFingerprint
                if (latest.autoAnswerUnansweredCalls &&
                    !latest.isOfflineCallKitReady &&
                    lastSyncedKitFingerprint != fp
                ) {
                    scheduleOfflineCallKitSync(latest, force = false)
                }
                val cloudFp = "${latest.isBusyShieldActive}|$fp|${latest.cloudServerUrl}|${latest.cloudSyncSecret}"
                if (latest.cloudServerUrl.isNotBlank() && lastPushedCloudConfigFingerprint != cloudFp) {
                    lastPushedCloudConfigFingerprint = cloudFp
                    scheduleCloudConfigPush(latest)
                }
            }
        }
    }

    private fun scheduleCloudConfigPush(targetSettings: AssistantSettings) {
        cloudConfigPushJob?.cancel()
        cloudConfigPushJob = viewModelScope.launch {
            delay(800L)
            if (!DualSimCallMonitor.isInternetAvailable(getApplication())) return@launch
            val result = CloudCallForwardingManager.pushSettingsToCloud(targetSettings)
            result.onSuccess { msg ->
                _cloudSyncStatus.value = msg
            }
        }
    }

    private fun scheduleOfflineCallKitSync(targetSettings: AssistantSettings, force: Boolean) {
        val fp = targetSettings.callKitFingerprint
        if (!force && lastSyncedKitFingerprint == fp && _isSyncingOfflineCallKit.value) return
        lastSyncedKitFingerprint = fp
        offlineKitSyncJob?.cancel()
        offlineKitSyncJob = viewModelScope.launch {
            if (!force) {
                delay(900L) // Debounce rapid setting tweaks
            }
            if (!DualSimCallMonitor.isInternetAvailable(getApplication())) {
                lastSyncedKitFingerprint = null
                if (force) {
                    _snackbarMessage.value = "Connect to Wi-Fi or mobile data to sync offline Gemini greeting"
                }
                return@launch
            }
            _isSyncingOfflineCallKit.value = true
            try {
                val kit = QuietRelayAiEngine.generateOfflineCallKit(targetSettings)
                repository.settingsStore.saveCachedOfflineCallKit(
                    openingGreeting = kit.openingGreeting,
                    closingReply = kit.closingConfirmation,
                    fingerprint = fp
                )
                if (force) {
                    _snackbarMessage.value = "Offline Gemini greeting saved for SIM calls without data"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastSyncedKitFingerprint = null
                Log.w(TAG, "Unable to pre-cache offline Gemini call kit", e)
                if (force) {
                    _snackbarMessage.value = QuietRelayAiEngine.describeError(
                        e,
                        "Could not sync offline Gemini greeting."
                    )
                }
            } finally {
                _isSyncingOfflineCallKit.value = false
            }
        }
    }

    fun refreshOfflineCallKit() {
        scheduleOfflineCallKitSync(settings.value, force = true)
    }

    private val _voiceGreetingPreview = MutableStateFlow<String?>(null)
    val voiceGreetingPreview: StateFlow<String?> = _voiceGreetingPreview.asStateFlow()

    private val _isGeneratingGreeting = MutableStateFlow(false)
    val isGeneratingGreeting: StateFlow<Boolean> = _isGeneratingGreeting.asStateFlow()

    private val _systemAccess = MutableStateFlow(SystemAccessChecker.checkStatus(application))
    val systemAccess: StateFlow<SystemAccessStatus> = _systemAccess.asStateFlow()

    private val _simulatorState = MutableStateFlow<SimulatorUiState>(SimulatorUiState.Idle)
    val simulatorState: StateFlow<SimulatorUiState> = _simulatorState.asStateFlow()

    private val _regeneratingLogId = MutableStateFlow<Long?>(null)
    val regeneratingLogId: StateFlow<Long?> = _regeneratingLogId.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun refreshSystemAccess() {
        _systemAccess.value = SystemAccessChecker.checkStatus(getApplication())
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun toggleBusyShield() {
        val next = !settings.value.isBusyShieldActive
        viewModelScope.launch {
            repository.settingsStore.setShieldActive(next)
            _snackbarMessage.value = if (next) {
                "Busy Shield armed • ${settings.value.activeMode.title}"
            } else {
                "Busy Shield disarmed"
            }
        }
    }

    fun selectBusyMode(mode: BusyMode) {
        viewModelScope.launch {
            repository.settingsStore.selectBusyMode(mode)
        }
    }

    fun updateContextAndEta(note: String, eta: String) {
        viewModelScope.launch {
            repository.settingsStore.updateContextAndEta(note.trim(), eta.trim())
            _snackbarMessage.value = "Busy context updated"
        }
    }

    fun setReplyTone(tone: ReplyTone) {
        viewModelScope.launch {
            repository.settingsStore.setReplyTone(tone)
        }
    }

    fun setPreferredLanguage(language: AssistantLanguage) {
        viewModelScope.launch {
            repository.settingsStore.setPreferredLanguage(language)
            repository.settingsStore.setSelectedVoiceName("")
            voiceManager.refreshVoicesForLanguage(language)
            _snackbarMessage.value = "Language set to ${language.displayName}"
        }
    }

    fun setVoiceStyle(style: VoiceStyle) {
        viewModelScope.launch {
            repository.settingsStore.setVoiceStyle(style)
        }
    }

    fun setSelectedVoiceName(voiceName: String) {
        viewModelScope.launch {
            repository.settingsStore.setSelectedVoiceName(voiceName)
        }
    }

    fun clearVoiceHistory() {
        _voiceHistory.value = emptyList()
    }

    fun setAutoSpeakUrgentAlerts(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setAutoSpeakUrgentAlerts(enabled)
        }
    }

    fun setAutoSpeakVoiceResponses(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setAutoSpeakVoiceResponses(enabled)
        }
    }

    fun setAutoSendMessages(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setAutoSendMessages(enabled)
        }
    }

    fun setAutoSendMissedCallSms(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setAutoSendMissedCallSms(enabled)
        }
    }

    fun setRepeatCallBreakthrough(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setRepeatCallBreakthrough(enabled)
        }
    }

    fun setEscalateUrgentAlerts(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setEscalateUrgentAlerts(enabled)
        }
    }

    fun setIncludeAiSignature(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setIncludeAiSignature(enabled)
        }
    }

    fun setCooldownMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.settingsStore.setCooldownMinutes(minutes)
        }
    }

    fun setAutoAnswerUnansweredCalls(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setAutoAnswerUnansweredCalls(enabled)
            _snackbarMessage.value = if (enabled) {
                "AI auto-pickup armed (${settings.value.autoAnswerDelaySeconds}s delay)"
            } else {
                "AI auto-pickup turned off"
            }
        }
    }

    fun setAutoAnswerDelaySeconds(seconds: Int) {
        viewModelScope.launch {
            repository.settingsStore.setAutoAnswerDelaySeconds(seconds)
        }
    }

    fun setAutoAnswerSimFilter(filter: AutoAnswerSimFilter) {
        viewModelScope.launch {
            repository.settingsStore.setAutoAnswerSimFilter(filter)
            _snackbarMessage.value = "AI auto-pickup set to ${filter.label}"
        }
    }

    fun setCloudForwardingCondition(condition: CallForwardingCondition) {
        viewModelScope.launch {
            repository.settingsStore.setCloudForwardingCondition(condition)
        }
    }

    fun saveCloudForwardingConfig(phoneNumber: String, serverUrl: String, syncSecret: String) {
        viewModelScope.launch {
            repository.settingsStore.saveCloudForwardingConfig(phoneNumber, serverUrl, syncSecret)
            val updated = repository.getCurrentSettings()
            if (updated.cloudServerUrl.isNotBlank()) {
                _isCloudSyncing.value = true
                try {
                    val pushResult = CloudCallForwardingManager.pushSettingsToCloud(updated)
                    pushResult.onSuccess { msg ->
                        _cloudSyncStatus.value = msg
                        _snackbarMessage.value = msg
                    }.onFailure { err ->
                        val msg = err.localizedMessage ?: "Saved locally; server sync failed."
                        _cloudSyncStatus.value = msg
                        _snackbarMessage.value = msg
                    }
                } finally {
                    _isCloudSyncing.value = false
                }
            } else {
                _snackbarMessage.value = "Cloud AI phone number saved"
            }
        }
    }

    fun testCloudServerConnection(serverUrl: String) {
        viewModelScope.launch {
            _isCloudSyncing.value = true
            try {
                val res = CloudCallForwardingManager.testServerHealth(serverUrl)
                res.onSuccess { msg ->
                    _cloudSyncStatus.value = msg
                    _snackbarMessage.value = "Cloud Voice Server $msg"
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to reach Cloud Voice Server"
                    _cloudSyncStatus.value = msg
                    _snackbarMessage.value = msg
                }
            } finally {
                _isCloudSyncing.value = false
            }
        }
    }

    fun syncCloudCallsNow(silent: Boolean = false) {
        viewModelScope.launch {
            val currentSettings = repository.getCurrentSettings()
            if (currentSettings.cloudServerUrl.isBlank()) {
                if (!silent) _snackbarMessage.value = "Enter your Cloud Voice Server URL first"
                return@launch
            }
            if (!DualSimCallMonitor.isInternetAvailable(getApplication())) {
                if (!silent) _snackbarMessage.value = "No internet connection to sync cloud calls"
                return@launch
            }
            if (!silent) _isCloudSyncing.value = true
            try {
                val result = CloudCallForwardingManager.fetchCloudCallReports(currentSettings)
                result.onSuccess { reports ->
                    if (reports.isNotEmpty()) {
                        var maxTs = currentSettings.lastCloudSyncTimestamp
                        for (report in reports) {
                            if (report.timestamp > maxTs) maxTs = report.timestamp
                            repository.insertLog(
                                InteractionLogEntity(
                                    senderName = report.callerName,
                                    contactIdentifier = report.callerNumber,
                                    channel = InteractionChannel.CALL.name,
                                    sourceApp = "Cloud AI Call (${report.languageName})",
                                    incomingContent = report.transcript.ifBlank { report.callPurpose },
                                    intentCategory = report.intentCategory.name,
                                    urgencyScore = report.urgencyScore,
                                    intentSummary = "Purpose: ${report.callPurpose}",
                                    replySent = report.lastAiReply,
                                    alternateRepliesJoined = "",
                                    actionTaken = if (report.shouldEscalate) {
                                        InteractionAction.ESCALATED.name
                                    } else {
                                        InteractionAction.AI_ANSWERED_CALL.name
                                    },
                                    busyModeUsed = currentSettings.activeMode.title,
                                    isEscalated = report.shouldEscalate,
                                    isSimulated = false
                                )
                            )
                            NotificationHelper.notifyCallPurposeReport(
                                context = getApplication(),
                                callerName = report.callerName,
                                phoneNumber = report.callerNumber,
                                headline = report.notificationHeadline,
                                callPurpose = report.callPurpose,
                                languageName = report.languageName,
                                urgencyScore = report.urgencyScore,
                                isUrgent = report.shouldEscalate
                            )
                        }
                        repository.settingsStore.setLastCloudSyncTimestamp(maxTs)
                        val msg = "Synced ${reports.size} Cloud AI call report(s)"
                        _cloudSyncStatus.value = msg
                        if (!silent) _snackbarMessage.value = msg
                    } else if (!silent) {
                        _cloudSyncStatus.value = "Up to date • No new cloud calls"
                        _snackbarMessage.value = "No new Cloud AI calls yet"
                    }
                }.onFailure { err ->
                    if (!silent) {
                        val msg = err.localizedMessage ?: "Could not fetch cloud calls"
                        _cloudSyncStatus.value = msg
                        _snackbarMessage.value = msg
                    }
                }
            } finally {
                if (!silent) _isCloudSyncing.value = false
            }
        }
    }

    fun startInteractiveCallPickup(callerName: String, phoneNumber: String) {
        QuietRelayCallReceptionistCoordinator.startInteractiveCallSession(
            context = getApplication(),
            callerName = callerName,
            phoneNumber = phoneNumber
        )
    }

    fun answerCallNow() {
        QuietRelayCallReceptionistCoordinator.answerNowDuringCountdown(getApplication())
    }

    fun retryReceptionistGreeting() {
        QuietRelayCallReceptionistCoordinator.retryOpeningTurn(getApplication())
    }

    fun listenToCallerInCall() {
        QuietRelayCallReceptionistCoordinator.listenForCallerVoice(getApplication())
    }

    fun submitCallerReplyInCall(text: String) {
        QuietRelayCallReceptionistCoordinator.submitCallerUtterance(getApplication(), text)
    }

    fun endActiveReceptionistCall() {
        QuietRelayCallReceptionistCoordinator.endCallAndNotifyNow(getApplication())
    }

    fun dismissReceptionistCall() {
        QuietRelayCallReceptionistCoordinator.dismissCompletedSession()
    }

    fun setDarkTheme(isDark: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setDarkTheme(isDark)
        }
    }

    // --- Voice Assistant Controls ---

    fun startVoiceListening() {
        val currentSettings = settings.value
        _voiceState.value = VoiceAssistantUiState.Listening("")
        voiceManager.startListening(
            language = currentSettings.preferredLanguage,
            onFinalResult = { spoken ->
                processVoiceCommand(spoken)
            },
            onError = { err ->
                _voiceState.value = VoiceAssistantUiState.Error(err)
            }
        )
    }

    fun stopVoiceListening() {
        voiceManager.stopListening()
        if (_voiceState.value is VoiceAssistantUiState.Listening) {
            _voiceState.value = VoiceAssistantUiState.Idle
        }
    }

    fun speakText(text: String, languageOverride: AssistantLanguage? = null) {
        val currentSettings = settings.value
        voiceManager.speak(
            text = text,
            language = languageOverride ?: currentSettings.preferredLanguage,
            voiceStyle = currentSettings.voiceStyle,
            preferredVoiceName = currentSettings.selectedVoiceName
        )
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
    }

    fun dismissVoiceCard() {
        voiceManager.stopSpeaking()
        _voiceState.value = VoiceAssistantUiState.Idle
    }

    fun processVoiceCommand(spokenCommand: String) {
        val cleanCommand = spokenCommand.trim()
        if (cleanCommand.isEmpty()) return

        viewModelScope.launch {
            _voiceState.value = VoiceAssistantUiState.Thinking(cleanCommand)
            try {
                val currentSettings = repository.getCurrentSettings()
                val result = QuietRelayAiEngine.interpretVoiceCommand(
                    spokenCommand = cleanCommand,
                    settings = currentSettings,
                    recentLogs = logs.value
                )

                var activeLang = currentSettings.preferredLanguage
                var actionBadge = "Voice Assistant"

                when (result.action) {
                    "ARM_SHIELD" -> {
                        result.busyMode?.let { repository.settingsStore.selectBusyMode(it) }
                        if (result.customContextNote != null || result.returnTimeLabel != null) {
                            val updated = repository.getCurrentSettings()
                            repository.settingsStore.updateContextAndEta(
                                result.customContextNote ?: updated.customContextNote,
                                result.returnTimeLabel ?: updated.returnTimeLabel
                            )
                        }
                        result.language?.let {
                            repository.settingsStore.setPreferredLanguage(it)
                            activeLang = it
                        }
                        result.replyTone?.let { repository.settingsStore.setReplyTone(it) }
                        repository.settingsStore.setShieldActive(true)
                        actionBadge = "Shield Armed"
                    }

                    "DISARM_SHIELD" -> {
                        repository.settingsStore.setShieldActive(false)
                        actionBadge = "Shield Disarmed"
                    }

                    "UPDATE_CONTEXT" -> {
                        result.busyMode?.let { repository.settingsStore.selectBusyMode(it) }
                        val updated = repository.getCurrentSettings()
                        repository.settingsStore.updateContextAndEta(
                            result.customContextNote ?: updated.customContextNote,
                            result.returnTimeLabel ?: updated.returnTimeLabel
                        )
                        actionBadge = "Context Updated"
                    }

                    "CHANGE_LANGUAGE" -> {
                        result.language?.let {
                            repository.settingsStore.setPreferredLanguage(it)
                            activeLang = it
                            actionBadge = "Language • ${it.displayName}"
                        }
                    }

                    "CHANGE_TONE" -> {
                        result.replyTone?.let {
                            repository.settingsStore.setReplyTone(it)
                            actionBadge = "Tone • ${it.label}"
                        }
                    }

                    "READ_BRIEFING" -> {
                        actionBadge = "Voice Briefing"
                    }
                }

                _voiceState.value = VoiceAssistantUiState.Responded(
                    userTranscript = cleanCommand,
                    assistantReply = result.spokenResponse,
                    actionLabel = actionBadge
                )

                _voiceHistory.value = listOf(
                    VoiceChatTurn(
                        isUser = false,
                        text = result.spokenResponse,
                        actionBadge = actionBadge
                    ),
                    VoiceChatTurn(
                        isUser = true,
                        text = cleanCommand
                    )
                ) + _voiceHistory.value

                if (currentSettings.autoSpeakVoiceResponses) {
                    voiceManager.speak(
                        text = result.spokenResponse,
                        language = activeLang,
                        voiceStyle = currentSettings.voiceStyle,
                        preferredVoiceName = currentSettings.selectedVoiceName
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice command timed out", e)
                _voiceState.value = VoiceAssistantUiState.Error("Voice assistant timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice command failed", e)
                _voiceState.value = VoiceAssistantUiState.Error(
                    e.localizedMessage ?: "Couldn't process voice command."
                )
            }
        }
    }

    fun generateAndSpeakCallGreeting() {
        viewModelScope.launch {
            _isGeneratingGreeting.value = true
            try {
                val currentSettings = repository.getCurrentSettings()
                val greeting = QuietRelayAiEngine.generateVoiceGreeting(currentSettings)
                _voiceGreetingPreview.value = greeting
                voiceManager.speak(
                    text = greeting,
                    language = currentSettings.preferredLanguage,
                    voiceStyle = currentSettings.voiceStyle,
                    preferredVoiceName = currentSettings.selectedVoiceName
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice greeting timed out", e)
                _snackbarMessage.value = "Voice greeting generation timed out."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice greeting failed", e)
                _snackbarMessage.value = e.localizedMessage ?: "Could not generate voice greeting."
            } finally {
                _isGeneratingGreeting.value = false
            }
        }
    }

    fun playSpokenActivityBriefing() {
        viewModelScope.launch {
            _voiceState.value = VoiceAssistantUiState.Thinking("Read my activity briefing")
            try {
                val currentSettings = repository.getCurrentSettings()
                val briefing = QuietRelayAiEngine.generateSpokenBriefing(
                    logs = logs.value,
                    settings = currentSettings
                )
                _voiceState.value = VoiceAssistantUiState.Responded(
                    userTranscript = "Hands-free Activity Briefing",
                    assistantReply = briefing,
                    actionLabel = "Voice Briefing"
                )
                _voiceHistory.value = listOf(
                    VoiceChatTurn(
                        isUser = false,
                        text = briefing,
                        actionBadge = "Voice Briefing"
                    ),
                    VoiceChatTurn(
                        isUser = true,
                        text = "Read my activity briefing"
                    )
                ) + _voiceHistory.value
                voiceManager.speak(
                    text = briefing,
                    language = currentSettings.preferredLanguage,
                    voiceStyle = currentSettings.voiceStyle,
                    preferredVoiceName = currentSettings.selectedVoiceName
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice briefing timed out", e)
                _voiceState.value = VoiceAssistantUiState.Error("Briefing timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice briefing failed", e)
                _voiceState.value = VoiceAssistantUiState.Error(
                    e.localizedMessage ?: "Could not generate voice briefing."
                )
            }
        }
    }

    // --- VIP & Log Management ---

    fun addVipContact(
        name: String,
        phoneOrHandle: String,
        relationship: String,
        allowCallBypass: Boolean,
        customInstruction: String
    ) {
        if (name.isBlank() || phoneOrHandle.isBlank()) return
        viewModelScope.launch {
            repository.upsertVip(
                VipContactEntity(
                    name = name.trim(),
                    phoneOrHandle = phoneOrHandle.trim(),
                    relationship = relationship.trim().ifBlank { "VIP" },
                    allowCallBypass = allowCallBypass,
                    customInstruction = customInstruction.trim()
                )
            )
            _snackbarMessage.value = "Added ${name.trim()} to VIP rules"
        }
    }

    fun deleteVip(id: Long) {
        viewModelScope.launch {
            repository.deleteVip(id)
        }
    }

    fun deleteLog(id: Long) {
        viewModelScope.launch {
            repository.deleteLog(id)
        }
    }

    fun clearAllLogs() {
        viewModelScope.launch {
            repository.clearAllLogs()
            _snackbarMessage.value = "Activity history cleared"
        }
    }

    // --- Live AI Triage Simulator ---

    fun runLiveAiTriage(
        channel: InteractionChannel,
        senderName: String,
        contactIdentifier: String,
        sourceApp: String,
        incomingContent: String,
        isRepeatCall: Boolean
    ) {
        val cleanSender = senderName.trim().ifBlank { "Unknown Contact" }
        val cleanContent = incomingContent.trim().ifBlank {
            if (channel == InteractionChannel.CALL) "Incoming call while busy" else "Hey, are you free?"
        }

        viewModelScope.launch {
            _simulatorState.value = SimulatorUiState.Analyzing
            try {
                val currentSettings = repository.getCurrentSettings()
                val matchingVip = repository.findMatchingVip(cleanSender, contactIdentifier)
                val analysis = QuietRelayAiEngine.analyzeIncomingEvent(
                    channel = channel,
                    senderName = cleanSender,
                    contactIdentifier = contactIdentifier.trim().ifBlank { cleanSender },
                    sourceApp = sourceApp.trim().ifBlank { if (channel == InteractionChannel.CALL) "Phone" else "Messages" },
                    incomingContent = cleanContent,
                    settings = currentSettings,
                    vipContact = matchingVip,
                    isRepeatCall = isRepeatCall
                )

                _simulatorState.value = SimulatorUiState.Success(
                    analysis = analysis,
                    senderName = cleanSender,
                    contactIdentifier = contactIdentifier.trim().ifBlank { cleanSender },
                    channel = channel,
                    sourceApp = sourceApp.trim().ifBlank { if (channel == InteractionChannel.CALL) "Phone" else "Messages" },
                    incomingContent = cleanContent,
                    savedToLog = false
                )

                if (analysis.shouldEscalate && currentSettings.autoSpeakUrgentAlerts) {
                    voiceManager.speak(
                        text = "Urgent ${channel.label.lowercase()} from $cleanSender. ${analysis.intentSummary}",
                        language = currentSettings.preferredLanguage,
                        voiceStyle = currentSettings.voiceStyle
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Live AI triage timed out", e)
                _simulatorState.value = SimulatorUiState.Error(
                    "AI analysis timed out. Please check your connection and try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live AI triage failed", e)
                _simulatorState.value = SimulatorUiState.Error(
                    e.localizedMessage ?: "Failed to analyze caller intent."
                )
            }
        }
    }

    fun saveSimulatorResultToLog() {
        val state = _simulatorState.value as? SimulatorUiState.Success ?: return
        if (state.savedToLog) return

        viewModelScope.launch {
            val currentSettings = repository.getCurrentSettings()
            repository.insertLog(
                InteractionLogEntity(
                    senderName = state.senderName,
                    contactIdentifier = state.contactIdentifier,
                    channel = state.channel.name,
                    sourceApp = state.sourceApp,
                    incomingContent = state.incomingContent,
                    intentCategory = state.analysis.intentCategory.name,
                    urgencyScore = state.analysis.urgencyScore,
                    intentSummary = state.analysis.intentSummary,
                    replySent = state.analysis.suggestedReply,
                    alternateRepliesJoined = state.analysis.alternateReplies.joinToString("\n||\n"),
                    actionTaken = if (state.analysis.shouldEscalate) {
                        InteractionAction.ESCALATED.name
                    } else {
                        InteractionAction.SIMULATED.name
                    },
                    busyModeUsed = currentSettings.activeMode.title,
                    isEscalated = state.analysis.shouldEscalate,
                    isSimulated = true
                )
            )
            _simulatorState.value = state.copy(savedToLog = true)
            _snackbarMessage.value = "Saved AI triage result to Activity log"
        }
    }

    fun regenerateReplyWithTone(log: InteractionLogEntity, newTone: ReplyTone) {
        viewModelScope.launch {
            _regeneratingLogId.value = log.id
            try {
                val currentSettings = repository.getCurrentSettings()
                val channel = InteractionChannel.entries.firstOrNull { it.name == log.channel }
                    ?: InteractionChannel.MESSAGE
                val vip = repository.findMatchingVip(log.senderName, log.contactIdentifier)
                val analysis = QuietRelayAiEngine.analyzeIncomingEvent(
                    channel = channel,
                    senderName = log.senderName,
                    contactIdentifier = log.contactIdentifier,
                    sourceApp = log.sourceApp,
                    incomingContent = log.incomingContent,
                    settings = currentSettings,
                    vipContact = vip,
                    overrideTone = newTone
                )
                val existingAction = InteractionAction.entries.firstOrNull { it.name == log.actionTaken }
                    ?: InteractionAction.SCREENED_SILENT
                repository.updateLogReply(log.id, analysis.suggestedReply, existingAction)
                _snackbarMessage.value = "Reply updated in ${newTone.label} tone (${currentSettings.preferredLanguage.displayName})"
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Regenerate reply timed out", e)
                _snackbarMessage.value = "Reply regeneration timed out. Try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to regenerate reply", e)
                _snackbarMessage.value = e.localizedMessage ?: "Could not regenerate reply."
            } finally {
                _regeneratingLogId.value = null
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
