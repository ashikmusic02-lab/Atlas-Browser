package com.example.data.repository

import com.example.data.remote.FirestoreDiscoverContentSource
import kotlinx.coroutines.CancellationException

/**
 * Coordinates Discover content loading, caching, category normalization, sorting,
 * search filtering, and remote-to-local fallback across [DiscoverContentSource] implementations.
 */
class DiscoverRepository(
    private val remoteSource: DiscoverContentSource? = null,
    private val isRemoteConfigured: () -> Boolean = { remoteSource != null }
) {
    fun invalidateRemoteCache() {
        (remoteSource as? FirestoreDiscoverContentSource)?.invalidateCache()
    }

    suspend fun loadDiscoverFeed(
        forceRefresh: Boolean = false,
        @Suppress("UNUSED_PARAMETER") respectEmptyRemoteCatalog: Boolean = true
    ): Result<DiscoverFeedData> {
        val source = remoteSource
        if (source == null || !isRemoteConfigured()) {
            return Result.failure(
                IllegalStateException("Couldn't load stories. Check your connection.")
            )
        }

        if (!forceRefresh && source is FirestoreDiscoverContentSource && source.hasFreshCache()) {
            val cachedItems = source.getCachedItemsOrNull()
            if (cachedItems != null) {
                return Result.success(
                    buildFeedData(
                        rawCategories = source.getCachedCategoriesOrEmpty(),
                        rawItems = cachedItems,
                        sourceLabel = source.sourceName,
                        isUsingFallback = false,
                        statusNotice = null
                    )
                )
            }
        }

        if (forceRefresh && source is FirestoreDiscoverContentSource) {
            source.invalidateCache()
        }

        return try {
            val remoteCategories = source.fetchCategories()
            val remoteItems = source.fetchDiscoverItems()
            Result.success(
                buildFeedData(
                    rawCategories = remoteCategories,
                    rawItems = remoteItems,
                    sourceLabel = source.sourceName,
                    isUsingFallback = false,
                    statusNotice = null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (source is FirestoreDiscoverContentSource) {
                val staleItems = source.getCachedItemsOrNull()
                if (!staleItems.isNullOrEmpty()) {
                    return Result.success(
                        buildFeedData(
                            rawCategories = source.getCachedCategoriesOrEmpty(),
                            rawItems = staleItems,
                            sourceLabel = source.sourceName,
                            isUsingFallback = false,
                            statusNotice = null
                        )
                    )
                }
            }
            Result.failure(
                IllegalStateException("Couldn't load stories. Check your connection.", e)
            )
        }
    }

    private fun buildFeedData(
        rawCategories: List<DiscoverCategory>,
        rawItems: List<DiscoverItem>,
        sourceLabel: String,
        isUsingFallback: Boolean,
        statusNotice: String?
    ): DiscoverFeedData {
        val sortedItems = rawItems.sortedByDescending { it.publishedAtMillis }
        val derivedCategories = (rawCategories + sortedItems.map { it.category })
            .distinctBy { it.id }
            .filterNot { it.id == DiscoverCategory.ALL.id }
            .sortedWith(compareBy<DiscoverCategory> { it.sortOrder }.thenBy { it.label })

        return DiscoverFeedData(
            categories = listOf(DiscoverCategory.ALL) + derivedCategories,
            items = sortedItems,
            sourceLabel = sourceLabel,
            isUsingFallback = isUsingFallback,
            statusNotice = statusNotice
        )
    }

    suspend fun getDiscoverItems(): List<DiscoverItem> =
        loadDiscoverFeed().map { it.items }.getOrElse { emptyList() }

    fun filterItems(
        items: List<DiscoverItem>,
        selectedCategory: DiscoverCategory,
        searchQuery: String
    ): List<DiscoverItem> {
        val normalizedQuery = searchQuery.trim().lowercase()
        return items.filter { item ->
            val matchesCategory = selectedCategory.id == DiscoverCategory.ALL.id ||
                item.category.id == selectedCategory.id
            val matchesQuery = normalizedQuery.isEmpty() ||
                item.title.lowercase().contains(normalizedQuery) ||
                item.description.lowercase().contains(normalizedQuery) ||
                item.sourceName.lowercase().contains(normalizedQuery) ||
                item.category.label.lowercase().contains(normalizedQuery) ||
                item.destinationUrl.lowercase().contains(normalizedQuery)
            matchesCategory && matchesQuery
        }
    }

    fun featuredItems(items: List<DiscoverItem>): List<DiscoverItem> =
        items.filter { it.isFeatured }

    fun trendingItems(items: List<DiscoverItem>): List<DiscoverItem> =
        items.filter { it.isTrending }

    fun recommendedWebsites(items: List<DiscoverItem>): List<DiscoverItem> =
        items.filter { it.isRecommendedWebsite }

    fun latestPosts(items: List<DiscoverItem>): List<DiscoverItem> =
        items.sortedByDescending { it.publishedAtMillis }
}
