package com.example

import com.example.data.remote.RemoteAppConfig
import com.example.data.repository.YouTubeThumbnailHelper
import com.example.ui.components.SiteIconDiskCache
import com.example.ui.components.SiteIconResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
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
}
