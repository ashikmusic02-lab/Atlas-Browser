package com.example.notifications

enum class NotificationPreferenceGroup {
    GENERAL,
    DISCOVER,
    PROMOTIONS
}

enum class NotificationTopic(
    val topicName: String,
    val title: String,
    val defaultOptIn: Boolean
) {
    GENERAL(
        topicName = "general",
        title = "General Updates & Features",
        defaultOptIn = true
    ),
    DISCOVER(
        topicName = "discover",
        title = "Discover Posts & Featured Picks",
        defaultOptIn = true
    ),
    ANNOUNCEMENTS(
        topicName = "announcements",
        title = "Important Service Announcements",
        defaultOptIn = true
    ),
    PROMOTIONS(
        topicName = "promotions",
        title = "Promotional & Smart Link Campaigns",
        defaultOptIn = false
    );

    companion object {
        fun fromWire(raw: String?): NotificationTopic? {
            val clean = raw?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.topicName == clean }
        }
    }
}

enum class NotificationType(
    val wireValue: String,
    val channelId: String,
    val preferenceGroup: NotificationPreferenceGroup,
    val defaultTopic: NotificationTopic
) {
    GENERAL_ANNOUNCEMENT(
        wireValue = "general_announcement",
        channelId = "atlas_general",
        preferenceGroup = NotificationPreferenceGroup.GENERAL,
        defaultTopic = NotificationTopic.GENERAL
    ),
    NEW_DISCOVER_POST(
        wireValue = "new_discover_post",
        channelId = "atlas_discover",
        preferenceGroup = NotificationPreferenceGroup.DISCOVER,
        defaultTopic = NotificationTopic.DISCOVER
    ),
    FEATURED_CONTENT(
        wireValue = "featured_content",
        channelId = "atlas_discover",
        preferenceGroup = NotificationPreferenceGroup.DISCOVER,
        defaultTopic = NotificationTopic.DISCOVER
    ),
    NEW_BROWSER_FEATURE(
        wireValue = "new_browser_feature",
        channelId = "atlas_general",
        preferenceGroup = NotificationPreferenceGroup.GENERAL,
        defaultTopic = NotificationTopic.GENERAL
    ),
    IMPORTANT_SERVICE(
        wireValue = "important_service",
        channelId = "atlas_announcements",
        preferenceGroup = NotificationPreferenceGroup.GENERAL,
        defaultTopic = NotificationTopic.ANNOUNCEMENTS
    ),
    SMART_LINK_CAMPAIGN(
        wireValue = "smart_link_campaign",
        channelId = "atlas_promotions",
        preferenceGroup = NotificationPreferenceGroup.PROMOTIONS,
        defaultTopic = NotificationTopic.PROMOTIONS
    );

    companion object {
        const val CHANNEL_GENERAL = "atlas_general"
        const val CHANNEL_DISCOVER = "atlas_discover"
        const val CHANNEL_ANNOUNCEMENTS = "atlas_announcements"
        const val CHANNEL_PROMOTIONS = "atlas_promotions"

        fun fromWire(raw: String?): NotificationType {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == normalized } ?: GENERAL_ANNOUNCEMENT
        }

        fun isKnownWireValue(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val normalized = raw.trim().lowercase()
            return entries.any { it.wireValue == normalized }
        }
    }
}

data class NotificationPreferences(
    val generalEnabled: Boolean = true,
    val discoverEnabled: Boolean = true,
    val promotionsEnabled: Boolean = false
) {
    fun allows(type: NotificationType, explicitTopic: NotificationTopic? = null): Boolean {
        val topicAllowed = when (explicitTopic) {
            NotificationTopic.GENERAL, NotificationTopic.ANNOUNCEMENTS -> generalEnabled
            NotificationTopic.DISCOVER -> discoverEnabled
            NotificationTopic.PROMOTIONS -> promotionsEnabled
            null -> true
        }
        val groupAllowed = when (type.preferenceGroup) {
            NotificationPreferenceGroup.GENERAL -> generalEnabled
            NotificationPreferenceGroup.DISCOVER -> discoverEnabled
            NotificationPreferenceGroup.PROMOTIONS -> promotionsEnabled
        }
        return topicAllowed && groupAllowed
    }

    fun desiredTopicSubscriptions(permissionGranted: Boolean): Map<NotificationTopic, Boolean> {
        if (!permissionGranted) {
            return NotificationTopic.entries.associateWith { false }
        }
        return mapOf(
            NotificationTopic.GENERAL to generalEnabled,
            NotificationTopic.ANNOUNCEMENTS to generalEnabled,
            NotificationTopic.DISCOVER to discoverEnabled,
            NotificationTopic.PROMOTIONS to promotionsEnabled
        )
    }
}

data class IncomingNotificationPayload(
    val notificationId: String,
    val campaignId: String?,
    val title: String,
    val message: String,
    val imageUrl: String?,
    val type: NotificationType,
    val topic: NotificationTopic,
    val destinationUrl: String?,
    val smartLinkId: String?,
    val createdAtMillis: Long?,
    val scheduledAtMillis: Long?,
    val active: Boolean
)

sealed interface NotificationTapTarget {
    data class OpenSmartLink(
        val smartLinkId: String,
        val notificationId: String?,
        val campaignId: String?
    ) : NotificationTapTarget

    data class OpenDestinationUrl(
        val url: String,
        val titleHint: String?,
        val notificationId: String?,
        val campaignId: String?
    ) : NotificationTapTarget

    data class OpenDiscoverFeed(
        val notificationId: String?,
        val campaignId: String?
    ) : NotificationTapTarget

    data class InvalidOrInactive(
        val reason: String,
        val notificationId: String?
    ) : NotificationTapTarget
}

sealed interface ForegroundNotificationDecision {
    data class Deliver(val payload: IncomingNotificationPayload) : ForegroundNotificationDecision
    data class Suppress(val reason: String) : ForegroundNotificationDecision
}

data class NotificationPermissionState(
    val osPermissionGranted: Boolean = true,
    val notificationsEnabledInSystem: Boolean = true,
    val canAskPermissionDirectly: Boolean = false
) {
    val canReceiveSystemNotifications: Boolean
        get() = osPermissionGranted && notificationsEnabledInSystem
}
