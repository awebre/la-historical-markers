package com.austinwebre.lahistoricalmarkers.android

import android.app.Application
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

    val appContainer: AppContainer by lazy {
        val config = AppConfig(
            apiUrl = BuildConfig.API_URL,
            photosUrl = BuildConfig.PHOTOS_URL,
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
}
