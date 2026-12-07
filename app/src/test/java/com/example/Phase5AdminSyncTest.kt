package com.example

import com.example.data.local.ShortcutEntity
import com.example.data.remote.AdminSyncPolicy
import com.example.data.remote.DiscoverCategoryRemote
import com.example.data.remote.DiscoverPostRemote
import com.example.data.remote.RemoteAppConfig
import com.example.data.remote.RemoteShortcutModel
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.DiscoverContentSource
import com.example.data.repository.DiscoverItem
import com.example.data.repository.DiscoverRepository
import com.example.data.repository.DiscoverUiState
import com.google.firebase.Timestamp
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * End-to-end Phase 5 verification covering Admin Panel -> Shared Firebase -> Android Browser
 * integration contracts across all 10 required test scenarios.
 */
class Phase5AdminSyncTest {

    /**
     * Stateful in-memory simulation of the shared Firestore collections & Admin Cloud Functions
     * using the exact Android remote DTOs and [AdminSyncPolicy] mapping/filtering logic.
     */
    private class FakeSharedFirebaseBackend : DiscoverContentSource {
        override val sourceName: String = "Cloud Firestore"

        val categories = linkedMapOf<String, DiscoverCategoryRemote>()
        val posts = linkedMapOf<String, DiscoverPostRemote>()
        val shortcuts = linkedMapOf<String, RemoteShortcutModel>()
        var publicConfig = RemoteAppConfig()
            private set

        fun adminUpsertCategory(id: String, label: String, sortOrder: Int, active: Boolean = true) {
            categories[id] = DiscoverCategoryRemote(
                id = id,
                label = label,
                sortOrder = sortOrder.toLong(),
                active = active
            )
            bumpRevision()
        }

        fun adminSavePost(
            id: String,
            title: String,
            description: String,
            destinationUrl: String,
            thumbnailUrl: String? = null,
            categoryId: String = "tech",
            categoryLabel: String = "Technology",
            published: Boolean,
            featured: Boolean = false,
            trending: Boolean = false,
            recommendedWebsite: Boolean = false,
            publishedAtSeconds: Long = 1_780_000_000L
        ) {
            val ts = Timestamp(publishedAtSeconds, 0)
            posts[id] = DiscoverPostRemote(
                id = id,
                title = title,
                description = description,
                thumbnailUrl = thumbnailUrl,
                destinationUrl = destinationUrl,
                categoryId = categoryId,
                categoryLabel = categoryLabel,
                published = published,
                featured = featured,
                trending = trending,
                recommendedWebsite = recommendedWebsite,
                publishedAt = if (published) ts else null,
                createdAt = ts,
                updatedAt = ts
            )
            bumpRevision()
        }

        fun adminSetPostPublished(id: String, published: Boolean) {
            val existing = posts[id] ?: error("Missing post $id")
            posts[id] = existing.copy(published = published)
            bumpRevision()
        }

        fun adminSaveShortcut(
            id: String,
            name: String,
            destinationUrl: String,
            iconUrl: String? = null,
            displayOrder: Long = 0L,
            active: Boolean = true,
            accentColorHex: Long = 0xFF2563EB
        ) {
            shortcuts[id] = RemoteShortcutModel(
                id = id,
                name = name,
                destinationUrl = destinationUrl,
                iconUrl = iconUrl,
                displayOrder = displayOrder,
                active = active,
                accentColorHex = accentColorHex
            )
        }

        fun adminSetShortcutActive(id: String, active: Boolean) {
            val existing = shortcuts[id] ?: error("Missing shortcut $id")
            shortcuts[id] = existing.copy(active = active)
        }

        fun adminUpdateConfig(transform: (RemoteAppConfig) -> RemoteAppConfig) {
            publicConfig = AdminSyncPolicy.sanitizeConfig(transform(publicConfig))
        }

        fun browserFetchActiveShortcuts(): List<RemoteShortcutModel> {
            // Mirrors Firestore rule + query `.whereEqualTo("active", true)` and client sanitization.
            return AdminSyncPolicy.validateAndSortShortcuts(
                shortcuts.values.filter { it.active }
            )
        }

