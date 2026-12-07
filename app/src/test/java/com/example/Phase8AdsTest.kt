package com.example

import com.example.ads.AdMobManager
import com.example.ads.AdPolicyEngine
import com.example.data.remote.AdminSyncPolicy
import com.example.data.remote.RemoteAppConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Automated JVM unit & contract verification for Phase 8 (AdMob Monetization & Remote Ad Management)
 * and final conservative AdMob policy invariants.
 */
class Phase8AdsTest {

    private fun resolveRepoFile(relativePath: String): File {
        return listOf(File(relativePath), File("..", relativePath))
            .firstOrNull { it.exists() }
            ?: error("Missing expected file: $relativePath")
    }

    @Test
    fun scenario1To5_adMobBuildConfigTestIdsAndConfigurationDefaults() {
        // Debug unit tests run against the debug variant, which must always use Google test IDs via BuildConfig.
        assertEquals("com.farhadvarietiesstore.browser", BuildConfig.APPLICATION_ID)
        assertEquals("sonarix.online", BuildConfig.SMART_LINK_DOMAIN)
        assertEquals("ca-app-pub-3940256099942544/6300978111", BuildConfig.ADMOB_BANNER_ID)
        assertEquals("ca-app-pub-3940256099942544/1033173712", BuildConfig.ADMOB_INTERSTITIAL_ID)
        assertEquals("ca-app-pub-3940256099942544/5224354917", BuildConfig.ADMOB_REWARDED_ID)
        assertEquals("ca-app-pub-3940256099942544/9257395921", BuildConfig.ADMOB_APP_OPEN_ID)

        val defaultConfig = RemoteAppConfig()
        assertTrue(defaultConfig.adsEnabled)
        assertTrue(defaultConfig.bannerEnabled)
        assertTrue(defaultConfig.interstitialEnabled)
        assertTrue(defaultConfig.rewardedEnabled)
        assertFalse(defaultConfig.homeBannerEnabled)
        assertFalse(defaultConfig.discoverBannerEnabled)
        assertEquals(3L, defaultConfig.interstitialFrequency)
        assertEquals(60L, defaultConfig.minimumInterstitialInterval)
        assertTrue(defaultConfig.sponsoredTapInterstitialEnabled)
    }

