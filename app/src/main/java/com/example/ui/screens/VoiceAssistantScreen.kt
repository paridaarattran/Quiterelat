package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AssistantLanguage
import com.example.data.AssistantSettings
import com.example.data.LocalizedStrings
import com.example.data.VoiceChatTurn
import com.example.data.VoiceOptionItem
import com.example.data.VoiceStyle
import com.example.ui.VoiceAssistantUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.VoiceEqualizerBars
import com.example.ui.components.formatRelativeTimestamp

@Composable
fun VoiceAssistantScreen(
    settings: AssistantSettings,
    voiceState: VoiceAssistantUiState,
    isListening: Boolean,
    isSpeaking: Boolean,
    partialTranscript: String,
    audioLevel: Float,
    availableVoices: List<VoiceOptionItem>,
    voiceHistory: List<VoiceChatTurn>,
    voiceGreetingPreview: String?,
    isGeneratingGreeting: Boolean,
    onSelectLanguage: (AssistantLanguage) -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onSelectVoiceStyle: (VoiceStyle) -> Unit,
    onSelectSystemVoice: (String) -> Unit,
    onMicClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSendVoiceCommand: (String) -> Unit,
    onPreviewGreeting: () -> Unit,
    onPlayBriefing: () -> Unit,
    onSpeakText: (String) -> Unit,
    onStartCallPickup: () -> Unit,
    onClearVoiceHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val localized = LocalizedStrings.forLanguage(settings.preferredLanguage)
    var typedCommand by rememberSaveable { mutableStateOf("") }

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
            // Header
            item {
                SectionHeader(
                    title = localized.voiceStudioTitle,
                    subtitle = localized.voiceStudioSubtitle,
                    trailing = {
                        OutlinedButton(
                            onClick = onOpenLanguagePicker,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("voice_tab_all_languages_btn"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = "All languages",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(settings.preferredLanguage.nativeName, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                )
            }

            // Instant Language Selector Strip
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "SELECT LANGUAGE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AssistantLanguage.entries) { lang ->
                            val selected = settings.preferredLanguage == lang
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectLanguage(lang) },
                                label = {
                                    Text(
                                        text = if (lang == AssistantLanguage.AUTO_DETECT) {
                                            "Auto"
                                        } else if (lang == AssistantLanguage.ENGLISH) {
                                            "English"
                                        } else {
                                            "${lang.displayName} • ${lang.nativeName}"
                                        },
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("voice_lang_chip_${lang.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Interactive Acoustic Voice Orb Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.5.dp,
                        if (isListening || isSpeaking) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        InteractiveVoiceOrb(
                            isListening = isListening,
                            isSpeaking = isSpeaking,
                            isThinking = voiceState is VoiceAssistantUiState.Thinking,
                            audioLevel = audioLevel,
                            onClick = {
                                if (isSpeaking) onStopSpeaking() else onMicClick()
                            }
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = when {
                                    isListening -> localized.stopListening
                                    voiceState is VoiceAssistantUiState.Thinking -> "Gemini is processing..."
                                    isSpeaking -> "Speaking in ${settings.preferredLanguage.displayName}..."
                                    else -> localized.talkToAi
                                },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    isListening && partialTranscript.isNotBlank() -> "\"$partialTranscript\""
                                    isListening -> "Listening in ${settings.preferredLanguage.displayName}..."
                                    voiceState is VoiceAssistantUiState.Error -> voiceState.message
                                    else -> "Tap the orb to arm Busy Shield, switch language, or ask for a spoken summary"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (voiceState is VoiceAssistantUiState.Error) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                textAlign = TextAlign.Center
                            )
                        }

                        // Primary Action Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onPreviewGreeting,
                                enabled = !isGeneratingGreeting,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("studio_speak_greeting_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (isGeneratingGreeting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.RecordVoiceOver,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(localized.speakGreeting, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = if (isSpeaking) onStopSpeaking else onPlayBriefing,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("studio_voice_briefing_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSpeaking) Icons.Filled.Stop else Icons.Filled.Campaign,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isSpeaking) "Stop Audio" else localized.playBriefing, maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = onStartCallPickup,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("voice_tab_live_call_pickup_btn"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhoneInTalk,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Test AI Call Pickup in ${settings.preferredLanguage.displayName}",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (!voiceGreetingPreview.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "ACTIVE CALLER VOICE GREETING",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "\"$voiceGreetingPreview\"",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    IconButton(onClick = { onSpeakText(voiceGreetingPreview) }) {
                                        Icon(
                                            imageVector = Icons.Filled.VolumeUp,
                                            contentDescription = "Replay greeting",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Voice Style & System Voice Picker Card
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "VOICE PERSONA & ACCENT",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            VoiceEqualizerBars(isActive = isSpeaking, audioLevel = 0.7f)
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
                                    modifier = Modifier.testTag("studio_voice_style_${style.name.lowercase()}")
                                )
                            }
                        }

                        if (availableVoices.isNotEmpty()) {
                            Text(
                                text = "DEVICE VOICES (${settings.preferredLanguage.displayName})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = settings.selectedVoiceName.isBlank(),
                                        onClick = { onSelectSystemVoice("") },
                                        label = { Text("System Default") }
                                    )
                                }
                                items(availableVoices) { voiceOpt ->
                                    FilterChip(
                                        selected = settings.selectedVoiceName == voiceOpt.voiceName,
                                        onClick = {
                                            onSelectSystemVoice(voiceOpt.voiceName)
                                            onSpeakText("QuietRelay voice ready in ${settings.preferredLanguage.displayName}.")
                                        },
                                        label = { Text(voiceOpt.displayLabel) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Type or Speak Command Input + Quick Prompts
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = typedCommand,
                            onValueChange = { typedCommand = it },
                            placeholder = { Text("Ask or command QuietRelay AI...") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("voice_command_text_input"),
                            shape = RoundedCornerShape(16.dp)
                        )
                        Button(
                            onClick = {
                                if (typedCommand.isNotBlank()) {
                                    onSendVoiceCommand(typedCommand)
                                    typedCommand = ""
                                }
                            },
                            enabled = typedCommand.isNotBlank() && voiceState !is VoiceAssistantUiState.Thinking,
                            modifier = Modifier
                                .size(54.dp)
                                .testTag("voice_command_send_btn"),
                            contentPadding = PaddingValues(0.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send command"
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val quickPrompts = listOf(
                            "I'm in a meeting until 5 PM, arm shield",
                            "Switch language to Hindi and greet callers",
                            "Switch language to Odia",
                            "Summarize my recent missed calls",
                            "Disarm busy shield"
                        )
                        items(quickPrompts) { prompt ->
                            AssistChip(
                                onClick = { onSendVoiceCommand(prompt) },
                                label = { Text(prompt, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            // Voice Conversation Feed
            if (voiceHistory.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Voice Transcript",
                        subtitle = "${voiceHistory.size} turns",
                        trailing = {
                            TextButton(onClick = onClearVoiceHistory) {
                                Text("Clear")
                            }
                        }
                    )
                }

                items(voiceHistory, key = { it.id }) { turn ->
                    VoiceConversationBubble(
                        turn = turn,
                        onSpeak = { onSpeakText(turn.text) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun InteractiveVoiceOrb(
    isListening: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    audioLevel: Float,
    onClick: () -> Unit
) {
    val active = isListening || isSpeaking || isThinking
    val primaryColor = when {
        isListening -> MaterialTheme.colorScheme.error
        isSpeaking -> MaterialTheme.colorScheme.primary
        isThinking -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }

    val transition = rememberInfiniteTransition(label = "voice_orb_anim")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening) 1100 else 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_pulse"
    )

    Box(
        modifier = Modifier
            .size(144.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("voice_studio_orb_button"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseR = size.minDimension * 0.30f
            val maxR = size.minDimension * 0.49f
            val boost = if (isListening) (0.75f + audioLevel * 0.25f) else 1f

            if (active) {
                val r1 = baseR + (maxR - baseR) * pulse * boost
                drawCircle(
                    color = primaryColor.copy(alpha = (1f - pulse) * 0.65f),
                    radius = r1,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx())
                )
                val p2 = (pulse + 0.5f) % 1f
                val r2 = baseR + (maxR - baseR) * p2 * boost
                drawCircle(
                    color = primaryColor.copy(alpha = (1f - p2) * 0.45f),
                    radius = r2,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            } else {
                drawCircle(
                    color = primaryColor.copy(alpha = 0.28f),
                    radius = maxR * 0.85f,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = if (active) 0.34f else 0.16f),
                        primaryColor.copy(alpha = 0.04f)
                    ),
                    center = center,
                    radius = maxR * 0.82f
                ),
                radius = maxR * 0.82f,
                center = center
            )
        }

        Surface(
            modifier = Modifier.size(76.dp),
            shape = CircleShape,
            color = primaryColor,
            shadowElevation = 8.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isThinking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(30.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        imageVector = when {
                            isListening -> Icons.Filled.Stop
                            isSpeaking -> Icons.Filled.GraphicEq
                            else -> Icons.Filled.Mic
                        },
                        contentDescription = if (isListening) "Stop listening" else "Start voice command",
                        tint = if (isListening) {
                            MaterialTheme.colorScheme.onError
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceConversationBubble(
    turn: VoiceChatTurn,
    onSpeak: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (turn.isUser) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            1.dp,
            if (turn.isUser) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (turn.isUser) "YOU" else "QUIETRELAY AI",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (turn.isUser) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                    if (!turn.actionBadge.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = turn.actionBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = formatRelativeTimestamp(turn.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = turn.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (!turn.isUser) {
                IconButton(onClick = onSpeak) {
                    Icon(
                        imageVector = Icons.Filled.VolumeUp,
                        contentDescription = "Replay AI voice",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
