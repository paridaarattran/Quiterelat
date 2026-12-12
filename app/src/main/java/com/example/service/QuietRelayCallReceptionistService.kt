package com.example.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

private const val TAG = "CallReceptionistFGS"
private const val FGS_NOTIFICATION_ID = 4201
private const val EXTRA_STATUS_TITLE = "extra_status_title"
private const val EXTRA_STATUS_TEXT = "extra_status_text"

class QuietRelayCallReceptionistService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_STATUS_TITLE) ?: "QuietRelay AI Receptionist"
        val text = intent?.getStringExtra(EXTRA_STATUS_TEXT) ?: "Handling unanswered call..."

        NotificationHelper.ensureChannels(this)
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            901,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_URGENT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(pendingIntent)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    FGS_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
                )
            } else {
                startForeground(FGS_NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to promote CallReceptionistService to foreground", e)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Short foreground service timeout reached; stopping cleanly.")
        stopSelf()
    }

    companion object {
        fun startOrUpdate(context: Context, title: String, text: String) {
            try {
                val intent = Intent(context.applicationContext, QuietRelayCallReceptionistService::class.java).apply {
                    putExtra(EXTRA_STATUS_TITLE, title)
                    putExtra(EXTRA_STATUS_TEXT, text)
                }
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Foreground service start skipped (background restriction): ${e.message}")
            }
        }

        fun stop(context: Context) {
            try {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, QuietRelayCallReceptionistService::class.java)
                )
            } catch (_: Exception) {
            }
        }
    }
}
