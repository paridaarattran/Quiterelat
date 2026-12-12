package com.example.service

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

data class SystemAccessStatus(
    val callScreeningEnabled: Boolean = false,
    val callScreeningSupported: Boolean = true,
    val notificationListenerEnabled: Boolean = false,
    val sendSmsGranted: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val recordAudioGranted: Boolean = false,
    val answerCallsGranted: Boolean = false,
    val readPhoneStateGranted: Boolean = false
)

object SystemAccessChecker {

    fun checkStatus(context: Context): SystemAccessStatus {
        val callScreeningSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val callScreeningEnabled = isCallScreeningRoleHeld(context)
        val notificationListenerEnabled = isNotificationListenerEnabled(context)
        val sendSmsGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
        val recordAudioGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val answerCallsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ANSWER_PHONE_CALLS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }
        val readPhoneStateGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val postNotificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        return SystemAccessStatus(
            callScreeningEnabled = callScreeningEnabled,
            callScreeningSupported = callScreeningSupported,
            notificationListenerEnabled = notificationListenerEnabled,
            sendSmsGranted = sendSmsGranted,
            postNotificationsGranted = postNotificationsGranted,
            recordAudioGranted = recordAudioGranted,
            answerCallsGranted = answerCallsGranted,
            readPhoneStateGranted = readPhoneStateGranted
        )
    }

    fun isCallScreeningRoleHeld(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return false
        return roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
            roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    fun createCallScreeningRoleIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
        return if (roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
            roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
        } else {
            null
        }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val expectedComponent = ComponentName(
            context,
            QuietRelayNotificationService::class.java
        ).flattenToString()
        return flat.split(":").any {
            it.equals(expectedComponent, ignoreCase = true) ||
                it.contains(context.packageName, ignoreCase = true)
        }
    }

    fun createNotificationListenerSettingsIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createSmsComposeIntent(phoneNumber: String, messageBody: String): Intent {
        val cleanPhone = phoneNumber.filter { it.isDigit() || it == '+' }
        return Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(cleanPhone)}")
            putExtra("sms_body", messageBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createDialIntent(phoneNumber: String): Intent {
        val cleanPhone = phoneNumber.filter { it.isDigit() || it == '+' }
        return Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:${Uri.encode(cleanPhone)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
