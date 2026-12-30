package com.austinwebre.lahistoricalmarkers.android.notifications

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
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.R
import com.austinwebre.lahistoricalmarkers.android.LahmApplication
import com.austinwebre.lahistoricalmarkers.android.MainActivity
import com.austinwebre.lahistoricalmarkers.model.RegisterPushTokenRequestDto
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class PushRoutePayload(
    val type: String,
    val markerId: Int?,
    val tab: String,
)

object PushNotificationManager {
    const val CHANNEL_ID = "moderation_alerts"
    private const val CHANNEL_NAME = "Moderation Alerts"
    private const val CHANNEL_DESCRIPTION = "New marker submissions, user reports, and feedback."

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = CHANNEL_DESCRIPTION
        }
        manager.createNotificationChannel(channel)
    }

    fun isFirebaseConfigured(context: Context): Boolean = runCatching {
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            true
        } else {
            FirebaseApp.initializeApp(context) != null
        }
    }.getOrDefault(false)

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun defaultDeviceLabel(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return when {
            model.isBlank() -> "Android Device"
            manufacturer.isBlank() || model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }
    }

    private fun isAnyEnabled(container: AppContainer): Boolean {
        val snapshot = container.authSession.currentSnapshot
        if (!snapshot.isSignedIn) return false
        val isModerator = snapshot.user?.isModerator == true || snapshot.user?.isAdmin == true
        val prefs = container.pushPreferencesRepository
        return (isModerator && prefs.currentEnabled) || prefs.currentSubmissionUpdatesEnabled
    }

    suspend fun syncIfEligible(context: Context, container: AppContainer) {
        if (!isAnyEnabled(container)) return
        if (!hasNotificationPermission(context) || !isFirebaseConfigured(context)) return

        runCatching { FirebaseMessaging.getInstance().isAutoInitEnabled = true }
        val token = fetchFcmToken() ?: return
        registerTokenWithBackend(container, token)
    }

    suspend fun setModeratorAlertsEnabled(
        context: Context,
        container: AppContainer,
        enabled: Boolean,
    ): String = updatePreferences(
        context = context,
        container = container,
        newModeratorEnabled = enabled,
        newSubmissionEnabled = container.pushPreferencesRepository.currentSubmissionUpdatesEnabled,
        enabledToast = "Moderation alerts enabled.",
        disabledToast = "Moderation alerts turned off.",
    )

    suspend fun setSubmissionUpdatesEnabled(
        context: Context,
        container: AppContainer,
        enabled: Boolean,
    ): String = updatePreferences(
        context = context,
        container = container,
        newModeratorEnabled = container.pushPreferencesRepository.currentEnabled,
        newSubmissionEnabled = enabled,
        enabledToast = "Submission update alerts enabled.",
        disabledToast = "Submission update alerts turned off.",
    )

    private suspend fun updatePreferences(
        context: Context,
        container: AppContainer,
        newModeratorEnabled: Boolean,
        newSubmissionEnabled: Boolean,
        enabledToast: String,
        disabledToast: String,
    ): String {
        val prefs = container.pushPreferencesRepository
        val snapshot = container.authSession.currentSnapshot
        val isModerator = snapshot.isSignedIn &&
            (snapshot.user?.isModerator == true || snapshot.user?.isAdmin == true)
        val wantsAny = (isModerator && newModeratorEnabled) || newSubmissionEnabled

        if (wantsAny) {
            if (!isFirebaseConfigured(context)) {
                prefs.setEnabled(false)
                prefs.setSubmissionUpdatesEnabled(false)
                return "Push notifications aren't configured in this build yet."
            }
            if (!hasNotificationPermission(context)) {
                prefs.setEnabled(false)
                prefs.setSubmissionUpdatesEnabled(false)
                return "Enable notifications for LAHM in Android Settings."
            }

            val turningOn = (newModeratorEnabled && !prefs.currentEnabled) ||
                (newSubmissionEnabled && !prefs.currentSubmissionUpdatesEnabled)
            ensureNotificationChannel(context)
            prefs.setEnabled(newModeratorEnabled)
            prefs.setSubmissionUpdatesEnabled(newSubmissionEnabled)
            runCatching { FirebaseMessaging.getInstance().isAutoInitEnabled = true }
            val token = fetchFcmToken()
            return if (!token.isNullOrBlank() && registerTokenWithBackend(container, token)) {
                if (turningOn) enabledToast else disabledToast
            } else {
                "Saved locally — will finish syncing shortly."
            }
        } else {
            val token = prefs.getLastRegisteredToken()
            if (!token.isNullOrBlank() && snapshot.isSignedIn) {
                runCatching { container.moderationApi.unregisterPushToken(token) }
            }
            clearLocalRegistration(container, context)
            return disabledToast
        }
    }

    suspend fun unregisterOnSignOut(container: AppContainer, context: Context? = null) {
        val token = container.pushPreferencesRepository.getLastRegisteredToken()
        if (!token.isNullOrBlank()) {
            runCatching { container.moderationApi.unregisterPushToken(token) }
        }
        clearLocalRegistration(container, context)
    }

    fun clearLocalRegistration(container: AppContainer, context: Context?) {
        if (context != null) {
            disableAndDeleteFcmToken(context)
        }
        container.pushPreferencesRepository.clearRegistration()
    }

    private fun disableAndDeleteFcmToken(context: Context) {
        if (!isFirebaseConfigured(context)) return
        runCatching {
            val messaging = FirebaseMessaging.getInstance()
            messaging.isAutoInitEnabled = false
            messaging.deleteToken()
        }
    }

    suspend fun registerTokenWithBackend(container: AppContainer, token: String): Boolean {
        val clean = token.trim()
        if (clean.isEmpty()) return false
        val snapshot = container.authSession.currentSnapshot
        val isModerator = snapshot.isSignedIn &&
            (snapshot.user?.isModerator == true || snapshot.user?.isAdmin == true)
        val prefs = container.pushPreferencesRepository
        val modAlerts = isModerator && prefs.currentEnabled
        val submissionAlerts = prefs.currentSubmissionUpdatesEnabled
        return runCatching {
            container.moderationApi.registerPushToken(
                RegisterPushTokenRequestDto(
                    token = clean,
                    platform = "android",
                    deviceLabel = defaultDeviceLabel(),
                    notifyPendingMarkers = modAlerts,
                    notifyReports = modAlerts,
                    notifyFeedback = modAlerts,
                    notifySubmissionUpdates = submissionAlerts,
                ),
            )
            prefs.setLastRegisteredToken(clean)
            true
        }.getOrDefault(false)
    }

    fun extractPushRoute(intent: Intent?): PushRoutePayload? {
        val extras = intent?.extras ?: return null
        val type = extras.getString("type")?.trim()?.lowercase().orEmpty()
        val tab = extras.getString("tab")?.trim()?.lowercase().orEmpty()
        val markerId = extras.getString("markerId")?.trim()?.toIntOrNull()
        if (type.isEmpty() && tab.isEmpty()) return null
        return PushRoutePayload(
            type = type,
            markerId = markerId,
            tab = tab.ifEmpty { "pending" },
        )
    }

    private suspend fun fetchFcmToken(): String? = suspendCancellableCoroutine { cont ->
        runCatching {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token ->
                    if (cont.isActive) cont.resume(token?.takeIf { it.isNotBlank() })
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }.onFailure {
            if (cont.isActive) cont.resume(null)
        }
    }
}

class LahmFirebaseMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = application as? LahmApplication ?: return
        val container = app.appContainer
        val snapshot = container.authSession.currentSnapshot
        val prefs = container.pushPreferencesRepository
        val isModerator = snapshot.isSignedIn &&
            (snapshot.user?.isModerator == true || snapshot.user?.isAdmin == true)
        if (!snapshot.isSignedIn || (!(isModerator && prefs.currentEnabled) && !prefs.currentSubmissionUpdatesEnabled)) return

        serviceScope.launch {
            PushNotificationManager.registerTokenWithBackend(container, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        if (!PushNotificationManager.hasNotificationPermission(this)) return

        PushNotificationManager.ensureNotificationChannel(this)

        val title = message.notification?.title
            ?: message.data["title"]
            ?: "LA Historical Markers"
        val body = message.notification?.body
            ?: message.data["body"]
            ?: "New moderation activity."

        val tapIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            message.data["type"]?.let { putExtra("type", it) }
            message.data["markerId"]?.let { putExtra("markerId", it) }
            message.data["tab"]?.let { putExtra("tab", it) }
        }

        val requestCode = (message.messageId?.hashCode() ?: System.currentTimeMillis().toInt())
        val pendingIntent = PendingIntent.getActivity(
            this,
            requestCode,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(this, PushNotificationManager.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(this).notify(requestCode, notification)
        }
    }
}
