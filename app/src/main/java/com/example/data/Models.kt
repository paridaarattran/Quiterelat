package com.example.data

enum class BusyMode(
    val title: String,
    val shortLabel: String,
    val defaultContext: String,
    val defaultReturnEta: String
) {
    MEETING(
        title = "In a Meeting",
        shortLabel = "Meeting",
        defaultContext = "I am currently in a meeting and cannot answer calls or chat right now.",
        defaultReturnEta = "in about 30 minutes"
    ),
    DRIVING(
        title = "Driving",
        shortLabel = "Driving",
        defaultContext = "I am driving hands-free right now and keeping my eyes on the road.",
        defaultReturnEta = "once I safely pull over"
    ),
    DEEP_FOCUS(
        title = "Deep Focus",
        shortLabel = "Focus",
        defaultContext = "I am in a focused work session with notifications paused.",
        defaultReturnEta = "at the top of the hour"
    ),
    SLEEPING(
        title = "Sleeping",
        shortLabel = "Sleep",
        defaultContext = "I am resting right now with my phone silenced.",
        defaultReturnEta = "tomorrow morning"
    ),
    CUSTOM(
        title = "Custom Busy",
        shortLabel = "Custom",
        defaultContext = "I am stepped away from my phone temporarily.",
        defaultReturnEta = "shortly"
    )
}

enum class ReplyTone(val label: String, val instruction: String) {
    PROFESSIONAL("Professional", "Clear, polite, executive, well-structured, no emojis."),
    WARM("Warm", "Friendly, considerate, reassuring, conversational."),
    CONCISE("Concise", "Ultra-short, 1 sentence max, crisp and direct."),
    CASUAL("Casual", "Relaxed, natural, texting-style warmth.")
}

enum class InteractionChannel(val label: String) {
    CALL("Call"),
    MESSAGE("Message")
}

enum class InteractionAction(val label: String) {
    AI_ANSWERED_CALL("AI Answered Call"),
    AUTO_REPLIED("Auto-Replied"),
    ESCALATED("Escalated"),
    SCREENED_SILENT("Screened & Drafted"),
    VIP_BYPASS("VIP Let Through"),
    EMERGENCY_BREAKTHROUGH("Repeat-Call Breakthrough"),
    SIMULATED("Simulated Test")
}

enum class IntentCategory(val label: String) {
    URGENT("Urgent"),
    SCHEDULING("Scheduling"),
    WORK("Work"),
    DELIVERY("Delivery"),
    PERSONAL("Personal"),
    SPAM("Spam / Promo"),
    FOLLOW_UP("Follow-Up")
}

enum class AssistantLanguage(
    val displayName: String,
    val nativeName: String,
    val bcp47Tag: String,
    val promptInstruction: String
) {
    AUTO_DETECT(
        displayName = "Auto-Match Caller",
        nativeName = "Auto",
        bcp47Tag = "en-US",
        promptInstruction = "Automatically detect and reply in the exact same language the caller or sender wrote in (default to English if unknown)."
    ),
    ENGLISH(
        displayName = "English",
        nativeName = "English",
        bcp47Tag = "en-US",
        promptInstruction = "Write the reply strictly in natural English."
    ),
    HINDI(
        displayName = "Hindi",
        nativeName = "हिन्दी",
        bcp47Tag = "hi-IN",
        promptInstruction = "Write the reply strictly in natural, polite Hindi (Devanagari script)."
    ),
    ODIA(
        displayName = "Odia",
        nativeName = "ଓଡ଼ିଆ",
        bcp47Tag = "or-IN",
        promptInstruction = "Write the reply strictly in natural, polite Odia."
    ),
    BENGALI(
        displayName = "Bengali",
        nativeName = "বাংলা",
        bcp47Tag = "bn-IN",
        promptInstruction = "Write the reply strictly in natural, polite Bengali."
    ),
    TAMIL(
        displayName = "Tamil",
        nativeName = "தமிழ்",
        bcp47Tag = "ta-IN",
        promptInstruction = "Write the reply strictly in natural, polite Tamil."
    ),
    TELUGU(
        displayName = "Telugu",
        nativeName = "తెలుగు",
        bcp47Tag = "te-IN",
        promptInstruction = "Write the reply strictly in natural, polite Telugu."
    ),
    SPANISH(
        displayName = "Spanish",
        nativeName = "Español",
        bcp47Tag = "es-ES",
        promptInstruction = "Write the reply strictly in natural, polite Spanish."
    ),
    FRENCH(
        displayName = "French",
        nativeName = "Français",
        bcp47Tag = "fr-FR",
        promptInstruction = "Write the reply strictly in natural, polite French."
    ),
    GERMAN(
        displayName = "German",
        nativeName = "Deutsch",
        bcp47Tag = "de-DE",
        promptInstruction = "Write the reply strictly in natural, polite German."
    ),
    ARABIC(
        displayName = "Arabic",
        nativeName = "العربية",
        bcp47Tag = "ar-SA",
        promptInstruction = "Write the reply strictly in natural, polite Modern Standard Arabic."
    ),
    PORTUGUESE(
        displayName = "Portuguese",
        nativeName = "Português",
        bcp47Tag = "pt-BR",
        promptInstruction = "Write the reply strictly in natural, polite Portuguese."
    ),
    JAPANESE(
        displayName = "Japanese",
        nativeName = "日本語",
        bcp47Tag = "ja-JP",
        promptInstruction = "Write the reply strictly in polite, natural Japanese."
    )
}

