package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log

private const val TAG = "QuietRelayPhoneReceiver"

class QuietRelayPhoneStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        // Ensure per-SIM callbacks are active for both SIM 1 & SIM 2
        DualSimCallMonitor.ensureStarted(context)

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        val subscriptionId = extractSubscriptionId(intent)
        val simLabel = DualSimCallMonitor.resolveSimLabel(context, subscriptionId)

        Log.d(TAG, "Phone state changed: $state (subId=$subscriptionId, sim=$simLabel)")

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                QuietRelayCallReceptionistCoordinator.onRealCallRinging(
                    context = context,
                    incomingNumber = incomingNumber,
                    subscriptionId = subscriptionId,
                    simLabel = simLabel
                )
            }

            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                QuietRelayCallReceptionistCoordinator.onRealCallOffHook(
                    context = context,
                    subscriptionId = subscriptionId
                )
            }

            TelephonyManager.EXTRA_STATE_IDLE -> {
                QuietRelayCallReceptionistCoordinator.onRealCallIdle(
                    context = context,
                    subscriptionId = subscriptionId
                )
            }
        }
    }

    private fun extractSubscriptionId(intent: Intent): Int? {
        val intKeys = listOf(
            "android.telephony.extra.SUBSCRIPTION_INDEX",
            "subscription",
            "subId"
        )
        for (key in intKeys) {
            if (intent.hasExtra(key)) {
                val id = intent.getIntExtra(key, SubscriptionManager.INVALID_SUBSCRIPTION_ID)
                if (id != SubscriptionManager.INVALID_SUBSCRIPTION_ID && id >= 0) {
                    return id
                }
            }
        }
        return null
    }
}