    @Test
    fun scenarios6To9_remoteConfigSanitizationAndManifestPlaceholders() {
        val rawConfig = RemoteAppConfig(
            adsEnabled = false,
            interstitialFrequency = 0L,
            minimumInterstitialInterval = -10L
        )
        val sanitized = AdminSyncPolicy.sanitizeConfig(rawConfig)
        assertNotNull(sanitized)
        assertEquals(1L, sanitized.interstitialFrequency)
        assertEquals(0L, sanitized.minimumInterstitialInterval)

        val manifestText = resolveRepoFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifestText.contains("""android:allowBackup="false""""))
        assertTrue(manifestText.contains("com.google.android.gms.ads.APPLICATION_ID"))
        assertTrue(manifestText.contains("""android:value="${'$'}{ADMOB_APP_ID}""""))
    }

    @Test
    fun scenarios10To14_telemetryAndFirestoreRulesAndBlueprintContracts() {
        val telemetry = AdMobManager.getTelemetryStats()
        assertTrue(telemetry.containsKey("adRequests"))
        assertTrue(telemetry.containsKey("adLoadSuccesses"))
        assertTrue(telemetry.containsKey("adLoadFailures"))
        assertTrue(telemetry.containsKey("adImpressions"))
        assertTrue(telemetry.containsKey("rewardCallbacks"))

        val rulesText = resolveRepoFile("firestore.rules").readText()
        assertTrue(rulesText.contains("adsEnabled"))
        assertTrue(rulesText.contains("bannerEnabled"))
        assertTrue(rulesText.contains("interstitialFrequency"))

        val blueprintText = resolveRepoFile("firebase-blueprint.json").readText()
        assertTrue(blueprintText.contains("adsEnabled"))
        assertTrue(blueprintText.contains("interstitialFrequency"))
    }

    @Test
    fun conservativePolicyEngine_failClosedOffline_caps_backoff_ttl_andAppOpenCooldown() {
        // 1. Offline / missing remote config fails closed (no ads allowed)
        val unverified = AdPolicyEngine.resolveEffectiveAdConfig(
            isRemoteVerified = false,
            config = RemoteAppConfig(adsEnabled = true)
        )
        assertFalse(unverified.adsEnabled)
        assertFalse(unverified.bannerEnabled)
        assertFalse(unverified.interstitialEnabled)
        assertFalse(unverified.rewardedEnabled)
        assertFalse(unverified.sponsoredTapInterstitialEnabled)
        assertFalse(unverified.homeBannerEnabled)
        assertFalse(unverified.discoverBannerEnabled)

        val verified = AdPolicyEngine.resolveEffectiveAdConfig(
            isRemoteVerified = true,
            config = RemoteAppConfig(adsEnabled = true, interstitialFrequency = 0L)
        )
        assertTrue(verified.adsEnabled)
        assertEquals(1L, verified.interstitialFrequency)

        // 2. Interstitial page-load counter & DUE trigger
        var count = 0
        var due = false
        repeat(2) {
            val next = AdPolicyEngine.onUserMainFramePageLoaded(count, due, frequency = 3L)
            count = next.first
            due = next.second
            assertFalse(due)
        }
        val third = AdPolicyEngine.onUserMainFramePageLoaded(count, due, frequency = 3L)
        assertEquals(3, third.first)
        assertTrue(third.second)

        // 3. Full-screen 6-per-hour limit & minimum interval
        val now = 10_000_000_000L
        assertFalse(
            AdPolicyEngine.canShowFullScreenAd(
                nowMs = now,
                lastFullScreenAtMs = now - 30_000L,
                timestampsMs = listOf(now - 30_000L),
                minIntervalSeconds = 60L
            )
        )
        val sixRecent = List(6) { idx -> now - (idx + 2) * 120_000L }
        assertFalse(
            AdPolicyEngine.canShowFullScreenAd(
                nowMs = now,
                lastFullScreenAtMs = now - 240_000L,
                timestampsMs = sixRecent,
                minIntervalSeconds = 60L
            )
        )
        // Older than 1h drops out of rolling window
        val fiveRecentOneExpired = sixRecent.dropLast(1) + listOf(now - 3_700_000L)
        assertTrue(
            AdPolicyEngine.canShowFullScreenAd(
                nowMs = now,
                lastFullScreenAtMs = now - 240_000L,
                timestampsMs = fiveRecentOneExpired,
                minIntervalSeconds = 60L
            )
        )

        // 4. Sponsored Discover tap & shared 30s interstitial gap + Smart Link ad decisions
        assertFalse(
            AdPolicyEngine.shouldTriggerSponsoredTapInterstitial(
                RemoteAppConfig(adsEnabled = true, interstitialEnabled = true, sponsoredTapInterstitialEnabled = false)
            )
        )
        assertTrue(
            AdPolicyEngine.shouldTriggerSponsoredTapInterstitial(
                RemoteAppConfig(adsEnabled = true, interstitialEnabled = true, sponsoredTapInterstitialEnabled = true)
            )
        )

        // Minimum gap of 30s enforced across all interstitial triggers even if remote minInterval < 30
        assertEquals(30L, AdPolicyEngine.effectiveInterstitialGapSeconds(10L))
        assertEquals(60L, AdPolicyEngine.effectiveInterstitialGapSeconds(60L))
        assertFalse(
            AdPolicyEngine.canShowInterstitial(
                nowMs = now,
                lastInterstitialShownAtMs = now - 25_000L,
                timestampsMs = listOf(now - 25_000L),
                minIntervalSeconds = 10L
            )
        )
        assertTrue(
            AdPolicyEngine.canShowInterstitial(
                nowMs = now,
                lastInterstitialShownAtMs = now - 31_000L,
                timestampsMs = listOf(now - 31_000L),
                minIntervalSeconds = 10L
            )
        )

        // Smart Link per-link ad decision with first-launch exception
        assertEquals(
            AdPolicyEngine.SmartLinkAdDecision.NONE_COUNT_PAGE,
            AdPolicyEngine.resolveSmartLinkAdDecision(showAd = false, firstSessionDone = false)
        )
        assertEquals(
            AdPolicyEngine.SmartLinkAdDecision.NONE_COUNT_PAGE,
            AdPolicyEngine.resolveSmartLinkAdDecision(showAd = false, firstSessionDone = true)
        )
        assertEquals(
            AdPolicyEngine.SmartLinkAdDecision.DEFER_TO_NEXT_NAVIGATION,
            AdPolicyEngine.resolveSmartLinkAdDecision(showAd = true, firstSessionDone = false)
        )
        assertEquals(
            AdPolicyEngine.SmartLinkAdDecision.SHOW_NOW,
            AdPolicyEngine.resolveSmartLinkAdDecision(showAd = true, firstSessionDone = true)
        )

        // 5. Exponential backoff (15s, 30s, 60s max 5 tries -> null) & TTL expiry
        assertEquals(15_000L, AdPolicyEngine.nextBackoffDelayMs(1))
        assertEquals(30_000L, AdPolicyEngine.nextBackoffDelayMs(2))
        assertEquals(60_000L, AdPolicyEngine.nextBackoffDelayMs(3))
        assertEquals(60_000L, AdPolicyEngine.nextBackoffDelayMs(5))
        assertNull(AdPolicyEngine.nextBackoffDelayMs(6))

        assertFalse(AdPolicyEngine.isAdExpired(now - 54 * 60_000L, now, AdPolicyEngine.INTERSTITIAL_REWARDED_TTL_MS))
        assertTrue(AdPolicyEngine.isAdExpired(now - 55 * 60_000L, now, AdPolicyEngine.INTERSTITIAL_REWARDED_TTL_MS))
        assertFalse(AdPolicyEngine.isAdExpired(now - 3 * 3_600_000L, now, AdPolicyEngine.APP_OPEN_TTL_MS))
        assertTrue(AdPolicyEngine.isAdExpired(now - 4 * 3_600_000L, now, AdPolicyEngine.APP_OPEN_TTL_MS))

        // 6. App Open requires background return, no suppression, and >= 4 hours
        assertFalse(
            AdPolicyEngine.canShowAppOpenAd(
                nowMs = now,
                lastAppOpenAtMs = 0L,
                firstLaunchBaselineAtMs = now - 5 * 3_600_000L,
                hasEnteredBackground = false,
                suppressedBySystemFlow = false,
                isConfigAndConsentAllowed = true
            )
        )
        assertFalse(
            AdPolicyEngine.canShowAppOpenAd(
                nowMs = now,
                lastAppOpenAtMs = 0L,
                firstLaunchBaselineAtMs = now - 5 * 3_600_000L,
                hasEnteredBackground = true,
                suppressedBySystemFlow = true,
                isConfigAndConsentAllowed = true
            )
        )
        assertFalse(
            AdPolicyEngine.canShowAppOpenAd(
                nowMs = now,
                lastAppOpenAtMs = now - 3 * 3_600_000L,
                firstLaunchBaselineAtMs = now - 10 * 3_600_000L,
                hasEnteredBackground = true,
                suppressedBySystemFlow = false,
                isConfigAndConsentAllowed = true
            )
        )
        assertTrue(
            AdPolicyEngine.canShowAppOpenAd(
                nowMs = now,
                lastAppOpenAtMs = 0L,
                firstLaunchBaselineAtMs = now - 4 * 3_600_000L,
                hasEnteredBackground = true,
                suppressedBySystemFlow = false,
                isConfigAndConsentAllowed = true
            )
        )
    }
}
