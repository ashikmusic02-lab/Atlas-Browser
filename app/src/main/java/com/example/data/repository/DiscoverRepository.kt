package com.example.data.repository

import com.example.data.remote.FirestoreDiscoverContentSource
import kotlinx.coroutines.CancellationException

/**
 * Coordinates Discover content loading, caching, category normalization, sorting,
 * search filtering, and remote-to-local fallback across [DiscoverContentSource] implementations.
 */
class DiscoverRepository(
    private val contentSource: DiscoverContentSource = LocalCuratedDiscoverSource(),
    private val remoteSource: DiscoverContentSource? = null,
    private val isRemoteConfigured: () -> Boolean = { remoteSource != null }
) {
    @Volatile
    private var hasReceivedRemotePosts: Boolean = false

    fun invalidateRemoteCache() {
        (remoteSource as? FirestoreDiscoverContentSource)?.invalidateCache()
    }

    suspend fun loadDiscoverFeed(
        forceRefresh: Boolean = false,
        respectEmptyRemoteCatalog: Boolean = hasReceivedRemotePosts
    ): Result<DiscoverFeedData> {
        if (remoteSource == null) {
            return loadFromSingleSource(
                source = contentSource,
                isUsingFallback = false,
                statusNotice = null
            )
        }

        if (!isRemoteConfigured()) {
            return loadFromSingleSource(
                source = contentSource,
                isUsingFallback = true,
                statusNotice = "Firebase not configured yet — showing local curated Discover feed."
            )
        }

        if (!forceRefresh && remoteSource is FirestoreDiscoverContentSource && remoteSource.hasFreshCache()) {
            val cachedItems = remoteSource.getCachedItemsOrNull().orEmpty()
            if (cachedItems.isNotEmpty()) {
                return Result.success(
                    buildFeedData(
                        rawCategories = remoteSource.getCachedCategoriesOrEmpty(),
                        rawItems = cachedItems,
                        sourceLabel = remoteSource.sourceName,
                        isUsingFallback = false,
                        statusNotice = null
                    )
                )
            }
        }

        if (forceRefresh && remoteSource is FirestoreDiscoverContentSource) {
            remoteSource.invalidateCache()
        }

        return try {
            val remoteCategories = remoteSource.fetchCategories()
            val remoteItems = remoteSource.fetchDiscoverItems()
            if (remoteItems.isNotEmpty()) {
                hasReceivedRemotePosts = true
                Result.success(
                    buildFeedData(
                        rawCategories = remoteCategories,
                        rawItems = remoteItems,
                        sourceLabel = remoteSource.sourceName,
                        isUsingFallback = false,
                        statusNotice = null
                    )
                )
            } else if (respectEmptyRemoteCatalog || hasReceivedRemotePosts) {
                Result.success(
                    buildFeedData(
                        rawCategories = remoteCategories,
                        rawItems = emptyList(),
                        sourceLabel = remoteSource.sourceName,
                        isUsingFallback = false,
                        statusNotice = "No published cloud posts available right now."
                    )
                )
            } else {
                loadFromSingleSource(
                    source = contentSource,
                    isUsingFallback = true,
                    statusNotice = "No published cloud posts yet — showing curated local Discover feed."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (remoteSource is FirestoreDiscoverContentSource) {
                val staleItems = remoteSource.getCachedItemsOrNull().orEmpty()
                if (staleItems.isNotEmpty()) {
                    return Result.success(
                        buildFeedData(
                            rawCategories = remoteSource.getCachedCategoriesOrEmpty(),
                            rawItems = staleItems,
                            sourceLabel = "${remoteSource.sourceName} (Cached)",
                            isUsingFallback = true,
                            statusNotice = "Offline or cloud sync error — showing cached Discover content."
                        )
                    )
                }
            }
            loadFromSingleSource(
                source = contentSource,
                isUsingFallback = true,
                statusNotice = "Cloud sync unavailable — showing local curated Discover feed."
            )
        }
    }

    private suspend fun loadFromSingleSource(
        source: DiscoverContentSource,
        isUsingFallback: Boolean,
        statusNotice: String?
    ): Result<DiscoverFeedData> = runCatching {
        val rawCategories = source.fetchCategories()
        val rawItems = source.fetchDiscoverItems()
        buildFeedData(
            rawCategories = rawCategories,
            rawItems = rawItems,
            sourceLabel = source.sourceName,
            isUsingFallback = isUsingFallback,
            statusNotice = statusNotice
        )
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
