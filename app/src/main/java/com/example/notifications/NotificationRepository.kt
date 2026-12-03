package com.example.notifications

import com.example.firebase.FirebaseClientProvider
import com.example.firebase.FirebaseFunctionsGateway
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

interface NotificationPreferencesStore {
    val notificationPreferencesFlow: Flow<NotificationPreferences>
    suspend fun getNotificationPreferencesOnce(): NotificationPreferences
    suspend fun setGeneralNotificationsEnabled(enabled: Boolean)
    suspend fun setDiscoverNotificationsEnabled(enabled: Boolean)
    suspend fun setPromotionalNotificationsEnabled(enabled: Boolean)
    suspend fun getLastSyncedFcmTokenHash(): String?
    suspend fun setLastSyncedFcmTokenHash(tokenHash: String)
    suspend fun getRecentNotificationIds(): Set<String>
    suspend fun markNotificationIdSeen(notificationId: String)
    suspend fun getOrCreateInstallNonce(): String
}

interface FcmGateway {
    val isAvailable: Boolean
    suspend fun fetchToken(): String?
    suspend fun subscribeToTopic(topic: String): Boolean
    suspend fun unsubscribeFromTopic(topic: String): Boolean
}

class FirebaseMessagingGateway(
    private val firebaseProvider: FirebaseClientProvider
) : FcmGateway {

    override val isAvailable: Boolean
        get() = firebaseProvider.firebaseApp != null

    override suspend fun fetchToken(): String? {
        if (!isAvailable) return null
        return try {
            FirebaseMessaging.getInstance().token.await()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun subscribeToTopic(topic: String): Boolean {
        if (!isAvailable) return false
        return try {
            FirebaseMessaging.getInstance().subscribeToTopic(topic).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun unsubscribeFromTopic(topic: String): Boolean {
        if (!isAvailable) return false
        return try {
            FirebaseMessaging.getInstance().unsubscribeFromTopic(topic).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}

interface NotificationBackendGateway {
    val isAvailable: Boolean
    suspend fun registerTokenHash(
        token: String,
        installNonce: String,
        topics: List<String>
    ): Boolean

    suspend fun trackNotificationOpen(
        notificationId: String?,
        campaignId: String?,
        smartLinkId: String?,
        eventToken: String
    ): Boolean
}

class FirebaseNotificationBackendGateway(
    private val functionsGateway: FirebaseFunctionsGateway
) : NotificationBackendGateway {

    override val isAvailable: Boolean
        get() = functionsGateway.isAvailable

    override suspend fun registerTokenHash(
        token: String,
        installNonce: String,
        topics: List<String>
    ): Boolean {
        if (!isAvailable || token.isBlank()) return false
        val result = functionsGateway.callFunction(
            functionName = FUNCTION_REGISTER_FCM_TOKEN,
            payload = mapOf(
                "token" to token.trim(),
                "installNonce" to installNonce.take(64),
                "topics" to topics
            )
        )
        return result.isSuccess
    }

    override suspend fun trackNotificationOpen(
        notificationId: String?,
        campaignId: String?,
        smartLinkId: String?,
        eventToken: String
    ): Boolean {
        if (!isAvailable || (notificationId.isNullOrBlank() && campaignId.isNullOrBlank())) {
            return false
        }
        val result = functionsGateway.callFunction(
            functionName = FUNCTION_TRACK_NOTIFICATION_EVENT,
            payload = mapOf(
                "notificationId" to notificationId,
                "campaignId" to campaignId,
                "smartLinkId" to smartLinkId,
                "eventType" to "open",
                "eventToken" to eventToken.take(96)
            )
        )
        return result.isSuccess
    }

    private companion object {
        const val FUNCTION_REGISTER_FCM_TOKEN = "registerFcmDeviceToken"
        const val FUNCTION_TRACK_NOTIFICATION_EVENT = "trackNotificationEvent"
    }
}

/**
 * Coordinates foreground/background FCM delivery, opt-in topic subscriptions,
 * hashed token refresh, and deduplicated open analytics without leaking device tokens.
 */
object ForegroundNotificationBus {
    private val foregroundFlag = AtomicBoolean(false)
    private val _foregroundEvents = MutableSharedFlow<IncomingNotificationPayload>(extraBufferCapacity = 8)
    val foregroundEvents: SharedFlow<IncomingNotificationPayload> = _foregroundEvents.asSharedFlow()

    fun setAppInForeground(inForeground: Boolean) {
        foregroundFlag.set(inForeground)
    }

    fun isAppInForeground(): Boolean = foregroundFlag.get()

    fun emitForegroundNotification(payload: IncomingNotificationPayload) {
        _foregroundEvents.tryEmit(payload)
    }
}

class NotificationRepository(
    private val preferencesStore: NotificationPreferencesStore,
    private val fcmGateway: FcmGateway,
    private val backendGateway: NotificationBackendGateway
) {
    val notificationPreferences: Flow<NotificationPreferences> = preferencesStore.notificationPreferencesFlow

    suspend fun getPreferencesOnce(): NotificationPreferences =
        preferencesStore.getNotificationPreferencesOnce()

    suspend fun syncTopicSubscriptions(permissionGranted: Boolean): Map<NotificationTopic, Boolean> {
        val prefs = preferencesStore.getNotificationPreferencesOnce()
        val desired = prefs.desiredTopicSubscriptions(permissionGranted)
        if (!fcmGateway.isAvailable) {
            return desired
        }
        desired.forEach { (topic, shouldSubscribe) ->
            if (shouldSubscribe) {
                fcmGateway.subscribeToTopic(topic.topicName)
            } else {
                fcmGateway.unsubscribeFromTopic(topic.topicName)
            }
        }
        return desired
    }

    suspend fun refreshTokenIfPermitted(permissionGranted: Boolean): Boolean {
        if (!permissionGranted || !fcmGateway.isAvailable) {
            return false
        }
        val token = fcmGateway.fetchToken() ?: return false
        return handleNewToken(token, permissionGranted = true)
    }

    suspend fun handleNewToken(token: String, permissionGranted: Boolean = true): Boolean {
        val clean = token.trim()
        if (clean.isEmpty()) return false

        val tokenHash = sha256Hex(clean)
        val previousHash = preferencesStore.getLastSyncedFcmTokenHash()
        val desiredTopics = syncTopicSubscriptions(permissionGranted)
            .filterValues { it }
            .keys
            .map { it.topicName }

        if (previousHash == tokenHash) {
            return true
        }
        if (!backendGateway.isAvailable) {
            return false
        }
        val nonce = preferencesStore.getOrCreateInstallNonce()
        val synced = backendGateway.registerTokenHash(
            token = clean,
            installNonce = nonce,
            topics = desiredTopics
        )
        if (synced) {
            preferencesStore.setLastSyncedFcmTokenHash(tokenHash)
        }
        return synced
    }

    suspend fun evaluateAndRecordIncomingMessage(
        data: Map<String, String>,
        fallbackTitle: String? = null,
        fallbackBody: String? = null,
        fallbackImageUrl: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): ForegroundNotificationDecision {
        val prefs = preferencesStore.getNotificationPreferencesOnce()
        val recentIds = preferencesStore.getRecentNotificationIds()
        val decision = NotificationPayloadParser.evaluateIncomingDelivery(
            data = data,
            preferences = prefs,
            recentNotificationIds = recentIds,
            fallbackTitle = fallbackTitle,
            fallbackBody = fallbackBody,
            fallbackImageUrl = fallbackImageUrl,
            nowMillis = nowMillis
        )
        if (decision is ForegroundNotificationDecision.Deliver) {
            preferencesStore.markNotificationIdSeen(decision.payload.notificationId)
        }
        return decision
    }

    suspend fun recordNotificationOpened(
        notificationId: String?,
        campaignId: String?,
        smartLinkId: String?
    ): Boolean {
        if (notificationId.isNullOrBlank() && campaignId.isNullOrBlank()) return false
        val nonce = preferencesStore.getOrCreateInstallNonce()
        val keyPart = notificationId ?: campaignId.orEmpty()
        return backendGateway.trackNotificationOpen(
            notificationId = notificationId,
            campaignId = campaignId,
            smartLinkId = smartLinkId,
            eventToken = "${nonce}_open_${keyPart}"
        )
    }

    companion object {
        fun sha256Hex(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
