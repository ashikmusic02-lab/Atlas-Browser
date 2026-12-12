package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.browser.UrlClassifier
import com.example.notifications.ForegroundNotificationBus
import com.example.notifications.NotificationChannelManager
import com.example.notifications.NotificationPayloadParser
import com.example.ui.AtlasBrowserApp
import com.example.ui.BrowserViewModel
import com.example.ui.BrowserViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : FragmentActivity() {

    private val viewModel: BrowserViewModel by viewModels {
        BrowserViewModelFactory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashReporter.install(application)
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        var isFirstFrameReady = false
        splashScreen.setKeepOnScreenCondition {
            if (!viewModel.showColdStartSplash.value) {
                false
            } else {
                val readyOrTimedOut = viewModel.isAppReadyForSplash.value ||
                    SplashTiming.elapsedSinceProcessStartMs() >= SplashTiming.SYSTEM_SPLASH_MAX_HOLD_MS
                !(readyOrTimedOut && isFirstFrameReady)
            }
        }
        splashScreen.setOnExitAnimationListener { splashScreenView ->
            splashScreenView.remove()
        }
        if (viewModel.showColdStartSplash.value) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
            )
        } else {
            enableEdgeToEdge()
        }
        com.example.ads.AdMobManager.registerAppLifecycle(application)
        lifecycleScope.launch {
            viewModel.showColdStartSplash.first { !it }
            withContext(Dispatchers.IO) {
                NotificationChannelManager.ensureChannelsCreated(applicationContext)
            }
            com.example.ads.UmpConsentManager.requestConsent(this@MainActivity) { _ -> }
        }
        handleIncomingIntent(intent, isColdStart = true)
        setContent {
            SideEffect {
                isFirstFrameReady = true
            }
            AtlasBrowserApp(viewModel = viewModel)
        }
    }

    override fun onResume() {
        super.onResume()
        ForegroundNotificationBus.setAppInForeground(true)
        com.example.ads.AdMobManager.onAppResumed(this)
        if (!viewModel.showColdStartSplash.value) {
            viewModel.refreshNotificationPermissionState()
            viewModel.refreshDefaultBrowserStatusAsync()
        }
        viewModel.onActivityResume()
        updateSecureWindowFlag(viewModel.computeShouldSecureWindow())
    }

    internal fun updateSecureWindowFlag(secure: Boolean) {
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onPause() {
        ForegroundNotificationBus.setAppInForeground(false)
        viewModel.onActivityPause()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent, isColdStart = false)
    }

    private fun handleIncomingIntent(intent: Intent?, isColdStart: Boolean) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_INTENT_HANDLED, false)) {
            return
        }

        val explicitTapFlag = intent.getBooleanExtra(NotificationPayloadParser.EXTRA_IS_NOTIFICATION_TAP, false)
        val extraMap = NotificationChannelManager.extractStringMapFromIntent(intent)
        if (NotificationPayloadParser.hasNotificationTapMarkers(extraMap, explicitTapFlag)) {
            intent.putExtra(EXTRA_INTENT_HANDLED, true)
            viewModel.handleNotificationTap(extraMap)
            return
        }

        if (intent.action == Intent.ACTION_VIEW) {
            val validHttpUrl = extractValidExternalHttpUrl(intent)
            if (validHttpUrl != null) {
                intent.putExtra(EXTRA_INTENT_HANDLED, true)
                if (isColdStart) {
                    viewModel.markLaunchedWithExternalHttpIntent()
                }
                viewModel.openIncomingUrl(validHttpUrl)
            }
        }
    }

    private fun extractValidExternalHttpUrl(intent: Intent): String? {
        val data = intent.data ?: return null
        val scheme = data.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val rawUrl = intent.dataString?.trim()?.takeIf { it.isNotEmpty() } ?: data.toString().trim()
        return rawUrl.takeIf { UrlClassifier.isValidExternalHttpUrl(it) }
    }

    private companion object {
        const val EXTRA_INTENT_HANDLED = "com.example.EXTRA_INTENT_HANDLED"
    }
}
