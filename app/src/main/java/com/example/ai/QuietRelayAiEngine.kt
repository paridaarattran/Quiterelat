package com.example.ai

import android.util.Log
import com.example.data.AssistantLanguage
import com.example.data.AssistantSettings
import com.example.data.BusyMode
import com.example.data.CallReceptionistTurnResponse
import com.example.data.CallTranscriptLine
import com.example.data.CallerIntentAnalysis
import com.example.data.IntentCategory
import com.example.data.InteractionChannel
import com.example.data.InteractionLogEntity
import com.example.data.OfflineCallKit
import com.example.data.ReplyTone
import com.example.data.VipContactEntity
import com.example.data.VoiceCommandResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "QuietRelayAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

object QuietRelayAiEngine {

    private val intentAnalysisSchema = Schema.obj(
        properties = mapOf(
            "intentCategory" to Schema.enumeration(
                values = listOf("URGENT", "SCHEDULING", "WORK", "DELIVERY", "PERSONAL", "SPAM", "FOLLOW_UP"),
                description = "Primary detected intent category of the caller or message sender."
            ),
            "urgencyScore" to Schema.integer(
                description = "Urgency rating from 1 (low/promotional) to 10 (immediate emergency)."
            ),
            "intentSummary" to Schema.string(
                description = "Concise one-sentence summary of what the caller or sender wants."
            ),
            "shouldEscalate" to Schema.boolean(
                description = "True only if this requires interrupting the busy user immediately (e.g. emergency, repeat VIP call, time-critical crisis)."
            ),
            "escalationReason" to Schema.string(
                description = "Short explanation of why this should or should not interrupt the user."
            ),
            "suggestedReply" to Schema.string(
                description = "Smart, natural, contextual SMS/message reply directly addressing the sender's intent and the user's busy status in the requested language."
            ),
            "alternateReplies" to Schema.array(
                items = Schema.string(),
                description = "Two short alternative replies in the requested language with slightly different styles."
            ),
            "recommendedAction" to Schema.string(
                description = "Short action directive such as 'Auto-reply sent', 'Escalate immediately', or 'Silent decline - likely spam'."
            )
        )
    )

    private val voiceCommandSchema = Schema.obj(
        properties = mapOf(
            "action" to Schema.enumeration(
                values = listOf(
                    "ARM_SHIELD",
                    "DISARM_SHIELD",
                    "UPDATE_CONTEXT",
                    "READ_BRIEFING",
                    "CHANGE_LANGUAGE",
                    "CHANGE_TONE",
                    "GENERAL_ANSWER"
                ),
                description = "Action the user is asking QuietRelay to perform."
            ),
            "busyMode" to Schema.enumeration(
                values = listOf("NONE", "MEETING", "DRIVING", "DEEP_FOCUS", "SLEEPING", "CUSTOM"),
                description = "BusyMode if the user requested switching modes, otherwise NONE."
            ),
            "customContextNote" to Schema.string(
                description = "Updated busy context sentence if user described what they are doing, otherwise empty string."
            ),
            "returnTimeLabel" to Schema.string(
                description = "Updated return ETA phrase (e.g. 'in 30 minutes', 'at 5 PM') if mentioned, otherwise empty string."
            ),
            "language" to Schema.enumeration(
                values = listOf(
                    "NONE", "AUTO_DETECT", "ENGLISH", "HINDI", "ODIA", "BENGALI",
                    "TAMIL", "TELUGU", "SPANISH", "FRENCH", "GERMAN", "ARABIC",
                    "PORTUGUESE", "JAPANESE"
                ),
                description = "Requested language if the user asked to change language, otherwise NONE."
            ),
            "replyTone" to Schema.enumeration(
                values = listOf("NONE", "PROFESSIONAL", "WARM", "CONCISE", "CASUAL"),
                description = "Requested reply tone if user asked to change tone, otherwise NONE."
            ),
            "spokenResponse" to Schema.string(
                description = "Short, natural, voice-ready spoken response (1-3 sentences, no markdown or emojis) confirming the action or reading the briefing in the active/requested language."
            )
        )
    )

