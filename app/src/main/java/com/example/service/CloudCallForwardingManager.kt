package com.example.service

import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.data.AssistantSettings
import com.example.data.CallForwardingCondition
import com.example.data.IntentCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "CloudForwardingMgr"
private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 15_000

data class CloudCallReport(
    val id: String,
    val callerName: String,
    val callerNumber: String,
    val callPurpose: String,
    val notificationHeadline: String,
    val intentCategory: IntentCategory,
    val urgencyScore: Int,
    val shouldEscalate: Boolean,
    val transcript: String,
    val lastAiReply: String,
    val languageName: String,
    val timestamp: Long
)

/**
 * Handles GSM/VoLTE Conditional Call Forwarding MMI dialer intents (zero restricted permissions)
 * and real HTTPS sync with the user's Cloud AI Voice Receptionist server (Twilio / Exotel + Gemini).
 */
object CloudCallForwardingManager {

    fun sanitizePhoneNumber(raw: String): String {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        return if (hasPlus && digits.isNotEmpty()) "+$digits" else digits
    }

    fun buildActivateMmiCode(
        rawPhoneNumber: String,
        condition: CallForwardingCondition
    ): String? {
        val clean = sanitizePhoneNumber(rawPhoneNumber)
        if (clean.length < 7) return null
        return "${condition.mmiPrefix}$clean#"
    }

    fun buildDeactivateAllMmiCode(): String = "##002#"

    fun createDialMmiIntent(mmiCode: String): Intent {
        return Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:${Uri.encode(mmiCode)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun validateBaseUrl(rawUrl: String): String {
        val clean = rawUrl.trim().trimEnd('/')
        require(clean.startsWith("https://") || clean.startsWith("http://")) {
            "Server URL must start with https://"
        }
        return clean
    }

    suspend fun testServerHealth(rawUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = validateBaseUrl(rawUrl)
            val conn = (URL("$baseUrl/api/quietrelay/health").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
            }
            try {
                val code = conn.responseCode
                val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
                if (code !in 200..299) {
                    throw IllegalStateException("Server returned HTTP $code: ${body.take(120)}")
                }
                val json = runCatching { JSONObject(body) }.getOrNull()
                val status = json?.optString("status", "ok").orEmpty().ifBlank { "ok" }
                "Connected ($status)"
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun pushSettingsToCloud(settings: AssistantSettings): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = validateBaseUrl(settings.cloudServerUrl)
            val payload = JSONObject().apply {
                put("isBusyShieldActive", settings.isBusyShieldActive)
                put("activeMode", settings.activeMode.title)
                put("customContextNote", settings.customContextNote)
                put("returnTimeLabel", settings.returnTimeLabel)
                put("preferredLanguage", settings.preferredLanguage.displayName)
                put("languageBcp47", settings.preferredLanguage.bcp47Tag)
                put("languageInstruction", settings.preferredLanguage.promptInstruction)
                put("replyTone", settings.replyTone.label)
                put("replyToneInstruction", settings.replyTone.instruction)
                put("updatedAt", System.currentTimeMillis())
            }

            val conn = (URL("$baseUrl/api/quietrelay/config").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (settings.cloudSyncSecret.isNotBlank()) {
                    setRequestProperty("x-quietrelay-key", settings.cloudSyncSecret)
                }
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }
                val code = conn.responseCode
                val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
                if (code !in 200..299) {
                    throw IllegalStateException("Sync failed (HTTP $code): ${body.take(120)}")
                }
                "Cloud AI updated (${settings.activeMode.shortLabel} • ${settings.preferredLanguage.displayName})"
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun fetchCloudCallReports(settings: AssistantSettings): Result<List<CloudCallReport>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = validateBaseUrl(settings.cloudServerUrl)
                val since = settings.lastCloudSyncTimestamp
                val endpoint = "$baseUrl/api/quietrelay/calls?since=$since"
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    if (settings.cloudSyncSecret.isNotBlank()) {
                        setRequestProperty("x-quietrelay-key", settings.cloudSyncSecret)
                    }
                }
                try {
                    val code = conn.responseCode
                    val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
                    if (code !in 200..299) {
                        throw IllegalStateException("Fetch failed (HTTP $code): ${body.take(120)}")
                    }
                    parseCallReportsJson(body, settings.preferredLanguage.displayName)
                } finally {
                    conn.disconnect()
                }
            }
        }

    private fun parseCallReportsJson(body: String, defaultLang: String): List<CloudCallReport> {
        val root = JSONObject(body)
        val arr = root.optJSONArray("calls") ?: JSONArray()
        val list = mutableListOf<CloudCallReport>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawCat = item.optString("intentCategory", "FOLLOW_UP").uppercase()
            val category = IntentCategory.entries.firstOrNull { it.name == rawCat }
                ?: IntentCategory.FOLLOW_UP
            val urgency = item.optInt("urgencyScore", 5).coerceIn(1, 10)
            list.add(
                CloudCallReport(
                    id = item.optString("id", "cloud_${i}_${System.currentTimeMillis()}"),
                    callerName = item.optString("callerName", "").ifBlank {
                        item.optString("callerNumber", "Incoming Caller")
                    },
                    callerNumber = item.optString("callerNumber", "Unknown"),
                    callPurpose = item.optString("callPurpose", "Caller spoke with Cloud AI."),
                    notificationHeadline = item.optString("notificationHeadline", "Cloud AI handled call"),
                    intentCategory = category,
                    urgencyScore = urgency,
                    shouldEscalate = item.optBoolean("shouldEscalate", urgency >= 8),
                    transcript = item.optString("transcript", ""),
                    lastAiReply = item.optString("lastAiReply", ""),
                    languageName = item.optString("language", defaultLang),
                    timestamp = item.optLong("timestamp", System.currentTimeMillis())
                )
            )
        }
        return list
    }

    private fun readStream(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return try {
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        } catch (e: Exception) {
            Log.w(TAG, "Error reading HTTP stream", e)
            ""
        }
    }
}
