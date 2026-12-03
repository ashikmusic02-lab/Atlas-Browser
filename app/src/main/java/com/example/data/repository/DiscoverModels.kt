package com.example.data.repository

import androidx.annotation.DrawableRes

/**
 * Extensible category model designed so categories can later be provisioned
 * and ordered remotely by the separate Admin Panel without UI code changes.
 */
data class DiscoverCategory(
    val id: String,
    val label: String,
    val sortOrder: Int = 0
) {
    companion object {
        val ALL = DiscoverCategory(id = "all", label = "All", sortOrder = -1)
    }
}

/**
 * Core content model for Discover stories, featured portals, and recommended websites.
 */
data class DiscoverItem(
    val id: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String? = null,
    @DrawableRes val localArtworkRes: Int? = null,
    val destinationUrl: String,
    val category: DiscoverCategory,
    val publishedAtMillis: Long,
    val publishedDateLabel: String,
    val sourceName: String,
    val isFeatured: Boolean = false,
    val isTrending: Boolean = false,
    val isRecommendedWebsite: Boolean = false,
    val isSponsored: Boolean = false,
    val readTimeLabel: String = "Web"
)

data class DiscoverFeedData(
    val categories: List<DiscoverCategory>,
    val items: List<DiscoverItem>,
    val sourceLabel: String,
    val isUsingFallback: Boolean = false,
    val statusNotice: String? = null
)

sealed interface DiscoverUiState {
    data object Loading : DiscoverUiState

    data class Success(
        val categories: List<DiscoverCategory>,
        val allItems: List<DiscoverItem>,
        val sourceLabel: String,
        val isUsingFallback: Boolean = false,
        val statusNotice: String? = null
    ) : DiscoverUiState

    data class Error(
        val message: String
    ) : DiscoverUiState
}
