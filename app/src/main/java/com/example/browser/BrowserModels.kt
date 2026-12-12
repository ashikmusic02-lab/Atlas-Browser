package com.example.browser

import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import java.util.UUID

enum class BrowserDestination(val label: String, val navLabel: String = label) {
    HOME("Home", "Home"),
    DISCOVER("Discover", "Discover"),
    DOWNLOADS("Downloads", "Download"),
    BOOKMARKS("Bookmarks", "Bookmark"),
    SETTINGS("Settings", "Settings");

    companion object {
        fun visibleEntries(discoverEnabled: Boolean): List<BrowserDestination> {
            return if (discoverEnabled) entries else entries.filter { it != DISCOVER }
        }
    }
}

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Tab",
    val url: String = "",
    val isStartPage: Boolean = true,
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val errorMessage: String? = null,
    val failingUrl: String? = null
)

data class OmniboxSuggestion(
    val title: String,
    val url: String,
    val isBookmark: Boolean
)

data class FindInPageState(
    val isVisible: Boolean = false,
    val query: String = "",
    val activeMatchIndex: Int = 0,
    val totalMatches: Int = 0
)

data class DownloadPrompt(
    val url: String,
    val userAgent: String,
    val contentDisposition: String,
    val mimeType: String,
    val contentLength: Long,
    val suggestedFileName: String
)

sealed interface WebPermissionPrompt {
    val origin: String

    data class Geolocation(
        override val origin: String,
        val callback: GeolocationPermissions.Callback
    ) : WebPermissionPrompt

    data class MediaCapture(
        override val origin: String,
        val isIncognito: Boolean = false,
        val needsCamera: Boolean,
        val needsMicrophone: Boolean,
        val requests: List<PermissionRequest>
    ) : WebPermissionPrompt {
        constructor(
            origin: String,
            needsCamera: Boolean,
            needsMicrophone: Boolean,
            request: PermissionRequest,
            isIncognito: Boolean = false
        ) : this(
            origin = origin,
            isIncognito = isIncognito,
            needsCamera = needsCamera,
            needsMicrophone = needsMicrophone,
            requests = listOf(request)
        )
    }
}

data class FileChooserRequest(
    val filePathCallback: ValueCallback<Array<Uri>>,
    val allowMultiple: Boolean,
    val acceptTypes: Array<String>
)

data class DisplayShortcut(
    val key: String,
    val localId: Long? = null,
    val title: String,
    val url: String,
    val iconUrl: String? = null,
    val accentHex: Long = 0xFF2563EB,
    val isRemote: Boolean = false
)
