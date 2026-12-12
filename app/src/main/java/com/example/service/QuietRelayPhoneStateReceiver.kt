package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log

private const val TAG = "QuietRelayPhoneReceiver"

class QuietRelayPhoneStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        Log.d(TAG, "Phone state changed: $state")

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                QuietRelayCallReceptionistCoordinator.onRealCallRinging(context, incomingNumber)
            }

            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                QuietRelayCallReceptionistCoordinator.onRealCallOffHook(context)
            }

            TelephonyManager.EXTRA_STATE_IDLE -> {
                QuietRelayCallReceptionistCoordinator.onRealCallIdle(context)
            }
        }
    }
}
