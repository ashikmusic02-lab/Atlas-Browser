package com.example.notifications

import com.example.browser.UrlClassifier
import com.example.smartlink.SmartLinkParser

/**
 * Pure Kotlin validation and routing parser for Firebase Cloud Messaging payloads
 * and launcher Intent extras. Safe for JVM unit tests and background FCM execution.
 */
object NotificationPayloadParser {

    const val EXTRA_IS_NOTIFICATION_TAP = "com.example.notifications.EXTRA_IS_TAP"
    const val EXTRA_NOTIFICATION_ID = "notificationId"
    const val EXTRA_CAMPAIGN_ID = "campaignId"
    const val EXTRA_NOTIFICATION_TYPE = "notificationType"
    const val EXTRA_TARGET_TOPIC = "targetTopic"
    const val EXTRA_TITLE = "title"
    const val EXTRA_MESSAGE = "message"
    const val EXTRA_IMAGE_URL = "imageUrl"
    const val EXTRA_DESTINATION_URL = "destinationUrl"
    const val EXTRA_SMART_LINK_ID = "smartLinkId"
    const val EXTRA_CREATED_AT_MS = "createdAtMillis"
    const val EXTRA_SCHEDULED_AT_MS = "scheduledAtMillis"
    const val EXTRA_ACTIVE = "active"
    const val EXTRA_EXPIRES_AT_MS = "expiresAtMillis"
    const val EXTRA_TAP_NONCE = "com.example.notifications.EXTRA_TAP_NONCE"

    private val idPattern = Regex("^[A-Za-z0-9_-]{1,128}$")

    fun parseIncomingPayload(
        data: Map<String, String>,
        fallbackTitle: String? = null,
        fallbackBody: String? = null,
        fallbackImageUrl: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): IncomingNotificationPayload? {
        val rawActive = data[EXTRA_ACTIVE]?.trim()?.lowercase()
        if (rawActive == "false" || rawActive == "0") {
            return null
        }

        val expiresAtMillis = data[EXTRA_EXPIRES_AT_MS]?.trim()?.toLongOrNull()
        if (expiresAtMillis != null && expiresAtMillis > 0L && expiresAtMillis <= nowMillis) {
            return null
        }

        val rawType = data[EXTRA_NOTIFICATION_TYPE] ?: data["type"]
        if (!rawType.isNullOrBlank() && !NotificationType.isKnownWireValue(rawType)) {
            return null
        }
        val type = NotificationType.fromWire(rawType)
        val topic = NotificationTopic.fromWire(data[EXTRA_TARGET_TOPIC] ?: data["topic"]) ?: type.defaultTopic

        val title = (data[EXTRA_TITLE] ?: fallbackTitle).orEmpty().trim()
        val message = (data[EXTRA_MESSAGE] ?: data["body"] ?: fallbackBody).orEmpty().trim()
        if (title.isEmpty() || message.isEmpty() || title.length > 160 || message.length > 1000) {
            return null
        }
        if (containsUnsafeScript(title) || containsUnsafeScript(message)) {
            return null
        }

        val rawDestination = data[EXTRA_DESTINATION_URL]?.trim().orEmpty()
        if (rawDestination.isNotEmpty() && !UrlClassifier.isValidExternalHttpUrl(rawDestination)) {
            return null
        }

        val rawSmartLinkId = data[EXTRA_SMART_LINK_ID]?.trim().orEmpty()
        if (rawSmartLinkId.isNotEmpty() && !SmartLinkParser.isValidLinkId(rawSmartLinkId)) {
            return null
        }

        val safeImageUrl = (data[EXTRA_IMAGE_URL] ?: fallbackImageUrl)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && UrlClassifier.isValidExternalHttpUrl(it) }

        val rawNotificationId = data[EXTRA_NOTIFICATION_ID]?.trim()
        val notificationId = rawNotificationId?.takeIf { idPattern.matches(it) }
            ?: "fcm_${title.hashCode()}_${nowMillis / 60_000L}"

        val campaignId = data[EXTRA_CAMPAIGN_ID]?.trim()?.takeIf { idPattern.matches(it) }

