package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AssistantSettings
import com.example.data.DefaultSimulatorScenarios
import com.example.data.InteractionChannel
import com.example.service.SystemAccessChecker
import com.example.ui.SimulatorUiState
import com.example.ui.components.IntentCategoryBadge
import com.example.ui.components.LanguagePillButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.UrgencyMeterBadge

@Composable
fun LiveAiSimulatorScreen(
    settings: AssistantSettings,
    simulatorState: SimulatorUiState,
    isSpeaking: Boolean,
    onOpenLanguagePicker: () -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onRunTriage: (
        channel: InteractionChannel,
        senderName: String,
        contactIdentifier: String,
        sourceApp: String,
        incomingContent: String,
        isRepeatCall: Boolean
    ) -> Unit,
    onSaveToLog: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedChannel by rememberSaveable { mutableStateOf(InteractionChannel.MESSAGE) }
    var senderName by rememberSaveable { mutableStateOf("Marcus (Courier)") }
    var contactIdentifier by rememberSaveable { mutableStateOf("+1 555-0192") }
    var sourceApp by rememberSaveable { mutableStateOf("Messages") }
    var incomingContent by rememberSaveable {
        mutableStateOf("Hey I'm outside the front gate with your express package. Need a gate code or should I leave it with concierge?")
    }
    var isRepeatCall by rememberSaveable { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SectionHeader(
                    title = "Live AI Triage Lab",
                    subtitle = "Gemini uses \"${settings.activeMode.title}\" • ${settings.preferredLanguage.displayName}",
                    trailing = {
                        LanguagePillButton(
                            language = settings.preferredLanguage,
                            onClick = onOpenLanguagePicker
                        )
                    }
                )
            }

            // Quick Scenarios
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "QUICK TEST SCENARIOS",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DefaultSimulatorScenarios) { scenario ->
                            FilterChip(
                                selected = senderName == scenario.senderName && incomingContent == scenario.incomingContent,
                                onClick = {
                                    selectedChannel = scenario.channel
                                    senderName = scenario.senderName
                                    contactIdentifier = scenario.contactIdentifier
                                    sourceApp = scenario.sourceApp
                                    incomingContent = scenario.incomingContent
                                    isRepeatCall = scenario.isRepeatCall
                                },
                                label = { Text(scenario.title) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.secondary
                                ),
                                modifier = Modifier.testTag("scenario_chip_${scenario.title.lowercase().replace(" ", "_")}")
                            )
                        }
                    }
                }
            }

            // Input Form Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilterChip(
                                selected = selectedChannel == InteractionChannel.MESSAGE,
                                onClick = {
                                    selectedChannel = InteractionChannel.MESSAGE
                                    if (sourceApp == "Phone") sourceApp = "Messages"
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Message,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("Incoming Message") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sim_channel_message")
                            )
                            FilterChip(
                                selected = selectedChannel == InteractionChannel.CALL,
                                onClick = {
                                    selectedChannel = InteractionChannel.CALL
                                    sourceApp = "Phone"
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Call,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("Incoming Call") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sim_channel_call")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = senderName,
                                onValueChange = { senderName = it },
                                label = { Text("Caller / Sender") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sim_sender_input")
                            )
                            OutlinedTextField(
                                value = sourceApp,
                                onValueChange = { sourceApp = it },
                                label = { Text("App") },
                                singleLine = true,
                                modifier = Modifier
                                    .width(120.dp)
                                    .testTag("sim_app_input")
                            )
                        }

                        OutlinedTextField(
                            value = contactIdentifier,
                            onValueChange = { contactIdentifier = it },
                            label = { Text("Phone Number or Handle") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sim_handle_input")
                        )

                        OutlinedTextField(
                            value = incomingContent,
                            onValueChange = { incomingContent = it },
                            label = {
                                Text(
                                    if (selectedChannel == InteractionChannel.CALL) {
                                        "Call Context / Caller Signal"
                                    } else {
                                        "Incoming Message Text"
                                    }
                                )
                            },
                            minLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sim_content_input")
                        )

                        AnimatedVisibility(visible = selectedChannel == InteractionChannel.CALL) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Repeat Call Within 5 Minutes",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Simulates a second urgent dial attempt",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = isRepeatCall,
                                    onCheckedChange = { isRepeatCall = it },
                                    modifier = Modifier.testTag("sim_repeat_call_switch")
                                )
                            }
                        }

                        Button(
                            onClick = {
                                onRunTriage(
                                    selectedChannel,
                                    senderName,
                                    contactIdentifier,
                                    sourceApp,
                                    incomingContent,
                                    isRepeatCall
                                )
                            },
                            enabled = simulatorState !is SimulatorUiState.Analyzing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("analyze_intent_button"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            if (simulatorState is SimulatorUiState.Analyzing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Analyzing Caller Intent...")
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Analyze Intent & Craft Reply",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Live Result Output
            when (simulatorState) {
                is SimulatorUiState.Idle -> Unit
                is SimulatorUiState.Analyzing -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 2.5.dp
                                )
                                Column {
                                    Text(
                                        text = "Gemini is evaluating intent & urgency...",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Matching against ${settings.activeMode.title} (${settings.replyTone.label} tone)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                is SimulatorUiState.Error -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = "Error",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "AI Triage Error",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                Text(
                                    text = simulatorState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                OutlinedButton(
                                    onClick = {
                                        onRunTriage(
                                            selectedChannel,
                                            senderName,
                                            contactIdentifier,
                                            sourceApp,
                                            incomingContent,
                                            isRepeatCall
                                        )
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Retry Analysis")
                                }
                            }
                        }
                    }
                }

                is SimulatorUiState.Success -> {
                    val analysis = simulatorState.analysis
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("simulator_result_card"),
                            shape = MaterialTheme.shapes.extraLarge,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(
                                1.5.dp,
                                if (analysis.shouldEscalate) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IntentCategoryBadge(category = analysis.intentCategory)
                                    UrgencyMeterBadge(score = analysis.urgencyScore)
                                }

                                // Escalation Decision Banner
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = if (analysis.shouldEscalate) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (analysis.shouldEscalate) {
                                                Icons.Filled.NotificationsActive
                                            } else {
                                                Icons.Filled.CheckCircle
                                            },
                                            contentDescription = null,
                                            tint = if (analysis.shouldEscalate) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = if (analysis.shouldEscalate) {
                                                    "ESCALATE TO USER • ${analysis.recommendedAction}"
                                                } else {
                                                    "HANDLED AUTONOMOUSLY • ${analysis.recommendedAction}"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (analysis.shouldEscalate) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                }
                                            )
                                            if (analysis.escalationReason.isNotBlank()) {
                                                Text(
                                                    text = analysis.escalationReason,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "DETECTED CALLER INTENT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        text = analysis.intentSummary,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                // Primary Suggested Reply
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "SMART CONTEXTUAL AUTO-REPLY",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = analysis.suggestedReply,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                // Alternate Replies
                                if (analysis.alternateReplies.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "ALTERNATE QUICK REPLIES",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        analysis.alternateReplies.forEach { alt ->
                                            Surface(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(alt))
                                                    onShowSnackbar("Copied alternate reply")
                                                },
                                                shape = MaterialTheme.shapes.small,
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                            ) {
                                                Text(
                                                    text = alt,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(12.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Action Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onSaveToLog,
                                        enabled = !simulatorState.savedToLog,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("save_sim_result_button")
                                    ) {
                                        Icon(
                                            imageVector = if (simulatorState.savedToLog) {
                                                Icons.Filled.BookmarkAdded
                                            } else {
                                                Icons.Filled.Save
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (simulatorState.savedToLog) "Saved" else "Save Log")
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            if (isSpeaking) onStopSpeaking()
                                            else onSpeakText(analysis.suggestedReply)
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("speak_sim_reply_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isSpeaking) Icons.Filled.Stop else Icons.Filled.VolumeUp,
                                            contentDescription = if (isSpeaking) "Stop speaking" else "Speak reply aloud",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(analysis.suggestedReply))
                                            onShowSnackbar("Copied reply to clipboard")
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCopy,
                                            contentDescription = "Copy reply",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    if (simulatorState.contactIdentifier.any { it.isDigit() }) {
                                        OutlinedButton(
                                            onClick = {
                                                context.startActivity(
                                                    SystemAccessChecker.createSmsComposeIntent(
                                                        simulatorState.contactIdentifier,
                                                        analysis.suggestedReply
                                                    )
                                                )
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Sms,
                                                contentDescription = "Send via SMS app",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