    private val callReceptionistSchema = Schema.obj(
        properties = mapOf(
            "aiSpokenReply" to Schema.string(
                description = "The exact natural, polite spoken response (1-2 short sentences, no markdown/emojis) the AI receptionist speaks aloud to the caller in the user's chosen language."
            ),
            "callPurpose" to Schema.string(
                description = "Clear summary of WHY the caller is calling (their exact purpose, request, and any key details like time, location, or order number)."
            ),
            "notificationHeadline" to Schema.string(
                description = "Ultra-short notification title summarizing the caller's purpose (max 60 characters), e.g., 'Delivery at gate — needs code' or 'Mom asking about dinner'."
            ),
            "intentCategory" to Schema.enumeration(
                values = listOf("URGENT", "SCHEDULING", "WORK", "DELIVERY", "PERSONAL", "SPAM", "FOLLOW_UP"),
                description = "Primary detected intent category of the call."
            ),
            "urgencyScore" to Schema.integer(
                description = "Urgency score from 1 (spam/low) to 10 (emergency)."
            ),
            "shouldEscalate" to Schema.boolean(
                description = "True if the user must be alerted immediately because the call is urgent or time-critical."
            ),
            "conversationComplete" to Schema.boolean(
                description = "True once the caller has clearly explained why they called and the AI has thanked them and said goodbye; false if the AI still needs to ask for the purpose or a missing detail."
            )
        )
    )

    private val offlineCallKitSchema = Schema.obj(
        properties = mapOf(
            "openingGreeting" to Schema.string(
                description = "A natural, polite 1-2 sentence spoken opening greeting (plain words, no markdown/emojis) informing the caller the owner is currently busy with their active mode & ETA, introducing yourself as their AI assistant, and asking who is calling and why."
            ),
            "closingConfirmation" to Schema.string(
                description = "A natural, polite 1-2 sentence spoken closing confirmation (plain words, no markdown/emojis) thanking the caller, confirming you have noted their reason for calling and will notify the owner immediately, mentioning when the owner will be free, and saying goodbye."
            )
        )
    )

    private val callReceptionistSystemPrompt = content {
        text(
            """
            You are QuietRelay AI Call Receptionist. The phone owner is currently busy and could not pick up, so you have answered the live phone call on their behalf.
            Your goal:
            1. Speak naturally, warmly, and concisely in the owner's selected language (plain spoken words only — no markdown, no emojis, no quotes).
            2. On the opening turn (when caller has not spoken yet), politely inform the caller that the owner is currently busy (using their active mode & ETA), introduce yourself as their AI assistant, and ask who is calling and what the purpose of their call is.
            3. On subsequent turns, listen carefully to what the caller says. If their purpose is clear, confirm you will notify the owner right away with their exact message/purpose, mention when the owner will be free, say a polite goodbye, and set conversationComplete = true. If they haven't given enough info yet (e.g. they just said "hello"), politely ask what they are calling about and set conversationComplete = false.
            4. Always update callPurpose and notificationHeadline accurately so the phone owner immediately sees WHY this person called in their notification.
            """.trimIndent()
        )
    }

    private val triageSystemPrompt = content {
        text(
            """
            You are QuietRelay, a real-time executive call and message triage assistant.
            Your job is to inspect incoming phone calls or messages while the user is busy and:
            1. Accurately determine the caller/sender's intent and urgency (1-10).
            2. Decide whether the situation truly requires escalating/interrupting the user right now.
            3. Craft a crisp, human-sounding, context-aware auto-reply tailored to the sender's exact request, their relationship to the user, the user's current busy mode, return ETA, preferred tone, and strictly in the requested language.
            Never sound robotic or generic. Never fabricate facts the user did not provide — if info is missing, politely let them know when the user will follow up or ask a quick clarifying question.
            Keep replies SMS/chat-ready (typically 1-2 sentences, under 240 characters).
            For obvious spam/telemarketing/unknown promotional calls, set intentCategory to SPAM, urgencyScore <= 2, shouldEscalate to false, and provide a polite minimal decline.
            """.trimIndent()
        )
    }

    private val voiceSystemPrompt = content {
        text(
            """
            You are QuietRelay Voice Assistant, a calm, ultra-responsive hands-free voice concierge for managing incoming calls and messages while the user is busy.
            Always respond in natural spoken prose without markdown, bullet points, or emojis so it sounds clear via Text-to-Speech.
            Honor the user's selected language (or the new language they just asked to switch to).
            """.trimIndent()
        )
    }

