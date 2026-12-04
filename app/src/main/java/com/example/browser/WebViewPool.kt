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
    fun onPermissionPrompt(request: PermissionRequest)
    fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        allowMultiple: Boolean,
        acceptTypes: Array<String>
    )
    fun onOpenExternalUrl(url: String)
    fun isHttpsOnlyEnabled(): Boolean
}

class WebViewPool(private val appContext: Context) {

    private val webViews = mutableMapOf<String, WebView>()
    private val lastDesktopModeByTab = mutableMapOf<String, Boolean>()

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val SAFE_EXTERNAL_SCHEMES = setOf("tel", "mailto", "sms", "geo")
    }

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

        val webView = WebView(appContext).apply {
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

                    val isUserMainFrameNav = (scheme == "http" || scheme == "https") &&
                        request.isForMainFrame &&
                        request.hasGesture() &&
                        !request.isRedirect

                    if (scheme == "http" && request.isForMainFrame && callbacks.isHttpsOnlyEnabled()) {
                        val upgraded = "https://" + uri.toString().removePrefix("http://").removePrefix("HTTP://")
                        if (isUserMainFrameNav) {
                            callbacks.onUserLinkNavigation(tab.id, upgraded)
                        }
                        view?.loadUrl(upgraded)
                        return true
                    }

                    if (scheme == "http" || scheme == "https") {
                        if (isUserMainFrameNav) {
                            callbacks.onUserLinkNavigation(tab.id, uri.toString())
                        }
                        return false
                    }

                    if (scheme in SAFE_EXTERNAL_SCHEMES) {
                        try {
                            com.example.ads.AdMobManager.suppressNextAppOpen("external_scheme")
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
                    if (!url.isNullOrBlank()) {
                        callbacks.onPageStarted(tab.id, url)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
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
                        callbacks.onPermissionPrompt(request)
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
            }
        }

        applySettings(webView, tab, settings)
        webViews[tab.id] = webView
        return webView
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applySettings(webView: WebView, tab: BrowserTab, settings: BrowserSettings) {
        val desktopChanged = lastDesktopModeByTab[tab.id] != tab.isDesktopMode
        lastDesktopModeByTab[tab.id] = tab.isDesktopMode

        webView.settings.apply {
            javaScriptEnabled = settings.javaScriptEnabled
            domStorageEnabled = !tab.isIncognito
            javaScriptCanOpenWindowsAutomatically = !settings.blockPopups
            setSupportMultipleWindows(false)
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            textZoom = 100
            layoutAlgorithm = if (tab.isDesktopMode) {
                WebSettings.LayoutAlgorithm.NORMAL
            } else {
                WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
            }
            allowFileAccess = false
            allowContentAccess = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
            mixedContentMode = if (settings.httpsOnly || tab.isIncognito) {
                WebSettings.MIXED_CONTENT_NEVER_ALLOW
            } else {
                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            userAgentString = if (tab.isDesktopMode) DESKTOP_USER_AGENT else null
            cacheMode = if (tab.isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        }

        if (desktopChanged) {
            webView.setInitialScale(0)
        }

        CookieManager.getInstance().setAcceptCookie(!tab.isIncognito)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
    }

    fun loadUrl(tabId: String, url: String, settings: BrowserSettings) {
        val webView = webViews[tabId] ?: return
        val headers = if (settings.doNotTrack) mapOf("DNT" to "1") else emptyMap()
        if (headers.isNotEmpty()) {
            webView.loadUrl(url, headers)
        } else {
            webView.loadUrl(url)
        }
    }

    fun getWebView(tabId: String): WebView? = webViews[tabId]

    fun captureTabPreview(tabId: String, targetWidthPx: Int = 360): Bitmap? {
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

    fun resumeTab(tabId: String) {
        webViews[tabId]?.onResume()
    }

    fun removeTab(tabId: String, wasIncognito: Boolean, hasRemainingIncognito: Boolean) {
        lastDesktopModeByTab.remove(tabId)
        webViews.remove(tabId)?.let { wv ->
            destroyWebViewSafely(wv, clearData = wasIncognito)
        }
        if (wasIncognito && !hasRemainingIncognito) {
            CookieManager.getInstance().removeSessionCookies(null)
            CookieManager.getInstance().flush()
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
            setDescription("Downloading with Atlas Browser")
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
        lastDesktopModeByTab.clear()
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