enum class VoiceStyle(
    val label: String,
    val description: String,
    val speechRate: Float,
    val pitch: Float
) {
    EXECUTIVE("Calm Executive", "Measured, composed pace", 0.96f, 0.96f),
    WARM("Warm Concierge", "Friendly, welcoming cadence", 1.0f, 1.06f),
    CRISP("Crisp Brief", "Faster, concise delivery", 1.12f, 1.0f)
}

enum class AutoAnswerSimFilter(
    val label: String,
    val shortLabel: String
) {
    BOTH_SIMS("Both SIMs (SIM 1 & 2)", "Both SIMs"),
    SIM_1_ONLY("SIM 1 Only", "SIM 1"),
    SIM_2_ONLY("SIM 2 Only", "SIM 2")
}

enum class CallForwardingCondition(
    val label: String,
    val shortLabel: String,
    val mmiPrefix: String,
    val cancelCode: String,
    val description: String
) {
    WHEN_UNANSWERED(
        label = "When Unanswered (*61*)",
        shortLabel = "Unanswered",
        mmiPrefix = "*61*",
        cancelCode = "##61#",
        description = "Phone rings normally; if you don't pick up, carrier forwards to Cloud AI."
    ),
    WHEN_BUSY(
        label = "When Busy / Declined (*67*)",
        shortLabel = "When Busy",
        mmiPrefix = "*67*",
        cancelCode = "##67#",
        description = "Forwards immediately when you decline a call or are on another call."
    ),
    WHEN_UNREACHABLE(
        label = "When Unreachable (*62*)",
        shortLabel = "Unreachable",
        mmiPrefix = "*62*",
        cancelCode = "##62#",
        description = "Forwards when your phone is switched off or out of signal."
    ),
    ALL_CALLS(
        label = "All Incoming Calls (*21*)",
        shortLabel = "All Calls",
        mmiPrefix = "*21*",
        cancelCode = "##21#",
        description = "Sends every incoming call directly to Cloud AI while you're busy."
    )
}

data class OfflineCallKit(
    val openingGreeting: String,
    val closingConfirmation: String
)

data class AssistantSettings(
    val isBusyShieldActive: Boolean = false,
    val activeMode: BusyMode = BusyMode.MEETING,
    val customContextNote: String = BusyMode.MEETING.defaultContext,
    val returnTimeLabel: String = BusyMode.MEETING.defaultReturnEta,
    val replyTone: ReplyTone = ReplyTone.PROFESSIONAL,
    val preferredLanguage: AssistantLanguage = AssistantLanguage.AUTO_DETECT,
    val voiceStyle: VoiceStyle = VoiceStyle.EXECUTIVE,
    val selectedVoiceName: String = "",
    val autoAnswerUnansweredCalls: Boolean = true,
    val autoAnswerDelaySeconds: Int = 10,
    val autoAnswerSimFilter: AutoAnswerSimFilter = AutoAnswerSimFilter.BOTH_SIMS,
    val cloudAiPhoneNumber: String = "",
    val cloudForwardingCondition: CallForwardingCondition = CallForwardingCondition.WHEN_UNANSWERED,
    val cloudServerUrl: String = "",
    val cloudSyncSecret: String = "",
    val lastCloudSyncTimestamp: Long = 0L,
    val cachedOpeningGreeting: String = "",
    val cachedClosingReply: String = "",
    val cachedCallKitFingerprint: String = "",
    val autoSpeakUrgentAlerts: Boolean = true,
    val autoSpeakVoiceResponses: Boolean = true,
    val autoSendMessageReplies: Boolean = true,
    val autoSendMissedCallSms: Boolean = false,
    val repeatCallBreakthrough: Boolean = true,
    val escalateUrgentAlerts: Boolean = true,
    val includeAiSignature: Boolean = false,
    val cooldownMinutes: Int = 5,
    val isDarkTheme: Boolean = true
) {
    val callKitFingerprint: String
        get() = listOf(
            activeMode.name,
            customContextNote.trim(),
            returnTimeLabel.trim(),
            replyTone.name,
            preferredLanguage.name
        ).joinToString("|")

    val isOfflineCallKitReady: Boolean
        get() = cachedOpeningGreeting.isNotBlank() &&
            cachedClosingReply.isNotBlank() &&
            cachedCallKitFingerprint == callKitFingerprint

    val isCloudForwardingConfigured: Boolean
        get() = cloudAiPhoneNumber.any { it.isDigit() }
}

