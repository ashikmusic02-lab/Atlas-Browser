package com.example.ui.components

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.BrowserTab
import com.example.browser.FindInPageState
import com.example.browser.WebViewCallbacks
import com.example.browser.WebViewPool
import com.example.data.preferences.BrowserSettings
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoOnSurface
import com.example.ui.theme.IncognitoSurface
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun WebViewViewport(
    tab: BrowserTab,
    settings: BrowserSettings,
    webViewPool: WebViewPool,
    callbacks: WebViewCallbacks,
    findInPage: FindInPageState,
    onFindQueryChange: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    onCloseFindInPage: () -> Unit,
    onRetry: () -> Unit,
    onGoHome: () -> Unit,
    isIncognitoLocked: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        if (tab.isIncognito) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IncognitoSurface)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AtlasIcons.Incognito,
                    contentDescription = null,
                    tint = IncognitoAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.incognito_banner),
                    style = MaterialTheme.typography.bodySmall,
                    color = IncognitoOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AnimatedVisibility(visible = findInPage.isVisible) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = findInPage.query,
                        onValueChange = onFindQueryChange,
                        placeholder = { Text("Find in page") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("find_in_page_input")
                    )
                    Text(
                        text = if (findInPage.totalMatches > 0) {
                            "${findInPage.activeMatchIndex}/${findInPage.totalMatches}"
                        } else {
                            "0/0"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(
                        onClick = { onFindNext(false) },
                        modifier = Modifier.testTag("find_prev_button")
                    ) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
                    }
                    IconButton(
                        onClick = { onFindNext(true) },
                        modifier = Modifier.testTag("find_next_button")
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
                    }
                    IconButton(
                        onClick = onCloseFindInPage,
                        modifier = Modifier.testTag("find_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close find in page")
                    }
                }
            }
        }

        androidx.compose.runtime.LaunchedEffect(tab.id, isIncognitoLocked) {
            if (tab.isIncognito && isIncognitoLocked) {
                webViewPool.pauseIncognitoWebViews()
            } else {
                webViewPool.pauseInactiveTabs(tab.id)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            key(tab.id) {
                AndroidView(
                    factory = { context ->
                        val container = FrameLayout(context)
                        val webView = webViewPool.getOrCreateWebView(tab, settings, callbacks)
                        (webView.parent as? ViewGroup)?.removeView(webView)
                        container.addView(
                            webView,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        )
                        if (tab.url.isNotBlank() && webView.url.isNullOrBlank()) {
                            webViewPool.loadUrl(tab.id, tab.url, settings)
                        }
                        container
                    },
                    update = { _ ->
                        webViewPool.getWebView(tab.id)?.let { wv ->
                            webViewPool.applySettings(wv, tab, settings)
                        }
                    },
                    onRelease = { container ->
                        container.removeAllViews()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Custom friendly error overlay when WebView fails to load
            if (tab.errorMessage != null) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 420.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                modifier = Modifier.size(72.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.CloudOff,
                                        contentDescription = "Page failed to load",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = "This page can't be reached",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = tab.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (!tab.failingUrl.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = tab.failingUrl,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Spacer(modifier = Modifier.height(24.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(
                                    onClick = onGoHome,
                                    modifier = Modifier.testTag("error_home_button")
                                ) {
                                    Text("Start Page")
                                }
                                Button(
                                    onClick = onRetry,
                                    modifier = Modifier.testTag("error_retry_button")
                                ) {
                                    Text("Try Again")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
