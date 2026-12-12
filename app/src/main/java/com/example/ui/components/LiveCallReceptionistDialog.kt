package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RingVolume
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AssistantLanguage
import com.example.data.CallTranscriptLine
import com.example.service.CallReceptionistPhase
import com.example.service.CallReceptionistSessionState
import com.example.service.SystemAccessChecker

@Composable
fun LiveCallReceptionistOverlay(
    state: CallReceptionistSessionState,
    onAnswerNow: () -> Unit,
    onRetryGreeting: () -> Unit,
    onListenForCaller: () -> Unit,
    onSubmitCallerUtterance: (String) -> Unit,
    onEndCallAndNotify: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var callerTypedText by rememberSaveable { mutableStateOf("") }
    val transcriptListState = rememberLazyListState()

    LaunchedEffect(state.transcript.size) {
        if (state.transcript.isNotEmpty()) {
            transcriptListState.animateScrollToItem(state.transcript.lastIndex)
        }
    }

    BackHandler(enabled = state.isActive) {
        if (state.phase == CallReceptionistPhase.CALL_ENDED || state.phase == CallReceptionistPhase.ERROR) {
            onDismiss()
        } else {
            onEndCallAndNotify()
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Top Bar: Mode Label & Close/Dismiss
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "AI Talking in ${state.language.displayName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            if (state.phase == CallReceptionistPhase.CALL_ENDED ||
                                state.phase == CallReceptionistPhase.RINGING_COUNTDOWN ||
                                state.phase == CallReceptionistPhase.ERROR
                            ) {
                                onDismiss()
                            } else {
                                onEndCallAndNotify()
                            }
                        },
                        modifier = Modifier.testTag("close_call_receptionist_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close call receptionist",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Caller Identity & Animated Call Orb Header
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.5.dp,
                        when (state.phase) {
                            CallReceptionistPhase.RINGING_COUNTDOWN -> MaterialTheme.colorScheme.tertiary
                            CallReceptionistPhase.AI_SPEAKING, CallReceptionistPhase.LISTENING_FOR_CALLER -> MaterialTheme.colorScheme.primary
                            CallReceptionistPhase.CALL_ENDED -> MaterialTheme.colorScheme.secondary
                            CallReceptionistPhase.ERROR -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }.copy(alpha = 0.65f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CallReceptionistPulseOrb(phase = state.phase)

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = state.callerName.ifBlank { "Incoming Caller" },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (state.simLabel.isNotBlank()) {
                                    "${state.simLabel} • ${state.phoneNumber}"
                                } else {
                                    state.phoneNumber
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = when (state.phase) {
                                        CallReceptionistPhase.RINGING_COUNTDOWN ->
                                            "Unanswered • AI picks up in ${state.countdownSecondsRemaining}s"
                                        CallReceptionistPhase.AI_THINKING ->
                                            "Gemini is replying in ${state.language.displayName}..."
                                        CallReceptionistPhase.AI_SPEAKING ->
                                            "AI speaking with caller..."
                                        CallReceptionistPhase.LISTENING_FOR_CALLER ->
                                            "Listening for why they called..."
                                        CallReceptionistPhase.CALL_ENDED ->
                                            "Call ended • Purpose notification sent"
                                        CallReceptionistPhase.ERROR ->
                                            "Receptionist paused"
                                        CallReceptionistPhase.IDLE -> ""
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = when (state.phase) {
                                        CallReceptionistPhase.RINGING_COUNTDOWN -> MaterialTheme.colorScheme.tertiary
                                        CallReceptionistPhase.CALL_ENDED -> MaterialTheme.colorScheme.primary
                                        CallReceptionistPhase.ERROR -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                )
                                if (state.phase == CallReceptionistPhase.AI_SPEAKING) {
                                    VoiceEqualizerBars(isActive = true, audioLevel = 0.8f)
                                }
                            }
                        }
                    }
                }

                // Extracted Call Purpose Report Card (Live + Finalized Notification Preview)
                if (state.extractedPurpose.isNotBlank() || state.notificationSent) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("extracted_call_purpose_card"),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = if (state.shouldEscalate) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            }
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (state.shouldEscalate) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (state.notificationSent) {
                                            Icons.Filled.CheckCircle
                                        } else {
                                            Icons.Filled.NotificationsActive
                                        },
                                        contentDescription = null,
                                        tint = if (state.shouldEscalate) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (state.notificationSent) {
                                            "CALL PURPOSE NOTIFICATION SENT"
                                        } else {
                                            "DETECTED CALL PURPOSE"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (state.shouldEscalate) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                    )
                                }
                                UrgencyMeterBadge(score = state.urgencyScore)
                            }

                            if (state.notificationHeadline.isNotBlank()) {
                                Text(
                                    text = state.notificationHeadline,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Text(
                                text = state.extractedPurpose,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IntentCategoryBadge(category = state.intentCategory)
                            }
                        }
                    }
                }

                // Error Banner if any
                if (!state.errorMessage.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            if (state.phase == CallReceptionistPhase.ERROR || state.transcript.isEmpty()) {
                                Button(
                                    onClick = onRetryGreeting,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("retry_ai_greeting_btn"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry AI")
                                }
                            }
                        }
                    }
                }

                // Ringing Countdown Action Panel OR Live Conversation Transcript
                if (state.phase == CallReceptionistPhase.RINGING_COUNTDOWN) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = "${state.countdownSecondsRemaining}",
                                style = MaterialTheme.typography.displayLarge,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "You didn't pick up yet. QuietRelay AI is about to answer and talk to ${state.callerName} in ${state.language.displayName}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(
                                    onClick = onAnswerNow,
                                    modifier = Modifier
                                        .heightIn(min = 52.dp)
                                        .testTag("ai_answer_now_button"),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PhoneInTalk,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("AI Pick Up Now")
                                }
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                } else {
                    // Live Two-Way Conversation Transcript
                    Text(
                        text = "LIVE AI CALL CONVERSATION",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    LazyColumn(
                        state = transcriptListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.transcript, key = { it.id }) { line ->
                            CallTranscriptBubble(
                                line = line,
                                callerName = state.callerName
                            )
                        }
                        if (state.phase == CallReceptionistPhase.AI_THINKING) {
                            item {
                                Row(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = "QuietRelay AI is thinking...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Interactive Controls
                    if (state.phase == CallReceptionistPhase.CALL_ENDED) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (state.phoneNumber.any { it.isDigit() }) {
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(
                                            SystemAccessChecker.createDialIntent(state.phoneNumber)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Call,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Call Back")
                                }
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(
                                            SystemAccessChecker.createSmsComposeIntent(
                                                state.phoneNumber,
                                                "Hi ${state.callerName}, QuietRelay shared why you called. I'll get back to you shortly."
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Sms,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("SMS")
                                }
                            }
                            Button(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .testTag("done_call_receptionist_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Done")
                            }
                        }
                    } else {
                        // Caller response controls while call is active
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val callerQuickReplies = remember(state.language) {
                                listOf(
                                    "I'm outside your gate with your Amazon parcel, need the entry code.",
                                    "Urgent! Please ask them to call Mom back immediately about the hospital.",
                                    "Hi, calling from Apex Clinic to move tomorrow's appointment to 4 PM.",
                                    "Just checking if we are still meeting for dinner tonight."
                                )
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(callerQuickReplies) { sample ->
                                    AssistChip(
                                        onClick = { onSubmitCallerUtterance(sample) },
                                        enabled = state.phase != CallReceptionistPhase.AI_THINKING,
                                        label = {
                                            Text(
                                                text = sample,
                                                maxLines = 1,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = callerTypedText,
                                    onValueChange = { callerTypedText = it },
                                    placeholder = { Text("What is the caller saying?") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("caller_utterance_input"),
                                    shape = RoundedCornerShape(16.dp)
                                )

                                Button(
                                    onClick = {
                                        if (callerTypedText.isNotBlank()) {
                                            onSubmitCallerUtterance(callerTypedText)
                                            callerTypedText = ""
                                        }
                                    },
                                    enabled = callerTypedText.isNotBlank() &&
                                        state.phase != CallReceptionistPhase.AI_THINKING,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .testTag("caller_utterance_send_btn"),
                                    contentPadding = PaddingValues(0.dp),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send caller speech"
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onListenForCaller,
                                    enabled = state.phase != CallReceptionistPhase.AI_THINKING,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp)
                                        .testTag("caller_speak_mic_btn"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Speak as Caller")
                                }

                                Button(
                                    onClick = onEndCallAndNotify,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp)
                                        .testTag("end_call_and_notify_btn"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CallEnd,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("End & Notify Me")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallReceptionistPulseOrb(phase: CallReceptionistPhase) {
    val active = phase == CallReceptionistPhase.RINGING_COUNTDOWN ||
        phase == CallReceptionistPhase.AI_SPEAKING ||
        phase == CallReceptionistPhase.LISTENING_FOR_CALLER ||
        phase == CallReceptionistPhase.AI_THINKING

    val orbColor = when (phase) {
        CallReceptionistPhase.RINGING_COUNTDOWN -> MaterialTheme.colorScheme.tertiary
        CallReceptionistPhase.AI_SPEAKING -> MaterialTheme.colorScheme.primary
        CallReceptionistPhase.LISTENING_FOR_CALLER -> MaterialTheme.colorScheme.secondary
        CallReceptionistPhase.ERROR -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    val transition = rememberInfiniteTransition(label = "call_orb_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring"
    )

    Box(
        modifier = Modifier.size(64.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            if (active) {
                val r = size.minDimension * (0.28f + 0.22f * pulse)
                drawCircle(
                    color = orbColor.copy(alpha = (1f - pulse) * 0.65f),
                    radius = r,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
        Surface(
            modifier = Modifier.size(46.dp),
            shape = CircleShape,
            color = orbColor
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when (phase) {
                        CallReceptionistPhase.RINGING_COUNTDOWN -> Icons.Filled.RingVolume
                        CallReceptionistPhase.AI_SPEAKING -> Icons.Filled.GraphicEq
                        CallReceptionistPhase.LISTENING_FOR_CALLER -> Icons.Filled.Mic
                        CallReceptionistPhase.CALL_ENDED -> Icons.Filled.CheckCircle
                        else -> Icons.Filled.PhoneInTalk
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun CallTranscriptBubble(
    line: CallTranscriptLine,
    callerName: String
) {
    val isAi = line.isAi
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isAi) Arrangement.Start else Arrangement.End
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 310.dp),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isAi) 4.dp else 16.dp,
                bottomEnd = if (isAi) 16.dp else 4.dp
            ),
            color = if (isAi) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            border = BorderStroke(
                1.dp,
                if (isAi) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                }
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (isAi) "QUIETRELAY AI" else callerName.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isAi) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = line.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun StartCallPickupDialog(
    selectedLanguage: AssistantLanguage,
    onDismiss: () -> Unit,
    onStartCall: (callerName: String, phoneNumber: String) -> Unit
) {
    var callerName by remember { mutableStateOf("Rohan (Delivery)") }
    var phoneNumber by remember { mutableStateOf("+91 98765-43210") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Live AI Call Pickup",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Watch QuietRelay pick up an unanswered call, speak with the caller in ${selectedLanguage.displayName}, and notify you why they called.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val presets = listOf(
                        "Delivery Driver" to "+1 555-0192",
                        "Mom" to "+1 555-0114",
                        "Apex Clinic" to "+1 555-0177",
                        "Priya (Manager)" to "+1 555-0143"
                    )
                    items(presets) { (name, num) ->
                        AssistChip(
                            onClick = {
                                callerName = name
                                phoneNumber = num
                            },
                            label = { Text(name, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = callerName,
                    onValueChange = { callerName = it },
                    label = { Text("Caller Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pickup_caller_name_input")
                )
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pickup_caller_phone_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onStartCall(callerName, phoneNumber) },
                modifier = Modifier.testTag("start_live_call_pickup_confirm")
            ) {
                Icon(
                    imageVector = Icons.Filled.PhoneInTalk,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Simulate Incoming Call")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
