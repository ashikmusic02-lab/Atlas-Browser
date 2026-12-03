package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.browser.UrlClassifier
import com.example.data.preferences.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Atlas Browser", appName)
    }

    @Test
    fun `url classifier distinguishes urls from search queries`() {
        assertEquals(
            "https://wikipedia.org",
            UrlClassifier.resolveInput("wikipedia.org", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://www.google.com/search?q=kotlin+coroutines",
            UrlClassifier.resolveInput("kotlin coroutines", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://example.com/news",
            UrlClassifier.resolveInput("http://example.com/news", SearchEngine.GOOGLE, httpsOnly = true)
        )
        assertTrue(UrlClassifier.isSecureUrl("https://github.com"))
        assertFalse(UrlClassifier.isSecureUrl("http://example.com"))
        assertEquals("en.wikipedia.org", UrlClassifier.extractHost("https://en.wikipedia.org/wiki/Main_Page"))
    }
}
