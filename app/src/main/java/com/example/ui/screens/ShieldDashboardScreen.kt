package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhoneLocked
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AssistantSettings
import com.example.data.BusyMode
import com.example.data.InteractionAction
import com.example.data.InteractionChannel
import com.example.data.InteractionLogEntity
import com.example.data.LocalizedStrings
import com.example.data.ReplyTone
import com.example.service.SystemAccessStatus
import com.example.ui.VoiceAssistantUiState
import com.example.ui.components.AcousticWaveShieldOrb
import com.example.ui.components.LanguagePillButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusDot
import com.example.ui.components.VoiceCommandConsoleCard

@Composable
fun ShieldDashboardScreen(
    settings: AssistantSettings,
    logs: List<InteractionLogEntity>,
    systemAccess: SystemAccessStatus,
    voiceState: VoiceAssistantUiState,
    isListening: Boolean,
    isSpeaking: Boolean,
    partialTranscript: String,
    audioLevel: Float,
    voiceGreetingPreview: String?,
    isGeneratingGreeting: Boolean,
    onToggleShield: () -> Unit,
    onSelectBusyMode: (BusyMode) -> Unit,
    onUpdateContextAndEta: (String, String) -> Unit,
    onSelectTone: (ReplyTone) -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onVoiceMicClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRunQuickVoicePrompt: (String) -> Unit,
    onPreviewGreeting: () -> Unit,
    onPlayBriefing: () -> Unit,
    onSpeakText: (String) -> Unit,
    onDismissVoiceCard: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onRequestAutoAnswerPermissions: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onRequestSmsPermission: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onStartCallPickup: () -> Unit,
    onOpenLiveSimulator: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showEditContextDialog by remember { mutableStateOf(false) }

    val callsHandledCount = remember(logs) {
        logs.count { it.channel == InteractionChannel.CALL.name }
    }
    val autoRepliedCount = remember(logs) {
        logs.count {
            it.actionTaken == InteractionAction.AUTO_REPLIED.name ||
                (it.replySent.isNotBlank() && it.isSimulated)
        }
    }
    val urgentEscalationsCount = remember(logs) {
        logs.count { it.isEscalated }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Top Brand Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "AI Call, Message & Voice Shield",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LanguagePillButton(
                            language = settings.preferredLanguage,
                            onClick = onOpenLanguagePicker
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (settings.isBusyShieldActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = BorderStroke(
                                1.dp,
                                if (settings.isBusyShieldActive) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.outline
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusDot(active = settings.isBusyShieldActive)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (settings.isBusyShieldActive) {
                                        LocalizedStrings.forLanguage(settings.preferredLanguage).shieldArmed
                                    } else {
                                        LocalizedStrings.forLanguage(settings.preferredLanguage).shieldStandby
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (settings.isBusyShieldActive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Hero Active Shield Card
            item {
                HeroShieldCard(
                    settings = settings,
                    onToggleShield = onToggleShield,
                    onEditContext = { showEditContextDialog = true }
                )
            }

            // AI Auto-Answer Call Receptionist Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (settings.autoAnswerUnansweredCalls) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.size(40.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.PhoneInTalk,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "AI Call Receptionist",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (settings.autoAnswerUnansweredCalls) {
                                            "Auto-picks up after ${settings.autoAnswerDelaySeconds}s • ${settings.preferredLanguage.displayName}"
                                        } else {
                                            "Auto-pickup paused • Enable in Rules"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        Text(
                            text = "When you can't answer, QuietRelay picks up, speaks with the caller in ${settings.preferredLanguage.displayName}, learns why they called, and sends you a purpose notification.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onStartCallPickup,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("launch_live_call_pickup_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PhoneInTalk,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Try AI Call Pickup")
                            }

                            if (!systemAccess.answerCallsGranted || !systemAccess.readPhoneStateGranted) {
                                OutlinedButton(
                                    onClick = onRequestAutoAnswerPermissions,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("grant_auto_answer_quick_btn"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Allow Auto-Pickup")
                                }
                            }
                        }
                    }
                }
            }

            // AI Voice Assistant Console
            item {
                VoiceCommandConsoleCard(
                    language = settings.preferredLanguage,
                    voiceStyle = settings.voiceStyle,
                    voiceState = voiceState,
                    isListening = isListening,
                    isSpeaking = isSpeaking,
                    partialTranscript = partialTranscript,
                    audioLevel = audioLevel,
                    voiceGreetingPreview = voiceGreetingPreview,
                    isGeneratingGreeting = isGeneratingGreeting,
                    onMicClick = onVoiceMicClick,
                    onStopSpeaking = onStopSpeaking,
                    onRunQuickVoicePrompt = onRunQuickVoicePrompt,
                    onPreviewGreeting = onPreviewGreeting,
                    onPlayBriefing = onPlayBriefing,
                    onSpeakText = onSpeakText,
                    onDismissVoiceCard = onDismissVoiceCard
                )
            }

            // Telemetry Summary Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TelemetryTile(
                        label = "CALLS",
                        value = callsHandledCount.toString(),
                        accent = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryTile(
                        label = "AI REPLIES",
                        value = autoRepliedCount.toString(),
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryTile(
                        label = "URGENT",
                        value = urgentEscalationsCount.toString(),
                        accent = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Busy Mode Preset Carousel
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Busy Context Mode",
                        subtitle = "Shapes how Gemini explains your availability"
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(BusyMode.entries) { mode ->
                            BusyModeCard(
                                mode = mode,
                                selected = settings.activeMode == mode,
                                onClick = { onSelectBusyMode(mode) }
                            )
                        }
                    }
                }
            }

            // Active Context & Tone Selector Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "AI Reply Context",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Available ${settings.returnTimeLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            OutlinedButton(
                                onClick = { showEditContextDialog = true },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("edit_context_button"),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Edit context",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit")
                            }
                        }

                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "\"${settings.customContextNote}\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "REPLY TONE",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ReplyTone.entries) { tone ->
                                    val selected = settings.replyTone == tone
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectTone(tone) },
                                        label = {
                                            Text(
                                                text = tone.label,
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.testTag("tone_chip_${tone.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Real-Time Android Interception Readiness Panel
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Realtime System Bindings",
                        subtitle = "Connect Android call & notification pipelines"
                    )

                    val autoAnswerReady = systemAccess.answerCallsGranted && systemAccess.readPhoneStateGranted
                    SystemBindingRow(
                        icon = Icons.Filled.PhoneInTalk,
                        title = "Auto-Answer Unanswered Calls",
                        subtitle = if (autoAnswerReady) {
                            "Active • Picks up unanswered calls after ${settings.autoAnswerDelaySeconds}s & talks in ${settings.preferredLanguage.displayName}"
                        } else {
                            "Grant Phone & Answer Calls permission so AI can pick up when you can't"
                        },
                        isReady = autoAnswerReady,
                        actionLabel = if (autoAnswerReady) "Active" else "Allow",
                        testTag = "enable_auto_answer_calls_button",
                        onClick = onRequestAutoAnswerPermissions
                    )

                    SystemBindingRow(
                        icon = Icons.Filled.PhoneLocked,
                        title = "Call Screening Service",
                        subtitle = if (systemAccess.callScreeningEnabled) {
                            "Active • Screens & silences incoming calls when busy"
                        } else {
                            "Grant default Call Screening role to handle calls"
                        },
                        isReady = systemAccess.callScreeningEnabled,
                        actionLabel = if (systemAccess.callScreeningEnabled) "Active" else "Enable",
                        testTag = "enable_call_screening_button",
                        onClick = onRequestCallScreeningRole
                    )

                    SystemBindingRow(
                        icon = Icons.Filled.Sms,
                        title = "Message Auto-Reply Access",
                        subtitle = if (systemAccess.notificationListenerEnabled) {
                            "Active • Reads & direct-replies to incoming messages"
                        } else {
                            "Allow Notification Access for WhatsApp, SMS & Slack"
                        },
                        isReady = systemAccess.notificationListenerEnabled,
                        actionLabel = if (systemAccess.notificationListenerEnabled) "Active" else "Open",
                        testTag = "enable_notification_access_button",
                        onClick = onOpenNotificationAccess
                    )

                    SystemBindingRow(
                        icon = Icons.Filled.NotificationsActive,
                        title = "Urgent Escalation Alerts",
                        subtitle = if (systemAccess.postNotificationsGranted) {
                            "Active • Breaks through for high-urgency callers"
                        } else {
                            "Allow notifications for priority caller alerts"
                        },
                        isReady = systemAccess.postNotificationsGranted,
                        actionLabel = if (systemAccess.postNotificationsGranted) "Allowed" else "Allow",
                        testTag = "enable_notifications_button",
                        onClick = onRequestPostNotifications
                    )

                    SystemBindingRow(
                        icon = Icons.Filled.AutoAwesome,
                        title = "Missed-Call Auto SMS (Optional)",
                        subtitle = if (systemAccess.sendSmsGranted) {
                            "SMS permission granted for automatic callback texts"
                        } else {
                            "Optional • Sends AI SMS automatically after screened calls"
                        },
                        isReady = systemAccess.sendSmsGranted,
                        actionLabel = if (systemAccess.sendSmsGranted) "Granted" else "Grant",
                        testTag = "enable_sms_button",
                        onClick = onRequestSmsPermission
                    )
                }
            }

            // Quick launch CTA to Live AI Triage Lab
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable(onClick = onOpenLiveSimulator)
                        .testTag("open_live_simulator_card"),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Test Live AI Reply Engine",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Simulate an incoming call or message to preview Gemini's intent analysis",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TRY",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showEditContextDialog) {
        EditContextDialog(
            initialNote = settings.customContextNote,
            initialEta = settings.returnTimeLabel,
            onDismiss = { showEditContextDialog = false },
            onSave = { note, eta ->
                onUpdateContextAndEta(note, eta)
                showEditContextDialog = false
            }
        )
    }
}

