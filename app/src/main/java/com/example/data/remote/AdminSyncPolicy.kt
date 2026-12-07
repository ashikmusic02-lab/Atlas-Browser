package com.example.data.remote

import com.example.browser.DisplayShortcut
import com.example.browser.UrlClassifier
import com.example.data.local.ShortcutEntity
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.DiscoverItem
import com.example.data.repository.DiscoverUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure Kotlin reconciliation, validation, and sanitization helpers shared between
 * Firestore repositories, [com.example.ui.BrowserViewModel], and JVM verification tests.
 */
object AdminSyncPolicy {

    fun sanitizeConfig(config: RemoteAppConfig): RemoteAppConfig {
        val safeBanner = config.announcementBanner
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.take(240)
        val safeAiModeUrl = sanitizeAiModeUrl(config.aiModeUrl)
        return config.copy(
            maxHomeShortcuts = config.maxHomeShortcuts.coerceIn(1L, 16L),
            announcementBanner = safeBanner,
            interstitialFrequency = config.interstitialFrequency.coerceAtLeast(1L),
            minimumInterstitialInterval = config.minimumInterstitialInterval.coerceAtLeast(0L),
            aiModeUrl = safeAiModeUrl
        )
    }

    fun sanitizeAiModeUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        return trimmed.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }
    }

    fun resolveAiModeUrl(config: RemoteAppConfig): String? {
        if (!config.aiModeEnabled) return null
        return sanitizeAiModeUrl(config.aiModeUrl)
    }

    fun resolveActiveAnnouncement(
        config: RemoteAppConfig,
        dismissedBanner: String?
    ): String? {
        val banner = config.announcementBanner?.trim()?.takeIf { it.isNotEmpty() }
        return if (banner != null && banner != dismissedBanner) banner else null
    }

    fun resolveDiscoverPreview(
        state: DiscoverUiState,
        config: RemoteAppConfig
    ): List<DiscoverItem> {
        if (!config.discoverEnabled || !config.homeDiscoverPreviewEnabled) {
            return emptyList()
        }
        return when (state) {
            is DiscoverUiState.Success -> {
                if (config.featuredSectionEnabled) {
                    state.allItems
                } else {
                    state.allItems.filterNot { it.isFeatured && !it.isTrending && !it.isRecommendedWebsite }
                }
            }
            else -> emptyList()
        }
    }

    fun validateAndSortShortcuts(rawShortcuts: List<RemoteShortcutModel>): List<RemoteShortcutModel> {
        return rawShortcuts
            .filter { model ->
                model.active &&
                    model.name.isNotBlank() &&
                    UrlClassifier.isValidExternalHttpUrl(model.destinationUrl)
            }
            .map { model ->
                val safeIconUrl = model.iconUrl
                    ?.trim()
                    ?.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }
                model.copy(
                    name = model.name.trim(),
                    destinationUrl = model.destinationUrl.trim(),
                    iconUrl = safeIconUrl
                )
            }
            .sortedBy { it.displayOrder }
    }

    fun resolveDisplayShortcuts(
        localList: List<ShortcutEntity>,
        remoteList: List<RemoteShortcutModel>,
        config: RemoteAppConfig
    ): List<DisplayShortcut> {
        val limit = config.maxHomeShortcuts.toInt().coerceIn(1, 16)
        val localMapped = localList.map { entity ->
            DisplayShortcut(
                key = "local_${entity.id}",
                localId = entity.id,
                title = entity.title,
                url = entity.url,
                iconUrl = null,
                accentHex = entity.accentHex,
                isRemote = false
            )
        }
        val validatedRemote = validateAndSortShortcuts(remoteList)
        val remoteMapped = validatedRemote.map { remote ->
            DisplayShortcut(
                key = "remote_${remote.id}",
                localId = null,
                title = remote.name,
                url = remote.destinationUrl,
                iconUrl = remote.iconUrl,
                accentHex = remote.accentColorHex,
                isRemote = true
            )
        }
        return when {
            !config.shortcutsSyncEnabled -> localMapped.take(limit)
            config.managedShortcutsOnly -> remoteMapped.take(limit)
            remoteMapped.isEmpty() -> localMapped.take(limit)
            else -> {
                val remoteUrls = remoteMapped.map { it.url.trimEnd('/').lowercase(Locale.US) }.toSet()
                val localExtras = localMapped.filterNot {
                    it.url.trimEnd('/').lowercase(Locale.US) in remoteUrls
                }
                (remoteMapped + localExtras).take(limit)
            }
        }
    }

    fun mapRemoteCategories(rawCategories: List<DiscoverCategoryRemote>): List<DiscoverCategory> {
        return rawCategories
            .filter { it.active && it.label.isNotBlank() && it.id.isNotBlank() }
            .sortedWith(compareBy<DiscoverCategoryRemote> { it.sortOrder }.thenBy { it.label })
            .map { remote ->
                DiscoverCategory(
                    id = remote.id,
                    label = remote.label.trim(),
                    sortOrder = remote.sortOrder.toInt()
                )
            }
    }

    fun isWithinSchedule(
        remote: DiscoverPostRemote,
        nowMillis: Long
    ): Boolean {
        val startMs = remote.startsAt?.toDate()?.time
        if (startMs != null && startMs > nowMillis) return false
        val endMs = remote.expiresAt?.toDate()?.time
        if (endMs != null && endMs < nowMillis) return false
        return true
    }

    fun matchesDeviceCountry(
        postCountries: List<String>,
        deviceCountryCode: String?
    ): Boolean {
        val normalizedTargets = postCountries
            .mapNotNull { DeviceCountryResolver.normalizeCountryCode(it) }
            .toSet()
        if (normalizedTargets.isEmpty()) return true
        val normalizedDevice = DeviceCountryResolver.normalizeCountryCode(deviceCountryCode)
            ?: return false
        return normalizedDevice in normalizedTargets
    }

    fun formatPublishedTimeLabel(
        publishedAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (publishedAtMillis <= 0L) return "Recent"
        val diffMs = (nowMillis - publishedAtMillis).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = diffMs / 3_600_000L
        val days = diffMs / 86_400_000L
        return when {
            minutes < 2L -> "Just now"
            minutes < 60L -> "${minutes}m ago"
            hours < 24L -> "${hours}h ago"
            days == 1L -> "Yesterday"
            days < 7L -> "${days}d ago"
            else -> SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(publishedAtMillis))
        }
    }

    fun filterAndMapDiscoverPosts(
        rawPosts: List<DiscoverPostRemote>,
        categoriesById: Map<String, DiscoverCategory>,
        deviceCountryCode: String?,
        nowMillis: Long = System.currentTimeMillis(),
        maxPosts: Int = 30
    ): List<DiscoverItem> {
        return rawPosts
            .asSequence()
            .filter { isWithinSchedule(it, nowMillis) }
            .filter { matchesDeviceCountry(it.countries, deviceCountryCode) }
            .mapNotNull { remote -> mapRemotePostOrNull(remote, categoriesById, nowMillis) }
            .sortedByDescending { it.publishedAtMillis }
            .take(maxPosts.coerceAtLeast(1))
            .toList()
    }

    fun mapRemotePostOrNull(
        remote: DiscoverPostRemote,
        categoriesById: Map<String, DiscoverCategory>,
        nowMillis: Long = System.currentTimeMillis()
    ): DiscoverItem? {
        if (!remote.published || remote.title.isBlank()) return null
        val safeDestination = remote.destinationUrl.trim()
        if (!UrlClassifier.isValidExternalHttpUrl(safeDestination)) return null

        val safeThumbnail = remote.thumbnailUrl
            ?.trim()
            ?.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }

        val resolvedCategoryId = remote.categoryId.trim().ifBlank { "general" }
        val resolvedCategory = categoriesById[resolvedCategoryId] ?: DiscoverCategory(
            id = resolvedCategoryId,
            label = remote.categoryLabel.trim().ifBlank {
                resolvedCategoryId.replaceFirstChar { it.uppercase() }
            },
            sortOrder = remote.sortOrder.toInt()
        )

        val timestamp = remote.publishedAt ?: remote.createdAt ?: remote.updatedAt
        val millis = timestamp?.toDate()?.time ?: 0L
        val dateLabel = formatPublishedTimeLabel(millis, nowMillis)

        val resolvedSource = remote.sourceName.trim().ifBlank {
            UrlClassifier.extractHost(safeDestination).ifBlank { "Web" }
        }

        return DiscoverItem(
            id = remote.id,
            title = remote.title.trim(),
            description = remote.description.trim(),
            thumbnailUrl = safeThumbnail,
            localArtworkRes = null,
            destinationUrl = safeDestination,
            category = resolvedCategory,
            publishedAtMillis = millis,
            publishedDateLabel = dateLabel,
            sourceName = resolvedSource,
            isFeatured = remote.featured,
            isTrending = remote.trending,
            isRecommendedWebsite = remote.recommendedWebsite,
            isSponsored = remote.sponsored,
            readTimeLabel = remote.readTimeLabel.trim().ifBlank { "Web" }
        )
    }
}
