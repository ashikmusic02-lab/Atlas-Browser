package com.example.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.preferences.BrowserSettings
import kotlin.math.roundToInt

interface WebViewCallbacks {
    fun onPageStarted(tabId: String, url: String)
    fun onUserLinkNavigation(tabId: String, url: String)
    fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean)
    fun onProgressChanged(tabId: String, progress: Int, title: String?)
    fun onReceivedError(tabId: String, failingUrl: String, description: String)
    fun onFindResult(tabId: String, activeMatchOrdinal: Int, numberOfMatches: Int)
    fun onDownloadRequested(prompt: DownloadPrompt)
    fun onGeolocationPrompt(origin: String, callback: GeolocationPermissions.Callback)
    fun onPermissionPrompt(request: PermissionRequest, isIncognito: Boolean = false)
    fun onPermissionRequestCanceled(request: PermissionRequest) {}
    fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        allowMultiple: Boolean,
        acceptTypes: Array<String>
    )
    fun onEnterFullscreenView(view: View, callback: WebChromeClient.CustomViewCallback)
    fun onExitFullscreenView()
    fun onOpenExternalUrl(url: String)
    fun isHttpsOnlyEnabled(): Boolean
    fun onExternalSystemLaunch(reason: String) {}
}

class WebViewPool(private val appContext: Context) {

    private val webViews = mutableMapOf<String, WebView>()
    private val desktopModeByTab = mutableMapOf<String, Boolean>()
    private val incognitoByTab = mutableMapOf<String, Boolean>()
    private val latestSettingsByTab = mutableMapOf<String, BrowserSettings>()
    private val desktopScriptByTab = mutableMapOf<String, ScriptHandler>()
    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        const val INCOGNITO_PROFILE_NAME = "ujan_incognito"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val SAFE_EXTERNAL_SCHEMES = setOf("tel", "mailto", "sms", "geo")

