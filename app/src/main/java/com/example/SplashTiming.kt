package com.example

import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log

/**
 * Cold-start splash timing policy & lightweight elapsed-ms logger.
 * Designed so core timing constants and hold decisions can be unit-tested on the JVM.
 */
object SplashTiming {
    private const val TAG = "UjanSplash"

    const val MASTER_DURATION_MS = 3000
    const val POST_MASTER_HOLD_MS = 1300L
    const val MIN_SPLASH_VISIBLE_MS = MASTER_DURATION_MS + POST_MASTER_HOLD_MS
    const val FADE_OUT_DURATION_MS = 250
    const val SYSTEM_SPLASH_MAX_HOLD_MS = 2500L
    const val EXTRA_READY_WAIT_MAX_MS = 1500L
    const val STATIC_ANIMATIONS_DISABLED_HOLD_MS = 1300L

    private val fallbackStartMs: Long = runCatching {
        SystemClock.elapsedRealtime()
    }.getOrDefault(0L)

    fun elapsedSinceProcessStartMs(): Long {
        val nowMs = SystemClock.elapsedRealtime()
        val startMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { Process.getStartElapsedRealtime() }.getOrDefault(fallbackStartMs)
        } else {
            fallbackStartMs
        }
        return (nowMs - startMs).coerceAtLeast(0L)
    }

    fun remainingSystemSplashWaitMs(elapsedSinceProcessStartMs: Long): Long {
        return (SYSTEM_SPLASH_MAX_HOLD_MS - elapsedSinceProcessStartMs.coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    fun shouldFinishPostMasterHold(holdElapsedMs: Long, isAppReady: Boolean): Boolean {
        val clampedHold = holdElapsedMs.coerceAtLeast(0L)
        if (clampedHold < POST_MASTER_HOLD_MS) return false
        return isAppReady || clampedHold >= POST_MASTER_HOLD_MS + EXTRA_READY_WAIT_MAX_MS
    }

    fun log(milestone: String) {
        Log.d(TAG, "$milestone | elapsedMs=${elapsedSinceProcessStartMs()}")
    }
}
