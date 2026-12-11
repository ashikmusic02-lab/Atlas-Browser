package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashTimingTest {

    @Test
    fun `splash timing constants match requested cold start durations`() {
        assertEquals(3000, SplashTiming.MASTER_DURATION_MS)
        assertEquals(1300L, SplashTiming.POST_MASTER_HOLD_MS)
        assertEquals(4300L, SplashTiming.MIN_SPLASH_VISIBLE_MS)
        assertEquals(250, SplashTiming.FADE_OUT_DURATION_MS)
        assertEquals(1300L, SplashTiming.STATIC_ANIMATIONS_DISABLED_HOLD_MS)
        assertEquals(1500L, SplashTiming.EXTRA_READY_WAIT_MAX_MS)
        assertEquals(2500L, SplashTiming.SYSTEM_SPLASH_MAX_HOLD_MS)
    }

    @Test
    fun `remainingSystemSplashWaitMs clamps within 0 to SYSTEM_SPLASH_MAX_HOLD_MS`() {
        assertEquals(2500L, SplashTiming.remainingSystemSplashWaitMs(-100L))
        assertEquals(2500L, SplashTiming.remainingSystemSplashWaitMs(0L))
        assertEquals(1700L, SplashTiming.remainingSystemSplashWaitMs(800L))
        assertEquals(0L, SplashTiming.remainingSystemSplashWaitMs(2500L))
        assertEquals(0L, SplashTiming.remainingSystemSplashWaitMs(4000L))
    }

    @Test
    fun `shouldFinishPostMasterHold requires at least 1300ms hold even when ready`() {
        assertFalse(SplashTiming.shouldFinishPostMasterHold(holdElapsedMs = 0L, isAppReady = true))
        assertFalse(SplashTiming.shouldFinishPostMasterHold(holdElapsedMs = 1299L, isAppReady = true))
        assertTrue(SplashTiming.shouldFinishPostMasterHold(holdElapsedMs = 1300L, isAppReady = true))
        assertTrue(SplashTiming.shouldFinishPostMasterHold(holdElapsedMs = 2000L, isAppReady = true))
    }

    @Test
    fun `shouldFinishPostMasterHold waits up to 1500ms extra when app is not ready yet`() {
        assertFalse(SplashTiming.shouldFinishPostMasterHold(holdElapsedMs = 1300L, isAppReady = false))
        assertFalse(SplashTiming.shouldFinishPostMasterHold(holdElapsedMs = 2799L, isAppReady = false))
        assertTrue(SplashTiming.shouldFinishPostMasterHold(holdElapsedMs = 2800L, isAppReady = false))
        assertTrue(SplashTiming.shouldFinishPostMasterHold(holdElapsedMs = 3500L, isAppReady = false))
    }
}
