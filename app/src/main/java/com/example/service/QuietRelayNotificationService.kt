package com.example.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.ai.QuietRelayAiEngine
import com.example.data.IntentCategory
import com.example.data.InteractionAction
import com.example.data.InteractionChannel
import com.example.data.InteractionLogEntity
import com.example.data.QuietRelayRepository
import com.example.voice.VoiceAssistantManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val TAG = "QuietRelayNotifService"

class QuietRelayNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val voiceManager by lazy { VoiceAssistantManager(applicationContext) }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        if (sbn.packageName == packageName) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val replyAction = findDirectReplyAction(notification) ?: return

        val extras = notification.extras ?: return
        val senderName = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
            ?.takeIf { it.isNotBlank() } ?: return
        val messageText = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim()
            ?.takeIf { it.isNotBlank() } ?: return

        val appLabel = resolveAppLabel(sbn.packageName)
        val repository = QuietRelayRepository.getInstance(applicationContext)

        serviceScope.launch {
            val settings = repository.getCurrentSettings()
            if (!settings.isBusyShieldActive) return@launch

            val cooldownKey = "msg_${sbn.packageName}_$senderName"
            if (repository.isWithinReplyCooldown(cooldownKey, settings.cooldownMinutes)) {
                Log.d(TAG, "Skipping reply to $senderName — within ${settings.cooldownMinutes}m cooldown.")
                return@launch
            }

            try {
                val vip = repository.findMatchingVip(senderName, senderName)
                val analysis = QuietRelayAiEngine.analyzeIncomingEvent(
                    channel = InteractionChannel.MESSAGE,
                    senderName = senderName,
                    contactIdentifier = senderName,
                    sourceApp = appLabel,
                    incomingContent = messageText,
                    settings = settings,
                    vipContact = vip,
                    isRepeatCall = false
                )

                val isSpam = analysis.intentCategory == IntentCategory.SPAM
                var autoSent = false
                if (!isSpam && settings.autoSendMessageReplies && analysis.suggestedReply.isNotBlank()) {
                    autoSent = sendDirectReply(replyAction, analysis.suggestedReply)
                    if (autoSent) {
                        repository.markAutoReplySent(cooldownKey)
                    }
                }

                val actionTaken = when {
                    analysis.shouldEscalate -> InteractionAction.ESCALATED
                    autoSent -> InteractionAction.AUTO_REPLIED
                    else -> InteractionAction.SCREENED_SILENT
                }

                repository.insertLog(
                    InteractionLogEntity(
                        senderName = senderName,
                        contactIdentifier = senderName,
                        channel = InteractionChannel.MESSAGE.name,
                        sourceApp = appLabel,
                        incomingContent = messageText,
                        intentCategory = analysis.intentCategory.name,
                        urgencyScore = analysis.urgencyScore,
                        intentSummary = analysis.intentSummary,
                        replySent = analysis.suggestedReply,
                        alternateRepliesJoined = analysis.alternateReplies.joinToString("\n||\n"),
                        actionTaken = actionTaken.name,
                        busyModeUsed = settings.activeMode.title,
                        isEscalated = analysis.shouldEscalate,
                        isSimulated = false
                    )
                )

                if (analysis.shouldEscalate && settings.escalateUrgentAlerts) {
                    NotificationHelper.notifyEscalation(
                        context = applicationContext,
                        senderName = senderName,
                        contactIdentifier = senderName,
                        summary = analysis.intentSummary,
                        suggestedReply = analysis.suggestedReply,
                        urgencyScore = analysis.urgencyScore
                    )
                    if (settings.autoSpeakUrgentAlerts) {
                        voiceManager.speak(
                            text = "Urgent message from $senderName on $appLabel. ${analysis.intentSummary}",
                            language = settings.preferredLanguage,
                            voiceStyle = settings.voiceStyle,
                            preferredVoiceName = settings.selectedVoiceName
                        )
                    }
                } else if (autoSent) {
                    NotificationHelper.notifyHandledSummary(
                        context = applicationContext,
                        senderName = "$senderName ($appLabel)",
                        contactIdentifier = senderName,
                        actionLabel = "Auto-Reply Sent",
                        replyText = analysis.suggestedReply
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed AI processing for incoming message from $senderName", e)
            }
        }
    }

    private fun findDirectReplyAction(notification: Notification): Notification.Action? {
        val actions = notification.actions ?: return null
        return actions.firstOrNull { action ->
            val inputs = action.remoteInputs
            inputs != null && inputs.isNotEmpty() && action.actionIntent != null
        }
    }

    private fun sendDirectReply(action: Notification.Action, replyText: String): Boolean {
        val remoteInputs = action.remoteInputs ?: return false
        return try {
            val fillInIntent = Intent()
            val resultsBundle = Bundle()
            for (input in remoteInputs) {
                resultsBundle.putCharSequence(input.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(remoteInputs, fillInIntent, resultsBundle)
            action.actionIntent.send(applicationContext, 0, fillInIntent)
            Log.d(TAG, "Dispatched real-time contextual direct reply via Notification Action.")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to dispatch direct reply", e)
            false
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceManager.release()
        serviceScope.cancel()
    }
}
