package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.notifications.ForegroundNotificationBus
import com.example.notifications.NotificationChannelManager
import com.example.notifications.NotificationPayloadParser
import com.example.ui.AtlasBrowserApp
import com.example.ui.BrowserViewModel
import com.example.ui.BrowserViewModelFactory

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels {
        BrowserViewModelFactory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationChannelManager.ensureChannelsCreated(this)
        com.example.ads.AdMobManager.initialize(this)
        com.example.ads.UmpConsentManager.requestConsent(this) { canRequestAds ->
            if (canRequestAds) {
                com.example.ads.AdMobManager.preloadInterstitial(this)
            }
        }
        handleIncomingIntent(intent)
        setContent {
            AtlasBrowserApp(viewModel = viewModel)
        }
    }

    override fun onResume() {
        super.onResume()
        ForegroundNotificationBus.setAppInForeground(true)
        viewModel.refreshNotificationPermissionState()
        viewModel.onActivityResume()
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
