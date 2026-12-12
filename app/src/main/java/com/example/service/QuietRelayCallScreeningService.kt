package com.example.service

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ai.QuietRelayAiEngine
import com.example.data.AssistantSettings
import com.example.data.IntentCategory
import com.example.data.InteractionAction
import com.example.data.InteractionChannel
import com.example.data.InteractionLogEntity
import com.example.data.QuietRelayRepository
import com.example.data.VipContactEntity
import com.example.voice.VoiceAssistantManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val TAG = "QuietRelayCallService"

class QuietRelayCallScreeningService : CallScreeningService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val voiceManager by lazy { VoiceAssistantManager(applicationContext) }

    override fun onScreenCall(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val phoneNumber = callDetails.handle?.schemeSpecificPart.orEmpty()
        val callerDisplayName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            callDetails.callerDisplayName?.takeIf { it.isNotBlank() }
        } else {
            null
        } ?: phoneNumber.ifBlank { "Unknown Caller" }

        val repository = QuietRelayRepository.getInstance(applicationContext)

        serviceScope.launch {
            val settings = repository.getCurrentSettings()
            if (!settings.isBusyShieldActive) {
                respondToCall(callDetails, CallResponse.Builder().build())
                return@launch
            }

            val vip = repository.findMatchingVip(callerDisplayName, phoneNumber)
            val isRepeatCall = if (phoneNumber.isNotBlank()) {
                repository.recordCallAndCheckRepeat(phoneNumber)
            } else {
                false
            }

            // 1. VIP Bypass
            if (vip != null && vip.allowCallBypass) {
                respondToCall(callDetails, CallResponse.Builder().build())
                repository.insertLog(
                    InteractionLogEntity(
                        senderName = vip.name,
                        contactIdentifier = phoneNumber.ifBlank { vip.phoneOrHandle },
                        channel = InteractionChannel.CALL.name,
                        sourceApp = "Phone",
                        incomingContent = "Incoming VIP call allowed through while ${settings.activeMode.title}",
                        intentCategory = IntentCategory.PERSONAL.name,
                        urgencyScore = 8,
                        intentSummary = "VIP contact (${vip.relationship}) bypassed Busy Shield.",
                        replySent = "",
                        alternateRepliesJoined = "",
                        actionTaken = InteractionAction.VIP_BYPASS.name,
                        busyModeUsed = settings.activeMode.title,
                        isEscalated = true,
                        isSimulated = false
                    )
                )
                return@launch
            }

            // 2. Emergency Repeat-Call Breakthrough
            if (isRepeatCall && settings.repeatCallBreakthrough) {
                respondToCall(callDetails, CallResponse.Builder().build())
                repository.insertLog(
                    InteractionLogEntity(
                        senderName = callerDisplayName,
                        contactIdentifier = phoneNumber,
                        channel = InteractionChannel.CALL.name,
                        sourceApp = "Phone",
                        incomingContent = "Repeated call within 5 minutes — let through automatically.",
                        intentCategory = IntentCategory.URGENT.name,
                        urgencyScore = 9,
                        intentSummary = "Caller dialed twice within 5 minutes; allowed to ring through.",
                        replySent = "",
                        alternateRepliesJoined = "",
                        actionTaken = InteractionAction.EMERGENCY_BREAKTHROUGH.name,
                        busyModeUsed = settings.activeMode.title,
                        isEscalated = true,
                        isSimulated = false
                    )
                )
                return@launch
            }

            // 3. If Auto-Answer AI Call Receptionist is enabled and permitted, let the call ring
            // so QuietRelayPhoneStateReceiver can automatically pick up after the configured delay
            // and converse with the caller to find out why they are calling.
            val access = SystemAccessChecker.checkStatus(applicationContext)
            if (settings.autoAnswerUnansweredCalls && access.answerCallsGranted && access.readPhoneStateGranted) {
                respondToCall(callDetails, CallResponse.Builder().build())
                return@launch
            }

            // 4. Otherwise screen/decline the call immediately and send/draft contextual SMS reply
            val responseBuilder = CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(false)
            respondToCall(callDetails, responseBuilder.build())

            // 5. Analyze intent via Gemini AI and send/draft contextual reply
            handleScreenedCallWithAi(
                repository = repository,
                settings = settings,
                callerName = callerDisplayName,
                phoneNumber = phoneNumber,
                vip = vip,
                isRepeatCall = isRepeatCall
            )
        }
    }

    private suspend fun handleScreenedCallWithAi(
        repository: QuietRelayRepository,
        settings: AssistantSettings,
        callerName: String,
        phoneNumber: String,
        vip: VipContactEntity?,
        isRepeatCall: Boolean
    ) {
        try {
            val callContext = buildString {
                append("Incoming phone call while user is ${settings.activeMode.title}. ")
                if (isRepeatCall) append("Caller has called multiple times recently. ")
                if (phoneNumber.isBlank()) append("Caller ID is hidden/private.")
            }

            val analysis = QuietRelayAiEngine.analyzeIncomingEvent(
                channel = InteractionChannel.CALL,
                senderName = callerName,
                contactIdentifier = phoneNumber.ifBlank { "Private Number" },
                sourceApp = "Phone",
                incomingContent = callContext,
                settings = settings,
                vipContact = vip,
                isRepeatCall = isRepeatCall
            )

            val shouldSkipSpamSms = analysis.intentCategory == IntentCategory.SPAM
            var action = InteractionAction.SCREENED_SILENT

            val cooldownKey = "call_${phoneNumber.ifBlank { callerName }}"
            val withinCooldown = repository.isWithinReplyCooldown(cooldownKey, settings.cooldownMinutes)

            if (!shouldSkipSpamSms &&
                !withinCooldown &&
                settings.autoSendMissedCallSms &&
                phoneNumber.isNotBlank() &&
                analysis.suggestedReply.isNotBlank() &&
                trySendSms(phoneNumber, analysis.suggestedReply)
            ) {
                repository.markAutoReplySent(cooldownKey)
                action = if (analysis.shouldEscalate) {
                    InteractionAction.ESCALATED
                } else {
                    InteractionAction.AUTO_REPLIED
                }
            } else if (analysis.shouldEscalate) {
                action = InteractionAction.ESCALATED
            }

            repository.insertLog(
                InteractionLogEntity(
                    senderName = callerName,
                    contactIdentifier = phoneNumber.ifBlank { "Private Number" },
                    channel = InteractionChannel.CALL.name,
                    sourceApp = "Phone",
                    incomingContent = callContext,
                    intentCategory = analysis.intentCategory.name,
                    urgencyScore = analysis.urgencyScore,
                    intentSummary = analysis.intentSummary,
                    replySent = analysis.suggestedReply,
                    alternateRepliesJoined = analysis.alternateReplies.joinToString("\n||\n"),
                    actionTaken = action.name,
                    busyModeUsed = settings.activeMode.title,
                    isEscalated = analysis.shouldEscalate,
                    isSimulated = false
                )
            )

            if (analysis.shouldEscalate && settings.escalateUrgentAlerts) {
                NotificationHelper.notifyEscalation(
                    context = applicationContext,
                    senderName = callerName,
                    contactIdentifier = phoneNumber,
                    summary = analysis.intentSummary,
                    suggestedReply = analysis.suggestedReply,
                    urgencyScore = analysis.urgencyScore
                )
                if (settings.autoSpeakUrgentAlerts) {
                    voiceManager.speak(
                        text = "Urgent call from $callerName. ${analysis.intentSummary}",
                        language = settings.preferredLanguage,
                        voiceStyle = settings.voiceStyle,
                        preferredVoiceName = settings.selectedVoiceName
                    )
                }
            } else if (analysis.suggestedReply.isNotBlank()) {
                NotificationHelper.notifyHandledSummary(
                    context = applicationContext,
                    senderName = callerName,
                    contactIdentifier = phoneNumber,
                    actionLabel = if (action == InteractionAction.AUTO_REPLIED) "SMS Auto-Sent" else "Call Screened",
                    replyText = analysis.suggestedReply
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "AI analysis failed for screened call from $callerName", e)
        }
    }

    private fun trySendSms(phoneNumber: String, message: String): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false

        return try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                applicationContext.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            } ?: return false

            val parts = smsManager.divideMessage(message)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(phoneNumber, null, message, null, null)
            }
            Log.d(TAG, "Contextual SMS sent to $phoneNumber")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send SMS to $phoneNumber", e)
            false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceManager.release()
        serviceScope.cancel()
    }
}
