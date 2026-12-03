package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.BuildConfig
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Manages Google Mobile Ads SDK initialization, adaptive banners, interstitials,
 * rewarded ads, frequency capping, and internal ad telemetry.
 */
object AdMobManager {
    private const val TAG = "AdMobManager"

    private var isInitialized = false
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null

    private val adRequestsCount = AtomicInteger(0)
    private val adLoadSuccessCount = AtomicInteger(0)
    private val adLoadFailureCount = AtomicInteger(0)
    private val adImpressionsCount = AtomicInteger(0)
    private val rewardCallbacksCount = AtomicInteger(0)

    private val sessionNavigationsSinceLastInterstitial = AtomicInteger(0)
    private val lastInterstitialTimestamp = AtomicLong(0L)

    fun initialize(context: Context) {
        if (isInitialized) return
        try {
            MobileAds.initialize(context) { initializationStatus ->
                isInitialized = true
                Log.i(TAG, "AdMob MobileAds initialized: $initializationStatus")
            }
        } catch (e: Exception) {
            Log.w(TAG, "AdMob initialization failed: ${e.message}")
        }
    }

    fun preloadInterstitial(context: Context, adUnitId: String = BuildConfig.ADMOB_INTERSTITIAL_ID) {
        if (!UmpConsentManager.canRequestAds(context)) return
        adRequestsCount.incrementAndGet()
        val request = AdRequest.Builder().build()
        InterstitialAd.load(
            context,
            adUnitId,
            request,
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                    adLoadSuccessCount.incrementAndGet()
                    Log.i(TAG, "Interstitial ad loaded successfully.")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                    adLoadFailureCount.incrementAndGet()
                    Log.w(TAG, "Interstitial ad failed to load: ${error.message}")
                }
            }
        )
    }

    fun showInterstitialIfEligible(
        activity: Activity,
        frequencyCap: Int = 3,
        minimumIntervalSeconds: Long = 60L,
        adUnitId: String = BuildConfig.ADMOB_INTERSTITIAL_ID
    ): Boolean {
        val currentNavs = sessionNavigationsSinceLastInterstitial.incrementAndGet()
        val now = System.currentTimeMillis() / 1000L
        val lastTime = lastInterstitialTimestamp.get()

        if (currentNavs < frequencyCap || (now - lastTime) < minimumIntervalSeconds) {
            return false
        }

        val ad = interstitialAd
        if (ad != null) {
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    adImpressionsCount.incrementAndGet()
                    lastInterstitialTimestamp.set(System.currentTimeMillis() / 1000L)
                    sessionNavigationsSinceLastInterstitial.set(0)
                }

                override fun onAdDismissedFullScreenContent() {
                    interstitialAd = null
                    preloadInterstitial(activity, adUnitId)
                }
            }
            ad.show(activity)
            return true
        } else {
            preloadInterstitial(activity, adUnitId)
            return false
        }
    }

    fun loadAndShowRewardedAd(
        activity: Activity,
        adUnitId: String = BuildConfig.ADMOB_REWARDED_ID,
        onRewardEarned: (rewardType: String, rewardAmount: Int) -> Unit,
        onAdDismissed: () -> Unit
    ) {
        if (!UmpConsentManager.canRequestAds(activity)) {
            onAdDismissed()
            return
        }
        adRequestsCount.incrementAndGet()
        val request = AdRequest.Builder().build()
        RewardedAd.load(
            activity,
            adUnitId,
            request,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    adLoadSuccessCount.incrementAndGet()
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdShowedFullScreenContent() {
                            adImpressionsCount.incrementAndGet()
                        }

                        override fun onAdDismissedFullScreenContent() {
                            rewardedAd = null
                            onAdDismissed()
                        }
                    }
                    ad.show(activity) { rewardItem ->
                        rewardCallbacksCount.incrementAndGet()
                        onRewardEarned(rewardItem.type, rewardItem.amount)
                    }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    adLoadFailureCount.incrementAndGet()
                    Log.w(TAG, "Rewarded ad failed to load: ${error.message}")
                    onAdDismissed()
                }
            }
        )
    }

    fun getTelemetryStats(): Map<String, Int> = mapOf(
        "adRequests" to adRequestsCount.get(),
        "adLoadSuccesses" to adLoadSuccessCount.get(),
        "adLoadFailures" to adLoadFailureCount.get(),
        "adImpressions" to adImpressionsCount.get(),
        "rewardCallbacks" to rewardCallbacksCount.get()
    )
}

/**
     * Composable Adaptive Banner Ad View
     */
@Composable
fun AdMobBannerView(
    modifier: Modifier = Modifier,
    adUnitId: String = BuildConfig.ADMOB_BANNER_ID,
    enabled: Boolean = true
) {
    if (!enabled) return
    AndroidView(
        modifier = modifier,
        factory = { context ->
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                this.adUnitId = adUnitId
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        super.onAdLoaded()
                        Log.i("AdMobBannerView", "Banner ad loaded.")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        super.onAdFailedToLoad(error)
                        Log.w("AdMobBannerView", "Banner failed to load: ${error.message}")
                    }
                }
                loadAd(AdRequest.Builder().build())
            }
        }
    )
}