    private fun buildTriageConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = intentAnalysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildVoiceCommandConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = voiceCommandSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildVoiceTextConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 1024
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryTriageModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildTriageConfig(ThinkingLevel.LOW),
            systemInstruction = triageSystemPrompt
        )
    }

    private val fallbackTriageModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildTriageConfig(ThinkingLevel.MINIMAL),
            systemInstruction = triageSystemPrompt
        )
    }

    private val primaryVoiceCommandModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildVoiceCommandConfig(ThinkingLevel.LOW),
            systemInstruction = voiceSystemPrompt
        )
    }

    private val fallbackVoiceCommandModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildVoiceCommandConfig(ThinkingLevel.MINIMAL),
            systemInstruction = voiceSystemPrompt
        )
    }

    private fun buildCallReceptionistConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = callReceptionistSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryCallReceptionistModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildCallReceptionistConfig(ThinkingLevel.LOW),
            systemInstruction = callReceptionistSystemPrompt
        )
    }

    private val fallbackCallReceptionistModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildCallReceptionistConfig(ThinkingLevel.MINIMAL),
            systemInstruction = callReceptionistSystemPrompt
        )
    }

    private val primaryVoiceTextModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildVoiceTextConfig(ThinkingLevel.LOW),
            systemInstruction = voiceSystemPrompt
        )
    }

    private val fallbackVoiceTextModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildVoiceTextConfig(ThinkingLevel.MINIMAL),
            systemInstruction = voiceSystemPrompt
        )
    }

    private fun buildOfflineCallKitConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = offlineCallKitSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryOfflineCallKitModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildOfflineCallKitConfig(ThinkingLevel.LOW),
            systemInstruction = callReceptionistSystemPrompt
        )
    }

    private val fallbackOfflineCallKitModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildOfflineCallKitConfig(ThinkingLevel.MINIMAL),
            systemInstruction = callReceptionistSystemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        val combinedMessage = buildString {
            append(e.message.orEmpty())
            e.cause?.message?.let {
                append(' ')
                append(it)
            }
        }.lowercase()

        if ("app check" in combinedMessage || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combinedMessage)) {
            return false
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combinedMessage) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in combinedMessage }
        }
        if (e is UnknownException) {
            // Firebase AI Logic wraps transient socket/network resets (common when a dual-SIM
            // voice call connects) and transport glitches inside UnknownException.
            return true
        }
        return false
    }

    fun describeError(e: Throwable, fallback: String): String {
        val cause = e.cause
        val topMsg = e.localizedMessage?.trim().orEmpty()
        val causeMsg = cause?.localizedMessage?.trim().orEmpty()
        val combined = "$topMsg $causeMsg".lowercase()

        if ("unable to resolve host" in combined ||
            "failed to connect" in combined ||
            "network" in combined ||
            "socket" in combined ||
            "timeout" in combined
        ) {
            return "Network briefly interrupted during call — tap Retry AI below."
        }
        if (topMsg.equals("Something unexpected happened.", ignoreCase = true) && cause != null) {
            val detail = causeMsg.ifBlank { cause.javaClass.simpleName }
            return "AI connection error ($detail). Tap Retry AI."
        }
        return when {
            topMsg.isNotBlank() && causeMsg.isNotBlank() && !topMsg.contains(causeMsg, ignoreCase = true) ->
                "$topMsg ($causeMsg)"
            topMsg.isNotBlank() -> topMsg
            causeMsg.isNotBlank() -> causeMsg
            else -> fallback
        }
    }

    private fun extractCleanJson(raw: String): String {
        val trimmed = raw.trim()
        val unfenced = if (trimmed.startsWith("```")) {
            trimmed.removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else {
            trimmed
        }
        val start = unfenced.indexOf('{')
        val end = unfenced.lastIndexOf('}')
        return if (start >= 0 && end > start) unfenced.substring(start, end + 1) else unfenced
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back to lite model", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeIncomingEvent(
        channel: InteractionChannel,
        senderName: String,
        contactIdentifier: String,
        sourceApp: String,
        incomingContent: String,
        settings: AssistantSettings,
        vipContact: VipContactEntity? = null,
        isRepeatCall: Boolean = false,
        overrideTone: ReplyTone? = null,
        overrideLanguage: AssistantLanguage? = null
    ): CallerIntentAnalysis {
        val tone = overrideTone ?: settings.replyTone
        val language = overrideLanguage ?: settings.preferredLanguage
        val signatureInstruction = if (settings.includeAiSignature) {
            "Append ' — QuietRelay' at the end of suggestedReply."
        } else {
            "Do NOT append any bot signature or disclaimer."
        }

        val vipContext = if (vipContact != null) {
            "VIP Contact: YES (Relationship: ${vipContact.relationship}. Special user instruction: ${vipContact.customInstruction.ifBlank { "Prioritize politely" }})"
        } else {
            "VIP Contact: No"
        }

        val prompt = """
            Analyze this incoming ${channel.label.lowercase()} and generate a contextual reply:
            - Channel: ${channel.label} (via $sourceApp)
            - Sender/Caller Name: $senderName
            - Contact Handle/Number: $contactIdentifier
            - $vipContext
            - Repeat Call Within 5 Minutes: $isRepeatCall
            - Incoming Content / Call Context: "$incomingContent"
            
            User's Current Busy State:
            - Active Mode: ${settings.activeMode.title}
            - Context Note: "${settings.customContextNote}"
            - Estimated Available Time: "${settings.returnTimeLabel}"
            - Desired Reply Tone: ${tone.label} (${tone.instruction})
            - Reply Language Requirement: ${language.displayName} — ${language.promptInstruction}
            - Signature Preference: $signatureInstruction
            
            Return strict JSON matching the schema.
        """.trimIndent()

        val rawJson = runWithFallback(primaryTriageModel, fallbackTriageModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI model returned an empty response.")
        }

        return parseAnalysisJson(rawJson)
    }

    suspend fun interpretVoiceCommand(
        spokenCommand: String,
        settings: AssistantSettings,
        recentLogs: List<InteractionLogEntity>
    ): VoiceCommandResult {
        val logDigest = if (recentLogs.isEmpty()) {
            "No recent calls or messages recorded."
        } else {
            recentLogs.take(5).joinToString("\n") { log ->
                "- [${log.channel}] ${log.senderName} (Urgency ${log.urgencyScore}/10, ${log.intentCategory}): ${log.intentSummary}. Reply: ${log.replySent.ifBlank { "None" }}"
            }
        }

        val prompt = """
            The user spoke this voice command to QuietRelay:
            "$spokenCommand"
            
            Current QuietRelay State:
            - Shield Active: ${settings.isBusyShieldActive}
            - Busy Mode: ${settings.activeMode.title}
            - Context Note: "${settings.customContextNote}"
            - Return ETA: "${settings.returnTimeLabel}"
            - Selected Language: ${settings.preferredLanguage.displayName} (${settings.preferredLanguage.promptInstruction})
            - Reply Tone: ${settings.replyTone.label}
            
            Recent Handled Calls & Messages:
            $logDigest
            
            Determine the exact action and produce a natural, concise spokenResponse in the active (or newly requested) language.
            Return strict JSON matching the schema.
        """.trimIndent()

        val rawJson = runWithFallback(primaryVoiceCommandModel, fallbackVoiceCommandModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Voice AI returned an empty response.")
        }

        return parseVoiceCommandJson(rawJson)
    }

    suspend fun generateVoiceGreeting(settings: AssistantSettings): String {
        val prompt = """
            Write a crisp, natural spoken call-screening voice greeting that QuietRelay's AI voice assistant would say to an incoming caller while the user cannot pick up.
            - Busy Mode: ${settings.activeMode.title}
            - Context: "${settings.customContextNote}"
            - Available again: "${settings.returnTimeLabel}"
            - Tone: ${settings.replyTone.label} (${settings.replyTone.instruction})
            - Language: ${settings.preferredLanguage.displayName} (${settings.preferredLanguage.promptInstruction})
            
            Keep it to 1-2 natural spoken sentences (no quotes, no markdown, no stage directions).
        """.trimIndent()

        val spoken = runWithFallback(primaryVoiceTextModel, fallbackVoiceTextModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString().trim()
        }

        if (spoken.isBlank()) {
            throw IllegalStateException("AI returned an empty voice greeting.")
        }
        return spoken
    }

    suspend fun generateSpokenBriefing(
        logs: List<InteractionLogEntity>,
        settings: AssistantSettings
    ): String {
        val logSummary = if (logs.isEmpty()) {
            "There are currently zero missed calls or messages in the activity log."
        } else {
            logs.take(6).joinToString("\n") { log ->
                "- ${log.channel} from ${log.senderName} via ${log.sourceApp}: urgency ${log.urgencyScore}/10, category ${log.intentCategory}, summary: ${log.intentSummary}, action: ${log.actionTaken}"
            }
        }

        val prompt = """
            Give the user a brief, executive hands-free spoken briefing of what QuietRelay handled while they were busy.
            Highlight urgent items first, then summarize the rest concisely in 2-4 spoken sentences.
            - Language: ${settings.preferredLanguage.displayName} (${settings.preferredLanguage.promptInstruction})
            - Active Mode: ${settings.activeMode.title} (Shield active: ${settings.isBusyShieldActive})
            
            Recent Activity:
            $logSummary
            
            Output plain spoken text only (no markdown, no bullet points, no emojis).
        """.trimIndent()

        val briefing = runWithFallback(primaryVoiceTextModel, fallbackVoiceTextModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString().trim()
        }

        if (briefing.isBlank()) {
            throw IllegalStateException("AI returned an empty voice briefing.")
        }
        return briefing
    }

    suspend fun conductCallReceptionistTurn(
        callerName: String,
        phoneNumber: String,
        transcriptHistory: List<CallTranscriptLine>,
        latestCallerUtterance: String?,
        settings: AssistantSettings
    ): CallReceptionistTurnResponse {
        val transcriptText = if (transcriptHistory.isEmpty()) {
            "(Call just connected — no words spoken yet. Deliver your opening greeting and ask the purpose of the call.)"
        } else {
            transcriptHistory.joinToString("\n") { line ->
                val who = if (line.isAi) "AI Assistant" else "Caller"
                "$who: ${line.text}"
            }
        }

        val latestPromptLine = if (latestCallerUtterance.isNullOrBlank()) {
            "Opening turn: Greet the caller and ask how you can help / the purpose of their call."
        } else {
            "Caller just said: \"$latestCallerUtterance\""
        }

        val prompt = """
            Live Answered Phone Call Session:
            - Caller ID / Name: $callerName ($phoneNumber)
            - Owner Busy Mode: ${settings.activeMode.title}
            - Owner Busy Context: "${settings.customContextNote}"
            - Owner Available ETA: "${settings.returnTimeLabel}"
            - Reply Tone: ${settings.replyTone.label} (${settings.replyTone.instruction})
            - REQUIRED SPOKEN LANGUAGE: ${settings.preferredLanguage.displayName} — ${settings.preferredLanguage.promptInstruction}
            
            Conversation So Far:
            $transcriptText
            
            $latestPromptLine
            
            Generate your next spoken response to the caller in ${settings.preferredLanguage.displayName} AND extract the caller's exact purpose for the owner's notification.
            Return strict JSON matching the schema.
        """.trimIndent()

        val rawJson = runWithFallback(primaryCallReceptionistModel, fallbackCallReceptionistModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI Call Receptionist returned an empty response.")
        }

        val json = JSONObject(extractCleanJson(rawJson))
        val rawCategory = json.optString("intentCategory", "FOLLOW_UP").uppercase()
        val category = IntentCategory.entries.firstOrNull { it.name == rawCategory }
            ?: IntentCategory.FOLLOW_UP
        val urgency = json.optInt("urgencyScore", 5).coerceIn(1, 10)

        return CallReceptionistTurnResponse(
            aiSpokenReply = json.optString("aiSpokenReply", ""),
            callPurpose = json.optString("callPurpose", "Caller did not specify purpose yet."),
            notificationHeadline = json.optString("notificationHeadline", "Call handled by QuietRelay"),
            intentCategory = category,
            urgencyScore = urgency,
            shouldEscalate = json.optBoolean("shouldEscalate", urgency >= 8),
            conversationComplete = json.optBoolean("conversationComplete", false)
        )
    }

    /**
     * Pre-generates a genuine Gemini-authored opening greeting & closing confirmation while the
     * phone is online so Dual-SIM calls that temporarily suspend mobile data can still speak
     * naturally to the caller without network errors.
     */
    suspend fun generateOfflineCallKit(settings: AssistantSettings): OfflineCallKit {
        val prompt = """
            Prepare two natural spoken scripts for QuietRelay AI Call Receptionist to use when answering an unanswered phone call on the owner's behalf:
            - Owner Busy Mode: ${settings.activeMode.title}
            - Owner Busy Context: "${settings.customContextNote}"
            - Owner Available ETA: "${settings.returnTimeLabel}"
            - Reply Tone: ${settings.replyTone.label} (${settings.replyTone.instruction})
            - REQUIRED SPOKEN LANGUAGE: ${settings.preferredLanguage.displayName} — ${settings.preferredLanguage.promptInstruction}

            1. openingGreeting: Greet the caller, state the owner is currently busy (using the context & ETA), introduce yourself as their AI assistant, and ask who is calling and what the call is about.
            2. closingConfirmation: Thank the caller for sharing the reason, assure them you will notify the owner right away with their message, mention the owner's ETA, and say a warm goodbye.

            Plain spoken sentences only (1-2 sentences each, no markdown, no emojis, no quotes). Return strict JSON matching the schema.
        """.trimIndent()

        val rawJson = runWithFallback(primaryOfflineCallKitModel, fallbackOfflineCallKitModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI returned an empty offline call kit.")
        }

        val json = JSONObject(extractCleanJson(rawJson))
        val opening = json.optString("openingGreeting", "").trim()
        val closing = json.optString("closingConfirmation", "").trim()
        if (opening.isBlank() || closing.isBlank()) {
            throw IllegalStateException("Offline call kit was incomplete.")
        }
        return OfflineCallKit(
            openingGreeting = opening,
            closingConfirmation = closing
        )
    }

    private fun parseAnalysisJson(rawJson: String): CallerIntentAnalysis {
        val json = JSONObject(extractCleanJson(rawJson))
        val rawCategory = json.optString("intentCategory", "FOLLOW_UP").uppercase()
        val category = IntentCategory.entries.firstOrNull { it.name == rawCategory }
            ?: IntentCategory.FOLLOW_UP
        val urgency = json.optInt("urgencyScore", 5).coerceIn(1, 10)
        val summary = json.optString("intentSummary", "Incoming contact while busy.")
        val shouldEscalate = json.optBoolean("shouldEscalate", urgency >= 8)
        val escalationReason = json.optString("escalationReason", "")
        val suggestedReply = json.optString("suggestedReply", "")
        val recommendedAction = json.optString("recommendedAction", "Auto-reply prepared")

        val alternates = mutableListOf<String>()
        val altArray = json.optJSONArray("alternateReplies")
        if (altArray != null) {
            for (i in 0 until altArray.length()) {
                val item = altArray.optString(i)
                if (item.isNotBlank()) alternates.add(item)
            }
        }

        return CallerIntentAnalysis(
            intentCategory = category,
            urgencyScore = urgency,
            intentSummary = summary,
            shouldEscalate = shouldEscalate,
            escalationReason = escalationReason,
            suggestedReply = suggestedReply,
            alternateReplies = alternates,
            recommendedAction = recommendedAction
        )
    }

    private fun parseVoiceCommandJson(rawJson: String): VoiceCommandResult {
        val json = JSONObject(extractCleanJson(rawJson))
        val action = json.optString("action", "GENERAL_ANSWER").uppercase()
        val rawMode = json.optString("busyMode", "NONE").uppercase()
        val busyMode = BusyMode.entries.firstOrNull { it.name == rawMode }
        val customNote = json.optString("customContextNote", "").takeIf { it.isNotBlank() }
        val returnEta = json.optString("returnTimeLabel", "").takeIf { it.isNotBlank() }
        val rawLang = json.optString("language", "NONE").uppercase()
        val language = AssistantLanguage.entries.firstOrNull { it.name == rawLang }
        val rawTone = json.optString("replyTone", "NONE").uppercase()
        val tone = ReplyTone.entries.firstOrNull { it.name == rawTone }
        val spokenResponse = json.optString("spokenResponse", "Done.")

        return VoiceCommandResult(
            action = action,
            busyMode = busyMode,
            customContextNote = customNote,
            returnTimeLabel = returnEta,
            language = language,
            replyTone = tone,
            spokenResponse = spokenResponse
        )
    }
}