        return IncomingNotificationPayload(
            notificationId = notificationId,
            campaignId = campaignId,
            title = title,
            message = message,
            imageUrl = safeImageUrl,
            type = type,
            topic = topic,
            destinationUrl = rawDestination.ifEmpty { null },
            smartLinkId = rawSmartLinkId.ifEmpty { null },
            createdAtMillis = data[EXTRA_CREATED_AT_MS]?.trim()?.toLongOrNull(),
            scheduledAtMillis = data[EXTRA_SCHEDULED_AT_MS]?.trim()?.toLongOrNull(),
            active = true
        )
    }

    fun evaluateIncomingDelivery(
        data: Map<String, String>,
        preferences: NotificationPreferences,
        recentNotificationIds: Set<String>,
        fallbackTitle: String? = null,
        fallbackBody: String? = null,
        fallbackImageUrl: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): ForegroundNotificationDecision {
        val payload = parseIncomingPayload(
            data = data,
            fallbackTitle = fallbackTitle,
            fallbackBody = fallbackBody,
            fallbackImageUrl = fallbackImageUrl,
            nowMillis = nowMillis
        ) ?: return ForegroundNotificationDecision.Suppress("Invalid, expired, or inactive notification payload.")

        if (!preferences.allows(payload.type, payload.topic)) {
            return ForegroundNotificationDecision.Suppress("User opted out of ${payload.topic.topicName} notifications.")
        }

        if (payload.notificationId in recentNotificationIds) {
            return ForegroundNotificationDecision.Suppress("Duplicate notification ignored (${payload.notificationId}).")
        }

        return ForegroundNotificationDecision.Deliver(payload)
    }

    fun resolveTapTarget(
        data: Map<String, String>,
        nowMillis: Long = System.currentTimeMillis()
    ): NotificationTapTarget {
        val rawActive = data[EXTRA_ACTIVE]?.trim()?.lowercase()
        val notificationId = data[EXTRA_NOTIFICATION_ID]?.trim()?.takeIf { idPattern.matches(it) }
        val campaignId = data[EXTRA_CAMPAIGN_ID]?.trim()?.takeIf { idPattern.matches(it) }

        if (rawActive == "false" || rawActive == "0") {
            return NotificationTapTarget.InvalidOrInactive(
                reason = "This notification campaign is no longer active.",
                notificationId = notificationId
            )
        }

        val expiresAtMillis = data[EXTRA_EXPIRES_AT_MS]?.trim()?.toLongOrNull()
        if (expiresAtMillis != null && expiresAtMillis > 0L && expiresAtMillis <= nowMillis) {
            return NotificationTapTarget.InvalidOrInactive(
                reason = "This notification has expired and is no longer available.",
                notificationId = notificationId
            )
        }

        val rawSmartLinkId = data[EXTRA_SMART_LINK_ID]?.trim().orEmpty()
        if (rawSmartLinkId.isNotEmpty()) {
            return if (SmartLinkParser.isValidLinkId(rawSmartLinkId)) {
                NotificationTapTarget.OpenSmartLink(
                    smartLinkId = rawSmartLinkId,
                    notificationId = notificationId,
                    campaignId = campaignId
                )
            } else {
                NotificationTapTarget.InvalidOrInactive(
                    reason = "That notification contains an invalid Smart Link.",
                    notificationId = notificationId
                )
            }
        }

        val rawDestination = data[EXTRA_DESTINATION_URL]?.trim().orEmpty()
        if (rawDestination.isNotEmpty()) {
            return if (UrlClassifier.isValidExternalHttpUrl(rawDestination)) {
                NotificationTapTarget.OpenDestinationUrl(
                    url = rawDestination,
                    titleHint = data[EXTRA_TITLE]?.trim()?.takeIf { it.isNotEmpty() },
                    notificationId = notificationId,
                    campaignId = campaignId
                )
            } else {
                NotificationTapTarget.InvalidOrInactive(
                    reason = "Blocked an unsafe or invalid notification link.",
                    notificationId = notificationId
                )
            }
        }

        val type = NotificationType.fromWire(data[EXTRA_NOTIFICATION_TYPE] ?: data["type"])
        return if (type == NotificationType.NEW_DISCOVER_POST || type == NotificationType.FEATURED_CONTENT) {
            NotificationTapTarget.OpenDiscoverFeed(
                notificationId = notificationId,
                campaignId = campaignId
            )
        } else {
            NotificationTapTarget.InvalidOrInactive(
                reason = "This notification does not include a valid destination.",
                notificationId = notificationId
            )
        }
    }

    fun hasNotificationTapMarkers(data: Map<String, String>, explicitTapFlag: Boolean): Boolean {
        if (explicitTapFlag) return true
        return data.containsKey(EXTRA_NOTIFICATION_ID) ||
            data.containsKey(EXTRA_SMART_LINK_ID) ||
            data.containsKey(EXTRA_DESTINATION_URL) ||
            data.containsKey(EXTRA_NOTIFICATION_TYPE) ||
            data.containsKey("google.message_id")
    }

    private fun containsUnsafeScript(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("<script") || lower.contains("javascript:") || lower.contains("vbscript:")
    }
}
