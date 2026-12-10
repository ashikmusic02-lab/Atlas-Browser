package com.example

import com.example.browser.DefaultBrowserPromptPolicy
import com.example.browser.UrlClassifier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultBrowserPromptPolicyTest {

    private val sevenDaysMs = DefaultBrowserPromptPolicy.COOLDOWN_MS
    private val baseTimeMs = 1_780_000_000_000L

    private fun check(
        stateLoaded: Boolean = true,
        splashFinished: Boolean = true,
        isDefaultBrowser: Boolean = false,
        isHomeStartVisible: Boolean = true,
        isInterstitialLoadingOrShowing: Boolean = false,
        appLaunchCount: Int = 2,
        hasOpenedWebPage: Boolean = false,
        promptCompleted: Boolean = false,
        dismissCount: Int = 0,
        lastPromptAtMs: Long = 0L,
        nowMs: Long = baseTimeMs
    ): Boolean {
        return DefaultBrowserPromptPolicy.shouldShow(
            stateLoaded = stateLoaded,
            splashFinished = splashFinished,
            isDefaultBrowser = isDefaultBrowser,
            isHomeStartVisible = isHomeStartVisible,
            isInterstitialLoadingOrShowing = isInterstitialLoadingOrShowing,
            appLaunchCount = appLaunchCount,
            hasOpenedWebPage = hasOpenedWebPage,
            promptCompleted = promptCompleted,
            dismissCount = dismissCount,
            lastPromptAtMs = lastPromptAtMs,
            nowMs = nowMs
        )
    }

    @Test
    fun firstLaunch_beforeOpeningAnyWebPage_doesNotShowPrompt() {
        assertFalse(
            check(
                appLaunchCount = 1,
                hasOpenedWebPage = false
            )
        )
    }

    @Test
    fun firstLaunch_afterOpeningWebPage_showsPromptOnHomeStart() {
        assertTrue(
            check(
                appLaunchCount = 1,
                hasOpenedWebPage = true
            )
        )
    }

    @Test
    fun secondLaunch_evenWithoutOpenedPageYet_showsPrompt() {
        assertTrue(
            check(
                appLaunchCount = 2,
                hasOpenedWebPage = false
            )
        )
    }

    @Test
    fun alreadyDefaultBrowser_neverShowsPrompt() {
        assertFalse(
            check(
                isDefaultBrowser = true,
                appLaunchCount = 5,
                hasOpenedWebPage = true
            )
        )
    }

    @Test
    fun afterDismissal_waitsFullSevenDaysBeforePromptingAgain() {
        assertFalse(
            check(
                dismissCount = 1,
                lastPromptAtMs = baseTimeMs,
                nowMs = baseTimeMs + 1_000L
            )
        )
        assertFalse(
            check(
                dismissCount = 1,
                lastPromptAtMs = baseTimeMs,
                nowMs = baseTimeMs + sevenDaysMs - 1L
            )
        )
        assertTrue(
            check(
                dismissCount = 1,
                lastPromptAtMs = baseTimeMs,
                nowMs = baseTimeMs + sevenDaysMs
            )
        )
    }

    @Test
    fun secondDismissal_allowsThirdPromptAfterSevenDays() {
        assertFalse(
            check(
                dismissCount = 2,
                lastPromptAtMs = baseTimeMs,
                nowMs = baseTimeMs + sevenDaysMs - 60_000L
            )
        )
        assertTrue(
            check(
                dismissCount = 2,
                lastPromptAtMs = baseTimeMs,
                nowMs = baseTimeMs + sevenDaysMs
            )
        )
    }

    @Test
    fun afterThreePrompts_neverShowsAgain() {
        assertFalse(
            check(
                dismissCount = 3,
                lastPromptAtMs = baseTimeMs,
                nowMs = baseTimeMs + (sevenDaysMs * 10)
            )
        )
        assertFalse(
            check(
                dismissCount = 4,
                lastPromptAtMs = baseTimeMs,
                nowMs = baseTimeMs + (sevenDaysMs * 20)
            )
        )
    }

    @Test
    fun promptCompleted_neverShowsAgain() {
        assertFalse(
            check(
                promptCompleted = true,
                appLaunchCount = 3,
                hasOpenedWebPage = true,
                dismissCount = 0
            )
        )
    }

    @Test
    fun blockedWhenSplashActive_orStateNotLoaded_orNotHomeStart_orAdBusy() {
        assertFalse(check(stateLoaded = false))
        assertFalse(check(splashFinished = false))
        assertFalse(check(isHomeStartVisible = false))
        assertFalse(check(isInterstitialLoadingOrShowing = true))
    }

    @Test
    fun externalActionViewUrls_acceptOnlyValidHttpAndHttps() {
        assertTrue(UrlClassifier.isValidExternalHttpUrl("https://example.com/article?id=1"))
        assertTrue(UrlClassifier.isValidExternalHttpUrl("http://example.com"))

        assertFalse(UrlClassifier.isValidExternalHttpUrl(""))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("javascript:alert(1)"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("file:///sdcard/secret.html"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("content://com.android.provider/file"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("data:text/html,<h1>Hi</h1>"))
        assertFalse(UrlClassifier.isValidExternalHttpUrl("intent://scan/#Intent;end"))
    }
}
