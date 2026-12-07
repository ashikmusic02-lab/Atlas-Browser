package com.example.ads

import com.example.data.remote.AdminSyncPolicy
import com.example.data.remote.RemoteAppConfig
import kotlin.math.max

/**
 * Pure, unit-testable policy engine for AdMob caps, intervals, backoff delays,
 * TTL expiry, fail-closed remote config resolution, and App Open cooldowns.
 */
object AdPolicyEngine {
    const val INTERSTITIAL_REWARDED_TTL_MS: Long = 55L * 60L * 1000L
    const val APP_OPEN_TTL_MS: Long = 4L * 60L * 60L * 1000L
    const val APP_OPEN_COOLDOWN_MS: Long = 4L * 60L * 60L * 1000L
    const val ONE_HOUR_MS: Long = 60L * 60L * 1000L
    const val MAX_FULLSCREEN_ADS_PER_HOUR: Int = 6
    const val MAX_BACKOFF_RETRIES: Int = 5
    const val REWARDED_MIN_GAP_SECONDS: Long = 60L
    const val INTERSTITIAL_MIN_GAP_SECONDS: Long = 30L

    enum class SmartLinkAdDecision {
        SHOW_NOW,
        DEFER_TO_NEXT_NAVIGATION,
        NONE_COUNT_PAGE
    }

    fun resolveEffectiveAdConfig(
        isRemoteVerified: Boolean,
        config: RemoteAppConfig
    ): RemoteAppConfig {
        val sanitized = AdminSyncPolicy.sanitizeConfig(config)
        if (!isRemoteVerified) {
            return sanitized.copy(
                adsEnabled = false,
                bannerEnabled = false,
                interstitialEnabled = false,
                rewardedEnabled = false,
                sponsoredTapInterstitialEnabled = false,
                homeBannerEnabled = false,
                discoverBannerEnabled = false
            )
        }
        return sanitized
    }

    fun effectiveInterstitialGapSeconds(remoteMinIntervalSeconds: Long): Long {
        return max(INTERSTITIAL_MIN_GAP_SECONDS, remoteMinIntervalSeconds.coerceAtLeast(0L))
    }

    fun pruneRollingHourTimestamps(timestampsMs: List<Long>, nowMs: Long): List<Long> {
        val cutoff = nowMs - ONE_HOUR_MS
        return timestampsMs.filter { it in (cutoff + 1)..nowMs }
    }

    fun canShowInterstitial(
        nowMs: Long,
        lastInterstitialShownAtMs: Long,
        timestampsMs: List<Long>,
        minIntervalSeconds: Long
    ): Boolean {
        return canShowFullScreenAd(
            nowMs = nowMs,
            lastFullScreenAtMs = lastInterstitialShownAtMs,
            timestampsMs = timestampsMs,
            minIntervalSeconds = effectiveInterstitialGapSeconds(minIntervalSeconds)
        )
    }

    fun canShowFullScreenAd(
        nowMs: Long,
        lastFullScreenAtMs: Long,
        timestampsMs: List<Long>,
        minIntervalSeconds: Long
    ): Boolean {
        val safeGapMs = minIntervalSeconds.coerceAtLeast(0L) * 1000L
        if (lastFullScreenAtMs > 0L && (nowMs - lastFullScreenAtMs) < safeGapMs) {
            return false
        }
        val recentCount = pruneRollingHourTimestamps(timestampsMs, nowMs).size
        return recentCount < MAX_FULLSCREEN_ADS_PER_HOUR
    }

    fun canShowRewardedAd(
        nowMs: Long,
        lastFullScreenAtMs: Long,
        timestampsMs: List<Long>,
        minIntervalSeconds: Long
    ): Boolean {
        return canShowFullScreenAd(
            nowMs = nowMs,
            lastFullScreenAtMs = lastFullScreenAtMs,
            timestampsMs = timestampsMs,
            minIntervalSeconds = max(REWARDED_MIN_GAP_SECONDS, minIntervalSeconds)
        )
    }

    fun canShowAppOpenAd(
        nowMs: Long,
        lastAppOpenAtMs: Long,
        firstLaunchBaselineAtMs: Long,
        hasEnteredBackground: Boolean,
        suppressedBySystemFlow: Boolean,
        isConfigAndConsentAllowed: Boolean
    ): Boolean {
        if (!isConfigAndConsentAllowed || !hasEnteredBackground || suppressedBySystemFlow) {
            return false
        }
        val referenceMs = if (lastAppOpenAtMs > 0L) lastAppOpenAtMs else firstLaunchBaselineAtMs
        if (referenceMs <= 0L) {
            return false
        }
        return (nowMs - referenceMs) >= APP_OPEN_COOLDOWN_MS
    }

    fun isAdExpired(loadedAtMs: Long, nowMs: Long, ttlMs: Long): Boolean {
        if (loadedAtMs <= 0L) return true
        return (nowMs - loadedAtMs) >= ttlMs
    }

    /**
     * Exponential backoff schedule for failed preloads:
     * Attempt 1 failure -> 15s
     * Attempt 2 failure -> 30s
     * Attempts 3..5 failures -> 60s
     * > 5 failures -> null (wait for next app resume)
     */
    fun nextBackoffDelayMs(failedAttempts: Int): Long? {
        return when {
            failedAttempts <= 0 -> null
            failedAttempts == 1 -> 15_000L
            failedAttempts == 2 -> 30_000L
            failedAttempts <= MAX_BACKOFF_RETRIES -> 60_000L
            else -> null
        }
    }

    fun onUserMainFramePageLoaded(
        currentCount: Int,
        currentlyDue: Boolean,
        frequency: Long
    ): Pair<Int, Boolean> {
        val safeFreq = frequency.coerceAtLeast(1L).toInt()
        val nextCount = currentCount + 1
        val nextDue = currentlyDue || nextCount >= safeFreq
        return nextCount to nextDue
    }

    fun shouldTriggerSponsoredTapInterstitial(config: RemoteAppConfig): Boolean {
        return config.adsEnabled &&
            config.interstitialEnabled &&
            config.sponsoredTapInterstitialEnabled
    }

    fun resolveSmartLinkAdDecision(
        showAd: Boolean,
        firstSessionDone: Boolean
    ): SmartLinkAdDecision {
        return when {
            !showAd -> SmartLinkAdDecision.NONE_COUNT_PAGE
            !firstSessionDone -> SmartLinkAdDecision.DEFER_TO_NEXT_NAVIGATION
            else -> SmartLinkAdDecision.SHOW_NOW
        }
    }
}