data class CallTranscriptLine(
    val id: Long = System.nanoTime(),
    val isAi: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class CallReceptionistTurnResponse(
    val aiSpokenReply: String,
    val callPurpose: String,
    val notificationHeadline: String,
    val intentCategory: IntentCategory,
    val urgencyScore: Int,
    val shouldEscalate: Boolean,
    val conversationComplete: Boolean
)

data class VoiceChatTurn(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String,
    val actionBadge: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class VoiceOptionItem(
    val voiceName: String,
    val displayLabel: String,
    val localeTag: String
)

data class VoiceCommandResult(
    val action: String, // ARM_SHIELD, DISARM_SHIELD, UPDATE_CONTEXT, READ_BRIEFING, CHANGE_LANGUAGE, CHANGE_TONE, GENERAL_ANSWER
    val busyMode: BusyMode? = null,
    val customContextNote: String? = null,
    val returnTimeLabel: String? = null,
    val language: AssistantLanguage? = null,
    val replyTone: ReplyTone? = null,
    val spokenResponse: String
)

data class CallerIntentAnalysis(
    val intentCategory: IntentCategory,
    val urgencyScore: Int,
    val intentSummary: String,
    val shouldEscalate: Boolean,
    val escalationReason: String,
    val suggestedReply: String,
    val alternateReplies: List<String>,
    val recommendedAction: String
)

data class SimulatorScenario(
    val title: String,
    val channel: InteractionChannel,
    val senderName: String,
    val contactIdentifier: String,
    val sourceApp: String,
    val incomingContent: String,
    val isRepeatCall: Boolean = false
)

val DefaultSimulatorScenarios = listOf(
    SimulatorScenario(
        title = "Delivery at Gate",
        channel = InteractionChannel.MESSAGE,
        senderName = "Marcus (Courier)",
        contactIdentifier = "+1 555-0192",
        sourceApp = "Messages",
        incomingContent = "Hey I'm outside the front gate with your express package. Need a gate code or should I leave it with concierge?"
    ),
    SimulatorScenario(
        title = "Manager Q3 Deck",
        channel = InteractionChannel.MESSAGE,
        senderName = "Elena Vance",
        contactIdentifier = "elena.vance",
        sourceApp = "Slack",
        incomingContent = "Quick check — did you upload the updated Q3 revenue slide before the 4 PM leadership review?"
    ),
    SimulatorScenario(
        title = "Family Emergency",
        channel = InteractionChannel.CALL,
        senderName = "Mom",
        contactIdentifier = "+1 555-0148",
        sourceApp = "Phone",
        incomingContent = "2nd call attempt in 2 minutes while busy",
        isRepeatCall = true
    ),
    SimulatorScenario(
        title = "Doctor Reschedule",
        channel = InteractionChannel.MESSAGE,
        senderName = "Dr. Patel's Clinic",
        contactIdentifier = "+1 555-0174",
        sourceApp = "WhatsApp",
        incomingContent = "We had a cancellation and can see you today at 3:15 PM instead of Thursday. Reply YES to confirm."
    ),
    SimulatorScenario(
        title = "Unknown Promo Call",
        channel = InteractionChannel.CALL,
        senderName = "Unknown Caller",
        contactIdentifier = "+1 800-555-0199",
        sourceApp = "Phone",
        incomingContent = "Unrecognized toll-free number calling once during busy hours"
    )
)
