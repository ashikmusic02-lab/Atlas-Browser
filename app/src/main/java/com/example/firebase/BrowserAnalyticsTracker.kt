package com.example.firebase

import android.os.Bundle

/**
 * Privacy-aware analytics helper wrapping FirebaseAnalytics.
 * Never logs events during Incognito sessions and safely no-ops when Firebase is not configured.
 */
class BrowserAnalyticsTracker(
    private val firebaseProvider: FirebaseClientProvider
) {
    fun logScreenView(screenName: String, isIncognito: Boolean) {
        if (isIncognito) return
        val analytics = firebaseProvider.analytics ?: return
        val params = Bundle().apply {
            putString("screen_name", screenName.take(40))
        }
        analytics.logEvent("atlas_screen_view", params)
    }

    fun logDiscoverCategorySelected(categoryId: String, isIncognito: Boolean) {
        if (isIncognito) return
        val analytics = firebaseProvider.analytics ?: return
        val params = Bundle().apply {
            putString("category_id", categoryId.take(40))
        }
        analytics.logEvent("discover_category_selected", params)
    }

    fun logDiscoverItemOpened(itemId: String, categoryId: String, isIncognito: Boolean) {
        if (isIncognito) return
        val analytics = firebaseProvider.analytics ?: return
        val params = Bundle().apply {
            putString("item_id", itemId.take(64))
            putString("category_id", categoryId.take(40))
        }
        analytics.logEvent("discover_item_opened", params)
    }

    fun logSmartLinkOpened(
        linkId: String,
        campaignName: String?,
        isDeferred: Boolean,
        isIncognito: Boolean
    ) {
        if (isIncognito) return
        val analytics = firebaseProvider.analytics ?: return
        val params = Bundle().apply {
            putString("smart_link_id", linkId.take(64))
            putString("resolution_mode", if (isDeferred) "deferred_install" else "app_link")
            campaignName?.take(64)?.let { putString("campaign_name", it) }
        }
        analytics.logEvent("smart_link_opened", params)
    }

    fun logNotificationOpened(
        notificationId: String?,
        campaignId: String?,
        notificationType: String?,
        isIncognito: Boolean
    ) {
        if (isIncognito) return
        val analytics = firebaseProvider.analytics ?: return
        val params = Bundle().apply {
            notificationId?.take(64)?.let { putString("notification_id", it) }
            campaignId?.take(64)?.let { putString("campaign_id", it) }
            notificationType?.take(40)?.let { putString("notification_type", it) }
        }
        analytics.logEvent("atlas_notification_opened", params)
    }
}
