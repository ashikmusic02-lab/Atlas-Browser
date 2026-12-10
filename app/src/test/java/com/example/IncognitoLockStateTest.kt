package com.example

import com.example.browser.IncognitoLockState
import com.example.data.preferences.BrowserSettings
import com.example.ui.screens.DeviceAuthSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncognitoLockStateTest {

    @Test
    fun `browser settings default values match privacy requirements`() {
        val defaults = BrowserSettings()
        assertTrue(defaults.blockScreenshotsInIncognito)
        assertFalse(defaults.lockIncognitoWhenLeaving)
        assertEquals(
            "Set a screen lock (PIN, pattern, password or fingerprint) in your phone settings to use this.",
            DeviceAuthSupport.MESSAGE_DEVICE_LOCK_REQUIRED
        )
    }

    @Test
    fun `does not lock on background when setting is disabled`() {
        val state = IncognitoLockState()
        val locked = state.onAppBackgrounded(
            lockEnabled = false,
            hasIncognitoTabs = true,
            isChangingConfigurations = false
        )
        assertFalse(locked)
        assertFalse(state.isLocked)
    }

    @Test
    fun `does not lock on background when there are no incognito tabs`() {
        val state = IncognitoLockState()
        val locked = state.onAppBackgrounded(
            lockEnabled = true,
            hasIncognitoTabs = false,
            isChangingConfigurations = false
        )
        assertFalse(locked)
        assertFalse(state.isLocked)
    }

    @Test
    fun `locks on background when setting enabled and incognito tab exists`() {
        val state = IncognitoLockState()
        val locked = state.onAppBackgrounded(
            lockEnabled = true,
            hasIncognitoTabs = true,
            isChangingConfigurations = false
        )
        assertTrue(locked)
        assertTrue(state.isLocked)
    }

    @Test
    fun `does not lock during rotation or configuration changes`() {
        val state = IncognitoLockState()
        val locked = state.onAppBackgrounded(
            lockEnabled = true,
            hasIncognitoTabs = true,
            isChangingConfigurations = true
        )
        assertFalse(locked)
        assertFalse(state.isLocked)
    }

    @Test
    fun `suppressLockOnce skips background locking inside time window and clears afterwards`() {
        var clock = 1_000L
        val state = IncognitoLockState(nowProvider = { clock }, suppressWindowMs = 30_000L)

        state.suppressLockOnce()
        assertTrue(state.isSuppressArmed())

        clock += 5_000L
        val lockedDuringPicker = state.onAppBackgrounded(
            lockEnabled = true,
            hasIncognitoTabs = true
        )
        assertFalse(lockedDuringPicker)
        assertFalse(state.isLocked)
        assertFalse(state.isSuppressArmed())

        clock += 1_000L
        val lockedOnNextRealBackground = state.onAppBackgrounded(
            lockEnabled = true,
            hasIncognitoTabs = true
        )
        assertTrue(lockedOnNextRealBackground)
        assertTrue(state.isLocked)
    }

    @Test
    fun `expired suppress window no longer prevents locking`() {
        var clock = 1_000L
        val state = IncognitoLockState(nowProvider = { clock }, suppressWindowMs = 10_000L)

        state.suppressLockOnce()
        clock += 15_000L

        assertFalse(state.isSuppressArmed())
        assertTrue(
            state.onAppBackgrounded(
                lockEnabled = true,
                hasIncognitoTabs = true
            )
        )
    }

    @Test
    fun `quick canceled activity pause and resume clears unused suppress flag`() {
        var clock = 1_000L
        val state = IncognitoLockState(nowProvider = { clock }, suppressWindowMs = 30_000L)

        state.suppressLockOnce()
        state.onActivityPaused()
        state.onActivityResumed()

        assertFalse(state.isSuppressArmed())
        assertTrue(
            state.onAppBackgrounded(
                lockEnabled = true,
                hasIncognitoTabs = true
            )
        )
    }

    @Test
    fun `unlock succeeds clears lock until next background while failure keeps locked`() {
        val state = IncognitoLockState()
        state.onAppBackgrounded(lockEnabled = true, hasIncognitoTabs = true)
        assertTrue(state.isLocked)

        state.onUnlockFailedOrCancelled()
        assertTrue(state.isLocked)

        state.onUnlockSucceeded()
        assertFalse(state.isLocked)

        state.onAppForegrounded(lockEnabled = true, hasIncognitoTabs = true)
        assertFalse(state.isLocked)

        state.onAppBackgrounded(lockEnabled = true, hasIncognitoTabs = true)
        assertTrue(state.isLocked)
    }

    @Test
    fun `lock clears when all incognito tabs close or setting is disabled`() {
        val state = IncognitoLockState()
        state.onAppBackgrounded(lockEnabled = true, hasIncognitoTabs = true)
        assertTrue(state.isLocked)

        state.onIncognitoTabsChanged(hasIncognitoTabs = false)
        assertFalse(state.isLocked)

        state.onAppBackgrounded(lockEnabled = true, hasIncognitoTabs = true)
        assertTrue(state.isLocked)
        state.onSettingChanged(lockEnabled = false)
        assertFalse(state.isLocked)
    }

    @Test
    fun `shouldShowLockOverlay blocks incognito views while keeping normal tabs and non-home routes usable`() {
        val state = IncognitoLockState()
        state.onAppBackgrounded(lockEnabled = true, hasIncognitoTabs = true)

        assertTrue(
            state.shouldShowLockOverlay(
                lockEnabled = true,
                hasIncognitoTabs = true,
                destinationIsHome = true,
                activeTabIsIncognito = true,
                tabSwitcherVisible = false,
                tabSwitcherShowingIncognito = false
            )
        )

        assertFalse(
            state.shouldShowLockOverlay(
                lockEnabled = true,
                hasIncognitoTabs = true,
                destinationIsHome = true,
                activeTabIsIncognito = false,
                tabSwitcherVisible = false,
                tabSwitcherShowingIncognito = false
            )
        )

        assertFalse(
            state.shouldShowLockOverlay(
                lockEnabled = true,
                hasIncognitoTabs = true,
                destinationIsHome = false,
                activeTabIsIncognito = true,
                tabSwitcherVisible = false,
                tabSwitcherShowingIncognito = false
            )
        )

        assertTrue(
            state.shouldShowLockOverlay(
                lockEnabled = true,
                hasIncognitoTabs = true,
                destinationIsHome = false,
                activeTabIsIncognito = false,
                tabSwitcherVisible = true,
                tabSwitcherShowingIncognito = true
            )
        )

        assertFalse(
            state.shouldShowLockOverlay(
                lockEnabled = true,
                hasIncognitoTabs = true,
                destinationIsHome = true,
                activeTabIsIncognito = true,
                tabSwitcherVisible = true,
                tabSwitcherShowingIncognito = false
            )
        )

        assertTrue(
            state.shouldShowLockOverlay(
                lockEnabled = true,
                hasIncognitoTabs = true,
                destinationIsHome = true,
                activeTabIsIncognito = false,
                tabSwitcherVisible = false,
                tabSwitcherShowingIncognito = false,
                attemptingOpenIncognito = true
            )
        )
    }

    @Test
    fun `shouldSetFlagSecure follows incognito visibility, switcher group, lock overlay, and setting`() {
        assertTrue(
            IncognitoLockState.shouldSetFlagSecure(
                blockScreenshotsInIncognito = true,
                lockOverlayVisible = false,
                destinationIsHome = true,
                activeTabIsIncognito = true,
                tabSwitcherVisible = false,
                tabSwitcherShowingIncognito = false
            )
        )

        assertFalse(
            IncognitoLockState.shouldSetFlagSecure(
                blockScreenshotsInIncognito = true,
                lockOverlayVisible = false,
                destinationIsHome = true,
                activeTabIsIncognito = false,
                tabSwitcherVisible = false,
                tabSwitcherShowingIncognito = false
            )
        )

        assertTrue(
            IncognitoLockState.shouldSetFlagSecure(
                blockScreenshotsInIncognito = true,
                lockOverlayVisible = false,
                destinationIsHome = false,
                activeTabIsIncognito = false,
                tabSwitcherVisible = true,
                tabSwitcherShowingIncognito = true
            )
        )

        assertFalse(
            IncognitoLockState.shouldSetFlagSecure(
                blockScreenshotsInIncognito = true,
                lockOverlayVisible = false,
                destinationIsHome = true,
                activeTabIsIncognito = true,
                tabSwitcherVisible = true,
                tabSwitcherShowingIncognito = false
            )
        )

        assertFalse(
            IncognitoLockState.shouldSetFlagSecure(
                blockScreenshotsInIncognito = false,
                lockOverlayVisible = false,
                destinationIsHome = true,
                activeTabIsIncognito = true,
                tabSwitcherVisible = false,
                tabSwitcherShowingIncognito = false
            )
        )

        assertTrue(
            IncognitoLockState.shouldSetFlagSecure(
                blockScreenshotsInIncognito = false,
                lockOverlayVisible = true,
                destinationIsHome = true,
                activeTabIsIncognito = true,
                tabSwitcherVisible = false,
                tabSwitcherShowingIncognito = false
            )
        )
    }
}
