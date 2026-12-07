package com.example

import com.example.browser.UrlClassifier
import com.example.data.preferences.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlClassifierTest {

    @Test
    fun resolveInput_classifiesDomainsAndSearchQueries() {
        assertEquals(
            "https://wikipedia.org",
            UrlClassifier.resolveInput("wikipedia.org", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://www.google.com/search?q=kotlin+coroutines",
            UrlClassifier.resolveInput("kotlin coroutines", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://duckduckgo.com/?q=privacy+browser",
            UrlClassifier.resolveInput("privacy browser", SearchEngine.DUCKDUCKGO)
        )
        assertEquals(
            "https://example.com/news",
            UrlClassifier.resolveInput("http://example.com/news", SearchEngine.GOOGLE, httpsOnly = true)
        )
        assertEquals(
            "http://localhost:8080/admin",
            UrlClassifier.resolveInput("localhost:8080/admin", SearchEngine.GOOGLE)
        )
    }

    @Test
    fun urlHelpers_validateHttpsHostAndByteSizes() {
        assertTrue(UrlClassifier.isSecureUrl("https://github.com"))
        assertFalse(UrlClassifier.isSecureUrl("http://example.com"))
        assertEquals("en.wikipedia.org", UrlClassifier.extractHost("https://en.wikipedia.org/wiki/Main_Page"))
        assertEquals("github.com", UrlClassifier.extractHost("https://www.github.com/explore"))
        assertEquals("1.5 MB", UrlClassifier.formatBytes(1_572_864L))
    }

    @Test
    fun isValidExternalHttpUrl_acceptsHttpHttpsAndRejectsUnsafeSchemes() {
        assertTrue(UrlClassifier.isValidExternalHttpUrl("https://example.com/article"))
        assertTrue(UrlClassifier.isValidExternalHttpUrl("http://localhost:8080/feed"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl(""))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("   "))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("javascript:alert(1)"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("data:text/html,<h1>Hi</h1>"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("file:///sdcard/Download/test.html"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("ftp://example.com/file.zip"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("https:///missing-host"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("not a url"))
    }

    @Test
    fun rewriteForDesktopMode_rewritesKnownMobileHostsOnly() {
        assertEquals(
            "https://www.youtube.com/watch?v=abc",
            UrlClassifier.rewriteForDesktopMode("https://m.youtube.com/watch?v=abc")
        )
        assertEquals(
            "https://www.facebook.com/atlas",
            UrlClassifier.rewriteForDesktopMode("https://m.facebook.com/atlas")
        )
        assertEquals(
            "https://x.com/explore",
            UrlClassifier.rewriteForDesktopMode("https://mobile.twitter.com/explore")
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Kotlin",
            UrlClassifier.rewriteForDesktopMode("https://en.m.wikipedia.org/wiki/Kotlin")
        )
        assertNull(UrlClassifier.rewriteForDesktopMode("https://www.youtube.com/watch?v=abc"))
    }
}
