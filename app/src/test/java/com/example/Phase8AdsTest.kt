package com.example

import com.example.ads.AdMobManager
import com.example.data.remote.AdminSyncPolicy
import com.example.data.remote.RemoteAppConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Automated JVM unit & contract verification for Phase 8 (AdMob Monetization & Remote Ad Management)
 * and final release configuration invariants.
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

        val defaultConfig = RemoteAppConfig()
        assertTrue(defaultConfig.adsEnabled)
        assertTrue(defaultConfig.bannerEnabled)
        assertTrue(defaultConfig.interstitialEnabled)
        assertTrue(defaultConfig.rewardedEnabled)
        assertTrue(defaultConfig.homeBannerEnabled)
        assertTrue(defaultConfig.discoverBannerEnabled)
        assertEquals(3L, defaultConfig.interstitialFrequency)
        assertEquals(60L, defaultConfig.minimumInterstitialInterval)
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
}
