package com.example

import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log

/**
 * Lightweight cold-start timing helper for diagnosing splash milestones without triggering
 * any heavy Android or Firebase initialization.
 */
object SplashTiming {
    private const val TAG = "UjanSplash"
    private val fallbackStartMs: Long = SystemClock.elapsedRealtime()

    fun elapsedSinceProcessStartMs(): Long {
        val nowMs = SystemClock.elapsedRealtime()
        val startMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { Process.getStartElapsedRealtime() }.getOrDefault(fallbackStartMs)
        } else {
            fallbackStartMs
        }
        return (nowMs - startMs).coerceAtLeast(0L)
    }

    fun log(milestone: String) {
        Log.d(TAG, "$milestone | elapsedMs=${elapsedSinceProcessStartMs()}")
    }
}
