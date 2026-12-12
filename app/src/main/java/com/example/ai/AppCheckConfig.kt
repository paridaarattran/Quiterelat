package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private val appCheckInstalled = AtomicBoolean(false)

private fun readStringResource(context: Context, name: String): String? {
    val pkgCandidates = listOf(context.packageName, "com.example").distinct()
    for (pkg in pkgCandidates) {
        val id = context.resources.getIdentifier(name, "string", pkg)
        if (id != 0) {
            val value = context.getString(id)
            if (value.isNotBlank()) return value
        }
    }
    return null
}

fun ensureFirebaseInitialized(context: Context): FirebaseApp? {
    val appContext = context.applicationContext ?: context
    FirebaseApp.getApps(appContext).firstOrNull()?.let { return it }

    // 1. Standard initialization from generated google-services.json resources
    FirebaseApp.initializeApp(appContext)?.let { return it }

    // 2. Fallback: explicitly build FirebaseOptions from generated string resources
    // in case StringResourceValueReader failed to resolve across namespace/applicationId
    val appId = readStringResource(appContext, "google_app_id")
    val apiKey = readStringResource(appContext, "google_api_key")
    val projectId = readStringResource(appContext, "project_id")
    if (!appId.isNullOrBlank() && !apiKey.isNullOrBlank()) {
        val builder = FirebaseOptions.Builder()
            .setApplicationId(appId)
            .setApiKey(apiKey)
        if (!projectId.isNullOrBlank()) {
            builder.setProjectId(projectId)
        }
        readStringResource(appContext, "gcm_defaultSenderId")?.let {
            builder.setGcmSenderId(it)
        }
        readStringResource(appContext, "google_storage_bucket")?.let {
            builder.setStorageBucket(it)
        }
        Log.d(TAG, "Initializing FirebaseApp explicitly from packaged string resources.")
        return FirebaseApp.initializeApp(appContext, builder.build())
    }

    Log.e(
        TAG,
        "FirebaseApp could not be initialized: google_app_id/google_api_key missing from APK resources. Ensure app/google-services.json is present during build."
    )
    return null
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val app = ensureFirebaseInitialized(context)
        if (app == null) {
            Log.e(TAG, "Skipping App Check setup because FirebaseApp is not initialized.")
            return
        }

        val appContext = context.applicationContext ?: context
        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = app.persistenceKey
                val prefs = appContext.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures the debug secret is persisted
                // before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else if (!appCheckInstalled.get()) {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            if (appCheckInstalled.compareAndSet(false, true)) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
        } else {
            if (!appCheckInstalled.compareAndSet(false, true)) {
                return
            }
            val siteKey = readStringResource(appContext, RECAPTCHA_SITE_KEY_RES)
            if (!siteKey.isNullOrBlank()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else {
                appCheckInstalled.set(false)
                Log.e(TAG, "recaptcha_site_key string resource not found or blank.")
            }
        }
    } catch (e: Exception) {
        appCheckInstalled.set(false)
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
