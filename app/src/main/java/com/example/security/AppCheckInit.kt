package com.example.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

object AppCheckStatus {
    @Volatile
    var providerInstalled: Boolean = false
        internal set

    @Volatile
    var diagnosticHint: String? = null
        internal set
}

private val installLock = Any()

fun configureAppCheck(context: Context, intent: Intent?) {
    synchronized(installLock) {
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }

            if (BuildConfig.DEBUG) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
                if (!debugToken.isNullOrEmpty()) {
                    // Synchronous commit required before DebugAppCheckProviderFactory initializes.
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, debugToken)
                        .commit()
                    AppCheckStatus.diagnosticHint = null
                    Log.d(TAG, "App Check debug secret configured successfully.")
                } else {
                    val hasSavedSecret = !prefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()
                    AppCheckStatus.diagnosticHint = if (hasSavedSecret) {
                        null
                    } else {
                        "no App Check debug token in launch intent"
                    }
                    Log.w(TAG, "No debug token found in Intent extra (savedSecret=$hasSavedSecret).")
                }

                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckStatus.providerInstalled = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            } else {
                installReleaseProvider(context)
            }
        } catch (e: Exception) {
            AppCheckStatus.diagnosticHint = "App Check init error (${e.javaClass.simpleName})"
            Log.e(TAG, "Failed to initialize Firebase App Check", e)
        }
    }
}

/**
 * Ensures App Check has a provider factory when a background JobService starts in a fresh
 * process where MainActivity.onCreate() has not run. Never overwrites a stored debug secret
 * and must not be called from Application.onCreate().
 */
fun ensureAppCheckProviderInstalled(context: Context) {
    if (AppCheckStatus.providerInstalled) return
    synchronized(installLock) {
        if (AppCheckStatus.providerInstalled) return
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            if (BuildConfig.DEBUG) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                val hasSavedSecret = !prefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()
                AppCheckStatus.diagnosticHint = if (hasSavedSecret) {
                    null
                } else {
                    "no saved App Check debug token for background sync"
                }
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckStatus.providerInstalled = true
                Log.d(TAG, "Background DebugAppCheckProviderFactory installed (savedSecret=$hasSavedSecret).")
            } else {
                installReleaseProvider(context)
            }
        } catch (e: Exception) {
            AppCheckStatus.diagnosticHint = "App Check bg init error (${e.javaClass.simpleName})"
            Log.e(TAG, "Failed to ensure background Firebase App Check", e)
        }
    }
}

private fun installReleaseProvider(context: Context) {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId != 0) {
        val siteKey = context.getString(resId)
        if (siteKey.isNotBlank()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
            )
            AppCheckStatus.providerInstalled = true
            AppCheckStatus.diagnosticHint = null
            Log.d(TAG, "RecaptchaEnterpriseAppCheckProviderFactory installed.")
        } else {
            AppCheckStatus.diagnosticHint = "recaptcha_site_key is blank in release build"
            Log.e(TAG, "recaptcha_site_key resource string is blank.")
        }
    } else {
        AppCheckStatus.diagnosticHint = "recaptcha_site_key missing in release build"
        Log.e(TAG, "recaptcha_site_key string resource not found in package.")
    }
}
