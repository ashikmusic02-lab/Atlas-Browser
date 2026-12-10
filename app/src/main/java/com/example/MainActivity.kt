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
import com.example.notifications.ForegroundNotificationBus
import com.example.notifications.NotificationChannelManager
import com.example.notifications.NotificationPayloadParser
import com.example.ui.AtlasBrowserApp
import com.example.ui.BrowserViewModel
import com.example.ui.BrowserViewModelFactory

class MainActivity : FragmentActivity() {

    private val viewModel: BrowserViewModel by viewModels {
        BrowserViewModelFactory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        var isFirstFrameReady = false
        splashScreen.setKeepOnScreenCondition {
            !isFirstFrameReady && viewModel.showColdStartSplash.value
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
        NotificationChannelManager.ensureChannelsCreated(this)
        com.example.ads.AdMobManager.registerAppLifecycle(application)
        com.example.ads.UmpConsentManager.requestConsent(this) { _ -> }
        handleIncomingIntent(intent)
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
        viewModel.refreshNotificationPermissionState()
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
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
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
            val url = intent.dataString
            if (!url.isNullOrBlank()) {
                intent.putExtra(EXTRA_INTENT_HANDLED, true)
                viewModel.openIncomingUrl(url)
            }
        }
    }

    private companion object {
        const val EXTRA_INTENT_HANDLED = "com.example.EXTRA_INTENT_HANDLED"
    }
}