        override suspend fun fetchCategories(): List<DiscoverCategory> {
            return AdminSyncPolicy.mapRemoteCategories(categories.values.filter { it.active })
        }

        override suspend fun fetchDiscoverItems(): List<DiscoverItem> {
            val categoryMap = fetchCategories().associateBy { it.id }
            return posts.values
                .filter { it.published }
                .mapNotNull { AdminSyncPolicy.mapRemotePostOrNull(it, categoryMap) }
                .sortedByDescending { it.publishedAtMillis }
        }

        private fun bumpRevision() {
            publicConfig = publicConfig.copy(contentRevision = publicConfig.contentRevision + 1L)
        }
    }

    @Test
    fun scenarios1And2_adminCreatesAndPublishesPost_androidRetrievesAndDisplaysIt() = runTest {
        val backend = FakeSharedFirebaseBackend()
        val repository = DiscoverRepository(
            remoteSource = backend,
            isRemoteConfigured = { true }
        )

        backend.adminUpsertCategory(id = "global_web", label = "Global Web", sortOrder = 1)
        // Draft first: Android must NOT receive unpublished drafts
        backend.adminSavePost(
            id = "post_draft",
            title = "Draft Article",
            description = "Should remain hidden until published.",
            destinationUrl = "https://example.org/draft",
            categoryId = "global_web",
            categoryLabel = "Global Web",
            published = false
        )

        val draftFeed = repository.loadDiscoverFeed(
            forceRefresh = true,
            respectEmptyRemoteCatalog = true
        ).getOrThrow()
        assertTrue(draftFeed.items.isEmpty())

        // Admin publishes post
        backend.adminSavePost(
            id = "post_live_1",
            title = "Atlas Cloud Architecture Launch",
            description = "Discover how remote curation works safely.",
            destinationUrl = "https://developer.android.com/jetpack",
            thumbnailUrl = "https://developer.android.com/images/social.png",
            categoryId = "global_web",
            categoryLabel = "Global Web",
            published = true,
            featured = true
        )

        val liveFeed = repository.loadDiscoverFeed(
            forceRefresh = true,
            respectEmptyRemoteCatalog = backend.publicConfig.contentRevision > 0L
        ).getOrThrow()

        assertFalse(liveFeed.isUsingFallback)
        assertEquals(listOf("post_live_1"), liveFeed.items.map { it.id })
        assertEquals("Atlas Cloud Architecture Launch", liveFeed.items.first().title)
        assertTrue(liveFeed.items.first().isFeatured)
        assertTrue(liveFeed.categories.any { it.id == "global_web" && it.label == "Global Web" })

        val homePreview = AdminSyncPolicy.resolveDiscoverPreview(
            state = DiscoverUiState.Success(
                categories = liveFeed.categories,
                allItems = liveFeed.items,
                sourceLabel = liveFeed.sourceLabel,
                isUsingFallback = liveFeed.isUsingFallback,
                statusNotice = liveFeed.statusNotice
            ),
            config = backend.publicConfig
        )
        assertEquals(listOf("post_live_1"), homePreview.map { it.id })
    }

    @Test
    fun scenarios3And4_adminEditsPost_androidDisplaysUpdatedInfoAfterSync() = runTest {
        val backend = FakeSharedFirebaseBackend()
        val repository = DiscoverRepository(
            remoteSource = backend,
            isRemoteConfigured = { true }
        )

        backend.adminUpsertCategory(id = "tech", label = "Technology", sortOrder = 1)
        backend.adminSavePost(
            id = "post_1",
            title = "Initial Headline",
            description = "Initial summary.",
            destinationUrl = "https://example.com/v1",
            categoryId = "tech",
            categoryLabel = "Technology",
            published = true,
            featured = false
        )

        val initialFeed = repository.loadDiscoverFeed(forceRefresh = true).getOrThrow()
        assertEquals("Initial Headline", initialFeed.items.first().title)
        assertFalse(initialFeed.items.first().isFeatured)

        // Admin edits title, description, destinationUrl, thumbnailUrl, and featured status
        backend.adminSavePost(
            id = "post_1",
            title = "Updated Headline v2",
            description = "Updated editorial summary for global users.",
            destinationUrl = "https://example.com/v2",
            thumbnailUrl = "https://example.com/thumb-v2.png",
            categoryId = "tech",
            categoryLabel = "Technology",
            published = true,
            featured = true
        )

        val updatedFeed = repository.loadDiscoverFeed(forceRefresh = true).getOrThrow()
        val updatedPost = updatedFeed.items.single()
        assertEquals("Updated Headline v2", updatedPost.title)
        assertEquals("Updated editorial summary for global users.", updatedPost.description)
        assertEquals("https://example.com/v2", updatedPost.destinationUrl)
        assertEquals("https://example.com/thumb-v2.png", updatedPost.thumbnailUrl)
        assertTrue(updatedPost.isFeatured)
    }

