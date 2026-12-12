package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.data.LocalizedStrings
import com.example.service.NotificationHelper
import com.example.service.SystemAccessChecker
import com.example.ui.QuietRelayViewModel
import com.example.ui.components.LanguageSelectorSheet
import com.example.ui.components.LiveCallReceptionistOverlay
import com.example.ui.components.StartCallPickupDialog
import com.example.ui.screens.ActivityLogScreen
import com.example.ui.screens.LiveAiSimulatorScreen
import com.example.ui.screens.RulesAndVipsScreen
import com.example.ui.screens.ShieldDashboardScreen
import com.example.ui.screens.VoiceAssistantScreen
import com.example.ui.theme.QuietRelayTheme

private enum class QuietRelayTab(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    SHIELD(Icons.Filled.Shield, Icons.Outlined.Shield, "nav_shield"),
    VOICE(Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_voice"),
    ACTIVITY(Icons.Filled.History, Icons.Outlined.History, "nav_activity"),
    SIMULATOR(Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_simulator"),
    RULES(Icons.Filled.Tune, Icons.Outlined.Tune, "nav_rules")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent BEFORE Compose UI or ViewModels
        configureAppCheck(this, intent)
        NotificationHelper.ensureChannels(this)

        enableEdgeToEdge()

        setContent {
            val viewModel: QuietRelayViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            QuietRelayTheme(darkTheme = settings.isDarkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    QuietRelayApp(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun QuietRelayApp(viewModel: QuietRelayViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val vips by viewModel.vips.collectAsStateWithLifecycle()
    val systemAccess by viewModel.systemAccess.collectAsStateWithLifecycle()
    val simulatorState by viewModel.simulatorState.collectAsStateWithLifecycle()
    val regeneratingLogId by viewModel.regeneratingLogId.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val voiceHistory by viewModel.voiceHistory.collectAsStateWithLifecycle()
    val voiceGreetingPreview by viewModel.voiceGreetingPreview.collectAsStateWithLifecycle()
    val isGeneratingGreeting by viewModel.isGeneratingGreeting.collectAsStateWithLifecycle()
    val callReceptionistState by viewModel.callReceptionistState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(QuietRelayTab.SHIELD) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showStartCallPickupDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val localized = LocalizedStrings.forLanguage(settings.preferredLanguage)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    BackHandler(enabled = currentTab != QuietRelayTab.SHIELD) {
        currentTab = QuietRelayTab.SHIELD
    }

    val callScreeningRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshSystemAccess()
        if (SystemAccessChecker.isCallScreeningRoleHeld(context)) {
            viewModel.showMessage("Call Screening role active")
        }
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemAccess()
        if (granted) {
            viewModel.setAutoSendMissedCallSms(true)
            viewModel.showMessage("SMS permission granted for screened calls")
        } else {
            viewModel.setAutoSendMissedCallSms(false)
            viewModel.showMessage("SMS permission declined — QuietRelay will draft replies instead")
        }
    }

    val postNotifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemAccess()
        viewModel.showMessage(
            if (granted) "Urgent escalation notifications enabled"
            else "Notifications denied — check system settings to enable urgent alerts"
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemAccess()
        if (granted) {
            viewModel.startVoiceListening()
        } else {
            viewModel.showMessage("Microphone permission is needed for hands-free voice commands")
        }
    }

    val callerMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemAccess()
        if (granted) {
            viewModel.listenToCallerInCall()
        } else {
            viewModel.showMessage("Microphone permission needed to speak as caller — you can still type below")
        }
    }

    val autoAnswerPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshSystemAccess()
        val allGranted = results.values.all { it }
        if (allGranted) {
            viewModel.setAutoAnswerUnansweredCalls(true)
            viewModel.showMessage("Auto-answer enabled — AI will pick up unanswered calls in ${settings.preferredLanguage.displayName}")
        } else {
            viewModel.showMessage("Phone & Answer Calls permissions are required for automatic call pickup")
        }
    }

    val requestAutoAnswerPermissions: () -> Unit = {
        val perms = buildList {
            add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(Manifest.permission.ANSWER_PHONE_CALLS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !systemAccess.postNotificationsGranted) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (systemAccess.answerCallsGranted && systemAccess.readPhoneStateGranted) {
            viewModel.showMessage("Auto-answer permissions are already active")
        } else {
            autoAnswerPermissionsLauncher.launch(perms.toTypedArray())
        }
    }

    val onVoiceMicClick: () -> Unit = {
        if (isListening) {
            viewModel.stopVoiceListening()
        } else if (systemAccess.recordAudioGranted) {
            viewModel.startVoiceListening()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val requestCallScreening: () -> Unit = {
        val roleIntent = SystemAccessChecker.createCallScreeningRoleIntent(context)
        if (roleIntent != null) {
            callScreeningRoleLauncher.launch(roleIntent)
        } else {
            viewModel.showMessage("Call Screening role requires Android 10 or newer")
        }
    }

    val openNotificationAccess: () -> Unit = {
        try {
            context.startActivity(SystemAccessChecker.createNotificationListenerSettingsIntent())
        } catch (_: Exception) {
            viewModel.showMessage("Open Settings > Special App Access > Notification Access to enable QuietRelay")
        }
    }

    val requestSmsPermission: () -> Unit = {
        if (systemAccess.sendSmsGranted) {
            viewModel.showMessage("SMS permission is already granted")
        } else {
            smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
        }
    }

    val requestPostNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !systemAccess.postNotificationsGranted) {
            postNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.showMessage("Notifications are already enabled")
        }
    }

    val urgentUnreadCount = remember(logs) { logs.count { it.isEscalated } }

    fun labelForTab(tab: QuietRelayTab): String = when (tab) {
        QuietRelayTab.SHIELD -> localized.navShield
        QuietRelayTab.VOICE -> localized.navVoice
        QuietRelayTab.ACTIVITY -> localized.navActivity
        QuietRelayTab.SIMULATOR -> localized.navLiveAi
        QuietRelayTab.RULES -> localized.navRules
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp
                    ) {
                        QuietRelayTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val label = labelForTab(tab)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIcon(
                                        tab = tab,
                                        selected = selected,
                                        label = label,
                                        urgentCount = urgentUnreadCount
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        QuietRelayTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val label = labelForTab(tab)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIcon(
                                        tab = tab,
                                        selected = selected,
                                        label = label,
                                        urgentCount = urgentUnreadCount
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        QuietRelayTab.SHIELD -> ShieldDashboardScreen(
                            settings = settings,
                            logs = logs,
                            systemAccess = systemAccess,
                            voiceState = voiceState,
                            isListening = isListening,
                            isSpeaking = isSpeaking,
                            partialTranscript = partialTranscript,
                            audioLevel = audioLevel,
                            voiceGreetingPreview = voiceGreetingPreview,
                            isGeneratingGreeting = isGeneratingGreeting,
                            onToggleShield = viewModel::toggleBusyShield,
                            onSelectBusyMode = viewModel::selectBusyMode,
                            onUpdateContextAndEta = viewModel::updateContextAndEta,
                            onSelectTone = viewModel::setReplyTone,
                            onOpenLanguagePicker = { showLanguageSheet = true },
                            onVoiceMicClick = onVoiceMicClick,
                            onStopSpeaking = viewModel::stopSpeaking,
                            onRunQuickVoicePrompt = viewModel::processVoiceCommand,
                            onPreviewGreeting = viewModel::generateAndSpeakCallGreeting,
                            onPlayBriefing = viewModel::playSpokenActivityBriefing,
                            onSpeakText = { text -> viewModel.speakText(text) },
                            onDismissVoiceCard = viewModel::dismissVoiceCard,
                            onRequestCallScreeningRole = requestCallScreening,
                            onRequestAutoAnswerPermissions = requestAutoAnswerPermissions,
                            onOpenNotificationAccess = openNotificationAccess,
                            onRequestSmsPermission = requestSmsPermission,
                            onRequestPostNotifications = requestPostNotifications,
                            onStartCallPickup = { showStartCallPickupDialog = true },
                            onOpenLiveSimulator = { currentTab = QuietRelayTab.SIMULATOR }
                        )

                        QuietRelayTab.VOICE -> VoiceAssistantScreen(
                            settings = settings,
                            voiceState = voiceState,
                            isListening = isListening,
                            isSpeaking = isSpeaking,
                            partialTranscript = partialTranscript,
                            audioLevel = audioLevel,
                            availableVoices = availableVoices,
                            voiceHistory = voiceHistory,
                            voiceGreetingPreview = voiceGreetingPreview,
                            isGeneratingGreeting = isGeneratingGreeting,
                            onSelectLanguage = viewModel::setPreferredLanguage,
                            onOpenLanguagePicker = { showLanguageSheet = true },
                            onSelectVoiceStyle = viewModel::setVoiceStyle,
                            onSelectSystemVoice = viewModel::setSelectedVoiceName,
                            onMicClick = onVoiceMicClick,
                            onStopSpeaking = viewModel::stopSpeaking,
                            onSendVoiceCommand = viewModel::processVoiceCommand,
                            onPreviewGreeting = viewModel::generateAndSpeakCallGreeting,
                            onPlayBriefing = viewModel::playSpokenActivityBriefing,
                            onSpeakText = { text -> viewModel.speakText(text) },
                            onStartCallPickup = { showStartCallPickupDialog = true },
                            onClearVoiceHistory = viewModel::clearVoiceHistory
                        )

                        QuietRelayTab.ACTIVITY -> ActivityLogScreen(
                            logs = logs,
                            regeneratingLogId = regeneratingLogId,
                            isSpeaking = isSpeaking,
                            onPlayVoiceBriefing = viewModel::playSpokenActivityBriefing,
                            onSpeakText = { text -> viewModel.speakText(text) },
                            onStopSpeaking = viewModel::stopSpeaking,
                            onRegenerateTone = viewModel::regenerateReplyWithTone,
                            onDeleteLog = viewModel::deleteLog,
                            onClearAllLogs = viewModel::clearAllLogs,
                            onOpenSimulator = { currentTab = QuietRelayTab.SIMULATOR },
                            onShowSnackbar = viewModel::showMessage
                        )

                        QuietRelayTab.SIMULATOR -> LiveAiSimulatorScreen(
                            settings = settings,
                            simulatorState = simulatorState,
                            isSpeaking = isSpeaking,
                            onOpenLanguagePicker = { showLanguageSheet = true },
                            onSpeakText = { text -> viewModel.speakText(text) },
                            onStopSpeaking = viewModel::stopSpeaking,
                            onRunTriage = viewModel::runLiveAiTriage,
                            onSaveToLog = viewModel::saveSimulatorResultToLog,
                            onShowSnackbar = viewModel::showMessage
                        )

                        QuietRelayTab.RULES -> RulesAndVipsScreen(
                            settings = settings,
                            vips = vips,
                            systemAccess = systemAccess,
                            onOpenLanguagePicker = { showLanguageSheet = true },
                            onSelectVoiceStyle = viewModel::setVoiceStyle,
                            onTestVoiceStyle = viewModel::generateAndSpeakCallGreeting,
                            onSetAutoSpeakUrgentAlerts = viewModel::setAutoSpeakUrgentAlerts,
                            onSetAutoSpeakVoiceResponses = viewModel::setAutoSpeakVoiceResponses,
                            onSetAutoAnswerCalls = { enabled ->
                                if (enabled && (!systemAccess.answerCallsGranted || !systemAccess.readPhoneStateGranted)) {
                                    requestAutoAnswerPermissions()
                                } else {
                                    viewModel.setAutoAnswerUnansweredCalls(enabled)
                                }
                            },
                            onSetAutoAnswerDelaySeconds = viewModel::setAutoAnswerDelaySeconds,
                            onSetAutoSendMessages = viewModel::setAutoSendMessages,
                            onSetAutoSendMissedCallSms = { enabled ->
                                if (enabled && !systemAccess.sendSmsGranted) {
                                    smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                                } else {
                                    viewModel.setAutoSendMissedCallSms(enabled)
                                }
                            },
                            onSetRepeatCallBreakthrough = viewModel::setRepeatCallBreakthrough,
                            onSetEscalateUrgentAlerts = viewModel::setEscalateUrgentAlerts,
                            onSetIncludeAiSignature = viewModel::setIncludeAiSignature,
                            onSetCooldownMinutes = viewModel::setCooldownMinutes,
                            onSetDarkTheme = viewModel::setDarkTheme,
                            onAddVip = viewModel::addVipContact,
                            onDeleteVip = viewModel::deleteVip
                        )
                    }
                }
            }
        }

        if (callReceptionistState.isActive) {
            LiveCallReceptionistOverlay(
                state = callReceptionistState,
                onAnswerNow = viewModel::answerCallNow,
                onListenForCaller = {
                    if (systemAccess.recordAudioGranted) {
                        viewModel.listenToCallerInCall()
                    } else {
                        callerMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onSubmitCallerUtterance = viewModel::submitCallerReplyInCall,
                onEndCallAndNotify = viewModel::endActiveReceptionistCall,
                onDismiss = viewModel::dismissReceptionistCall
            )
        }
    }

    if (showLanguageSheet) {
        LanguageSelectorSheet(
            selectedLanguage = settings.preferredLanguage,
            onSelectLanguage = viewModel::setPreferredLanguage,
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showStartCallPickupDialog) {
        StartCallPickupDialog(
            selectedLanguage = settings.preferredLanguage,
            onDismiss = { showStartCallPickupDialog = false },
            onStartCall = { name, number ->
                showStartCallPickupDialog = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !systemAccess.postNotificationsGranted) {
                    postNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.startInteractiveCallPickup(name, number)
            }
        )
    }
}

@Composable
private fun TabIcon(
    tab: QuietRelayTab,
    selected: Boolean,
    label: String,
    urgentCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == QuietRelayTab.ACTIVITY && urgentCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ) {
                    Text(if (urgentCount > 9) "9+" else urgentCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