        internal const val DESKTOP_VIEWPORT_SCRIPT = """
            (function() {
              function applyDesktopViewport() {
                var head = document.head || document.getElementsByTagName('head')[0] || document.documentElement;
                if (!head) return;
                var screenW = (window.screen && window.screen.width) ? window.screen.width : (window.innerWidth || 360);
                if (!screenW || screenW <= 0) {
                  screenW = 360;
                }
                var scale = screenW / 1280;
                var minScale = scale / 2;
                var content = 'width=1280, initial-scale=' + scale + ', minimum-scale=' + minScale + ', maximum-scale=5, user-scalable=yes';
                var metas = document.querySelectorAll('meta[name="viewport"]');
                var meta = metas.length > 0 ? metas[0] : null;
                for (var i = 1; i < metas.length; i++) {
                  if (metas[i].parentNode) metas[i].parentNode.removeChild(metas[i]);
                }
                if (!meta) {
                  meta = document.createElement('meta');
                  meta.name = 'viewport';
                  head.appendChild(meta);
                }
                if (meta.getAttribute('content') !== content) {
                  meta.setAttribute('content', content);
                }
              }
              applyDesktopViewport();
              if (!window.__atlasDesktopViewportBound) {
                window.__atlasDesktopViewportBound = true;
                if (document.readyState === 'loading') {
                  document.addEventListener('DOMContentLoaded', applyDesktopViewport, { once: true });
                }
                if (document.readyState !== 'complete') {
                  window.addEventListener('load', applyDesktopViewport, { once: true });
                }
              }
            })();
        """
    }

    fun isMultiProfileSupported(): Boolean = runCatching {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    }.getOrDefault(false)

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(
        tab: BrowserTab,
        settings: BrowserSettings,
        callbacks: WebViewCallbacks
    ): WebView {
        val existing = webViews[tab.id]
        if (existing != null) {
            applySettings(existing, tab, settings)
            return existing
        }

        desktopModeByTab[tab.id] = tab.isDesktopMode
        incognitoByTab[tab.id] = tab.isIncognito
        latestSettingsByTab[tab.id] = settings

        val webView = WebView(appContext).apply {
            if (tab.isIncognito && isMultiProfileSupported()) {
                runCatching { WebViewCompat.setProfile(this, INCOGNITO_PROFILE_NAME) }
            }
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFocusable = true
            isFocusableInTouchMode = true

            setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
                if (isDoneCounting) {
                    callbacks.onFindResult(tab.id, activeMatchOrdinal, numberOfMatches)
                }
            }

            setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                callbacks.onDownloadRequested(
                    DownloadPrompt(
                        url = url,
                        userAgent = userAgent ?: "",
                        contentDisposition = contentDisposition ?: "",
                        mimeType = mimeType ?: "application/octet-stream",
                        contentLength = contentLength,
                        suggestedFileName = fileName
                    )
                )
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return false
                    val isDesktop = desktopModeByTab[tab.id] ?: tab.isDesktopMode
                    val isIncog = incognitoByTab[tab.id] ?: tab.isIncognito
                    val currentSettings = latestSettingsByTab[tab.id] ?: settings

                    if (view != null && request.isForMainFrame) {
                        applyDesktopOrMobileSettings(
                            webView = view,
                            tabId = tab.id,
                            isDesktopMode = isDesktop,
                            isIncognito = isIncog,
                            settings = currentSettings
                        )
                    }

                    val isUserMainFrameNav = (scheme == "http" || scheme == "https") &&
                        request.isForMainFrame &&
                        request.hasGesture() &&
                        !request.isRedirect

                    if (scheme == "http" && request.isForMainFrame && callbacks.isHttpsOnlyEnabled()) {
                        var upgraded = "https://" + uri.toString().removePrefix("http://").removePrefix("HTTP://")
                        if (isDesktop) {
                            upgraded = UrlClassifier.rewriteForDesktopMode(upgraded) ?: upgraded
                        }
                        if (isUserMainFrameNav) {
                            callbacks.onUserLinkNavigation(tab.id, upgraded)
                        }
                        view?.loadUrl(upgraded)
                        return true
                    }

                    if (scheme == "http" || scheme == "https") {
                        val rawUrl = uri.toString()
                        if (isDesktop && request.isForMainFrame) {
                            val rewritten = UrlClassifier.rewriteForDesktopMode(rawUrl)
                            if (rewritten != null && rewritten != rawUrl) {
                                if (isUserMainFrameNav) {
                                    callbacks.onUserLinkNavigation(tab.id, rewritten)
                                }
                                view?.loadUrl(rewritten)
                                return true
                            }
                        }
                        if (isUserMainFrameNav) {
                            callbacks.onUserLinkNavigation(tab.id, rawUrl)
                        }
                        return false
                    }

                    if (scheme in SAFE_EXTERNAL_SCHEMES) {
                        try {
                            com.example.ads.AdMobManager.suppressNextAppOpen("external_scheme")
                            callbacks.onExternalSystemLaunch("external_scheme")
                            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            appContext.startActivity(intent)
                        } catch (_: Exception) {
                        }
                        return true
                    }

                    if (scheme == "intent") {
                        try {
                            com.example.ads.AdMobManager.suppressNextAppOpen("intent_scheme")
                            callbacks.onExternalSystemLaunch("intent_scheme")
                            val parsed = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).apply {
                                component = null
                                selector = null
                                addCategory(Intent.CATEGORY_BROWSABLE)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            try {
                                appContext.startActivity(parsed)
                            } catch (_: ActivityNotFoundException) {
                                val fallbackUrl = parsed.getStringExtra("browser_fallback_url")
                                if (!fallbackUrl.isNullOrBlank() &&
                                    UrlClassifier.isValidExternalHttpUrl(fallbackUrl)
                                ) {
                                    view?.loadUrl(fallbackUrl)
                                }
                            }
                        } catch (_: Exception) {
                        }
                        return true
                    }

                    return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    val isDesktop = desktopModeByTab[tab.id] ?: tab.isDesktopMode
                    val isIncog = incognitoByTab[tab.id] ?: tab.isIncognito
                    val currentSettings = latestSettingsByTab[tab.id] ?: settings
                    if (view != null) {
                        applyDesktopOrMobileSettings(
                            webView = view,
                            tabId = tab.id,
                            isDesktopMode = isDesktop,
                            isIncognito = isIncog,
                            settings = currentSettings
                        )
                        if (isDesktop && currentSettings.javaScriptEnabled) {
                            view.evaluateJavascript(DESKTOP_VIEWPORT_SCRIPT, null)
                        }
                    }
                    if (!url.isNullOrBlank()) {
                        callbacks.onPageStarted(tab.id, url)
                    }
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (view != null) {
                        val isDesktop = desktopModeByTab[tab.id] ?: tab.isDesktopMode
                        val isIncog = incognitoByTab[tab.id] ?: tab.isIncognito
                        val currentSettings = latestSettingsByTab[tab.id] ?: settings
                        applyDesktopOrMobileSettings(
                            webView = view,
                            tabId = tab.id,
                            isDesktopMode = isDesktop,
                            isIncognito = isIncog,
                            settings = currentSettings
                        )
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val isDesktop = desktopModeByTab[tab.id] ?: tab.isDesktopMode
                    val currentSettings = latestSettingsByTab[tab.id] ?: settings
                    if (view != null && isDesktop && currentSettings.javaScriptEnabled) {
                        view.evaluateJavascript(DESKTOP_VIEWPORT_SCRIPT, null)
                    }
                    if (!url.isNullOrBlank()) {
                        callbacks.onPageFinished(
                            tabId = tab.id,
                            url = url,
                            title = view?.title,
                            canGoBack = view?.canGoBack() ?: false,
                            canGoForward = view?.canGoForward() ?: false
                        )
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        val failingUrl = request.url?.toString().orEmpty()
                        val desc = error?.description?.toString()?.ifBlank { null }
                            ?: "Unable to load this page"
                        callbacks.onReceivedError(tab.id, failingUrl, desc)
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    super.onProgressChanged(view, newProgress)
                    callbacks.onProgressChanged(tab.id, newProgress, view?.title)
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    super.onReceivedTitle(view, title)
                    callbacks.onProgressChanged(tab.id, view?.progress ?: 100, title)
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    if (origin != null && callback != null) {
                        callbacks.onGeolocationPrompt(origin, callback)
                    } else {
                        callback?.invoke(origin, false, false)
                    }
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    if (request != null) {
                        val isIncog = incognitoByTab[tab.id] ?: tab.isIncognito
                        callbacks.onPermissionPrompt(request, isIncog)
                    }
                }

                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                    if (request != null) {
                        callbacks.onPermissionRequestCanceled(request)
                    }
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    val allowMultiple =
                        fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                    val acceptTypes = fileChooserParams?.acceptTypes ?: arrayOf("*/*")
                    callbacks.onShowFileChooser(filePathCallback, allowMultiple, acceptTypes)
                    return true
                }

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (view != null && callback != null) {
                        callbacks.onEnterFullscreenView(view, callback)
                    } else {
                        super.onShowCustomView(view, callback)
                    }
                }

                override fun onHideCustomView() {
                    callbacks.onExitFullscreenView()
                    super.onHideCustomView()
                }
            }
        }

        applySettings(webView, tab, settings)
        webViews[tab.id] = webView
        return webView
    }

    fun applySettings(webView: WebView, tab: BrowserTab, settings: BrowserSettings) {
        applyDesktopOrMobileSettings(
            webView = webView,
            tabId = tab.id,
            isDesktopMode = tab.isDesktopMode,
            isIncognito = tab.isIncognito,
            settings = settings
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private fun applyDesktopOrMobileSettings(
        webView: WebView,
        tabId: String,
        isDesktopMode: Boolean,
        isIncognito: Boolean,
        settings: BrowserSettings
    ) {
        val desktopChanged = desktopModeByTab[tabId] != isDesktopMode
        desktopModeByTab[tabId] = isDesktopMode
        incognitoByTab[tabId] = isIncognito
        latestSettingsByTab[tabId] = settings

        val targetUa = if (isDesktopMode) DESKTOP_USER_AGENT else null
        val multiProfile = isMultiProfileSupported()

        webView.settings.apply {
            javaScriptEnabled = settings.javaScriptEnabled
            domStorageEnabled = !isIncognito || multiProfile
            saveFormData = !isIncognito
            javaScriptCanOpenWindowsAutomatically = !settings.blockPopups
            setSupportMultipleWindows(false)
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            textZoom = 100
            layoutAlgorithm = if (isDesktopMode) {
                WebSettings.LayoutAlgorithm.NORMAL
            } else {
                WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
            }
            allowFileAccess = false
            allowContentAccess = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
            mixedContentMode = if (settings.httpsOnly || isIncognito) {
                WebSettings.MIXED_CONTENT_NEVER_ALLOW
            } else {
                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            if (userAgentString != targetUa) {
                userAgentString = targetUa
            }
            cacheMode = if (isIncognito && !multiProfile) {
                WebSettings.LOAD_NO_CACHE
            } else {
                WebSettings.LOAD_DEFAULT
            }
        }

        if (isIncognito) {
            webView.clearFormData()
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            val metadata = if (isDesktopMode) {
                UserAgentMetadata.Builder()
                    .setPlatform("Windows")
                    .setPlatformVersion("10.0.0")
                    .setArchitecture("x86")
                    .setBitness(64)
                    .setMobile(false)
                    .setModel("")
                    .build()
            } else {
                UserAgentMetadata.Builder().build()
            }
            WebSettingsCompat.setUserAgentMetadata(webView.settings, metadata)
        }

        if (isDesktopMode) {
            if (desktopScriptByTab[tabId] == null &&
                WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            ) {
                runCatching {
                    WebViewCompat.addDocumentStartJavaScript(
                        webView,
                        DESKTOP_VIEWPORT_SCRIPT,
                        setOf("*")
                    )
                }.onSuccess { handler ->
                    desktopScriptByTab[tabId] = handler
                }
            }
        } else {
            desktopScriptByTab.remove(tabId)?.let { handler ->
                runCatching { handler.remove() }
            }
        }

        if (desktopChanged) {
            webView.setInitialScale(0)
        }

        if (isIncognito) {
            if (multiProfile) {
                val incogCookieManager = runCatching {
                    WebViewCompat.getProfile(webView).cookieManager
                }.getOrNull() ?: runCatching {
                    ProfileStore.getInstance().getOrCreateProfile(INCOGNITO_PROFILE_NAME).cookieManager
                }.getOrNull()
                incogCookieManager?.let { cm ->
                    runCatching {
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(webView, false)
                    }
                }
            } else {
                runCatching {
                    CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
                }
            }
        } else {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
        }
    }

    fun loadUrl(tabId: String, url: String, settings: BrowserSettings) {
        val webView = webViews[tabId] ?: return
        val isDesktop = desktopModeByTab[tabId] ?: false
        val isIncog = incognitoByTab[tabId] ?: false
        applyDesktopOrMobileSettings(
            webView = webView,
            tabId = tabId,
            isDesktopMode = isDesktop,
            isIncognito = isIncog,
            settings = settings
        )
        val effectiveUrl = if (isDesktop) {
            UrlClassifier.rewriteForDesktopMode(url) ?: url
        } else {
            url
        }
        val headers = if (settings.doNotTrack) mapOf("DNT" to "1") else emptyMap()
        if (headers.isNotEmpty()) {
            webView.loadUrl(effectiveUrl, headers)
        } else {
            webView.loadUrl(effectiveUrl)
        }
    }

    fun getWebView(tabId: String): WebView? = webViews[tabId]

    fun captureTabPreview(tabId: String, targetWidthPx: Int = 320): Bitmap? {
        if (incognitoByTab[tabId] == true) return null
        val wv = webViews[tabId] ?: return null
        val vw = wv.width
        val vh = wv.height
        if (vw <= 0 || vh <= 0) return null
        return runCatching {
            val ratio = (vh.toFloat() / vw.toFloat()).coerceIn(0.6f, 1.5f)
            val outW = targetWidthPx.coerceAtLeast(160)
            val outH = (outW * ratio).roundToInt().coerceAtLeast(120)
            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.RGB_565)
            val canvas = Canvas(bitmap)
            val scale = outW.toFloat() / vw.toFloat()
            canvas.scale(scale, scale)
            wv.draw(canvas)
            bitmap
        }.getOrNull()
    }

    fun pauseInactiveTabs(activeTabId: String) {
        webViews.forEach { (id, wv) ->
            if (id == activeTabId) {
                wv.onResume()
            } else {
                wv.onPause()
            }
        }
    }

    fun pauseAll() {
        webViews.values.forEach { it.onPause() }
    }

    fun pauseIncognitoWebViews() {
        webViews.forEach { (id, wv) ->
            if (incognitoByTab[id] == true) {
                wv.onPause()
            }
        }
    }

    fun resumeTab(tabId: String) {
        webViews[tabId]?.onResume()
    }

    fun deleteIncognitoProfileWithRetry() {
        if (isMultiProfileSupported()) {
            try {
                ProfileStore.getInstance().deleteProfile(INCOGNITO_PROFILE_NAME)
            } catch (_: Throwable) {
                mainHandler.postDelayed({
                    runCatching { ProfileStore.getInstance().deleteProfile(INCOGNITO_PROFILE_NAME) }
                }, 250L)
            }
        } else {
            runCatching {
                CookieManager.getInstance().removeSessionCookies(null)
                CookieManager.getInstance().flush()
            }
        }
    }

    fun cleanupLeftoverIncognitoProfile() {
        if (isMultiProfileSupported()) {
            deleteIncognitoProfileWithRetry()
        }
    }

    fun removeTab(tabId: String, wasIncognito: Boolean, hasRemainingIncognito: Boolean) {
        desktopModeByTab.remove(tabId)
        incognitoByTab.remove(tabId)
        latestSettingsByTab.remove(tabId)
        desktopScriptByTab.remove(tabId)?.let { runCatching { it.remove() } }
        webViews.remove(tabId)?.let { wv ->
            destroyWebViewSafely(wv, clearData = wasIncognito)
        }
        if (wasIncognito && !hasRemainingIncognito) {
            deleteIncognitoProfileWithRetry()
        }
    }

    fun removeTabsBatch(closingTabs: List<BrowserTab>, hasRemainingIncognito: Boolean) {
        var closedAnyIncognito = false
        closingTabs.forEach { tab ->
            if (tab.isIncognito) closedAnyIncognito = true
            desktopModeByTab.remove(tab.id)
            incognitoByTab.remove(tab.id)
            latestSettingsByTab.remove(tab.id)
            desktopScriptByTab.remove(tab.id)?.let { runCatching { it.remove() } }
            webViews.remove(tab.id)?.let { wv ->
                destroyWebViewSafely(wv, clearData = tab.isIncognito)
            }
        }
        if (closedAnyIncognito && !hasRemainingIncognito) {
            deleteIncognitoProfileWithRetry()
        }
    }

    fun clearAllBrowserData(clearCookies: Boolean, clearCache: Boolean) {
        if (clearCookies) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        if (clearCache) {
            webViews.values.forEach { it.clearCache(true) }
        }
    }

    fun enqueueSystemDownload(prompt: DownloadPrompt): Long {
        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(prompt.url)).apply {
            setTitle(prompt.suggestedFileName)
            setDescription("Downloading with Ujan Browser")
            setMimeType(prompt.mimeType)
            if (prompt.userAgent.isNotBlank()) {
                addRequestHeader("User-Agent", prompt.userAgent)
            }
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            try {
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    prompt.suggestedFileName
                )
            } catch (_: SecurityException) {
                setDestinationInExternalFilesDir(
                    appContext,
                    Environment.DIRECTORY_DOWNLOADS,
                    prompt.suggestedFileName
                )
            }
        }
        return dm.enqueue(request)
    }

    fun queryDownloadStatus(systemDownloadId: Long): Triple<String, Long, String?>? {
        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(systemDownloadId)
        dm.query(query)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val totalCol = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val uriCol = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                val statusCode = if (statusCol >= 0) cursor.getInt(statusCol) else DownloadManager.STATUS_PENDING
                val totalBytes = if (totalCol >= 0) cursor.getLong(totalCol) else -1L
                val localUri = if (uriCol >= 0) cursor.getString(uriCol) else null
                val statusLabel = when (statusCode) {
                    DownloadManager.STATUS_SUCCESSFUL -> "COMPLETED"
                    DownloadManager.STATUS_FAILED -> "FAILED"
                    DownloadManager.STATUS_RUNNING -> "RUNNING"
                    else -> "QUEUED"
                }
                return Triple(statusLabel, totalBytes, localUri)
            }
        }
        return null
    }

    fun getDownloadedFileContentUri(systemDownloadId: Long): Uri? {
        if (systemDownloadId <= 0L) return null
        return try {
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.getUriForDownloadedFile(systemDownloadId)
        } catch (_: Exception) {
            null
        }
    }

    fun destroyAll() {
        desktopModeByTab.clear()
        incognitoByTab.clear()
        latestSettingsByTab.clear()
        desktopScriptByTab.values.forEach { runCatching { it.remove() } }
        desktopScriptByTab.clear()
        webViews.values.forEach { wv ->
            destroyWebViewSafely(wv, clearData = false)
        }
        webViews.clear()
    }

    private fun destroyWebViewSafely(wv: WebView, clearData: Boolean) {
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.stopLoading()
        wv.loadUrl("about:blank")
        if (clearData) {
            wv.clearHistory()
            wv.clearCache(true)
            wv.clearFormData()
        }
        wv.removeAllViews()
        wv.destroy()
    }
}