    @Test
    fun scenarios5And6_adminUnpublishesPost_androidStopsDisplayingUnpublishedPost() = runTest {
        val backend = FakeSharedFirebaseBackend()
        val repository = DiscoverRepository(
            remoteSource = backend,
            isRemoteConfigured = { true }
        )

        backend.adminUpsertCategory(id = "news", label = "World News", sortOrder = 1)
        backend.adminSavePost(
            id = "post_keep",
            title = "Published Story",
            description = "Stays visible",
            destinationUrl = "https://example.com/keep",
            categoryId = "news",
            categoryLabel = "World News",
            published = true
        )
        backend.adminSavePost(
            id = "post_remove",
            title = "Temporary Story",
            description = "Will be unpublished",
            destinationUrl = "https://example.com/remove",
            categoryId = "news",
            categoryLabel = "World News",
            published = true
        )

        val beforeFeed = repository.loadDiscoverFeed(forceRefresh = true).getOrThrow()
        assertEquals(2, beforeFeed.items.size)

        // Unpublish first post
        backend.adminSetPostPublished("post_remove", published = false)
        val afterFirstUnpublish = repository.loadDiscoverFeed(
            forceRefresh = true,
            respectEmptyRemoteCatalog = backend.publicConfig.contentRevision > 0L
        ).getOrThrow()
        assertEquals(listOf("post_keep"), afterFirstUnpublish.items.map { it.id })

        // Unpublish the final remaining post: Android must show empty remote catalog instead of stale post
        backend.adminSetPostPublished("post_keep", published = false)
        val afterLastUnpublish = repository.loadDiscoverFeed(
            forceRefresh = true,
            respectEmptyRemoteCatalog = backend.publicConfig.contentRevision > 0L
        ).getOrThrow()
        assertTrue(afterLastUnpublish.items.isEmpty())
        assertFalse(afterLastUnpublish.isUsingFallback)
    }

    @Test
    fun scenarios7And8And9_adminAddsAndDisablesShortcut_androidUpdatesAndRemovesIt() {
        val backend = FakeSharedFirebaseBackend()
        val localShortcuts = listOf(
            ShortcutEntity(id = 1L, title = "Wikipedia", url = "https://www.wikipedia.org", accentHex = 0xFF2563EB)
        )

        // Scenario 7 & 8: Admin adds active managed shortcuts
        backend.adminSaveShortcut(
            id = "sc_mdn",
            name = "MDN Docs",
            destinationUrl = "https://developer.mozilla.org",
            iconUrl = "https://developer.mozilla.org/favicon-48x48.png",
            displayOrder = 1,
            active = true
        )
        backend.adminSaveShortcut(
            id = "sc_w3c",
            name = "W3C",
            destinationUrl = "https://www.w3.org",
            displayOrder = 2,
            active = true
        )

        val displayedMerged = AdminSyncPolicy.resolveDisplayShortcuts(
            localList = localShortcuts,
            remoteList = backend.browserFetchActiveShortcuts(),
            config = backend.publicConfig
        )
        assertEquals(listOf("MDN Docs", "W3C", "Wikipedia"), displayedMerged.map { it.title })
        assertTrue(displayedMerged.first().isRemote)

        // Scenario 9: Admin disables "MDN Docs" -> Android stops displaying it
        backend.adminSetShortcutActive("sc_mdn", active = false)
        val afterDisableMerged = AdminSyncPolicy.resolveDisplayShortcuts(
            localList = localShortcuts,
            remoteList = backend.browserFetchActiveShortcuts(),
            config = backend.publicConfig
        )
        assertFalse(afterDisableMerged.any { it.title == "MDN Docs" })
        assertEquals(listOf("W3C", "Wikipedia"), afterDisableMerged.map { it.title })

        // With managedShortcutsOnly = true, disabling all remote shortcuts yields empty list cleanly
        backend.adminUpdateConfig { it.copy(managedShortcutsOnly = true) }
        backend.adminSetShortcutActive("sc_w3c", active = false)
        val afterDisableAllManaged = AdminSyncPolicy.resolveDisplayShortcuts(
            localList = localShortcuts,
            remoteList = backend.browserFetchActiveShortcuts(),
            config = backend.publicConfig
        )
        assertTrue(afterDisableAllManaged.isEmpty())
    }

