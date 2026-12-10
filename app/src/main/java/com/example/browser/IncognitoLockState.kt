package com.example.browser

/**
 * Pure, JVM-testable state machine governing Incognito background locking,
 * short-lived suppression during app-initiated system launches, lock overlay visibility,
 * and FLAG_SECURE window protection decisions.
 */
class IncognitoLockState(
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val suppressWindowMs: Long = DEFAULT_SUPPRESS_WINDOW_MS
) {
    var isLocked: Boolean = false
        private set

    private var suppressArmed: Boolean = false
    private var suppressUntilMs: Long = 0L
    private var pausedWhileSuppressed: Boolean = false

    fun isSuppressArmed(): Boolean {
        if (!suppressArmed) return false
        if (nowProvider() > suppressUntilMs) {
            clearSuppressFlag()
            return false
        }
        return true
    }

    fun suppressLockOnce(durationMs: Long = suppressWindowMs) {
        suppressArmed = true
        suppressUntilMs = nowProvider() + durationMs.coerceAtLeast(0L)
        pausedWhileSuppressed = false
    }

    fun onActivityPaused() {
        if (suppressArmed) {
            pausedWhileSuppressed = true
        }
    }

    fun onActivityResumed() {
        if (suppressArmed && pausedWhileSuppressed) {
            clearSuppressFlag()
        }
    }

    fun clearSuppressFlag() {
        suppressArmed = false
        suppressUntilMs = 0L
        pausedWhileSuppressed = false
    }

    /**
     * Evaluates background transition (ProcessLifecycleOwner ON_STOP).
     * Returns true if Incognito is now locked.
     */
    fun onAppBackgrounded(
        lockEnabled: Boolean,
        hasIncognitoTabs: Boolean,
        isChangingConfigurations: Boolean = false
    ): Boolean {
        if (isChangingConfigurations) {
            return isLocked
        }
        if (!lockEnabled || !hasIncognitoTabs) {
            clearSuppressFlag()
            isLocked = false
            return false
        }
        val now = nowProvider()
        if (suppressArmed && now <= suppressUntilMs) {
            clearSuppressFlag()
            return isLocked
        }
        clearSuppressFlag()
        isLocked = true
        return true
    }

    fun onAppForegrounded(lockEnabled: Boolean, hasIncognitoTabs: Boolean) {
        clearSuppressFlag()
        if (!lockEnabled || !hasIncognitoTabs) {
            isLocked = false
        }
    }

    fun onIncognitoTabsChanged(hasIncognitoTabs: Boolean) {
        if (!hasIncognitoTabs) {
            isLocked = false
        }
    }

    fun onSettingChanged(lockEnabled: Boolean) {
        if (!lockEnabled) {
            isLocked = false
        }
    }

    fun onUnlockSucceeded() {
        isLocked = false
        clearSuppressFlag()
    }

    fun onUnlockFailedOrCancelled() {
        // Deliberately remains locked until successful auth or all Incognito tabs are closed.
    }

    fun shouldShowLockOverlay(
        lockEnabled: Boolean,
        hasIncognitoTabs: Boolean,
        destinationIsHome: Boolean,
        activeTabIsIncognito: Boolean,
        tabSwitcherVisible: Boolean,
        tabSwitcherShowingIncognito: Boolean,
        attemptingOpenIncognito: Boolean = false
    ): Boolean {
        if (!lockEnabled || !isLocked || !hasIncognitoTabs) return false
        return attemptingOpenIncognito ||
            (tabSwitcherVisible && tabSwitcherShowingIncognito) ||
            (!tabSwitcherVisible && destinationIsHome && activeTabIsIncognito)
    }

    companion object {
        const val DEFAULT_SUPPRESS_WINDOW_MS = 30_000L

        fun shouldSetFlagSecure(
            blockScreenshotsInIncognito: Boolean,
            lockOverlayVisible: Boolean,
            destinationIsHome: Boolean,
            activeTabIsIncognito: Boolean,
            tabSwitcherVisible: Boolean,
            tabSwitcherShowingIncognito: Boolean
        ): Boolean {
            if (lockOverlayVisible) return true
            if (!blockScreenshotsInIncognito) return false
            if (tabSwitcherVisible) return tabSwitcherShowingIncognito
            return destinationIsHome && activeTabIsIncognito
        }
    }
}
