package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneForwarded
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AssistantSettings
import com.example.data.AutoAnswerSimFilter
import com.example.data.CallForwardingCondition
import com.example.data.VipContactEntity
import com.example.data.VoiceStyle
import com.example.service.SystemAccessStatus
import com.example.ui.components.CloudCallForwardingCard
import com.example.ui.components.LanguagePillButton
import com.example.ui.components.SectionHeader

@Composable
fun RulesAndVipsScreen(
    settings: AssistantSettings,
    vips: List<VipContactEntity>,
    systemAccess: SystemAccessStatus,
    onOpenLanguagePicker: () -> Unit,
    onSelectVoiceStyle: (VoiceStyle) -> Unit,
    onTestVoiceStyle: () -> Unit,
    onSetAutoSpeakUrgentAlerts: (Boolean) -> Unit,
    onSetAutoSpeakVoiceResponses: (Boolean) -> Unit,
    onSetAutoAnswerCalls: (Boolean) -> Unit,
    onSetAutoAnswerDelaySeconds: (Int) -> Unit,
    onSetAutoAnswerSimFilter: (AutoAnswerSimFilter) -> Unit,
    isSyncingOfflineCallKit: Boolean,
    onRefreshOfflineCallKit: () -> Unit,
    isCloudSyncing: Boolean,
    cloudSyncStatus: String?,
    onSetCloudForwardingCondition: (CallForwardingCondition) -> Unit,
    onSaveCloudForwardingConfig: (String, String, String) -> Unit,
    onTestCloudServer: (String) -> Unit,
    onSyncCloudCallsNow: () -> Unit,
    onShowMessage: (String) -> Unit,
    onSetRepeatCallBreakthrough: (Boolean) -> Unit,
    onSetEscalateUrgentAlerts: (Boolean) -> Unit,
    onSetIncludeAiSignature: (Boolean) -> Unit,
    onSetCooldownMinutes: (Int) -> Unit,
    onSetDarkTheme: (Boolean) -> Unit,
    onAddVip: (String, String, String, Boolean, String) -> Unit,
    onDeleteVip: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddVipDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                SectionHeader(
                    title = "Rules & VIPs",
                    subtitle = "Control language, AI voice, automatic replies, and priority people"
                )
            }

            // Language & AI Voice Studio Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "LANGUAGE & AI VOICE STUDIO",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Language,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Reply & Voice Language",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = settings.preferredLanguage.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            LanguagePillButton(
                                language = settings.preferredLanguage,
                                onClick = onOpenLanguagePicker
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "AI Voice Delivery Style",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                OutlinedButton(
                                    onClick = onTestVoiceStyle,
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .testTag("test_voice_style_button"),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VolumeUp,
                                        contentDescription = "Test voice",
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Test Voice", style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(VoiceStyle.entries) { style ->
                                    FilterChip(
                                        selected = settings.voiceStyle == style,
                                        onClick = { onSelectVoiceStyle(style) },
                                        label = { Text(style.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.secondary
                                        ),
                                        modifier = Modifier.testTag("voice_style_${style.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        RuleToggleRow(
                            title = "Speak Voice Command Confirmations",
                            subtitle = "QuietRelay speaks back confirmations and briefings aloud",
                            checked = settings.autoSpeakVoiceResponses,
                            testTag = "rule_speak_voice_responses",
                            onCheckedChange = onSetAutoSpeakVoiceResponses
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        RuleToggleRow(
                            title = "Announce Urgent Escalations Aloud",
                            subtitle = "Reads high-urgency caller summaries out loud when hands-free",
                            checked = settings.autoSpeakUrgentAlerts,
                            testTag = "rule_auto_speak_urgent",
                            onCheckedChange = onSetAutoSpeakUrgentAlerts
                        )
                    }
                }
            }

            // Cloud AI Call Forwarding Card (Caller hears AI 100% clearly directly on the phone line)
            item {
                CloudCallForwardingCard(
                    settings = settings,
                    isCloudSyncing = isCloudSyncing,
                    cloudSyncStatus = cloudSyncStatus,
                    onSelectCondition = onSetCloudForwardingCondition,
                    onSaveConfig = onSaveCloudForwardingConfig,
                    onTestServer = onTestCloudServer,
                    onSyncCallsNow = onSyncCloudCallsNow,
                    onShowMessage = onShowMessage
                )
            }

            // Automation Rules Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "AUTONOMOUS REPLY CONTROLS",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        val autoAnswerReady = systemAccess.answerCallsGranted && systemAccess.readPhoneStateGranted
                        RuleToggleRow(
                            title = "AI Auto-Pickup Unanswered Calls",
                            subtitle = if (autoAnswerReady) {
                                "Automatically answers unanswered calls after ${settings.autoAnswerDelaySeconds}s, talks in ${settings.preferredLanguage.displayName}, and notifies you why they called"
                            } else {
                                "Requests Phone & Answer Calls permission when turned on"
                            },
                            checked = settings.autoAnswerUnansweredCalls,
                            testTag = "rule_auto_answer_calls",
                            onCheckedChange = onSetAutoAnswerCalls
                        )

                        if (settings.autoAnswerUnansweredCalls) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Ring Wait Before AI Picks Up",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "AI answers if you don't pick up within ${settings.autoAnswerDelaySeconds}s",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            onSetAutoAnswerDelaySeconds((settings.autoAnswerDelaySeconds - 5).coerceAtLeast(5))
                                        },
                                        modifier = Modifier.testTag("pickup_delay_minus_button")
                                    ) {
                                        Icon(Icons.Filled.Remove, contentDescription = "Decrease ring wait")
                                    }
                                    Text(
                                        text = "${settings.autoAnswerDelaySeconds}s",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(
                                        onClick = {
                                            onSetAutoAnswerDelaySeconds((settings.autoAnswerDelaySeconds + 5).coerceAtMost(25))
                                        },
                                        modifier = Modifier.testTag("pickup_delay_plus_button")
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = "Increase ring wait")
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SimCard,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Active SIM for AI Auto-Pickup",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Choose whether AI answers SIM 1, SIM 2, or both SIMs",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(AutoAnswerSimFilter.entries) { simOption ->
                                        FilterChip(
                                            selected = settings.autoAnswerSimFilter == simOption,
                                            onClick = { onSetAutoAnswerSimFilter(simOption) },
                                            label = { Text(simOption.shortLabel) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.primary
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("sim_filter_${simOption.name.lowercase()}")
                                        )
                                    }
                                }
                            }

                            // Dual-SIM Data-Drop Offline Gemini Kit Status
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = if (settings.isOfflineCallKitReady) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (settings.isOfflineCallKitReady) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (isSyncingOfflineCallKit) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = if (settings.isOfflineCallKitReady) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isSyncingOfflineCallKit) {
                                                "Saving Gemini Greeting for Offline SIM Calls..."
                                            } else if (settings.isOfflineCallKitReady) {
                                                "Dual-SIM Data-Drop Protection Ready"
                                            } else {
                                                "Sync Offline SIM Call Greeting"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (settings.isOfflineCallKitReady) {
                                                "AI will still speak in ${settings.preferredLanguage.displayName} even if mobile data turns off during a SIM 1 or SIM 2 call."
                                            } else {
                                                "Pre-saves your Gemini greeting so SIM calls without mobile data never fail."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = onRefreshOfflineCallKit,
                                        enabled = !isSyncingOfflineCallKit,
                                        modifier = Modifier.testTag("refresh_offline_call_kit_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = "Refresh offline Gemini greeting"
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        RuleToggleRow(
                            title = "Repeat-Call Breakthrough",
                            subtitle = "Automatically lets a caller ring through if they dial twice within 5 minutes",
                            checked = settings.repeatCallBreakthrough,
                            testTag = "rule_repeat_call_breakthrough",
                            onCheckedChange = onSetRepeatCallBreakthrough
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        RuleToggleRow(
                            title = "Urgent AI Escalation Alerts",
                            subtitle = "Fires a high-priority notification when Gemini detects an emergency (8+/10)",
                            checked = settings.escalateUrgentAlerts,
                            testTag = "rule_escalate_urgent",
                            onCheckedChange = onSetEscalateUrgentAlerts
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        RuleToggleRow(
                            title = "Include QuietRelay Signature",
                            subtitle = "Appends \"— QuietRelay\" to outbound auto-replies",
                            checked = settings.includeAiSignature,
                            testTag = "rule_ai_signature",
                            onCheckedChange = onSetIncludeAiSignature
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Cooldown Stepper
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Per-Sender Cooldown",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Prevents repeat auto-replies to the same person within ${settings.cooldownMinutes} min",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onSetCooldownMinutes((settings.cooldownMinutes - 1).coerceAtLeast(1)) },
                                    modifier = Modifier.testTag("cooldown_minus_button")
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease cooldown")
                                }
                                Text(
                                    text = "${settings.cooldownMinutes}m",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                IconButton(
                                    onClick = { onSetCooldownMinutes((settings.cooldownMinutes + 1).coerceAtMost(30)) },
                                    modifier = Modifier.testTag("cooldown_plus_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase cooldown")
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DarkMode,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Obsidian Dark Console",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Toggle between Obsidian dark and Alabaster light palette",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = settings.isDarkTheme,
                                onCheckedChange = onSetDarkTheme,
                                modifier = Modifier.testTag("theme_toggle_switch")
                            )
                        }
                    }
                }
            }

            // VIP Bypass & Custom AI Instructions Header
            item {
                SectionHeader(
                    title = "VIP Contacts & Custom Rules",
                    subtitle = "People who bypass Busy Shield or receive tailored AI replies",
                    trailing = {
                        Button(
                            onClick = { showAddVipDialog = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("add_vip_button"),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PersonAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add VIP")
                        }
                    }
                )
            }

            if (vips.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "No VIP contacts configured yet",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Add family members, key clients, or your manager so their calls ring through or Gemini tailors replies specifically for them.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(vips, key = { it.id }) { vip ->
                    VipContactCard(
                        vip = vip,
                        onDelete = { onDeleteVip(vip.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showAddVipDialog) {
        AddVipDialog(
            onDismiss = { showAddVipDialog = false },
            onSave = { name, handle, rel, bypass, instruction ->
                onAddVip(name, handle, rel, bypass, instruction)
                showAddVipDialog = false
            }
        )
    }
}

@Composable
private fun RuleToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun VipContactCard(
    vip: VipContactEntity,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = vip.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = vip.relationship,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = vip.phoneOrHandle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (vip.allowCallBypass) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.PhoneForwarded,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Calls always ring through",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (vip.customInstruction.isNotBlank()) {
                    Text(
                        text = "AI Rule: ${vip.customInstruction}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_vip_${vip.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Remove VIP",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun AddVipDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, Boolean, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phoneOrHandle by remember { mutableStateOf("") }
    var relationship by remember { mutableStateOf("Family") }
    var allowCallBypass by remember { mutableStateOf(true) }
    var customInstruction by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add VIP Contact", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Mom, Sarah Chen") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vip_name_input")
                )
                OutlinedTextField(
                    value = phoneOrHandle,
                    onValueChange = { phoneOrHandle = it },
                    label = { Text("Phone Number or Handle") },
                    placeholder = { Text("e.g. +1 555-0148") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vip_phone_input")
                )
                OutlinedTextField(
                    value = relationship,
                    onValueChange = { relationship = it },
                    label = { Text("Relationship") },
                    placeholder = { Text("Family, Manager, Client, Doctor") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customInstruction,
                    onValueChange = { customInstruction = it },
                    label = { Text("Custom AI Reply Instruction (Optional)") },
                    placeholder = { Text("e.g. Offer to call back within 10 mins") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Allow calls to bypass Busy Shield",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Switch(
                        checked = allowCallBypass,
                        onCheckedChange = { allowCallBypass = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, phoneOrHandle, relationship, allowCallBypass, customInstruction) },
                enabled = name.isNotBlank() && phoneOrHandle.isNotBlank(),
                modifier = Modifier.testTag("save_vip_button")
            ) {
                Text("Save VIP")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
