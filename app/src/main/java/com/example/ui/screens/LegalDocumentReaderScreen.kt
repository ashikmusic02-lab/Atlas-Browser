package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.Locale

enum class LegalDocument(
    val title: String,
    val assetFileName: String
) {
    PRIVACY_POLICY(
        title = "Privacy Policy",
        assetFileName = "privacy_policy.html"
    ),
    TERMS_AND_CONDITIONS(
        title = "Terms & Conditions",
        assetFileName = "terms_and_conditions.html"
    );

    val assetUrl: String
        get() = "https://${LegalLinkRouter.ASSET_HOST}/assets/legal/$assetFileName"
}

sealed interface LegalLinkAction {
    data object AllowAssetLoad : LegalLinkAction
    data class OpenInNewBrowserTab(val url: String) : LegalLinkAction
    data class OpenMailApp(val mailtoUri: String) : LegalLinkAction
    data object Ignore : LegalLinkAction
}

object LegalLinkRouter {
    const val ASSET_HOST = "appassets.androidplatform.net"
    private const val LEGAL_ASSET_PREFIX = "/assets/legal/"

    fun isLocalLegalAssetUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        val path = uri.rawPath ?: return false
        return scheme == "https" &&
            host == ASSET_HOST &&
            path.startsWith(LEGAL_ASSET_PREFIX)
    }

    fun classify(rawUrl: String?): LegalLinkAction {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return LegalLinkAction.Ignore
        if (trimmed.startsWith("mailto:", ignoreCase = true)) {
            return LegalLinkAction.OpenMailApp(trimmed)
        }
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return LegalLinkAction.Ignore
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return LegalLinkAction.Ignore
        if (isLocalLegalAssetUrl(trimmed)) {
            return LegalLinkAction.AllowAssetLoad
        }
        return when (scheme) {
            "http", "https" -> LegalLinkAction.OpenInNewBrowserTab(trimmed)
            else -> LegalLinkAction.Ignore
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LegalDocumentReaderScreen(
    document: LegalDocument,
    onBack: () -> Unit,
    onOpenHttpUrlInNewTab: (String) -> Unit,
    onOpenMailto: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentOnOpenHttp by rememberUpdatedState(onOpenHttpUrlInNewTab)
    val currentOnOpenMailto by rememberUpdatedState(onOpenMailto)

    BackHandler(onBack = onBack)

    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    val webViewRef = remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.apply {
                stopLoading()
                loadUrl("about:blank")
                removeAllViews()
                destroy()
            }
            webViewRef.value = null
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .zIndex(50f)
            .testTag("legal_document_reader"),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = document.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("legal_reader_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("legal_reader_webview"),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.apply {
                            javaScriptEnabled = false
                            allowFileAccess = false
                            allowContentAccess = false
                            @Suppress("DEPRECATION")
                            allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            allowUniversalAccessFromFileURLs = false
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                            useWideViewPort = false
                            loadWithOverviewMode = false
                            domStorageEnabled = false
                            setGeolocationEnabled(false)
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val uri = request?.url ?: return emptyBlockedResponse()
                                return if (LegalLinkRouter.isLocalLegalAssetUrl(uri.toString())) {
                                    assetLoader.shouldInterceptRequest(uri)
                                } else {
                                    emptyBlockedResponse()
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url?.toString()
                                return when (val action = LegalLinkRouter.classify(target)) {
                                    LegalLinkAction.AllowAssetLoad -> false
                                    is LegalLinkAction.OpenInNewBrowserTab -> {
                                        currentOnOpenHttp(action.url)
                                        true
                                    }
                                    is LegalLinkAction.OpenMailApp -> {
                                        currentOnOpenMailto(action.mailtoUri)
                                        true
                                    }
                                    LegalLinkAction.Ignore -> true
                                }
                            }
                        }
                        tag = document.assetUrl
                        loadUrl(document.assetUrl)
                        webViewRef.value = this
                    }
                },
                update = { view ->
                    if (view.tag != document.assetUrl) {
                        view.tag = document.assetUrl
                        view.loadUrl(document.assetUrl)
                    }
                }
            )
        }
    }
}

private fun emptyBlockedResponse(): WebResourceResponse {
    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}
