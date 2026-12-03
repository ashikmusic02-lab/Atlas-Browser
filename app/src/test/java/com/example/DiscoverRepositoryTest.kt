package com.example

import com.example.data.repository.DiscoverCategory
import com.example.data.repository.DiscoverContentSource
import com.example.data.repository.DiscoverItem
import com.example.data.repository.DiscoverRepository
import com.example.data.repository.LocalCuratedDiscoverSource
import com.example.data.repository.RemoteDiscoverContentSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverRepositoryTest {

    @Test
    fun localCuratedSource_loadsAllSectionsAndDynamicCategories() = runTest {
        val repository = DiscoverRepository(LocalCuratedDiscoverSource())
        val result = repository.loadDiscoverFeed()

        assertTrue(result.isSuccess)
        val feed = result.getOrThrow()

        assertEquals(DiscoverCategory.ALL.id, feed.categories.first().id)
        assertTrue(feed.categories.size > 2)
        assertTrue(repository.featuredItems(feed.items).isNotEmpty())
        assertTrue(repository.trendingItems(feed.items).isNotEmpty())
        assertTrue(repository.recommendedWebsites(feed.items).isNotEmpty())

        val latest = repository.latestPosts(feed.items)
        assertEquals(latest.map { it.id }, feed.items.map { it.id })
        assertTrue(latest.zipWithNext().all { (a, b) -> a.publishedAtMillis >= b.publishedAtMillis })
        assertTrue(feed.items.all { it.destinationUrl.startsWith("https://") && it.publishedDateLabel.isNotBlank() })
    }

    @Test
    fun filterItems_filtersByCategoryAndSearchQuery() = runTest {
        val repository = DiscoverRepository(LocalCuratedDiscoverSource())
        val feed = repository.loadDiscoverFeed().getOrThrow()

        val techCategory = feed.categories.first { it.id == "tech" }
        val techItems = repository.filterItems(
            items = feed.items,
            selectedCategory = techCategory,
            searchQuery = ""
        )
        assertTrue(techItems.isNotEmpty())
        assertTrue(techItems.all { it.category.id == "tech" })

        val searchMatches = repository.filterItems(
            items = feed.items,
            selectedCategory = DiscoverCategory.ALL,
            searchQuery = "nasa"
        )
        assertEquals(1, searchMatches.size)
        assertEquals("disc_science_nasa", searchMatches.first().id)

        val noMatches = repository.filterItems(
            items = feed.items,
            selectedCategory = techCategory,
            searchQuery = "nasa"
        )
        assertTrue(noMatches.isEmpty())
    }

    @Test
    fun remoteDiscoverSourcePlaceholder_returnsFailureGracefully() = runTest {
        val remoteSource = RemoteDiscoverContentSource()
        assertFalse(remoteSource.isConfigured)

        val repository = DiscoverRepository(remoteSource)
        val result = repository.loadDiscoverFeed()

        assertTrue(result.isFailure)
    }

    @Test
    fun repository_supportsCustomRemoteLikeCategoriesWithoutEnumChanges() = runTest {
        val customCategory = DiscoverCategory(id = "ai_policy", label = "AI & Policy", sortOrder = 10)
        val customSource = object : DiscoverContentSource {
            override val sourceName: String = "Test Custom Source"
            override suspend fun fetchCategories(): List<DiscoverCategory> = emptyList()
            override suspend fun fetchDiscoverItems(): List<DiscoverItem> = listOf(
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
        }

        val repository = DiscoverRepository(customSource)
        val feed = repository.loadDiscoverFeed().getOrThrow()

        assertTrue(feed.categories.any { it.id == "ai_policy" && it.label == "AI & Policy" })
    }

    @Test
    fun remoteUnconfigured_fallsBackToLocalCuratedSourceWithNotice() = runTest {
        val remoteSource = object : DiscoverContentSource {
            override val sourceName: String = "Cloud Firestore"
            override suspend fun fetchCategories(): List<DiscoverCategory> =
                error("Should not be called when unconfigured")
            override suspend fun fetchDiscoverItems(): List<DiscoverItem> =
                error("Should not be called when unconfigured")
        }

        val repository = DiscoverRepository(
            contentSource = LocalCuratedDiscoverSource(),
            remoteSource = remoteSource,
            isRemoteConfigured = { false }
        )

        val feed = repository.loadDiscoverFeed().getOrThrow()
        assertTrue(feed.isUsingFallback)
        assertTrue(feed.items.isNotEmpty())
        assertTrue(!feed.statusNotice.isNullOrBlank())
    }

    @Test
    fun remoteConfiguredSuccess_returnsRemoteFeedWithoutFallback() = runTest {
        val remoteCategory = DiscoverCategory(id = "cloud_news", label = "Cloud News", sortOrder = 1)
        val remoteSource = object : DiscoverContentSource {
            override val sourceName: String = "Cloud Firestore"
            override suspend fun fetchCategories(): List<DiscoverCategory> = listOf(remoteCategory)
            override suspend fun fetchDiscoverItems(): List<DiscoverItem> = listOf(
                DiscoverItem(
                    id = "remote_1",
                    title = "Cloud Published Guide",
                    description = "Synced from Firestore.",
                    destinationUrl = "https://firebase.google.com",
                    category = remoteCategory,
                    publishedAtMillis = 1780000000000L,
                    publishedDateLabel = "May 1, 2026",
                    sourceName = "Firebase",
                    isFeatured = true
                )
            )
        }

        val repository = DiscoverRepository(
            contentSource = LocalCuratedDiscoverSource(),
            remoteSource = remoteSource,
            isRemoteConfigured = { true }
        )

        val feed = repository.loadDiscoverFeed(forceRefresh = true).getOrThrow()
        assertFalse(feed.isUsingFallback)
        assertEquals(null, feed.statusNotice)
        assertEquals("Cloud Firestore", feed.sourceLabel)
        assertEquals(listOf("remote_1"), feed.items.map { it.id })
    }

    @Test
    fun remoteConfiguredFailure_fallsBackGracefullyToLocalSource() = runTest {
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
            contentSource = LocalCuratedDiscoverSource(),
            remoteSource = failingRemote,
            isRemoteConfigured = { true }
        )

        val feed = repository.loadDiscoverFeed(forceRefresh = true).getOrThrow()
        assertTrue(feed.isUsingFallback)
        assertTrue(feed.items.isNotEmpty())
        assertTrue(!feed.statusNotice.isNullOrBlank())
    }

    @Test
    fun remoteConfiguredEmptyPosts_fallsBackToLocalSource() = runTest {
        val emptyRemote = object : DiscoverContentSource {
            override val sourceName: String = "Cloud Firestore"
            override suspend fun fetchCategories(): List<DiscoverCategory> = emptyList()
            override suspend fun fetchDiscoverItems(): List<DiscoverItem> = emptyList()
        }

        val repository = DiscoverRepository(
            contentSource = LocalCuratedDiscoverSource(),
            remoteSource = emptyRemote,
            isRemoteConfigured = { true }
        )

        val feed = repository.loadDiscoverFeed(forceRefresh = true).getOrThrow()
        assertTrue(feed.isUsingFallback)
        assertTrue(feed.items.isNotEmpty())
        assertTrue(!feed.statusNotice.isNullOrBlank())
    }
}
