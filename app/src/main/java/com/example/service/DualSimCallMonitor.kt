package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

private const val TAG = "DualSimCallMonitor"

/**
 * Monitors call state independently on EVERY active SIM subscription (SIM 1, SIM 2, eSIM)
 * using TelephonyManager.createForSubscriptionId(subId) + TelephonyCallback.CallStateListener.
 *
 * On many Dual-SIM Android devices, ACTION_PHONE_STATE_CHANGED broadcasts either fire only for
 * the default SIM (SIM 1) or emit an IDLE event from SIM 1 while SIM 2 is ringing. Tracking each
 * subscription independently ensures QuietRelay AI picks up unanswered calls on BOTH SIM 1 & SIM 2.
 */
object DualSimCallMonitor {

    private val callbackExecutor = Executors.newSingleThreadExecutor()
    private val activeCallbacks = ConcurrentHashMap<Int, Pair<TelephonyManager, Any>>()
    private var subscriptionsListener: SubscriptionManager.OnSubscriptionsChangedListener? = null
    private var lastKnownSubIds: Set<Int> = emptySet()

    fun ensureStarted(context: Context) {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_PHONE_STATE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            registerPerSimCallbacksApi31(appContext)
            ensureSubscriptionsChangedListener(appContext)
        }
    }

    @SuppressLint("MissingPermission")
    fun getActiveSubscriptions(context: Context): List<SubscriptionInfo> {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_PHONE_STATE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }
        return try {
            val subManager = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE)
                as? SubscriptionManager ?: return emptyList()
            subManager.activeSubscriptionInfoList.orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read active SIM subscriptions", e)
            emptyList()
        }
    }

    /**
     * Checks across ALL active SIM slots whether ANY SIM is currently ringing or in a call.
     * Prevents a spurious IDLE event from SIM 1 from canceling an active incoming call on SIM 2.
     */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun isAnySimRingingOrOffHook(context: Context): Boolean {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_PHONE_STATE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val baseTm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return false

        val subs = getActiveSubscriptions(appContext)
        if (subs.isNotEmpty()) {
            for (sub in subs) {
                try {
                    val subTm = baseTm.createForSubscriptionId(sub.subscriptionId)
                    val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        subTm.callStateForSubscription
                    } else {
                        subTm.callState
                    }
                    if (state == TelephonyManager.CALL_STATE_RINGING ||
                        state == TelephonyManager.CALL_STATE_OFFHOOK
                    ) {
                        return true
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to query call state for subId=${sub.subscriptionId}", e)
                }
            }
            return false
        }

        return try {
            val state = baseTm.callState
            state == TelephonyManager.CALL_STATE_RINGING || state == TelephonyManager.CALL_STATE_OFFHOOK
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun isAnySimRinging(context: Context): Boolean {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_PHONE_STATE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val baseTm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return false

        val subs = getActiveSubscriptions(appContext)
        if (subs.isNotEmpty()) {
            for (sub in subs) {
                try {
                    val subTm = baseTm.createForSubscriptionId(sub.subscriptionId)
                    val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        subTm.callStateForSubscription
                    } else {
                        subTm.callState
                    }
                    if (state == TelephonyManager.CALL_STATE_RINGING) {
                        return true
                    }
                } catch (_: Exception) {
                }
            }
            return false
        }

        return try {
            baseTm.callState == TelephonyManager.CALL_STATE_RINGING
        } catch (_: Exception) {
            false
        }
    }

    fun resolveSimLabel(context: Context, subscriptionId: Int?): String? {
        if (subscriptionId == null || subscriptionId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            return null
        }
        val info = getActiveSubscriptions(context).firstOrNull { it.subscriptionId == subscriptionId }
            ?: return null
        val slotNumber = if (info.simSlotIndex >= 0) info.simSlotIndex + 1 else null
        val carrier = info.displayName?.toString()?.trim()?.takeIf { it.isNotBlank() }
        return when {
            slotNumber != null && carrier != null -> "SIM $slotNumber ($carrier)"
            slotNumber != null -> "SIM $slotNumber"
            carrier != null -> carrier
            else -> null
        }
    }

    /**
     * Resolves the 0-based SIM slot index (0 = SIM 1, 1 = SIM 2) for an incoming call.
     * Checks subscriptionId first, then active ringing SIM slot, then SIM/carrier label text.
     */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun resolveSimSlotIndex(
        context: Context,
        subscriptionId: Int?,
        simLabel: String?
    ): Int? {
        val subs = getActiveSubscriptions(context)
        if (subscriptionId != null && subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            subs.firstOrNull { it.subscriptionId == subscriptionId }
                ?.simSlotIndex
                ?.takeIf { it >= 0 }
                ?.let { return it }
        }

        // If subscriptionId wasn't in the broadcast, inspect which active SIM is ringing right now
        val appContext = context.applicationContext
        if (subs.isNotEmpty() &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            val baseTm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (baseTm != null) {
                for (sub in subs) {
                    try {
                        val subTm = baseTm.createForSubscriptionId(sub.subscriptionId)
                        val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            subTm.callStateForSubscription
                        } else {
                            subTm.callState
                        }
                        if (state == TelephonyManager.CALL_STATE_RINGING && sub.simSlotIndex >= 0) {
                            return sub.simSlotIndex
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }

        // Fallback: infer slot from label ("SIM 1", "SIM 2", or matching carrier name)
        val cleanLabel = simLabel?.trim().orEmpty()
        if (cleanLabel.contains("SIM 1", ignoreCase = true) || cleanLabel.equals("SIM1", ignoreCase = true)) {
            return 0
        }
        if (cleanLabel.contains("SIM 2", ignoreCase = true) || cleanLabel.equals("SIM2", ignoreCase = true)) {
            return 1
        }
        if (cleanLabel.isNotBlank()) {
            subs.firstOrNull { sub ->
                val display = sub.displayName?.toString()?.trim().orEmpty()
                val carrier = sub.carrierName?.toString()?.trim().orEmpty()
                (display.isNotBlank() && cleanLabel.contains(display, ignoreCase = true)) ||
                    (carrier.isNotBlank() && cleanLabel.contains(carrier, ignoreCase = true))
            }?.simSlotIndex?.takeIf { it >= 0 }?.let { return it }
        }

        return null
    }

    /**
     * Checks whether the phone currently has live internet connectivity (Wi-Fi or active mobile data).
     * Dual-SIM phones often suspend mobile data while a voice call is active on the non-data SIM.
     */
    @SuppressLint("MissingPermission")
    fun isInternetAvailable(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE)
                as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @Synchronized
    private fun registerPerSimCallbacksApi31(appContext: Context) {
        val baseTm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return
        val subs = getActiveSubscriptions(appContext)
        val currentIds = subs.map { it.subscriptionId }.toSet()

        if (currentIds.isEmpty()) return
        if (currentIds == lastKnownSubIds && activeCallbacks.size == currentIds.size) {
            return
        }

        // Unregister any removed subscriptions
        val staleIds = activeCallbacks.keys.filter { it !in currentIds }
        for (staleId in staleIds) {
            activeCallbacks.remove(staleId)?.let { (tm, cb) ->
                try {
                    tm.unregisterTelephonyCallback(cb as TelephonyCallback)
                } catch (_: Exception) {
                }
            }
        }

        for (sub in subs) {
            val subId = sub.subscriptionId
            if (activeCallbacks.containsKey(subId)) continue

            val slotNum = if (sub.simSlotIndex >= 0) sub.simSlotIndex + 1 else 1
            val carrier = sub.displayName?.toString()?.trim()?.takeIf { it.isNotBlank() }
            val simLabel = if (carrier != null) "SIM $slotNum ($carrier)" else "SIM $slotNum"

            try {
                val subTm = baseTm.createForSubscriptionId(subId)
                val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        Log.d(TAG, "Per-SIM callback [$simLabel, subId=$subId]: state=$state")
                        when (state) {
                            TelephonyManager.CALL_STATE_RINGING -> {
                                QuietRelayCallReceptionistCoordinator.onRealCallRinging(
                                    context = appContext,
                                    incomingNumber = null,
                                    callerDisplayName = null,
                                    subscriptionId = subId,
                                    simLabel = simLabel
                                )
                            }

                            TelephonyManager.CALL_STATE_OFFHOOK -> {
                                QuietRelayCallReceptionistCoordinator.onRealCallOffHook(
                                    context = appContext,
                                    subscriptionId = subId
                                )
                            }

                            TelephonyManager.CALL_STATE_IDLE -> {
                                QuietRelayCallReceptionistCoordinator.onRealCallIdle(
                                    context = appContext,
                                    subscriptionId = subId
                                )
                            }
                        }
                    }
                }
                subTm.registerTelephonyCallback(callbackExecutor, callback)
                activeCallbacks[subId] = subTm to callback
                Log.d(TAG, "Registered CallStateListener for $simLabel (subId=$subId)")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to register TelephonyCallback for $simLabel (subId=$subId)", e)
            }
        }

        lastKnownSubIds = currentIds
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @Synchronized
    private fun ensureSubscriptionsChangedListener(appContext: Context) {
        if (subscriptionsListener != null) return
        try {
            val subManager = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE)
                as? SubscriptionManager ?: return
            val listener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
                override fun onSubscriptionsChanged() {
                    registerPerSimCallbacksApi31(appContext)
                }
            }
            subManager.addOnSubscriptionsChangedListener(callbackExecutor, listener)
            subscriptionsListener = listener
        } catch (e: Exception) {
            Log.w(TAG, "Could not attach OnSubscriptionsChangedListener", e)
        }
    }
}
