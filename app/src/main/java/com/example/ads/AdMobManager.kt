package com.example.ads

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.MainActivity
import com.example.data.remote.RemoteAppConfig
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger

data class AppOpenTimingState(
    val lastAppOpenAdAtMs: Long,
    val firstLaunchBaselineAtMs: Long
)

interface AppOpenBridge {
    suspend fun readAppOpenTiming(): AppOpenTimingState
    suspend fun onAppOpenAdDisplayed(nowMs: Long)
}

/**
 * Policy-conservative AdMob controller handling:
 * - UMP consent-first SDK initialization + RequestConfiguration (non-child, rating T)
 * - Fail-closed remote config enforcement (missing/offline config -> zero ads)
 * - Interstitial, Rewarded, and App Open preloading with exponential backoff & TTL expiry
 * - App Open background-return detection with automatic suppression for system flows
 */
object AdMobManager {
    private const val TAG = "AtlasAds"
    private const val SUPPRESSION_STALE_MS = 5L * 60L * 1000L

    private val mainScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }

    private val mainThreadDispatcher = MainThreadDispatcher(
        dispatchToMain = { action ->
            mainScope.launch {
                action()
            }
        }
    )

    private fun runOnMainThread(action: () -> Unit) {
        mainThreadDispatcher.runOrPost(action)
    }

    @Volatile
    private var appContext: Context? = null

    private var lifecycleRegistered = false
    private var startedActivityCount = 0
    private var hasEnteredBackgroundOnce = false
    private var appOpenBridge: AppOpenBridge? = null

    @Volatile
    private var suppressNextAppOpenReason: String? = null

    @Volatile
    private var suppressSetAtMs: Long = 0L

    private var isSdkInitializing = false
    private val _isSdkReady = MutableStateFlow(false)
    internal val isSdkReady: StateFlow<Boolean> = _isSdkReady.asStateFlow()

    private val _consentGranted = MutableStateFlow(false)
    internal val consentGranted: StateFlow<Boolean> = _consentGranted.asStateFlow()

    private val _effectiveAdConfig = MutableStateFlow(
        AdPolicyEngine.resolveEffectiveAdConfig(
            isRemoteVerified = false,
            config = RemoteAppConfig()
        )
    )
    internal val effectiveAdConfig: StateFlow<RemoteAppConfig> = _effectiveAdConfig.asStateFlow()

    @Volatile
    private var resumedActivityRef: WeakReference<Activity>? = null

    private var interstitialAd: InterstitialAd? = null
    private var interstitialLoadedAtMs: Long = 0L
    private var interstitialLoading = false
    private var interstitialFailedAttempts = 0
    private var interstitialWaitingResume = false
    private var interstitialRetryJob: Job? = null
    private var pendingInterstitialWaiter: ((InterstitialAd?) -> Unit)? = null

    private var rewardedAd: RewardedAd? = null
    private var rewardedLoadedAtMs: Long = 0L
    private var rewardedLoading = false
    private var rewardedFailedAttempts = 0
    private var rewardedWaitingResume = false
    private var rewardedRetryJob: Job? = null

    private var appOpenAd: AppOpenAd? = null
    private var appOpenLoadedAtMs: Long = 0L
    private var appOpenLoading = false
    private var appOpenFailedAttempts = 0
    private var appOpenWaitingResume = false
    private var appOpenRetryJob: Job? = null

    private var isShowingFullScreenAd = false

    private val _isInterstitialLoadingOrShowing = MutableStateFlow(false)
    val isInterstitialLoadingOrShowing: StateFlow<Boolean> = _isInterstitialLoadingOrShowing.asStateFlow()

    private fun refreshInterstitialLoadingOrShowing() {
        _isInterstitialLoadingOrShowing.value =
            isShowingFullScreenAd || interstitialLoading || pendingInterstitialWaiter != null
    }

    private val adRequestsCount = AtomicInteger(0)
    private val adLoadSuccessCount = AtomicInteger(0)
    private val adLoadFailureCount = AtomicInteger(0)
    private val adImpressionsCount = AtomicInteger(0)
    private val rewardCallbacksCount = AtomicInteger(0)

    private fun debugLog(event: String, detail: String = "") {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, if (detail.isNotBlank()) "$event | $detail" else event)
        }
    }

    internal fun recordBannerRequest() {
        adRequestsCount.incrementAndGet()
        debugLog("banner_requested")
    }

    internal fun recordBannerLoaded(widthDp: Int) {
        adLoadSuccessCount.incrementAndGet()
        debugLog("banner_loaded", "widthDp=$widthDp")
    }

    internal fun recordBannerFailed(code: Int, message: String) {
        adLoadFailureCount.incrementAndGet()
        debugLog("banner_failed", "code=$code msg=$message")
    }

    internal fun recordBannerImpression() {
        adImpressionsCount.incrementAndGet()
        debugLog("banner_impression")
    }

    fun registerAppLifecycle(application: Application) {
        appContext = application.applicationContext
        if (lifecycleRegistered) return
        lifecycleRegistered = true
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

                override fun onActivityStarted(activity: Activity) {
                    val wasInBackground = startedActivityCount == 0
                    startedActivityCount++
                    if (wasInBackground) {
                        if (hasEnteredBackgroundOnce) {
                            handleReturnFromBackground(activity)
                        } else {
                            debugLog("app_open_skipped", "cold_start")
                        }
                    }
                }

                override fun onActivityResumed(activity: Activity) {
                    if (activity is MainActivity) {
                        resumedActivityRef = WeakReference(activity)
                    }
                }

                override fun onActivityPaused(activity: Activity) {
                    if (resumedActivityRef?.get() === activity) {
                        resumedActivityRef = null
                    }
                }

                override fun onActivityStopped(activity: Activity) {
                    if (startedActivityCount > 0) {
                        startedActivityCount--
                    }
                    if (startedActivityCount == 0 && !activity.isChangingConfigurations) {
                        hasEnteredBackgroundOnce = true
                    }
                }

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) {
                    if (resumedActivityRef?.get() === activity) {
                        resumedActivityRef = null
                    }
                }
            }
        )
    }

    fun currentResumedActivity(): Activity? {
        val act = resumedActivityRef?.get() ?: return null
        return act.takeIf { !it.isFinishing && !it.isDestroyed }
    }

    fun setAppOpenBridge(bridge: AppOpenBridge?) {
        appOpenBridge = bridge
    }

    fun suppressNextAppOpen(reason: String) {
        suppressNextAppOpenReason = reason
        suppressSetAtMs = System.currentTimeMillis()
        debugLog("app_open_suppression_armed", "reason=$reason")
    }

    fun onConsentResult(context: Context, canRequestAds: Boolean) {
        val applicationCtx = context.applicationContext
        runOnMainThread {
            appContext = applicationCtx
            _consentGranted.value = canRequestAds
            debugLog("ump_consent_result", "canRequestAds=$canRequestAds")
            if (canRequestAds) {
                initializeSdkAfterConsent(applicationCtx)
            } else {
                clearAndCancelAllPreloads("consent_denied")
            }
        }
    }

    private fun initializeSdkAfterConsent(context: Context) {
        val applicationCtx = context.applicationContext
        runOnMainThread {
            if (_isSdkReady.value || isSdkInitializing) {
                triggerEligiblePreloads()
                return@runOnMainThread
            }
            if (!_consentGranted.value) {
                debugLog("sdk_init_skipped", "no_consent")
                return@runOnMainThread
            }
            isSdkInitializing = true
            try {
                val requestConfiguration = RequestConfiguration.Builder()
                    .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_FALSE)
                    .setTagForUnderAgeOfConsent(RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_FALSE)
                    .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_T)
                    .build()
                MobileAds.setRequestConfiguration(requestConfiguration)
                MobileAds.initialize(applicationCtx) {
                    runOnMainThread {
                        isSdkInitializing = false
                        _isSdkReady.value = true
                        debugLog("sdk_initialized")
                        triggerEligiblePreloads()
                    }
                }
            } catch (e: Exception) {
                isSdkInitializing = false
                debugLog("sdk_init_failed", e.message.orEmpty())
            }
        }
    }

    fun syncRemoteConfig(context: Context, isRemoteVerified: Boolean, config: RemoteAppConfig) {
        val applicationCtx = context.applicationContext
        runOnMainThread {
            appContext = applicationCtx
            val resolved = AdPolicyEngine.resolveEffectiveAdConfig(isRemoteVerified, config)
            _effectiveAdConfig.value = resolved
            debugLog(
                "remote_ad_config_synced",
                "verified=$isRemoteVerified adsEnabled=${resolved.adsEnabled} " +
                    "banner=${resolved.bannerEnabled} interstitial=${resolved.interstitialEnabled} " +
                    "rewarded=${resolved.rewardedEnabled} freq=${resolved.interstitialFrequency} " +
                    "minInterval=${resolved.minimumInterstitialInterval}"
            )
            if (!resolved.adsEnabled) {
                clearAndCancelAllPreloads("ads_disabled_or_offline")
            } else {
                if (!resolved.interstitialEnabled) {
                    clearInterstitialPreload()
                    clearAppOpenPreload()
                }
                if (!resolved.rewardedEnabled) {
                    clearRewardedPreload()
                }
                triggerEligiblePreloads()
            }
        }
    }

    fun onAppResumed(context: Context) {
        val applicationCtx = context.applicationContext
        runOnMainThread {
            appContext = applicationCtx
            if (context is MainActivity) {
                resumedActivityRef = WeakReference(context)
            }
            if (interstitialWaitingResume) {
                interstitialWaitingResume = false
                interstitialFailedAttempts = 0
            }
            if (rewardedWaitingResume) {
                rewardedWaitingResume = false
                rewardedFailedAttempts = 0
            }
            if (appOpenWaitingResume) {
                appOpenWaitingResume = false
                appOpenFailedAttempts = 0
            }
            triggerEligiblePreloads()
        }
    }

    private fun triggerEligiblePreloads() {
        runOnMainThread {
            if (!_isSdkReady.value || !_consentGranted.value) return@runOnMainThread
            val config = _effectiveAdConfig.value
            if (!config.adsEnabled) return@runOnMainThread

            if (config.interstitialEnabled) {
                preloadInterstitialIfNeeded()
                preloadAppOpenIfNeeded()
            }
            if (config.rewardedEnabled) {
                preloadRewardedIfNeeded()
            }
        }
    }

    private fun preloadInterstitialIfNeeded() {
        runOnMainThread {
            val ctx = appContext ?: return@runOnMainThread
            val config = _effectiveAdConfig.value
            if (!_isSdkReady.value || !_consentGranted.value || !config.adsEnabled || !config.interstitialEnabled) {
                return@runOnMainThread
            }
            if (interstitialLoading || interstitialWaitingResume) return@runOnMainThread

            val existing = interstitialAd
            if (existing != null) {
                if (!AdPolicyEngine.isAdExpired(
                        interstitialLoadedAtMs,
                        System.currentTimeMillis(),
                        AdPolicyEngine.INTERSTITIAL_REWARDED_TTL_MS
                    )
                ) {
                    return@runOnMainThread
                }
                debugLog("interstitial_expired", "discarding_cached")
                interstitialAd = null
                interstitialLoadedAtMs = 0L
            }

            val unitId = BuildConfig.ADMOB_INTERSTITIAL_ID
            if (unitId.isBlank()) return@runOnMainThread

            interstitialRetryJob?.cancel()
            interstitialLoading = true
            refreshInterstitialLoadingOrShowing()
            adRequestsCount.incrementAndGet()
            debugLog("interstitial_requested")

            InterstitialAd.load(
                ctx,
                unitId,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        runOnMainThread {
                            interstitialLoading = false
                            interstitialAd = ad
                            interstitialLoadedAtMs = System.currentTimeMillis()
                            interstitialFailedAttempts = 0
                            interstitialWaitingResume = false
                            adLoadSuccessCount.incrementAndGet()
                            debugLog("interstitial_loaded")
                            val waiter = pendingInterstitialWaiter
                            pendingInterstitialWaiter = null
                            refreshInterstitialLoadingOrShowing()
                            waiter?.invoke(ad)
                        }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        runOnMainThread {
                            interstitialLoading = false
                            interstitialAd = null
                            interstitialLoadedAtMs = 0L
                            interstitialFailedAttempts++
                            adLoadFailureCount.incrementAndGet()
                            val waiter = pendingInterstitialWaiter
                            pendingInterstitialWaiter = null
                            refreshInterstitialLoadingOrShowing()
                            waiter?.invoke(null)
                            val delayMs = AdPolicyEngine.nextBackoffDelayMs(interstitialFailedAttempts)
                            if (delayMs != null) {
                                debugLog(
                                    "interstitial_failed",
                                    "code=${error.code} attempt=$interstitialFailedAttempts retryInMs=$delayMs"
                                )
                                interstitialRetryJob = mainScope.launch {
                                    delay(delayMs)
                                    preloadInterstitialIfNeeded()
                                }
                            } else {
                                interstitialWaitingResume = true
                                debugLog(
                                    "interstitial_failed",
                                    "code=${error.code} max_retries_reached waiting_resume"
                                )
                            }
                        }
                    }
                }
            )
        }
    }

    fun tryShowInterstitialIfReady(
        activity: Activity,
        lastInterstitialShownAtMs: Long,
        fullScreenTimestampsMs: List<Long>,
        reason: String,
        onAdShown: (shownAtMs: Long) -> Unit,
        onAdDismissed: () -> Unit
    ): Boolean {
        if (!mainThreadDispatcher.isOnMainThread()) {
            runOnMainThread {
                preloadInterstitialIfNeeded()
            }
            return false
        }
        if (activity.isFinishing || activity.isDestroyed) return false
        val config = _effectiveAdConfig.value
        if (!_isSdkReady.value || !_consentGranted.value || !config.adsEnabled || !config.interstitialEnabled) {
            debugLog("interstitial_skipped", "reason=disabled_or_unverified break=$reason")
            return false
        }
        if (isShowingFullScreenAd) {
            debugLog("interstitial_skipped", "reason=another_fullscreen_active break=$reason")
            return false
        }
        val nowMs = System.currentTimeMillis()
        if (!AdPolicyEngine.canShowInterstitial(
                nowMs = nowMs,
                lastInterstitialShownAtMs = lastInterstitialShownAtMs,
                timestampsMs = fullScreenTimestampsMs,
                minIntervalSeconds = config.minimumInterstitialInterval
            )
        ) {
            debugLog("interstitial_skipped", "reason=interval_or_hourly_cap break=$reason")
            return false
        }

        val ad = interstitialAd
        if (ad == null) {
            debugLog("interstitial_skipped", "reason=not_preloaded break=$reason")
            preloadInterstitialIfNeeded()
            return false
        }
        if (AdPolicyEngine.isAdExpired(
                interstitialLoadedAtMs,
                nowMs,
                AdPolicyEngine.INTERSTITIAL_REWARDED_TTL_MS
            )
        ) {
            interstitialAd = null
            interstitialLoadedAtMs = 0L
            debugLog("interstitial_skipped", "reason=expired break=$reason")
            preloadInterstitialIfNeeded()
            return false
        }

        showInterstitialAdNow(
            ad = ad,
            activity = activity,
            reason = reason,
            onAdShown = onAdShown,
            onCompleted = { onAdDismissed() }
        )
        return true
    }

    /**
     * Attempts to show a preloaded interstitial immediately; if none is ready yet and all safety
     * checks pass, waits up to [timeoutMs] (default 1 second) for an in-flight/triggered load
     * before proceeding without blocking the user.
     */
    fun showInterstitialOrWaitThenOpen(
        activity: Activity?,
        lastInterstitialShownAtMs: Long,
        fullScreenTimestampsMs: List<Long>,
        reason: String,
        timeoutMs: Long = 1_000L,
        canStillShow: () -> Boolean = { true },
        onAdShown: (shownAtMs: Long) -> Unit,
        onProceed: (adWasShown: Boolean) -> Unit
    ) {
        mainScope.launch {
            var completed = false
            fun proceedOnce(adWasShown: Boolean) {
                if (!completed) {
                    completed = true
                    onProceed(adWasShown)
                }
            }

            val targetActivity = (activity ?: currentResumedActivity())
                ?.takeIf { !it.isFinishing && !it.isDestroyed }
            val config = _effectiveAdConfig.value
            val nowMs = System.currentTimeMillis()

            if (targetActivity == null ||
                !_isSdkReady.value ||
                !_consentGranted.value ||
                !config.adsEnabled ||
                !config.interstitialEnabled ||
                isShowingFullScreenAd ||
                !canStillShow() ||
                !AdPolicyEngine.canShowInterstitial(
                    nowMs = nowMs,
                    lastInterstitialShownAtMs = lastInterstitialShownAtMs,
                    timestampsMs = fullScreenTimestampsMs,
                    minIntervalSeconds = config.minimumInterstitialInterval
                )
            ) {
                debugLog("interstitial_wait_skipped", "reason=ineligible break=$reason")
                proceedOnce(false)
                return@launch
            }

            val cachedAd = interstitialAd
            if (cachedAd != null &&
                !AdPolicyEngine.isAdExpired(
                    interstitialLoadedAtMs,
                    nowMs,
                    AdPolicyEngine.INTERSTITIAL_REWARDED_TTL_MS
                )
            ) {
                showInterstitialAdNow(
                    ad = cachedAd,
                    activity = targetActivity,
                    reason = reason,
                    onAdShown = onAdShown,
                    onCompleted = { adDisplayed -> proceedOnce(adDisplayed) }
                )
                return@launch
            }

            if (cachedAd != null) {
                interstitialAd = null
                interstitialLoadedAtMs = 0L
            }

            // Cancel any stale waiter before registering this one
            pendingInterstitialWaiter?.invoke(null)
            pendingInterstitialWaiter = null
            refreshInterstitialLoadingOrShowing()

            interstitialWaitingResume = false
            preloadInterstitialIfNeeded()

            if (!interstitialLoading && interstitialAd == null) {
                debugLog("interstitial_wait_aborted", "reason=cannot_start_load break=$reason")
                proceedOnce(false)
                return@launch
            }

            // Edge case: load finished synchronously inside preloadInterstitialIfNeeded
            val immediateLoaded = interstitialAd
            if (immediateLoaded != null && canStillShow() && !targetActivity.isFinishing && !targetActivity.isDestroyed) {
                showInterstitialAdNow(
                    ad = immediateLoaded,
                    activity = targetActivity,
                    reason = reason,
                    onAdShown = onAdShown,
                    onCompleted = { adDisplayed -> proceedOnce(adDisplayed) }
                )
                return@launch
            }

            var timeoutJob: Job? = null
            val waiter: (InterstitialAd?) -> Unit = { loadedAd ->
                timeoutJob?.cancel()
                if (!completed) {
                    val liveActivity = targetActivity.takeIf { !it.isFinishing && !it.isDestroyed }
                    val latestConfig = _effectiveAdConfig.value
                    val checkNow = System.currentTimeMillis()
                    val stillEligible = loadedAd != null &&
                        liveActivity != null &&
                        _isSdkReady.value &&
                        _consentGranted.value &&
                        latestConfig.adsEnabled &&
                        latestConfig.interstitialEnabled &&
                        !isShowingFullScreenAd &&
                        canStillShow() &&
                        AdPolicyEngine.canShowInterstitial(
                            nowMs = checkNow,
                            lastInterstitialShownAtMs = lastInterstitialShownAtMs,
                            timestampsMs = fullScreenTimestampsMs,
                            minIntervalSeconds = latestConfig.minimumInterstitialInterval
                        )
                    if (stillEligible) {
                        showInterstitialAdNow(
                            ad = loadedAd,
                            activity = liveActivity,
                            reason = reason,
                            onAdShown = onAdShown,
                            onCompleted = { adDisplayed -> proceedOnce(adDisplayed) }
                        )
                    } else {
                        debugLog("interstitial_wait_proceed_direct", "reason=load_failed_or_ineligible break=$reason")
                        proceedOnce(false)
                    }
                }
            }
            pendingInterstitialWaiter = waiter
            refreshInterstitialLoadingOrShowing()

            timeoutJob = mainScope.launch {
                delay(timeoutMs.coerceAtLeast(100L))
                if (pendingInterstitialWaiter === waiter) {
                    pendingInterstitialWaiter = null
                    refreshInterstitialLoadingOrShowing()
                }
                if (!completed) {
                    debugLog("interstitial_wait_timeout", "timeoutMs=$timeoutMs break=$reason")
                    proceedOnce(false)
                }
            }
        }
    }

    private fun showInterstitialAdNow(
        ad: InterstitialAd,
        activity: Activity,
        reason: String,
        onAdShown: (shownAtMs: Long) -> Unit,
        onCompleted: (adDisplayed: Boolean) -> Unit
    ) {
        runOnMainThread {
            var didShow = false
            var finished = false
            fun finishOnce(adDisplayed: Boolean) {
                if (!finished) {
                    finished = true
                    onCompleted(adDisplayed)
                }
            }

            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    runOnMainThread {
                        didShow = true
                        isShowingFullScreenAd = true
                        refreshInterstitialLoadingOrShowing()
                        adImpressionsCount.incrementAndGet()
                        val shownAt = System.currentTimeMillis()
                        debugLog("interstitial_shown", "break=$reason")
                        onAdShown(shownAt)
                    }
                }

                override fun onAdDismissedFullScreenContent() {
                    runOnMainThread {
                        isShowingFullScreenAd = false
                        refreshInterstitialLoadingOrShowing()
                        if (interstitialAd === ad) {
                            interstitialAd = null
                            interstitialLoadedAtMs = 0L
                        }
                        debugLog("interstitial_dismissed", "break=$reason")
                        finishOnce(didShow)
                        preloadInterstitialIfNeeded()
                    }
                }

                override fun onAdFailedToShowFullScreenContent(adError: com.google.android.gms.ads.AdError) {
                    runOnMainThread {
                        isShowingFullScreenAd = false
                        refreshInterstitialLoadingOrShowing()
                        if (interstitialAd === ad) {
                            interstitialAd = null
                            interstitialLoadedAtMs = 0L
                        }
                        debugLog("interstitial_failed_to_show", "code=${adError.code} msg=${adError.message}")
                        finishOnce(false)
                        preloadInterstitialIfNeeded()
                    }
                }
            }
            ad.show(activity)
        }
    }

    private fun preloadRewardedIfNeeded() {
        runOnMainThread {
            val ctx = appContext ?: return@runOnMainThread
            val config = _effectiveAdConfig.value
            if (!_isSdkReady.value || !_consentGranted.value || !config.adsEnabled || !config.rewardedEnabled) {
                return@runOnMainThread
            }
            if (rewardedLoading || rewardedWaitingResume) return@runOnMainThread

            val existing = rewardedAd
            if (existing != null) {
                if (!AdPolicyEngine.isAdExpired(
                        rewardedLoadedAtMs,
                        System.currentTimeMillis(),
                        AdPolicyEngine.INTERSTITIAL_REWARDED_TTL_MS
                    )
                ) {
                    return@runOnMainThread
                }
                debugLog("rewarded_expired", "discarding_cached")
                rewardedAd = null
                rewardedLoadedAtMs = 0L
            }

            val unitId = BuildConfig.ADMOB_REWARDED_ID
            if (unitId.isBlank()) return@runOnMainThread

            rewardedRetryJob?.cancel()
            rewardedLoading = true
            adRequestsCount.incrementAndGet()
            debugLog("rewarded_requested")

            RewardedAd.load(
                ctx,
                unitId,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        runOnMainThread {
                            rewardedLoading = false
                            rewardedAd = ad
                            rewardedLoadedAtMs = System.currentTimeMillis()
                            rewardedFailedAttempts = 0
                            rewardedWaitingResume = false
                            adLoadSuccessCount.incrementAndGet()
                            debugLog("rewarded_loaded")
                        }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        runOnMainThread {
                            rewardedLoading = false
                            rewardedAd = null
                            rewardedLoadedAtMs = 0L
                            rewardedFailedAttempts++
                            adLoadFailureCount.incrementAndGet()
                            val delayMs = AdPolicyEngine.nextBackoffDelayMs(rewardedFailedAttempts)
                            if (delayMs != null) {
                                debugLog(
                                    "rewarded_failed",
                                    "code=${error.code} attempt=$rewardedFailedAttempts retryInMs=$delayMs"
                                )
                                rewardedRetryJob = mainScope.launch {
                                    delay(delayMs)
                                    preloadRewardedIfNeeded()
                                }
                            } else {
                                rewardedWaitingResume = true
                                debugLog(
                                    "rewarded_failed",
                                    "code=${error.code} max_retries_reached waiting_resume"
                                )
                            }
                        }
                    }
                }
            )
        }
    }

    fun isRewardedAdReadyAndEligible(
        lastFullScreenAtMs: Long,
        fullScreenTimestampsMs: List<Long>
    ): Boolean {
        if (!mainThreadDispatcher.isOnMainThread()) {
            runOnMainThread { preloadRewardedIfNeeded() }
            return false
        }
        val config = _effectiveAdConfig.value
        if (!_isSdkReady.value || !_consentGranted.value || !config.adsEnabled || !config.rewardedEnabled) {
            return false
        }
        if (isShowingFullScreenAd) return false
        val nowMs = System.currentTimeMillis()
        if (!AdPolicyEngine.canShowRewardedAd(
                nowMs = nowMs,
                lastFullScreenAtMs = lastFullScreenAtMs,
                timestampsMs = fullScreenTimestampsMs,
                minIntervalSeconds = config.minimumInterstitialInterval
            )
        ) {
            return false
        }
        val ad = rewardedAd ?: return false
        if (AdPolicyEngine.isAdExpired(
                rewardedLoadedAtMs,
                nowMs,
                AdPolicyEngine.INTERSTITIAL_REWARDED_TTL_MS
            )
        ) {
            rewardedAd = null
            rewardedLoadedAtMs = 0L
            debugLog("rewarded_expired", "during_eligibility_check")
            preloadRewardedIfNeeded()
            return false
        }
        @Suppress("UNUSED_VARIABLE")
        val check = ad
        return true
    }

    fun showPreloadedRewardedOrFallback(
        activity: Activity,
        lastFullScreenAtMs: Long,
        fullScreenTimestampsMs: List<Long>,
        onAdShown: (shownAtMs: Long) -> Unit,
        onCompletedOrFallback: () -> Unit
    ) {
        runOnMainThread {
            val config = _effectiveAdConfig.value
            val nowMs = System.currentTimeMillis()
            if (!_isSdkReady.value || !_consentGranted.value || !config.adsEnabled || !config.rewardedEnabled) {
                debugLog("rewarded_skipped_open_direct", "disabled_or_unverified")
                onCompletedOrFallback()
                return@runOnMainThread
            }
            if (isShowingFullScreenAd || !AdPolicyEngine.canShowRewardedAd(
                    nowMs = nowMs,
                    lastFullScreenAtMs = lastFullScreenAtMs,
                    timestampsMs = fullScreenTimestampsMs,
                    minIntervalSeconds = config.minimumInterstitialInterval
                )
            ) {
                debugLog("rewarded_skipped_open_direct", "interval_or_hourly_cap")
                onCompletedOrFallback()
                return@runOnMainThread
            }
            val ad = rewardedAd
            if (ad == null || AdPolicyEngine.isAdExpired(
                    rewardedLoadedAtMs,
                    nowMs,
                    AdPolicyEngine.INTERSTITIAL_REWARDED_TTL_MS
                )
            ) {
                if (ad != null) {
                    rewardedAd = null
                    rewardedLoadedAtMs = 0L
                }
                debugLog("rewarded_skipped_open_direct", "not_loaded_or_expired")
                preloadRewardedIfNeeded()
                onCompletedOrFallback()
                return@runOnMainThread
            }

            var completedCalled = false
            fun finishOnce() {
                if (!completedCalled) {
                    completedCalled = true
                    onCompletedOrFallback()
                }
            }

            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    runOnMainThread {
                        isShowingFullScreenAd = true
                        refreshInterstitialLoadingOrShowing()
                        adImpressionsCount.incrementAndGet()
                        val shownAt = System.currentTimeMillis()
                        debugLog("rewarded_shown")
                        onAdShown(shownAt)
                    }
                }

                override fun onAdDismissedFullScreenContent() {
                    runOnMainThread {
                        isShowingFullScreenAd = false
                        refreshInterstitialLoadingOrShowing()
                        rewardedAd = null
                        rewardedLoadedAtMs = 0L
                        debugLog("rewarded_dismissed")
                        finishOnce()
                        preloadRewardedIfNeeded()
                    }
                }

                override fun onAdFailedToShowFullScreenContent(adError: com.google.android.gms.ads.AdError) {
                    runOnMainThread {
                        isShowingFullScreenAd = false
                        refreshInterstitialLoadingOrShowing()
                        rewardedAd = null
                        rewardedLoadedAtMs = 0L
                        debugLog("rewarded_failed_to_show", "code=${adError.code} msg=${adError.message}")
                        finishOnce()
                        preloadRewardedIfNeeded()
                    }
                }
            }
            ad.show(activity) { rewardItem ->
                runOnMainThread {
                    rewardCallbacksCount.incrementAndGet()
                    debugLog("rewarded_earned", "type=${rewardItem.type} amount=${rewardItem.amount}")
                }
            }
        }
    }

    private fun preloadAppOpenIfNeeded() {
        runOnMainThread {
            val ctx = appContext ?: return@runOnMainThread
            val config = _effectiveAdConfig.value
            if (!_isSdkReady.value || !_consentGranted.value || !config.adsEnabled || !config.interstitialEnabled) {
                return@runOnMainThread
            }
            if (appOpenLoading || appOpenWaitingResume) return@runOnMainThread

            val existing = appOpenAd
            if (existing != null) {
                if (!AdPolicyEngine.isAdExpired(
                        appOpenLoadedAtMs,
                        System.currentTimeMillis(),
                        AdPolicyEngine.APP_OPEN_TTL_MS
                    )
                ) {
                    return@runOnMainThread
                }
                debugLog("app_open_expired", "discarding_cached")
                appOpenAd = null
                appOpenLoadedAtMs = 0L
            }

            val unitId = BuildConfig.ADMOB_APP_OPEN_ID
            if (unitId.isBlank()) return@runOnMainThread

            appOpenRetryJob?.cancel()
            appOpenLoading = true
            adRequestsCount.incrementAndGet()
            debugLog("app_open_requested")

            AppOpenAd.load(
                ctx,
                unitId,
                AdRequest.Builder().build(),
                object : AppOpenAd.AppOpenAdLoadCallback() {
                    override fun onAdLoaded(ad: AppOpenAd) {
                        runOnMainThread {
                            appOpenLoading = false
                            appOpenAd = ad
                            appOpenLoadedAtMs = System.currentTimeMillis()
                            appOpenFailedAttempts = 0
                            appOpenWaitingResume = false
                            adLoadSuccessCount.incrementAndGet()
                            debugLog("app_open_loaded")
                        }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        runOnMainThread {
                            appOpenLoading = false
                            appOpenAd = null
                            appOpenLoadedAtMs = 0L
                            appOpenFailedAttempts++
                            adLoadFailureCount.incrementAndGet()
                            val delayMs = AdPolicyEngine.nextBackoffDelayMs(appOpenFailedAttempts)
                            if (delayMs != null) {
                                debugLog(
                                    "app_open_failed",
                                    "code=${error.code} attempt=$appOpenFailedAttempts retryInMs=$delayMs"
                                )
                                appOpenRetryJob = mainScope.launch {
                                    delay(delayMs)
                                    preloadAppOpenIfNeeded()
                                }
                            } else {
                                appOpenWaitingResume = true
                                debugLog(
                                    "app_open_failed",
                                    "code=${error.code} max_retries_reached waiting_resume"
                                )
                            }
                        }
                    }
                }
            )
        }
    }

    private fun handleReturnFromBackground(activity: Activity) {
        val suppressedReason = suppressNextAppOpenReason?.takeIf {
            (System.currentTimeMillis() - suppressSetAtMs) <= SUPPRESSION_STALE_MS
        }
        suppressNextAppOpenReason = null

        if (activity !is MainActivity) {
            debugLog("app_open_skipped", "non_main_activity=${activity.javaClass.simpleName}")
            return
        }
        if (suppressedReason != null) {
            debugLog("app_open_skipped", "suppressed=$suppressedReason")
            return
        }
        val bridge = appOpenBridge
        if (bridge == null) {
            debugLog("app_open_skipped", "bridge_not_ready")
            return
        }

        mainScope.launch {
            val config = _effectiveAdConfig.value
            val configAndConsentOk = _isSdkReady.value &&
                _consentGranted.value &&
                config.adsEnabled &&
                config.interstitialEnabled
            val timing = bridge.readAppOpenTiming()
            val nowMs = System.currentTimeMillis()

            if (!AdPolicyEngine.canShowAppOpenAd(
                    nowMs = nowMs,
                    lastAppOpenAtMs = timing.lastAppOpenAdAtMs,
                    firstLaunchBaselineAtMs = timing.firstLaunchBaselineAtMs,
                    hasEnteredBackground = hasEnteredBackgroundOnce,
                    suppressedBySystemFlow = false,
                    isConfigAndConsentAllowed = configAndConsentOk
                )
            ) {
                debugLog("app_open_skipped", "cooldown_or_disabled")
                return@launch
            }

            if (isShowingFullScreenAd) {
                debugLog("app_open_skipped", "fullscreen_already_showing")
                return@launch
            }

            val ad = appOpenAd
            if (ad == null) {
                debugLog("app_open_skipped", "not_preloaded")
                preloadAppOpenIfNeeded()
                return@launch
            }
            if (AdPolicyEngine.isAdExpired(appOpenLoadedAtMs, nowMs, AdPolicyEngine.APP_OPEN_TTL_MS)) {
                appOpenAd = null
                appOpenLoadedAtMs = 0L
                debugLog("app_open_skipped", "expired")
                preloadAppOpenIfNeeded()
                return@launch
            }

            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    runOnMainThread {
                        isShowingFullScreenAd = true
                        refreshInterstitialLoadingOrShowing()
                        adImpressionsCount.incrementAndGet()
                        val shownAt = System.currentTimeMillis()
                        debugLog("app_open_shown")
                        mainScope.launch {
                            bridge.onAppOpenAdDisplayed(shownAt)
                        }
                    }
                }

                override fun onAdDismissedFullScreenContent() {
                    runOnMainThread {
                        isShowingFullScreenAd = false
                        refreshInterstitialLoadingOrShowing()
                        appOpenAd = null
                        appOpenLoadedAtMs = 0L
                        debugLog("app_open_dismissed")
                        preloadAppOpenIfNeeded()
                    }
                }

                override fun onAdFailedToShowFullScreenContent(adError: com.google.android.gms.ads.AdError) {
                    runOnMainThread {
                        isShowingFullScreenAd = false
                        refreshInterstitialLoadingOrShowing()
                        appOpenAd = null
                        appOpenLoadedAtMs = 0L
                        debugLog("app_open_failed_to_show", "code=${adError.code} msg=${adError.message}")
                        preloadAppOpenIfNeeded()
                    }
                }
            }
            ad.show(activity)
        }
    }

    private fun clearAndCancelAllPreloads(reason: String) {
        runOnMainThread {
            debugLog("clearing_all_ad_preloads", "reason=$reason")
            clearInterstitialPreload()
            clearRewardedPreload()
            clearAppOpenPreload()
        }
    }

    private fun clearInterstitialPreload() {
        runOnMainThread {
            interstitialRetryJob?.cancel()
            interstitialRetryJob = null
            val waiter = pendingInterstitialWaiter
            pendingInterstitialWaiter = null
            refreshInterstitialLoadingOrShowing()
            waiter?.invoke(null)
            interstitialAd = null
            interstitialLoadedAtMs = 0L
            interstitialFailedAttempts = 0
            interstitialWaitingResume = false
        }
    }

    private fun clearRewardedPreload() {
        runOnMainThread {
            rewardedRetryJob?.cancel()
            rewardedRetryJob = null
            rewardedAd = null
            rewardedLoadedAtMs = 0L
            rewardedFailedAttempts = 0
            rewardedWaitingResume = false
        }
    }

    private fun clearAppOpenPreload() {
        runOnMainThread {
            appOpenRetryJob?.cancel()
            appOpenRetryJob = null
            appOpenAd = null
            appOpenLoadedAtMs = 0L
            appOpenFailedAttempts = 0
            appOpenWaitingResume = false
        }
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
 * Adaptive Banner Ad composable:
 * - Renders only when SDK is initialized after UMP consent and remote config enables the slot.
 * - Reserves zero height until the ad is actually loaded (prevents empty space and layout jump).
 * - Maintains 16.dp vertical clearance above/below from tappable controls and navigation chrome.
 * - Ties AdView pause/resume/destroy strictly to Compose lifecycle without manual refresh timers.
 */
@Composable
fun AdMobBannerView(
    modifier: Modifier = Modifier,
    adUnitId: String = BuildConfig.ADMOB_BANNER_ID,
    enabled: Boolean = true
) {
    val sdkReady by AdMobManager.isSdkReady.collectAsStateWithLifecycle()
    val consentGranted by AdMobManager.consentGranted.collectAsStateWithLifecycle()
    val effectiveConfig by AdMobManager.effectiveAdConfig.collectAsStateWithLifecycle()

    if (!enabled ||
        adUnitId.isBlank() ||
        !sdkReady ||
        !consentGranted ||
        !effectiveConfig.adsEnabled ||
        !effectiveConfig.bannerEnabled
    ) {
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isAdLoaded by remember(adUnitId) { mutableStateOf(false) }
    var adLoadFailed by remember(adUnitId) { mutableStateOf(false) }

    if (adLoadFailed) return

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val widthDp = remember(maxWidth) {
            maxWidth.value.toInt().coerceAtLeast(320)
        }
        val adaptiveSize = remember(context, widthDp) {
            AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
        }
        val adaptiveHeight = remember(adaptiveSize, density) {
            val px = adaptiveSize.getHeightInPixels(context)
            if (px > 0) with(density) { px.toDp() } else adaptiveSize.height.dp
        }
        val clearancePx = with(density) { 16.dp.roundToPx() }

        val adView = remember(context, adUnitId, adaptiveSize) {
            isAdLoaded = false
            adLoadFailed = false
            AdView(context).apply {
                setAdSize(adaptiveSize)
                this.adUnitId = adUnitId
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        super.onAdLoaded()
                        adLoadFailed = false
                        isAdLoaded = true
                        AdMobManager.recordBannerLoaded(widthDp)
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        super.onAdFailedToLoad(error)
                        isAdLoaded = false
                        adLoadFailed = true
                        AdMobManager.recordBannerFailed(error.code, error.message)
                    }

                    override fun onAdImpression() {
                        super.onAdImpression()
                        AdMobManager.recordBannerImpression()
                    }
                }
            }
        }

        var hasRequestedForInstance by remember(adView) { mutableStateOf(false) }
        LaunchedEffect(adView) {
            if (!hasRequestedForInstance) {
                hasRequestedForInstance = true
                AdMobManager.recordBannerRequest()
                adView.loadAd(AdRequest.Builder().build())
            }
        }

        DisposableEffect(lifecycleOwner, adView) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> adView.resume()
                    Lifecycle.Event.ON_PAUSE -> adView.pause()
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                adView.destroy()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    if (!isAdLoaded) {
                        layout(placeable.width, 0) {
                            placeable.placeRelative(0, 0)
                        }
                    } else {
                        layout(placeable.width, placeable.height + clearancePx * 2) {
                            placeable.placeRelative(0, clearancePx)
                        }
                    }
                }
                .alpha(if (isAdLoaded) 1f else 0f),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(adaptiveHeight),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { adView },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
