package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Firestore document schema for Admin-published Discover articles/portals.
 * Collection path: discover_posts/{postId}
 */
@Keep
@IgnoreExtraProperties
data class DiscoverPostRemote(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val thumbnailUrl: String? = null,
    val destinationUrl: String = "",
    val categoryId: String = "",
    val categoryLabel: String = "",
    val sourceName: String = "",
    val readTimeLabel: String = "Web",
    val published: Boolean = false,
    val featured: Boolean = false,
    val trending: Boolean = false,
    val recommendedWebsite: Boolean = false,
    val sponsored: Boolean = false,
    val sortOrder: Long = 0L,
    val startsAt: Timestamp? = null,
    val expiresAt: Timestamp? = null,
    val countries: List<String> = emptyList(),
    @ServerTimestamp val publishedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Firestore document schema for Admin-managed Discover categories.
 * Collection path: discover_categories/{categoryId}
 */
@Keep
@IgnoreExtraProperties
data class DiscoverCategoryRemote(
    @DocumentId val id: String = "",
    val label: String = "",
    val sortOrder: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Firestore document schema for remotely managed Quick Access shortcuts.
 * Collection path: website_shortcuts/{shortcutId}
 */
@Keep
@IgnoreExtraProperties
data class RemoteShortcutModel(
    @DocumentId val id: String = "",
    val name: String = "",
    val destinationUrl: String = "",
    val iconUrl: String? = null,
    val displayOrder: Long = 0L,
    val active: Boolean = true,
    val accentColorHex: Long = 0xFF2563EB,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Firestore document schema reserved for backend-managed Smart Links.
 * Collection path: smart_links/{linkId} (backend / Cloud Functions access only; never writable by users).
 */
@Keep
@IgnoreExtraProperties
data class SmartLinkRemote(
    @DocumentId val id: String = "",
    val slug: String = "",
    val title: String = "",
    val destinationUrl: String = "",
    val campaignId: String? = null,
    val active: Boolean = false,
    val showAd: Boolean = false,
    val fallbackUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Firestore document schema for public remote browser flags & configuration.
 * Document path: app_config/public
 */
@Keep
@IgnoreExtraProperties
data class RemoteAppConfig(
    @DocumentId val id: String = "public",
    val discoverEnabled: Boolean = true,
    val shortcutsSyncEnabled: Boolean = true,
    val managedShortcutsOnly: Boolean = false,
    val featuredSectionEnabled: Boolean = true,
    val homeDiscoverPreviewEnabled: Boolean = true,
    val maxHomeShortcuts: Long = 8L,
    val defaultSearchEngine: String = "GOOGLE",
    val maintenanceMode: Boolean = false,
    val minSupportedVersionCode: Long = 1L,
    val announcementBanner: String? = null,
    val contentRevision: Long = 0L,
    val adsEnabled: Boolean = true,
    val bannerEnabled: Boolean = true,
    val interstitialEnabled: Boolean = true,
    val rewardedEnabled: Boolean = true,
    val homeBannerEnabled: Boolean = false,
    val discoverBannerEnabled: Boolean = false,
    val interstitialFrequency: Long = 3L,
    val minimumInterstitialInterval: Long = 60L,
    val sponsoredTapInterstitialEnabled: Boolean = true,
    val aiModeEnabled: Boolean = false,
    val aiModeUrl: String? = null,
    val showContinueSection: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Firestore document schema for authenticated app user profile & sync preferences.
 * Document path: users/{uid}
 */
@Keep
@IgnoreExtraProperties
data class UserProfileRemote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    val preferredTheme: String = "SYSTEM",
    val preferredSearchEngine: String = "GOOGLE",
    val role: String = "USER",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Firestore document schema reserved for backend-aggregated campaign analytics.
 * Collection path: campaign_analytics/{campaignId} (read/write restricted to Admin & Cloud Functions).
 */
@Keep
@IgnoreExtraProperties
data class CampaignAnalyticsSummaryRemote(
    @DocumentId val id: String = "",
    val campaignId: String = "",
    val totalClicks: Long = 0L,
    val uniqueUsers: Long = 0L,
    val lastClickAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
