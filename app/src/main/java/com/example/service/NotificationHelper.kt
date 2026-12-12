package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object NotificationHelper {

    private const val CHANNEL_URGENT = "quietrelay_urgent_escalations"
    private const val CHANNEL_ACTIVITY = "quietrelay_activity_summaries"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return

            val urgentChannel = NotificationChannel(
                CHANNEL_URGENT,
                context.getString(R.string.notification_channel_urgent_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_urgent_desc)
                enableVibration(true)
            }

            val activityChannel = NotificationChannel(
                CHANNEL_ACTIVITY,
                context.getString(R.string.notification_channel_activity_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_activity_desc)
            }

            manager.createNotificationChannel(urgentChannel)
            manager.createNotificationChannel(activityChannel)
        }
    }

    fun notifyEscalation(
        context: Context,
        senderName: String,
        contactIdentifier: String,
        summary: String,
        suggestedReply: String,
        urgencyScore: Int
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            senderName.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_URGENT)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("Urgent ($urgencyScore/10) • $senderName")
            .setContentText(summary)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$summary\n\nAI Reply: \"$suggestedReply\"")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)

        if (contactIdentifier.any { it.isDigit() }) {
            val smsIntent = PendingIntent.getActivity(
                context,
                (contactIdentifier + "_sms").hashCode(),
                SystemAccessChecker.createSmsComposeIntent(contactIdentifier, suggestedReply),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Send SMS", smsIntent)

            val dialIntent = PendingIntent.getActivity(
                context,
                (contactIdentifier + "_dial").hashCode(),
                SystemAccessChecker.createDialIntent(contactIdentifier),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Call Back", dialIntent)
        }

        try {
            NotificationManagerCompat.from(context)
                .notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), builder.build())
        } catch (_: SecurityException) {
            // Permission revoked at runtime
        }
    }

    fun notifyHandledSummary(
        context: Context,
        senderName: String,
        contactIdentifier: String,
        actionLabel: String,
        replyText: String
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            (senderName + "_summary").hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVITY)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("$actionLabel • $senderName")
            .setContentText(replyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(replyText))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)

        if (contactIdentifier.any { it.isDigit() } && !actionLabel.contains("Sent", ignoreCase = true)) {
            val smsIntent = PendingIntent.getActivity(
                context,
                (contactIdentifier + "_draft_sms").hashCode(),
                SystemAccessChecker.createSmsComposeIntent(contactIdentifier, replyText),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Send SMS Reply", smsIntent)
        }

        try {
            NotificationManagerCompat.from(context)
                .notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), builder.build())
        } catch (_: SecurityException) {
            // Permission revoked at runtime
        }
    }

    fun notifyCallPurposeReport(
        context: Context,
        callerName: String,
        phoneNumber: String,
        headline: String,
        callPurpose: String,
        languageName: String,
        urgencyScore: Int,
        isUrgent: Boolean
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val channelId = if (isUrgent) CHANNEL_URGENT else CHANNEL_ACTIVITY
        val openAppIntent = PendingIntent.getActivity(
            context,
            (callerName + "_purpose").hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isUrgent) {
            "Urgent Call ($urgencyScore/10) • $callerName"
        } else {
            "Why $callerName Called"
        }

        val bigBody = buildString {
            append(headline)
            append("\n\nPurpose: ")
            append(callPurpose)
            append("\nAI spoke in ")
            append(languageName)
            append(" • Urgency ")
            append(urgencyScore)
            append("/10")
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle(title)
            .setContentText(headline)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigBody))
            .setPriority(if (isUrgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)

        if (phoneNumber.any { it.isDigit() }) {
            val dialIntent = PendingIntent.getActivity(
                context,
                (phoneNumber + "_purpose_dial").hashCode(),
                SystemAccessChecker.createDialIntent(phoneNumber),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Call Back", dialIntent)

            val smsIntent = PendingIntent.getActivity(
                context,
                (phoneNumber + "_purpose_sms").hashCode(),
                SystemAccessChecker.createSmsComposeIntent(phoneNumber, "Hi $callerName, I got your message about: $headline"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Reply SMS", smsIntent)
        }

        try {
            NotificationManagerCompat.from(context)
                .notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), builder.build())
        } catch (_: SecurityException) {
            // Permission revoked at runtime
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
