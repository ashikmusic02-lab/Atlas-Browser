package com.example.browser

object DefaultBrowserPromptPolicy {

    const val MAX_PROMPTS = 3
    const val COOLDOWN_MS = 7L * 24L * 60L * 60L * 1000L

    fun shouldShow(
        stateLoaded: Boolean,
        splashFinished: Boolean,
        isDefaultBrowser: Boolean,
        isHomeStartVisible: Boolean,
        isInterstitialLoadingOrShowing: Boolean,
        appLaunchCount: Int,
        hasOpenedWebPage: Boolean,
        promptCompleted: Boolean,
        dismissCount: Int,
        lastPromptAtMs: Long,
        nowMs: Long
    ): Boolean {
        if (!stateLoaded) return false
        if (!splashFinished) return false
        if (isDefaultBrowser) return false
        if (!isHomeStartVisible) return false
        if (isInterstitialLoadingOrShowing) return false
        if (promptCompleted) return false
        if (dismissCount >= MAX_PROMPTS) return false

        val hasMinimumEngagement = appLaunchCount >= 2 || hasOpenedWebPage
        if (!hasMinimumEngagement) return false

        if (dismissCount > 0 && lastPromptAtMs > 0L) {
            val elapsedMs = nowMs - lastPromptAtMs
            if (elapsedMs < COOLDOWN_MS) return false
        }

        return true
    }
}