    @Test
    fun remoteAppConfigFlags_enforceVisibilityBannersAndBounds() {
        val sampleItem = DiscoverItem(
            id = "p1",
            title = "Featured Editorial",
            description = "Summary",
            destinationUrl = "https://example.com/p1",
            category = DiscoverCategory(id = "tech", label = "Tech", sortOrder = 1),
            publishedAtMillis = 1_780_000_000L,
            publishedDateLabel = "May 1, 2026",
            sourceName = "Example",
            isFeatured = true
        )
        val successState = DiscoverUiState.Success(
            categories = listOf(DiscoverCategory.ALL, sampleItem.category),
            allItems = listOf(sampleItem),
            sourceLabel = "Cloud Firestore",
            isUsingFallback = false,
            statusNotice = null
        )

        // Turning off discoverEnabled or homeDiscoverPreviewEnabled hides home preview
        assertTrue(
            AdminSyncPolicy.resolveDiscoverPreview(
                successState,
                RemoteAppConfig(discoverEnabled = false)
            ).isEmpty()
        )
        assertTrue(
            AdminSyncPolicy.resolveDiscoverPreview(
                successState,
                RemoteAppConfig(homeDiscoverPreviewEnabled = false)
            ).isEmpty()
        )
        assertTrue(
            AdminSyncPolicy.resolveDiscoverPreview(
                successState,
                RemoteAppConfig(featuredSectionEnabled = false)
            ).isEmpty()
        )

        // Announcement banner sanitization and dismissal
        val sanitized = AdminSyncPolicy.sanitizeConfig(
            RemoteAppConfig(maxHomeShortcuts = 99L, announcementBanner = "  Platform Update Live  ")
        )
        assertEquals(16L, sanitized.maxHomeShortcuts)
        assertEquals("Platform Update Live", AdminSyncPolicy.resolveActiveAnnouncement(sanitized, null))
        assertNull(AdminSyncPolicy.resolveActiveAnnouncement(sanitized, "Platform Update Live"))
    }

    @Test
    fun scenario10_untrustedUrlsRejectedAndSecurityRulesEnforceAdminClaim() {
        val backend = FakeSharedFirebaseBackend()
        backend.adminUpsertCategory(id = "tech", label = "Tech", sortOrder = 1)

        // Unsafe URLs must be rejected by AdminSyncPolicy even if injected in data layer
        backend.adminSavePost(
            id = "malicious_post",
            title = "XSS Link",
            description = "Should never map to UI",
            destinationUrl = "javascript:alert(1)",
            categoryId = "tech",
            categoryLabel = "Tech",
            published = true
        )
        backend.adminSaveShortcut(
            id = "malicious_shortcut",
            name = "Evil Shortcut",
            destinationUrl = "data:text/html,<script>alert(1)</script>",
            active = true
        )

        assertTrue(backend.browserFetchActiveShortcuts().isEmpty())
        val mapped = AdminSyncPolicy.mapRemotePostOrNull(
            backend.posts.getValue("malicious_post"),
            emptyMap()
        )
        assertNull(mapped)

        // Verify Firestore rules file enforces verified custom claim, strict schemas, and server-only admin dashboard writes
        val rulesFile = listOf(File("firestore.rules"), File("../firestore.rules"))
            .firstOrNull { it.exists() }
            ?: error("firestore.rules must exist at repository root")
        val rulesText = rulesFile.readText()

        assertTrue(rulesText.contains("request.auth.token.admin == true"))
        assertTrue(rulesText.contains("data.role == 'USER'"))
        assertTrue(rulesText.contains("incoming().role == existing().role"))
        assertTrue(rulesText.contains("match /admin_dashboard/{docId}"))
        assertTrue(rulesText.contains("match /admin_activity_logs/{logId}"))
        assertTrue(rulesText.contains("allow read: if isAdmin() || resource.data.published == true;"))
        assertTrue(rulesText.contains("allow read: if isAdmin() || resource.data.active == true;"))
        assertTrue(rulesText.contains("match /{document=**}"))
    }