@Composable
private fun HeroShieldCard(
    settings: AssistantSettings,
    onToggleShield: () -> Unit,
    onEditContext: () -> Unit
) {
    val borderColor by animateColorAsState(
        targetValue = if (settings.isBusyShieldActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.outline
        },
        animationSpec = tween(250),
        label = "hero_border"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_shield_aura_1797043679308),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(if (settings.isBusyShieldActive) 0.42f else 0.18f)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = settings.activeMode.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (settings.isBusyShieldActive) {
                                "AI is actively screening calls & crafting contextual replies."
                            } else {
                                "Tap below when you're busy to let QuietRelay handle incoming calls & texts."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    AcousticWaveShieldOrb(isActive = settings.isBusyShieldActive)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onToggleShield,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("shield_toggle_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = if (settings.isBusyShieldActive) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    ) {
                        val localized = LocalizedStrings.forLanguage(settings.preferredLanguage)
                        Text(
                            text = if (settings.isBusyShieldActive) {
                                localized.disarmShield
                            } else {
                                localized.activateShield
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Surface(
                        onClick = onEditContext,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("hero_context_shortcut"),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = "Customize busy note",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BusyModeCard(
    mode: BusyMode,
    selected: Boolean,
    onClick: () -> Unit
) {
    val icon: ImageVector = when (mode) {
        BusyMode.MEETING -> Icons.Filled.Groups
        BusyMode.DRIVING -> Icons.Filled.DirectionsCar
        BusyMode.DEEP_FOCUS -> Icons.Filled.Headphones
        BusyMode.SLEEPING -> Icons.Filled.Bedtime
        BusyMode.CUSTOM -> Icons.Filled.Tune
    }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .width(126.dp)
            .heightIn(min = 90.dp)
            .testTag("busy_mode_${mode.name.lowercase()}"),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = mode.title,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = mode.shortLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1
                )
                Text(
                    text = mode.defaultReturnEta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SystemBindingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isReady: Boolean,
    actionLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isReady) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isReady) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isReady) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = if (isReady) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                            contentDescription = if (isReady) "Enabled" else "Setup needed",
                            tint = if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            OutlinedButton(
                onClick = onClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(testTag),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                border = BorderStroke(
                    1.dp,
                    if (isReady) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.outline
                )
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun EditContextDialog(
    initialNote: String,
    initialEta: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var note by remember { mutableStateOf(initialNote) }
    var eta by remember { mutableStateOf(initialEta) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Customize Busy Context",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Gemini uses this context to personalize every automatic call and message reply.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("What are you doing?") },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("context_note_input")
                )
                OutlinedTextField(
                    value = eta,
                    onValueChange = { eta = it },
                    label = { Text("When will you be free?") },
                    placeholder = { Text("e.g. after 4:30 PM, in 20 minutes") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("context_eta_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(note, eta) },
                modifier = Modifier.testTag("save_context_button")
            ) {
                Text("Save Context")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
