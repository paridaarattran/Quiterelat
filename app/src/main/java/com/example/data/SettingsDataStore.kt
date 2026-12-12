package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.quietRelayDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "quietrelay_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val IS_SHIELD_ACTIVE = booleanPreferencesKey("is_shield_active")
        val ACTIVE_MODE = stringPreferencesKey("active_mode")
        val CUSTOM_CONTEXT_NOTE = stringPreferencesKey("custom_context_note")
        val RETURN_TIME_LABEL = stringPreferencesKey("return_time_label")
        val REPLY_TONE = stringPreferencesKey("reply_tone")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val VOICE_STYLE = stringPreferencesKey("voice_style")
        val SELECTED_VOICE_NAME = stringPreferencesKey("selected_voice_name")
        val AUTO_ANSWER_CALLS = booleanPreferencesKey("auto_answer_calls")
        val AUTO_ANSWER_DELAY_SEC = intPreferencesKey("auto_answer_delay_sec")
        val AUTO_ANSWER_SIM_FILTER = stringPreferencesKey("auto_answer_sim_filter")
        val CLOUD_AI_PHONE_NUMBER = stringPreferencesKey("cloud_ai_phone_number")
        val CLOUD_FORWARDING_CONDITION = stringPreferencesKey("cloud_forwarding_condition")
        val CLOUD_SERVER_URL = stringPreferencesKey("cloud_server_url")
        val CLOUD_SYNC_SECRET = stringPreferencesKey("cloud_sync_secret")
        val LAST_CLOUD_SYNC_TS = longPreferencesKey("last_cloud_sync_ts")
        val CACHED_OPENING_GREETING = stringPreferencesKey("cached_opening_greeting")
        val CACHED_CLOSING_REPLY = stringPreferencesKey("cached_closing_reply")
        val CACHED_CALL_KIT_FINGERPRINT = stringPreferencesKey("cached_call_kit_fingerprint")
        val AUTO_SPEAK_URGENT = booleanPreferencesKey("auto_speak_urgent")
        val AUTO_SPEAK_RESPONSES = booleanPreferencesKey("auto_speak_responses")
        val AUTO_SEND_MESSAGES = booleanPreferencesKey("auto_send_messages")
        val AUTO_SEND_MISSED_CALL_SMS = booleanPreferencesKey("auto_send_missed_call_sms")
        val REPEAT_CALL_BREAKTHROUGH = booleanPreferencesKey("repeat_call_breakthrough")
        val ESCALATE_URGENT_ALERTS = booleanPreferencesKey("escalate_urgent_alerts")
        val INCLUDE_AI_SIGNATURE = booleanPreferencesKey("include_ai_signature")
        val COOLDOWN_MINUTES = intPreferencesKey("cooldown_minutes")
        val IS_DARK_THEME = booleanPreferencesKey("is_dark_theme")
    }

    val settingsFlow: Flow<AssistantSettings> = context.quietRelayDataStore.data.map { prefs ->
        val modeName = prefs[Keys.ACTIVE_MODE] ?: BusyMode.MEETING.name
        val mode = BusyMode.entries.firstOrNull { it.name == modeName } ?: BusyMode.MEETING
        val toneName = prefs[Keys.REPLY_TONE] ?: ReplyTone.PROFESSIONAL.name
        val tone = ReplyTone.entries.firstOrNull { it.name == toneName } ?: ReplyTone.PROFESSIONAL
        val langName = prefs[Keys.PREFERRED_LANGUAGE] ?: AssistantLanguage.AUTO_DETECT.name
        val language = AssistantLanguage.entries.firstOrNull { it.name == langName }
            ?: AssistantLanguage.AUTO_DETECT
        val voiceStyleName = prefs[Keys.VOICE_STYLE] ?: VoiceStyle.EXECUTIVE.name
        val voiceStyle = VoiceStyle.entries.firstOrNull { it.name == voiceStyleName }
            ?: VoiceStyle.EXECUTIVE
        val simFilterName = prefs[Keys.AUTO_ANSWER_SIM_FILTER] ?: AutoAnswerSimFilter.BOTH_SIMS.name
        val simFilter = AutoAnswerSimFilter.entries.firstOrNull { it.name == simFilterName }
            ?: AutoAnswerSimFilter.BOTH_SIMS
        val forwardCondName = prefs[Keys.CLOUD_FORWARDING_CONDITION]
            ?: CallForwardingCondition.WHEN_UNANSWERED.name
        val forwardCond = CallForwardingCondition.entries.firstOrNull { it.name == forwardCondName }
            ?: CallForwardingCondition.WHEN_UNANSWERED

        AssistantSettings(
            isBusyShieldActive = prefs[Keys.IS_SHIELD_ACTIVE] ?: false,
            activeMode = mode,
            customContextNote = prefs[Keys.CUSTOM_CONTEXT_NOTE] ?: mode.defaultContext,
            returnTimeLabel = prefs[Keys.RETURN_TIME_LABEL] ?: mode.defaultReturnEta,
            replyTone = tone,
            preferredLanguage = language,
            voiceStyle = voiceStyle,
            selectedVoiceName = prefs[Keys.SELECTED_VOICE_NAME] ?: "",
            autoAnswerUnansweredCalls = prefs[Keys.AUTO_ANSWER_CALLS] ?: true,
            autoAnswerDelaySeconds = prefs[Keys.AUTO_ANSWER_DELAY_SEC] ?: 10,
            autoAnswerSimFilter = simFilter,
            cloudAiPhoneNumber = prefs[Keys.CLOUD_AI_PHONE_NUMBER] ?: "",
            cloudForwardingCondition = forwardCond,
            cloudServerUrl = prefs[Keys.CLOUD_SERVER_URL] ?: "",
            cloudSyncSecret = prefs[Keys.CLOUD_SYNC_SECRET] ?: "",
            lastCloudSyncTimestamp = prefs[Keys.LAST_CLOUD_SYNC_TS] ?: 0L,
            cachedOpeningGreeting = prefs[Keys.CACHED_OPENING_GREETING] ?: "",
            cachedClosingReply = prefs[Keys.CACHED_CLOSING_REPLY] ?: "",
            cachedCallKitFingerprint = prefs[Keys.CACHED_CALL_KIT_FINGERPRINT] ?: "",
            autoSpeakUrgentAlerts = prefs[Keys.AUTO_SPEAK_URGENT] ?: true,
            autoSpeakVoiceResponses = prefs[Keys.AUTO_SPEAK_RESPONSES] ?: true,
            autoSendMessageReplies = prefs[Keys.AUTO_SEND_MESSAGES] ?: true,
            autoSendMissedCallSms = prefs[Keys.AUTO_SEND_MISSED_CALL_SMS] ?: false,
            repeatCallBreakthrough = prefs[Keys.REPEAT_CALL_BREAKTHROUGH] ?: true,
            escalateUrgentAlerts = prefs[Keys.ESCALATE_URGENT_ALERTS] ?: true,
            includeAiSignature = prefs[Keys.INCLUDE_AI_SIGNATURE] ?: false,
            cooldownMinutes = prefs[Keys.COOLDOWN_MINUTES] ?: 5,
            isDarkTheme = prefs[Keys.IS_DARK_THEME] ?: true
        )
    }

    suspend fun getCurrentSettings(): AssistantSettings = settingsFlow.first()

    suspend fun setShieldActive(active: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.IS_SHIELD_ACTIVE] = active }
    }

    suspend fun selectBusyMode(mode: BusyMode) {
        context.quietRelayDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_MODE] = mode.name
            prefs[Keys.CUSTOM_CONTEXT_NOTE] = mode.defaultContext
            prefs[Keys.RETURN_TIME_LABEL] = mode.defaultReturnEta
        }
    }

    suspend fun updateContextAndEta(note: String, eta: String) {
        context.quietRelayDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_CONTEXT_NOTE] = note
            prefs[Keys.RETURN_TIME_LABEL] = eta
        }
    }

    suspend fun setReplyTone(tone: ReplyTone) {
        context.quietRelayDataStore.edit { it[Keys.REPLY_TONE] = tone.name }
    }

    suspend fun setPreferredLanguage(language: AssistantLanguage) {
        context.quietRelayDataStore.edit { it[Keys.PREFERRED_LANGUAGE] = language.name }
    }

    suspend fun setVoiceStyle(style: VoiceStyle) {
        context.quietRelayDataStore.edit { it[Keys.VOICE_STYLE] = style.name }
    }

    suspend fun setSelectedVoiceName(voiceName: String) {
        context.quietRelayDataStore.edit { it[Keys.SELECTED_VOICE_NAME] = voiceName }
    }

    suspend fun setAutoAnswerUnansweredCalls(enabled: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.AUTO_ANSWER_CALLS] = enabled }
    }

    suspend fun setAutoAnswerDelaySeconds(seconds: Int) {
        context.quietRelayDataStore.edit { it[Keys.AUTO_ANSWER_DELAY_SEC] = seconds.coerceIn(5, 25) }
    }

    suspend fun setAutoAnswerSimFilter(filter: AutoAnswerSimFilter) {
        context.quietRelayDataStore.edit { it[Keys.AUTO_ANSWER_SIM_FILTER] = filter.name }
    }

    suspend fun saveCloudForwardingConfig(
        phoneNumber: String,
        serverUrl: String,
        syncSecret: String
    ) {
        context.quietRelayDataStore.edit { prefs ->
            prefs[Keys.CLOUD_AI_PHONE_NUMBER] = phoneNumber.trim()
            prefs[Keys.CLOUD_SERVER_URL] = serverUrl.trim().trimEnd('/')
            prefs[Keys.CLOUD_SYNC_SECRET] = syncSecret.trim()
        }
    }

    suspend fun setCloudForwardingCondition(condition: CallForwardingCondition) {
        context.quietRelayDataStore.edit { it[Keys.CLOUD_FORWARDING_CONDITION] = condition.name }
    }

    suspend fun setLastCloudSyncTimestamp(timestamp: Long) {
        context.quietRelayDataStore.edit { it[Keys.LAST_CLOUD_SYNC_TS] = timestamp }
    }

    suspend fun saveCachedOfflineCallKit(
        openingGreeting: String,
        closingReply: String,
        fingerprint: String
    ) {
        context.quietRelayDataStore.edit { prefs ->
            if (openingGreeting.isNotBlank()) {
                prefs[Keys.CACHED_OPENING_GREETING] = openingGreeting.trim()
            }
            if (closingReply.isNotBlank()) {
                prefs[Keys.CACHED_CLOSING_REPLY] = closingReply.trim()
            }
            if (fingerprint.isNotBlank()) {
                prefs[Keys.CACHED_CALL_KIT_FINGERPRINT] = fingerprint
            }
        }
    }

    suspend fun setAutoSpeakUrgentAlerts(enabled: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.AUTO_SPEAK_URGENT] = enabled }
    }

    suspend fun setAutoSpeakVoiceResponses(enabled: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.AUTO_SPEAK_RESPONSES] = enabled }
    }

    suspend fun setAutoSendMessages(enabled: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.AUTO_SEND_MESSAGES] = enabled }
    }

    suspend fun setAutoSendMissedCallSms(enabled: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.AUTO_SEND_MISSED_CALL_SMS] = enabled }
    }

    suspend fun setRepeatCallBreakthrough(enabled: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.REPEAT_CALL_BREAKTHROUGH] = enabled }
    }

    suspend fun setEscalateUrgentAlerts(enabled: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.ESCALATE_URGENT_ALERTS] = enabled }
    }

    suspend fun setIncludeAiSignature(enabled: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.INCLUDE_AI_SIGNATURE] = enabled }
    }

    suspend fun setCooldownMinutes(minutes: Int) {
        context.quietRelayDataStore.edit { it[Keys.COOLDOWN_MINUTES] = minutes.coerceIn(1, 60) }
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.quietRelayDataStore.edit { it[Keys.IS_DARK_THEME] = isDark }
    }
}