    @Test
    fun scheduleAndCountryFiltering_capsAt30PostsAndFormatsRelativeDates() {
        val nowMs = 1_780_000_000_000L
        val nowSec = nowMs / 1000L

        assertEquals("Just now", AdminSyncPolicy.formatPublishedTimeLabel(nowMs - 30_000L, nowMs))
        assertEquals("15m ago", AdminSyncPolicy.formatPublishedTimeLabel(nowMs - 15 * 60_000L, nowMs))
        assertEquals("3h ago", AdminSyncPolicy.formatPublishedTimeLabel(nowMs - 3 * 3_600_000L, nowMs))
        assertEquals("Yesterday", AdminSyncPolicy.formatPublishedTimeLabel(nowMs - 26 * 3_600_000L, nowMs))
        assertEquals("4d ago", AdminSyncPolicy.formatPublishedTimeLabel(nowMs - 4 * 86_400_000L, nowMs))

        val scheduledPosts = (1..35).map { idx ->
            DiscoverPostRemote(
                id = "post_$idx",
                title = "Post $idx",
                description = "Summary",
                destinationUrl = "https://example.org/$idx",
                published = true,
                publishedAt = Timestamp(nowSec - idx * 60L, 0),
                countries = if (idx == 1) listOf("BD", "IN") else emptyList()
            )
        } + listOf(
            DiscoverPostRemote(
                id = "future_post",
                title = "Future Post",
                destinationUrl = "https://example.org/future",
                published = true,
                startsAt = Timestamp(nowSec + 3600L, 0),
                publishedAt = Timestamp(nowSec, 0)
            ),
            DiscoverPostRemote(
                id = "expired_post",
                title = "Expired Post",
                destinationUrl = "https://example.org/expired",
                published = true,
                expiresAt = Timestamp(nowSec - 60L, 0),
                publishedAt = Timestamp(nowSec - 120L, 0)
            )
        )

        val bdFiltered = AdminSyncPolicy.filterAndMapDiscoverPosts(
            rawPosts = scheduledPosts,
            categoriesById = emptyMap(),
            deviceCountryCode = "bd",
            nowMillis = nowMs
        )
        assertEquals(30, bdFiltered.size)
        assertTrue(bdFiltered.any { it.id == "post_1" })
        assertFalse(bdFiltered.any { it.id == "future_post" })
        assertFalse(bdFiltered.any { it.id == "expired_post" })

        val usFiltered = AdminSyncPolicy.filterAndMapDiscoverPosts(
            rawPosts = scheduledPosts,
            categoriesById = emptyMap(),
            deviceCountryCode = "US",
            nowMillis = nowMs
        )
        assertFalse(usFiltered.any { it.id == "post_1" })
    }

    @Test
    fun aiModeUrlPolicy_requiresHttpsAndAiModeEnabled() {
        assertNull(
            AdminSyncPolicy.resolveAiModeUrl(
                RemoteAppConfig(aiModeEnabled = false, aiModeUrl = "https://gemini.google.com")
            )
        )
        assertNull(
            AdminSyncPolicy.resolveAiModeUrl(
                RemoteAppConfig(aiModeEnabled = true, aiModeUrl = "http://insecure.example.com")
            )
        )
        assertEquals(
            "https://gemini.google.com",
            AdminSyncPolicy.resolveAiModeUrl(
                RemoteAppConfig(aiModeEnabled = true, aiModeUrl = " https://gemini.google.com ")
            )
        )
    }
}
