package com.example.firebase

import android.util.Log
import com.example.data.preferences.BrowserPreferences
import com.example.notifications.ForegroundNotificationBus
import com.example.notifications.ForegroundNotificationDecision
import com.example.notifications.NotificationChannelManager
import com.example.notifications.NotificationRepository
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Handles FCM registration token refreshes, foreground in-app notification banners,
 * and background data-message system tray display with user opt-in and permission enforcement.
 */
class AtlasMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.example.CrashReporter.install(applicationContext)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.i(TAG, "FCM registration token refreshed (length=${token.length})")
        val appContext = applicationContext
        val pendingPrefs = BrowserPreferences(appContext)
        val firebaseProvider = FirebaseClientProvider(appContext)
        val functionsGateway = FirebaseFunctionsGateway(firebaseProvider)
        val notificationRepo = NotificationRepository(
            preferencesStore = pendingPrefs,
            fcmGateway = com.example.notifications.FirebaseMessagingGateway(firebaseProvider),
            backendGateway = com.example.notifications.FirebaseNotificationBackendGateway(functionsGateway)
        )
        val permissionGranted = NotificationChannelManager.readPermissionState(appContext).canReceiveSystemNotifications
        serviceScope.launch {
            notificationRepo.handleNewToken(token, permissionGranted = permissionGranted)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val appContext = applicationContext
        val prefs = BrowserPreferences(appContext)
        val firebaseProvider = FirebaseClientProvider(appContext)
        val functionsGateway = FirebaseFunctionsGateway(firebaseProvider)
        val notificationRepo = NotificationRepository(
            preferencesStore = prefs,
            fcmGateway = com.example.notifications.FirebaseMessagingGateway(firebaseProvider),
            backendGateway = com.example.notifications.FirebaseNotificationBackendGateway(functionsGateway)
        )

        serviceScope.launch {
            val decision = notificationRepo.evaluateAndRecordIncomingMessage(
                data = message.data,
                fallbackTitle = message.notification?.title,
                fallbackBody = message.notification?.body,
                fallbackImageUrl = message.notification?.imageUrl?.toString()
            )
            when (decision) {
                is ForegroundNotificationDecision.Suppress -> {
                    Log.i(TAG, "FCM notification suppressed: ${decision.reason}")
                }
                is ForegroundNotificationDecision.Deliver -> {
                    if (ForegroundNotificationBus.isAppInForeground()) {
                        ForegroundNotificationBus.emitForegroundNotification(decision.payload)
                    } else {
                        NotificationChannelManager.showNotification(appContext, decision.payload)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "AtlasMessagingService"
    }
}
