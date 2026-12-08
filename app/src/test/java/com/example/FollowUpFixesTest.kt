package com.example

import com.example.browser.WebViewPool
import com.example.data.remote.RemoteAppConfig
import com.example.data.repository.GoogleDriveUrlHelper
import com.example.data.repository.OgCacheLookup
import com.example.data.repository.OgThumbnailCacheStore
import com.example.data.repository.OpenGraphHtmlParser
import com.example.data.repository.OpenGraphThumbnailResolver
import com.example.data.repository.YouTubeThumbnailHelper
import com.example.ui.components.SiteIconDiskCache
import com.example.ui.components.SiteIconResolver
import com.example.ui.screens.LegalDocument
import com.example.ui.screens.LegalLinkAction
import com.example.ui.screens.LegalLinkRouter
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory

class FollowUpFixesTest {

    @Test
    fun `YouTubeThumbnailHelper extracts video IDs from watch mobile youtu_be and shorts links`() {
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeThumbnailHelper.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeThumbnailHelper.extractVideoId("https://m.youtube.com/watch?feature=share&v=dQw4w9WgXcQ&t=12")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeThumbnailHelper.extractVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc123")
        )
        assertEquals(
            "abcDEF_1234",
            YouTubeThumbnailHelper.extractVideoId("https://www.youtube.com/shorts/abcDEF_1234")
        )
        assertNull(YouTubeThumbnailHelper.extractVideoId("https://www.youtube.com/@AtlasChannel"))
        assertNull(YouTubeThumbnailHelper.extractVideoId("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeThumbnailHelper.extractVideoId(null))
    }

    @Test
    fun `YouTubeThumbnailHelper builds maxresdefault primary and hqdefault fallback urls`() {
        val urls = YouTubeThumbnailHelper.thumbnailUrlsFor("https://youtu.be/dQw4w9WgXcQ")
        assertNotNull(urls)
        assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", urls?.maxResUrl)
        assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg", urls?.hqFallbackUrl)
    }

    @Test
    fun `SiteIconResolver maps all 8 Quick Access bundled sites and leaves unknown sites null`() {
        val bundledHosts = listOf(
            "https://www.google.com",
            "https://en.wikipedia.org/wiki/Kotlin",
            "https://github.com/trending",
            "https://www.bbc.com/news",
            "https://m.youtube.com/watch?v=12345678",
            "https://news.ycombinator.com",
            "https://www.reuters.com/world",
            "https://developer.mozilla.org/en-US/"
        )
        bundledHosts.forEach { url ->
            assertNotNull("Expected bundled drawable for $url", SiteIconResolver.bundledLogoResOrNull(url))
        }
        assertNull(SiteIconResolver.bundledLogoResOrNull("https://example.org/article"))
    }

    @Test
    fun `SiteIconResolver orders touch and manifest icons at or above 128px before html favicon and google s2`() {
        val html = """
            <html>
              <head>
                <link rel="icon" sizes="32x32" href="/favicon-32.png">
                <link rel="apple-touch-icon" sizes="180x180" href="/apple-touch-180.png">
                <link rel="manifest" href="/site.webmanifest">
              </head>
            </html>
        """.trimIndent()
        val parsed = SiteIconResolver.parseHtmlIcons(html, "https://example.org/news/today")
        assertEquals(listOf("https://example.org/site.webmanifest"), parsed.manifestUrls)

        val manifestJson = """
            {
              "name": "Example",
              "icons": [
                { "src": "/icons/icon-512.png", "sizes": "512x512", "type": "image/png" },
                { "src": "/icons/icon-96.png", "sizes": "96x96", "type": "image/png" }
              ]
            }
        """.trimIndent()
        val manifestIcons = SiteIconResolver.parseManifestIcons(
            manifestJson = manifestJson,
            manifestUrl = "https://example.org/site.webmanifest"
        )

        val ordered = SiteIconResolver.mergeCandidatesInPriorityOrder(
            customIconUrl = null,
            host = "example.org",
            touchIcons = parsed.touchIcons,
            manifestIcons = manifestIcons,
            htmlFavicons = parsed.htmlFavicons
        )

        assertEquals(
            listOf(
                "https://example.org/icons/icon-512.png",
                "https://example.org/apple-touch-180.png",
                "https://example.org/icons/icon-96.png",
                "https://example.org/favicon-32.png",
                "https://example.org/favicon.ico",
                "https://www.google.com/s2/favicons?domain=example.org&sz=128"
            ),
            ordered
        )
    }

    @Test
    fun `SiteIconDiskCache caches entries and enforces 200 entry limit`() {
        val tempRoot: File = createTempDirectory("site_icon_cache_test").toFile()
        try {
            val cache = SiteIconDiskCache(tempRoot, maxEntries = 200)
            for (i in 1..205) {
                cache.writeBytes("host_$i.example.com", byteArrayOf(1, 2, 3, i.toByte()))
            }
            assertEquals(200, cache.cachedEntryCount())
            val latest = cache.readBytes("host_205.example.com")
            assertNotNull(latest)
            assertEquals(4, latest?.size)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `RemoteAppConfig enables showContinueSection by default`() {
        assertTrue(RemoteAppConfig().showContinueSection)
    }

    @Test
    fun `BrowserDestination visibleEntries hides Discover when disabled and restores it when enabled`() {
        val disabled = com.example.browser.BrowserDestination.visibleEntries(discoverEnabled = false)
        assertEquals(
            listOf(
                com.example.browser.BrowserDestination.HOME,
                com.example.browser.BrowserDestination.DOWNLOADS,
                com.example.browser.BrowserDestination.BOOKMARKS,
                com.example.browser.BrowserDestination.SETTINGS
            ),
            disabled
        )
        val enabled = com.example.browser.BrowserDestination.visibleEntries(discoverEnabled = true)
        assertEquals(com.example.browser.BrowserDestination.entries.toList(), enabled)
    }

    @Test
    fun `GoogleDriveUrlHelper converts file d, open id, and uc id links and preserves others`() {
        assertEquals(
            "https://drive.google.com/thumbnail?id=1AbCdEfGhIjKlMnOpQr&sz=w1280",
            GoogleDriveUrlHelper.convertShareUrlIfNeeded(
                "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQr/view?usp=sharing"
            )
        )
        assertEquals(
            "https://drive.google.com/thumbnail?id=1AbCdEfGhIjKlMnOpQr&sz=w1280",
            GoogleDriveUrlHelper.convertShareUrlIfNeeded(
                "https://drive.google.com/open?id=1AbCdEfGhIjKlMnOpQr"
            )
        )
        assertEquals(
            "https://drive.google.com/thumbnail?id=1AbCdEfGhIjKlMnOpQr&sz=w1280",
            GoogleDriveUrlHelper.convertShareUrlIfNeeded(
                "https://drive.google.com/uc?export=download&id=1AbCdEfGhIjKlMnOpQr"
            )
        )
        val alreadyThumb = "https://drive.google.com/thumbnail?id=1AbCdEfGhIjKlMnOpQr&sz=w1280"
        assertEquals(alreadyThumb, GoogleDriveUrlHelper.convertShareUrlIfNeeded(alreadyThumb))
        val nonDrive = "https://cdn.example.com/images/hero.jpg"
        assertEquals(nonDrive, GoogleDriveUrlHelper.convertShareUrlIfNeeded(nonDrive))
    }

    @Test
    fun `OpenGraphHtmlParser follows priority order, resolves relative urls, decodes entities, and rejects non-http`() {
        val fullHtml = """
            <html><head>
              <link rel="image_src" href="/images/link-src.jpg">
              <meta name="twitter:image" content="/images/twitter.jpg">
              <meta property="og:image:secure_url" content="https://cdn.example.org/secure.jpg">
              <meta property="og:image" content="/media/hero.jpg?w=1200&amp;q=80">
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://example.org/media/hero.jpg?w=1200&q=80",
            OpenGraphHtmlParser.extractFirstImageUrl(fullHtml, "https://example.org/news/story")
        )

        val fallbackSecureHtml = """
            <html><head>
              <link rel="image_src" href="/images/link-src.jpg">
              <meta name="twitter:image" content="/images/twitter.jpg">
              <meta property="og:image:secure_url" content="//cdn.example.org/secure.jpg">
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://cdn.example.org/secure.jpg",
            OpenGraphHtmlParser.extractFirstImageUrl(fallbackSecureHtml, "https://example.org/news/story")
        )

        val twitterOnlyHtml = """
            <html><head>
              <link rel="image_src" href="/images/link-src.jpg">
              <meta name="twitter:image" content="twitter-card.png">
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://example.org/news/twitter-card.png",
            OpenGraphHtmlParser.extractFirstImageUrl(twitterOnlyHtml, "https://example.org/news/story")
        )

        val linkOnlyHtml = """
            <html><head>
              <meta property="og:image" content="data:image/png;base64,AAAA">
              <meta name="twitter:image" content="javascript:alert(1)">
              <link rel="alternate image_src" href="/fallback/img.webp">
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://example.org/fallback/img.webp",
            OpenGraphHtmlParser.extractFirstImageUrl(linkOnlyHtml, "https://example.org/news/story")
        )
    }

    @Test
    fun `OpenGraphThumbnailResolver caches success 7d, failure 1d, caps 300KB reads, and limits concurrency to 3`() = runBlocking {
        val store = InMemoryOgCacheStore()
        var currentNow = 1_000_000L
        val successFetches = AtomicInteger(0)
        val successUrl = "https://example.org/og-success-test"

        // First fetch -> miss -> fetched and cached
        val first = OpenGraphThumbnailResolver.resolveInternal(
            normalizedUrl = successUrl,
            cacheStore = store,
            nowProvider = { currentNow },
            useMemoryCache = false,
            fetcher = {
                successFetches.incrementAndGet()
                "https://cdn.example.org/pic1.jpg"
            }
        )
        assertEquals("https://cdn.example.org/pic1.jpg", first)
        assertEquals(1, successFetches.get())

        // Still within 7 days -> cache hit, no refetch
        currentNow += OpenGraphThumbnailResolver.SUCCESS_TTL_MS - 1_000L
        val cached = OpenGraphThumbnailResolver.resolveInternal(
            normalizedUrl = successUrl,
            cacheStore = store,
            nowProvider = { currentNow },
            useMemoryCache = false,
            fetcher = {
                successFetches.incrementAndGet()
                "https://cdn.example.org/pic2.jpg"
            }
        )
        assertEquals("https://cdn.example.org/pic1.jpg", cached)
        assertEquals(1, successFetches.get())

        // Past 7 days -> expired, refetches
        currentNow += 2_000L
        val refreshed = OpenGraphThumbnailResolver.resolveInternal(
            normalizedUrl = successUrl,
            cacheStore = store,
            nowProvider = { currentNow },
            useMemoryCache = false,
            fetcher = {
                successFetches.incrementAndGet()
                "https://cdn.example.org/pic2.jpg"
            }
        )
        assertEquals("https://cdn.example.org/pic2.jpg", refreshed)
        assertEquals(2, successFetches.get())

        // Failure TTL test (1 day)
        val failUrl = "https://example.org/og-failure-test"
        val failFetches = AtomicInteger(0)
        val fail1 = OpenGraphThumbnailResolver.resolveInternal(
            normalizedUrl = failUrl,
            cacheStore = store,
            nowProvider = { currentNow },
            useMemoryCache = false,
            fetcher = {
                failFetches.incrementAndGet()
                null
            }
        )
        assertNull(fail1)
        assertEquals(1, failFetches.get())

        currentNow += OpenGraphThumbnailResolver.FAILURE_TTL_MS - 1_000L
        val failCached = OpenGraphThumbnailResolver.resolveInternal(
            normalizedUrl = failUrl,
            cacheStore = store,
            nowProvider = { currentNow },
            useMemoryCache = false,
            fetcher = {
                failFetches.incrementAndGet()
                "https://cdn.example.org/recovered.jpg"
            }
        )
        assertNull(failCached)
        assertEquals(1, failFetches.get())

        currentNow += 2_000L
        val failExpired = OpenGraphThumbnailResolver.resolveInternal(
            normalizedUrl = failUrl,
            cacheStore = store,
            nowProvider = { currentNow },
            useMemoryCache = false,
            fetcher = {
                failFetches.incrementAndGet()
                "https://cdn.example.org/recovered.jpg"
            }
        )
        assertEquals("https://cdn.example.org/recovered.jpg", failExpired)
        assertEquals(2, failFetches.get())

        // Verify 300KB read cap
        assertEquals(300 * 1024, OpenGraphThumbnailResolver.MAX_HTML_BYTES)
        val oversized = ByteArray(400 * 1024) { 'a'.code.toByte() }
        val capped = OpenGraphThumbnailResolver.readAtMostBytes(
            ByteArrayInputStream(oversized),
            OpenGraphThumbnailResolver.MAX_HTML_BYTES
        )
        assertEquals(OpenGraphThumbnailResolver.MAX_HTML_BYTES, capped.size)

        // Verify concurrency cap of at most 3 parallel fetches
        assertEquals(3, OpenGraphThumbnailResolver.MAX_CONCURRENT_FETCHES)
        val activeCount = AtomicInteger(0)
        val peakActive = AtomicInteger(0)
        val jobs = (1..8).map { idx ->
            async {
                OpenGraphThumbnailResolver.resolveInternal(
                    normalizedUrl = "https://example.org/concurrent-$idx",
                    cacheStore = store,
                    nowProvider = { currentNow },
                    useMemoryCache = false,
                    fetcher = {
                        val active = activeCount.incrementAndGet()
                        peakActive.updateAndGet { prev -> maxOf(prev, active) }
                        delay(40)
                        activeCount.decrementAndGet()
                        "https://cdn.example.org/$idx.jpg"
                    }
                )
            }
        }
        jobs.awaitAll()
        assertTrue("Expected peak concurrent fetches <= 3, was ${peakActive.get()}", peakActive.get() <= 3)
        assertTrue("Expected multiple concurrent fetches >= 2, was ${peakActive.get()}", peakActive.get() >= 2)
    }

    @Test
    fun `WebViewPool DESKTOP_VIEWPORT_SCRIPT uses dynamic screen width over 1280 scaling and DOMContentLoaded plus load hooks`() {
        val script = WebViewPool.DESKTOP_VIEWPORT_SCRIPT
        assertTrue(script.contains("window.screen.width"))
        assertTrue(script.contains("screenW / 1280"))
        assertTrue(script.contains("scale / 2"))
        assertTrue(script.contains("width=1280, initial-scale="))
        assertTrue(script.contains("minimum-scale="))
        assertTrue(script.contains("maximum-scale=5, user-scalable=yes"))
        assertTrue(script.contains("DOMContentLoaded"))
        assertTrue(script.contains("addEventListener('load'"))
    }

    @Test
    fun `LegalDocument assetUrls use WebViewAssetLoader host and LegalLinkRouter routes links offline safely`() {
        assertEquals(
            "https://appassets.androidplatform.net/assets/legal/privacy_policy.html",
            LegalDocument.PRIVACY_POLICY.assetUrl
        )
        assertEquals(
            "https://appassets.androidplatform.net/assets/legal/terms_and_conditions.html",
            LegalDocument.TERMS_AND_CONDITIONS.assetUrl
        )

        assertEquals(
            LegalLinkAction.AllowAssetLoad,
            LegalLinkRouter.classify(LegalDocument.PRIVACY_POLICY.assetUrl)
        )
        assertEquals(
            LegalLinkAction.AllowAssetLoad,
            LegalLinkRouter.classify("${LegalDocument.TERMS_AND_CONDITIONS.assetUrl}#contact")
        )
        assertEquals(
            LegalLinkAction.OpenInNewBrowserTab("https://example.org/help"),
            LegalLinkRouter.classify("https://example.org/help")
        )
        assertEquals(
            LegalLinkAction.OpenInNewBrowserTab("http://example.org/info"),
            LegalLinkRouter.classify("http://example.org/info")
        )
        assertEquals(
            LegalLinkAction.OpenMailApp("mailto:support@example.com"),
            LegalLinkRouter.classify("mailto:support@example.com")
        )
        assertEquals(
            LegalLinkAction.OpenMailApp("mailto:[CONTACT EMAIL]"),
            LegalLinkRouter.classify("mailto:[CONTACT EMAIL]")
        )
        assertEquals(
            LegalLinkAction.Ignore,
            LegalLinkRouter.classify("file:///android_asset/legal/privacy_policy.html")
        )
        assertEquals(
            LegalLinkAction.Ignore,
            LegalLinkRouter.classify("javascript:alert(1)")
        )
    }

    @Test
    fun `Offline legal HTML asset files exist with light-dark CSS and required placeholders`() {
        val candidates = listOf(
            File("src/main/assets/legal"),
            File("app/src/main/assets/legal")
        )
        val legalDir = candidates.firstOrNull { it.isDirectory }
        assertNotNull("Expected legal assets directory to exist", legalDir)

        val privacyFile = File(legalDir, "privacy_policy.html")
        val termsFile = File(legalDir, "terms_and_conditions.html")
        assertTrue("Expected privacy_policy.html to exist", privacyFile.isFile)
        assertTrue("Expected terms_and_conditions.html to exist", termsFile.isFile)

        val privacyHtml = privacyFile.readText()
        val termsHtml = termsFile.readText()
        listOf(privacyHtml, termsHtml).forEach { html ->
            assertTrue(html.contains("prefers-color-scheme: dark"))
            assertTrue(html.contains("[DEVELOPER NAME]"))
            assertTrue(html.contains("[CONTACT EMAIL]"))
            assertTrue(html.contains("[EFFECTIVE DATE]"))
            assertTrue(html.contains("[WEBSITE]"))
        }
        assertTrue(termsHtml.contains("[GOVERNING LAW]"))
    }

    private class InMemoryOgCacheStore : OgThumbnailCacheStore {
        private val entries = mutableMapOf<String, Pair<Long, String?>>()

        override fun get(urlKey: String, nowMs: Long): OgCacheLookup {
            val entry = entries[urlKey] ?: return OgCacheLookup.Miss
            if (nowMs >= entry.first) {
                entries.remove(urlKey)
                return OgCacheLookup.Miss
            }
            return OgCacheLookup.Hit(entry.second)
        }

        override fun putSuccess(urlKey: String, imageUrl: String, nowMs: Long) {
            entries[urlKey] = (nowMs + OpenGraphThumbnailResolver.SUCCESS_TTL_MS) to imageUrl
        }

        override fun putFailure(urlKey: String, nowMs: Long) {
            entries[urlKey] = (nowMs + OpenGraphThumbnailResolver.FAILURE_TTL_MS) to null
        }
    }
}
