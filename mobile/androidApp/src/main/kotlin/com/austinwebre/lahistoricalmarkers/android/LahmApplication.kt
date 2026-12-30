package com.austinwebre.lahistoricalmarkers.android

import android.app.Application
import android.content.Context
import android.content.Intent
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.BuildConfig
import com.austinwebre.lahistoricalmarkers.android.notifications.PushNotificationManager
import com.austinwebre.lahistoricalmarkers.android.storage.AndroidSecureTokenStorage
import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.storage.SharedPreferencesKeyValueStore

class LahmApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PushNotificationManager.ensureNotificationChannel(this)
    }

    /**
     * Debug-only endpoint override hook so automated E2E tests can point the app at an
     * isolated Aspire AppHost instance running on dynamic localhost ports via launch intent extras
     * (`adb shell am start -e LAHM_API_URL ... -e LAHM_PHOTOS_URL ...`).
     */
    fun applyDebugEndpointOverrides(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        val prefs = getSharedPreferences(DEBUG_OVERRIDES_PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        var changed = false
        if (intent.hasExtra(EXTRA_DEBUG_API_URL)) {
            val value = intent.getStringExtra(EXTRA_DEBUG_API_URL)?.trim().orEmpty()
            if (value.isEmpty()) editor.remove(EXTRA_DEBUG_API_URL) else editor.putString(EXTRA_DEBUG_API_URL, value)
            changed = true
        }
        if (intent.hasExtra(EXTRA_DEBUG_PHOTOS_URL)) {
            val value = intent.getStringExtra(EXTRA_DEBUG_PHOTOS_URL)?.trim().orEmpty()
            if (value.isEmpty()) editor.remove(EXTRA_DEBUG_PHOTOS_URL) else editor.putString(EXTRA_DEBUG_PHOTOS_URL, value)
            changed = true
        }
        if (changed) {
            editor.commit()
        }
    }

    val appContainer: AppContainer by lazy {
        var resolvedApiUrl = BuildConfig.API_URL
        var resolvedPhotosUrl = BuildConfig.PHOTOS_URL
        if (BuildConfig.DEBUG) {
            val prefs = getSharedPreferences(DEBUG_OVERRIDES_PREFS, Context.MODE_PRIVATE)
            prefs.getString(EXTRA_DEBUG_API_URL, null)?.takeIf { it.isNotBlank() }?.let {
                resolvedApiUrl = it
            }
            prefs.getString(EXTRA_DEBUG_PHOTOS_URL, null)?.takeIf { it.isNotBlank() }?.let {
                resolvedPhotosUrl = it
            }
        }
        val config = AppConfig(
            apiUrl = resolvedApiUrl,
            photosUrl = resolvedPhotosUrl,
            websiteUrl = BuildConfig.WEBSITE_URL,
            privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
            githubUrl = BuildConfig.GITHUB_URL,
        )
        AppContainer(
            config = config,
            store = SharedPreferencesKeyValueStore(applicationContext),
            secureStorage = AndroidSecureTokenStorage(applicationContext),
        )
    }

    companion object {
        private const val DEBUG_OVERRIDES_PREFS = "lahm_debug_endpoint_overrides"
        const val EXTRA_DEBUG_API_URL = "LAHM_API_URL"
        const val EXTRA_DEBUG_PHOTOS_URL = "LAHM_PHOTOS_URL"
    }
}
