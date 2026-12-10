package com.example

import com.example.browser.WebViewPool
import com.example.data.remote.RemoteAppConfig
import com.example.data.repository.BloggerThumbnailHelper
import com.example.data.repository.GoogleDriveUrlHelper
import com.example.data.repository.InMemoryCookieJar
import com.example.data.repository.OgCacheLookup
import com.example.data.repository.OgFetchOutcome
import com.example.data.repository.OgThumbnailCacheStore
import com.example.data.repository.OpenGraphHtmlParser
import com.example.data.repository.OpenGraphThumbnailResolver
import com.example.data.repository.YouTubeThumbnailHelper
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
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
    fun `OpenGraphThumbnailResolver caches success 7d, no-image 1h, never caches transient failure, caps 600KB reads, and limits concurrency to 3`() = runBlocking {
        assertEquals(10L, OpenGraphThumbnailResolver.TIMEOUT_SECONDS)
        assertEquals(6, OpenGraphThumbnailResolver.MAX_REDIRECTS)
        assertEquals(1L * 60 * 60 * 1000, OpenGraphThumbnailResolver.FAILURE_TTL_MS)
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

        // Transient failure (timeout/network error) must NOT be cached
        val transientUrl = "https://example.org/og-transient-test"
        val transientFetches = AtomicInteger(0)
        val transientFirst = OpenGraphThumbnailResolver.resolveOutcomeInternal(
            normalizedUrl = transientUrl,
            cacheStore = store,
            nowProvider = { currentNow },
            useMemoryCache = false,
            outcomeFetcher = {
                transientFetches.incrementAndGet()
                OgFetchOutcome.TransientFailure
            }
        )
        assertNull(transientFirst)
        assertEquals(OgCacheLookup.Miss, store.get(transientUrl, currentNow))
        val transientRetry = OpenGraphThumbnailResolver.resolveOutcomeInternal(
            normalizedUrl = transientUrl,
            cacheStore = store,
            nowProvider = { currentNow },
            useMemoryCache = false,
            outcomeFetcher = {
                transientFetches.incrementAndGet()
                OgFetchOutcome.Found("https://cdn.example.org/recovered-after-timeout.jpg", "og:image")
            }
        )
        assertEquals("https://cdn.example.org/recovered-after-timeout.jpg", transientRetry)
        assertEquals(2, transientFetches.get())

        // Verify 600KB read cap
        assertEquals(600 * 1024, OpenGraphThumbnailResolver.MAX_HTML_BYTES)
        val oversized = ByteArray(700 * 1024) { 'a'.code.toByte() }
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
    fun `OpenGraphHtmlParser supports itemprop, JSON-LD formats, and qualified post-body img fallbacks`() {
        // 1. itemprop="image" and itemprop="image_url"
        val itemPropHtml = """
            <html><head>
              <meta itemprop="image" content="https://cdn.example.org/itemprop-cover.jpg">
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://cdn.example.org/itemprop-cover.jpg",
            OpenGraphHtmlParser.extractFirstImageUrl(itemPropHtml, "https://example.org/post")
        )

        val itemPropUrlHtml = """
            <html><head>
              <meta itemprop="image_url" content="/assets/itemprop-url.jpg">
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://example.org/assets/itemprop-url.jpg",
            OpenGraphHtmlParser.extractFirstImageUrl(itemPropUrlHtml, "https://example.org/post")
        )

        // 2. JSON-LD string, array, object with url, and @graph
        val jsonLdStringHtml = """
            <html><head>
              <script type="application/ld+json">
                {"@context":"https://schema.org","@type":"BlogPosting","image":"https://cdn.example.org/ld-str.jpg"}
              </script>
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://cdn.example.org/ld-str.jpg",
            OpenGraphHtmlParser.extractFirstImageUrl(jsonLdStringHtml, "https://example.org/post")
        )

        val jsonLdArrayHtml = """
            <html><head>
              <script type="application/ld+json">
                {"@type":"NewsArticle","image":["https://cdn.example.org/ld-arr-1.jpg","https://cdn.example.org/ld-arr-2.jpg"]}
              </script>
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://cdn.example.org/ld-arr-1.jpg",
            OpenGraphHtmlParser.extractFirstImageUrl(jsonLdArrayHtml, "https://example.org/post")
        )

        val jsonLdObjectHtml = """
            <html><head>
              <script type="application/ld+json">
                {"@graph":[{"@type":"WebSite"},{"@type":"BlogPosting","image":{"@type":"ImageObject","url":"https://cdn.example.org/ld-obj.webp"}}]}
              </script>
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://cdn.example.org/ld-obj.webp",
            OpenGraphHtmlParser.extractFirstImageUrl(jsonLdObjectHtml, "https://example.org/post")
        )

        // 3. First qualifying <img> inside post-body / entry-content / article
        val postBodyHtml = """
            <html><body>
              <header><img src="https://example.org/header-banner.jpg" width="800" height="400"></header>
              <div class="post-body entry-content">
                <img src="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" />
                <img src="https://example.org/images/author-avatar.png" class="avatar" width="300" height="300" />
                <img src="https://example.org/images/tiny-thumb.jpg" width="120" height="120" />
                <img src="https://example.org/images/site-logo.png" alt="Site Logo" width="400" height="400" />
                <img src="https://example.org/images/emoji-heart.png" class="emoji" />
                <img src="https://example.org/images/tracker-pixel.gif" />
                <img src="https://blogger.googleusercontent.com/img/b/R29vZ2xl/AVvXsTest/s320/article-hero.jpg" width="320" height="240" />
              </div>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://blogger.googleusercontent.com/img/b/R29vZ2xl/AVvXsTest/s1280/article-hero.jpg",
            OpenGraphHtmlParser.extractFirstImageUrl(postBodyHtml, "https://myblog.blogspot.com/2026/05/post.html")
        )

        // Ignore data: URIs completely even inside <article>
        val articleWithOnlyInvalid = """
            <html><body><article>
              <img src="data:image/png;base64,AAA" />
              <img src="https://example.org/favicon.png" />
            </article></body></html>
        """.trimIndent()
        assertNull(OpenGraphHtmlParser.extractFirstImageUrl(articleWithOnlyInvalid, "https://example.org/a"))
    }

    @Test
    fun `BloggerThumbnailHelper upgrades sizes, rewrites m=0, builds feed urls, and parses Blogger feeds`() {
        // Host & HTML markers
        assertTrue(BloggerThumbnailHelper.isBloggerHost("https://myblog.blogspot.com/2026/01/hello.html"))
        assertTrue(BloggerThumbnailHelper.hasBloggerMarkers("<meta name='generator' content='blogger' />"))
        assertTrue(BloggerThumbnailHelper.hasBloggerMarkers("<link href='https://www.blogger.com/static/v1/widgets/style.css'>"))

        // m=0 param helper preserving other query parameters
        assertEquals(
            "https://myblog.blogspot.com/2026/01/post.html?m=0",
            BloggerThumbnailHelper.withMobileZeroParam("https://myblog.blogspot.com/2026/01/post.html")
        )
        assertEquals(
            "https://myblog.blogspot.com/2026/01/post.html?utm=1&m=0#top",
            BloggerThumbnailHelper.withMobileZeroParam("https://myblog.blogspot.com/2026/01/post.html?m=1&utm=1#top")
        )

        // Size upgrade rules
        assertEquals(
            "https://1.bp.blogspot.com/-abc/def/ghi/jkl/s1280/photo.jpg",
            BloggerThumbnailHelper.upgradeBloggerImageUrlIfNeeded("https://1.bp.blogspot.com/-abc/def/ghi/jkl/s320/photo.jpg")
        )
        assertEquals(
            "https://blogger.googleusercontent.com/img/b/R29vZ2xl/AVvXsKey/s1280/cover.webp",
            BloggerThumbnailHelper.upgradeBloggerImageUrlIfNeeded("https://blogger.googleusercontent.com/img/b/R29vZ2xl/AVvXsKey/w400-h300-p-k-no-nu/cover.webp")
        )
        assertEquals(
            "https://blogger.googleusercontent.com/img/a/AVvXsKey=w1280-h720-c",
            BloggerThumbnailHelper.upgradeBloggerImageUrlIfNeeded("https://blogger.googleusercontent.com/img/a/AVvXsKey=w400-h300-p-k-no-nu")
        )
        assertEquals(
            "https://blogger.googleusercontent.com/img/a/AVvXsKey=w1280-h720-c",
            BloggerThumbnailHelper.upgradeBloggerImageUrlIfNeeded("https://blogger.googleusercontent.com/img/a/AVvXsKey=s320")
        )
        // Non-Blogger URLs remain untouched
        assertEquals(
            "https://cdn.example.org/images/s320/hero.jpg",
            BloggerThumbnailHelper.upgradeBloggerImageUrlIfNeeded("https://cdn.example.org/images/s320/hero.jpg")
        )

        // Feed URL construction
        assertEquals(
            "https://www.customblog.com/feeds/posts/default?alt=json&max-results=1&path=%2F2026%2F05%2Fstory.html",
            BloggerThumbnailHelper.buildBloggerFeedUrl("https://www.customblog.com/2026/05/story.html?m=1")
        )

        // Feed JSON extraction: prefers media$thumbnail.url, upgrades size
        val feedWithThumb = """
            {
              "feed": {
                "entry": [{
                  "media${'$'}thumbnail": {"url": "https://blogger.googleusercontent.com/img/b/R29vZ2xl/AVvXsKey/s72-c/thumb.jpg"},
                  "content": {"${'$'}t": "<p>Text</p><img src=\"https://cdn.example.org/body.jpg\">"}
                }]
              }
            }
        """.trimIndent()
        assertEquals(
            "https://blogger.googleusercontent.com/img/b/R29vZ2xl/AVvXsKey/s1280/thumb.jpg",
            BloggerThumbnailHelper.extractImageFromBloggerFeedJson(feedWithThumb, "https://myblog.blogspot.com/2026/05/story.html")
        )

        // Feed JSON extraction: falls back to first <img> in content.$t
        val feedWithBodyImgOnly = """
            {
              "feed": {
                "entry": [{
                  "content": {"${'$'}t": "<div><img src=\"https://3.bp.blogspot.com/-abc/xyz/s640/post-photo.png\" width=\"640\" height=\"360\" /></div>"}
                }]
              }
            }
        """.trimIndent()
        assertEquals(
            "https://3.bp.blogspot.com/-abc/xyz/s1280/post-photo.png",
            BloggerThumbnailHelper.extractImageFromBloggerFeedJson(feedWithBodyImgOnly, "https://myblog.blogspot.com/2026/05/story.html")
        )
    }

    @Test
    fun `InMemoryCookieJar persists valid host cookies and discards expired ones`() {
        val jar = InMemoryCookieJar()
        val url = "https://myblog.blogspot.com/2026/05/post.html".toHttpUrl()
        val validCookie = Cookie.Builder()
            .domain("blogspot.com")
            .path("/")
            .name("session")
            .value("abc123")
            .expiresAt(System.currentTimeMillis() + 60_000L)
            .secure()
            .build()
        val expiredCookie = Cookie.Builder()
            .domain("blogspot.com")
            .path("/")
            .name("stale")
            .value("old")
            .expiresAt(System.currentTimeMillis() - 1_000L)
            .secure()
            .build()

        jar.saveFromResponse(url, listOf(validCookie, expiredCookie))
        val loaded = jar.loadForRequest(url)
        assertEquals(1, loaded.size)
        assertEquals("session", loaded.first().name)
        assertEquals("abc123", loaded.first().value)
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
