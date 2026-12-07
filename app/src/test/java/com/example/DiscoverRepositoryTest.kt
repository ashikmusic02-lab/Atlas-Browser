package com.example

import com.example.data.repository.DiscoverCategory
import com.example.data.repository.DiscoverContentSource
import com.example.data.repository.DiscoverItem
import com.example.data.repository.DiscoverRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverRepositoryTest {

    private fun sampleSource(items: List<DiscoverItem>, categories: List<DiscoverCategory> = emptyList()) =
        object : DiscoverContentSource {
            override val sourceName: String = "Cloud Firestore"
            override suspend fun fetchCategories(): List<DiscoverCategory> = categories
            override suspend fun fetchDiscoverItems(): List<DiscoverItem> = items
        }

    private fun sampleItems(): List<DiscoverItem> {
        val tech = DiscoverCategory(id = "tech", label = "Technology", sortOrder = 1)
        val science = DiscoverCategory(id = "science", label = "Science", sortOrder = 2)
        return listOf(
            DiscoverItem(
                id = "disc_tech_1",
                title = "Modern Web Platform Guide",
                description = "How responsive engines render pages.",
                destinationUrl = "https://developer.mozilla.org",
                category = tech,
                publishedAtMillis = 1_780_000_000_000L,
                publishedDateLabel = "Just now",
                sourceName = "MDN",
                isFeatured = true
            ),
            DiscoverItem(
                id = "disc_science_nasa",
                title = "NASA Deep Space Update",
                description = "New telemetry from orbit.",
                destinationUrl = "https://www.nasa.gov",
                category = science,
                publishedAtMillis = 1_779_000_000_000L,
                publishedDateLabel = "1d ago",
                sourceName = "NASA",
                isTrending = true,
                isRecommendedWebsite = true
            )
        )
    }

    @Test
    fun filterItems_filtersByCategoryAndSearchQuery() = runTest {
        val repository = DiscoverRepository(sampleSource(sampleItems()))
        val feed = repository.loadDiscoverFeed().getOrThrow()

        assertEquals(DiscoverCategory.ALL.id, feed.categories.first().id)
        assertTrue(repository.featuredItems(feed.items).isNotEmpty())
        assertTrue(repository.trendingItems(feed.items).isNotEmpty())
        assertTrue(repository.recommendedWebsites(feed.items).isNotEmpty())

        val techCategory = feed.categories.first { it.id == "tech" }
        val techItems = repository.filterItems(
            items = feed.items,
            selectedCategory = techCategory,
            searchQuery = ""
        )
        assertEquals(listOf("disc_tech_1"), techItems.map { it.id })

        val searchMatches = repository.filterItems(
            items = feed.items,
            selectedCategory = DiscoverCategory.ALL,
            searchQuery = "nasa"
        )
        assertEquals(listOf("disc_science_nasa"), searchMatches.map { it.id })

        val noMatches = repository.filterItems(
            items = feed.items,
            selectedCategory = techCategory,
            searchQuery = "nasa"
        )
        assertTrue(noMatches.isEmpty())
    }

    @Test
    fun repository_supportsCustomRemoteCategoriesWithoutEnumChanges() = runTest {
        val customCategory = DiscoverCategory(id = "ai_policy", label = "AI & Policy", sortOrder = 10)
        val repository = DiscoverRepository(
            sampleSource(
                listOf(
                    DiscoverItem(
                        id = "custom_1",
                        title = "Global Web Standards Report",
                        description = "Derived category test item",
                        destinationUrl = "https://www.w3.org",
                        category = customCategory,
                        publishedAtMillis = 1775000000000L,
                        publishedDateLabel = "Apr 1, 2026",
                        sourceName = "W3C"
                    )
                )
            )
        )
        val feed = repository.loadDiscoverFeed().getOrThrow()

        assertTrue(feed.categories.any { it.id == "ai_policy" && it.label == "AI & Policy" })
    }

    @Test
    fun remoteUnconfigured_returnsFriendlyErrorWithoutCuratedFallback() = runTest {
        val repository = DiscoverRepository(
            remoteSource = sampleSource(emptyList()),
            isRemoteConfigured = { false }
        )

        val result = repository.loadDiscoverFeed()
        assertTrue(result.isFailure)
        assertEquals("Couldn't load stories. Check your connection.", result.exceptionOrNull()?.message)
    }

    @Test
    fun remoteConfiguredSuccess_returnsRemoteFeedWithoutFallback() = runTest {
        val remoteCategory = DiscoverCategory(id = "cloud_news", label = "Cloud News", sortOrder = 1)
        val repository = DiscoverRepository(
            remoteSource = sampleSource(
                items = listOf(
                    DiscoverItem(
                        id = "remote_1",
                        title = "Cloud Published Guide",
                        description = "Synced story.",
                        destinationUrl = "https://example.org/guide",
                        category = remoteCategory,
                        publishedAtMillis = 1780000000000L,
                        publishedDateLabel = "May 1, 2026",
                        sourceName = "Atlas",
                        isFeatured = true
                    )
                ),
                categories = listOf(remoteCategory)
            ),
            isRemoteConfigured = { true }
        )

        val feed = repository.loadDiscoverFeed(forceRefresh = true).getOrThrow()
        assertFalse(feed.isUsingFallback)
        assertNull(feed.statusNotice)
        assertEquals(listOf("remote_1"), feed.items.map { it.id })
    }

    @Test
    fun remoteConfiguredFailure_returnsFailureWithoutCuratedFallback() = runTest {
        val failingRemote = object : DiscoverContentSource {
            override val sourceName: String = "Cloud Firestore"
            override suspend fun fetchCategories(): List<DiscoverCategory> {
                throw IllegalStateException("Simulated network outage")
            }
            override suspend fun fetchDiscoverItems(): List<DiscoverItem> {
                throw IllegalStateException("Simulated network outage")
            }
        }

        val repository = DiscoverRepository(
            remoteSource = failingRemote,
            isRemoteConfigured = { true }
        )

        val result = repository.loadDiscoverFeed(forceRefresh = true)
        assertTrue(result.isFailure)
        assertEquals("Couldn't load stories. Check your connection.", result.exceptionOrNull()?.message)
    }

    @Test
    fun remoteConfiguredEmptyPosts_returnsEmptyFeedWithoutCuratedFallback() = runTest {
        val repository = DiscoverRepository(
            remoteSource = sampleSource(emptyList()),
            isRemoteConfigured = { true }
        )

        val feed = repository.loadDiscoverFeed(forceRefresh = true).getOrThrow()
        assertFalse(feed.isUsingFallback)
        assertTrue(feed.items.isEmpty())
        assertNull(feed.statusNotice)
    }
}
