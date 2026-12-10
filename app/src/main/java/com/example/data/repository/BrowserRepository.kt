package com.example.data.repository

import com.example.data.local.BookmarkDao
import com.example.data.local.BookmarkEntity
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.HistoryDao
import com.example.data.local.HistoryEntity
import com.example.data.local.ShortcutDao
import com.example.data.local.ShortcutEntity
import com.example.data.preferences.BrowserPreferences
import com.example.data.preferences.BrowserSettings
import com.example.data.preferences.SearchEngine
import com.example.data.preferences.ThemeMode
import kotlinx.coroutines.flow.Flow

class BrowserRepository(
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao,
    private val downloadDao: DownloadDao,
    private val shortcutDao: ShortcutDao,
    private val preferences: BrowserPreferences
) {
    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
    val recentHistory: Flow<List<HistoryEntity>> = historyDao.observeRecent()
    val distinctRecentSites: Flow<List<HistoryEntity>> = historyDao.observeDistinctRecentSites()
    val downloads: Flow<List<DownloadEntity>> = downloadDao.observeAll()
    val shortcuts: Flow<List<ShortcutEntity>> = shortcutDao.observeAll()
    val settings: Flow<BrowserSettings> = preferences.settingsFlow

    suspend fun seedDefaultShortcutsIfEmpty() {
        if (shortcutDao.count() == 0) {
            val defaults = listOf(
                ShortcutEntity(title = "Google", url = "https://www.google.com", accentHex = 0xFF2563EB, sortOrder = 0),
                ShortcutEntity(title = "Wikipedia", url = "https://en.wikipedia.org", accentHex = 0xFF334155, sortOrder = 1),
                ShortcutEntity(title = "GitHub", url = "https://github.com", accentHex = 0xFF0F172A, sortOrder = 2),
                ShortcutEntity(title = "BBC News", url = "https://www.bbc.com/news", accentHex = 0xFFDC2626, sortOrder = 3),
                ShortcutEntity(title = "MDN Docs", url = "https://developer.mozilla.org", accentHex = 0xFF0891B2, sortOrder = 4),
                ShortcutEntity(title = "Hacker News", url = "https://news.ycombinator.com", accentHex = 0xFFEA580C, sortOrder = 5),
                ShortcutEntity(title = "YouTube", url = "https://www.youtube.com", accentHex = 0xFFE11D48, sortOrder = 6)
            )
            shortcutDao.insertAll(defaults)
        }
    }

    suspend fun isBookmarked(url: String): Boolean = bookmarkDao.findByUrl(url) != null

    suspend fun toggleBookmark(url: String, title: String, host: String): Boolean {
        val existing = bookmarkDao.findByUrl(url)
        return if (existing != null) {
            bookmarkDao.deleteByUrl(url)
            false
        } else {
            bookmarkDao.insert(
                BookmarkEntity(
                    url = url,
                    title = title.ifBlank { host.ifBlank { url } },
                    host = host
                )
            )
            true
        }
    }

    suspend fun addBookmark(url: String, title: String, host: String, folder: String = "General") {
        bookmarkDao.insert(
            BookmarkEntity(
                url = url,
                title = title.ifBlank { host.ifBlank { url } },
                host = host,
                folder = folder
            )
        )
    }

    suspend fun deleteBookmark(id: Long) = bookmarkDao.deleteById(id)

    suspend fun recordHistoryVisit(url: String, title: String, host: String) {
        if (url.isBlank() || url.startsWith("about:")) return
        historyDao.insert(
            HistoryEntity(
                url = url,
                title = title.ifBlank { host.ifBlank { url } },
                host = host
            )
        )
    }

    suspend fun deleteHistoryItem(id: Long) = historyDao.deleteById(id)

    suspend fun clearHistory() = historyDao.clearAll()

    suspend fun addShortcut(title: String, url: String, accentHex: Long) {
        shortcutDao.insert(ShortcutEntity(title = title, url = url, accentHex = accentHex))
    }

    suspend fun deleteShortcut(id: Long) = shortcutDao.deleteById(id)

    suspend fun recordDownload(download: DownloadEntity): Long = downloadDao.insert(download)

    suspend fun getAllDownloadsOnce(): List<DownloadEntity> = downloadDao.getAllOnce()

    suspend fun updateDownloadStatus(
        systemDownloadId: Long,
        status: String,
        totalBytes: Long,
        localUri: String?
    ) = downloadDao.updateStatusBySystemId(systemDownloadId, status, totalBytes, localUri)

    suspend fun deleteDownload(id: Long) = downloadDao.deleteById(id)

    suspend fun clearDownloads() = downloadDao.clearAll()

    suspend fun saveNormalTabsSnapshot(tabs: List<com.example.browser.BrowserTab>, activeTabId: String) =
        preferences.saveNormalTabsSnapshot(tabs, activeTabId)

    suspend fun loadSavedTabsSnapshot() = preferences.loadSavedTabsSnapshot()

    suspend fun setSearchEngine(engine: SearchEngine) = preferences.setSearchEngine(engine)
    suspend fun setThemeMode(mode: ThemeMode) = preferences.setThemeMode(mode)
    suspend fun setJavaScriptEnabled(enabled: Boolean) = preferences.setJavaScriptEnabled(enabled)
    suspend fun setBlockPopups(enabled: Boolean) = preferences.setBlockPopups(enabled)
    suspend fun setHttpsOnly(enabled: Boolean) = preferences.setHttpsOnly(enabled)
    suspend fun setDoNotTrack(enabled: Boolean) = preferences.setDoNotTrack(enabled)
    suspend fun setDefaultDesktopMode(enabled: Boolean) = preferences.setDefaultDesktopMode(enabled)
    suspend fun setAskLocationPermission(enabled: Boolean) = preferences.setAskLocationPermission(enabled)
    suspend fun setAskCameraMicPermission(enabled: Boolean) = preferences.setAskCameraMicPermission(enabled)
    suspend fun setBlockScreenshotsInIncognito(enabled: Boolean) = preferences.setBlockScreenshotsInIncognito(enabled)
    suspend fun setLockIncognitoWhenLeaving(enabled: Boolean) = preferences.setLockIncognitoWhenLeaving(enabled)

    suspend fun loadOrInitAdState(nowMs: Long = System.currentTimeMillis()) =
        preferences.loadOrInitAdState(nowMs)

    suspend fun saveInterstitialCounterState(pageOpenCount: Int, due: Boolean) =
        preferences.saveInterstitialCounterState(pageOpenCount, due)

    suspend fun markFirstSessionDone() =
        preferences.markFirstSessionDone()

    suspend fun recordInterstitialShown(nowMs: Long) =
        preferences.recordInterstitialShown(nowMs)

    suspend fun recordFullScreenAdShown(nowMs: Long, isAppOpen: Boolean) =
        preferences.recordFullScreenAdShown(nowMs, isAppOpen)

    val defaultBrowserPromptState: Flow<com.example.data.preferences.DefaultBrowserPromptState> =
        preferences.defaultBrowserPromptStateFlow

    suspend fun incrementAppLaunchCount(): Int =
        preferences.incrementAppLaunchCount()

    suspend fun markWebPageOpened() =
        preferences.markWebPageOpened()

    suspend fun recordDefaultBrowserPromptDismissed(nowMs: Long = System.currentTimeMillis()) =
        preferences.recordDefaultBrowserPromptDismissed(nowMs)

    suspend fun markDefaultBrowserPromptCompleted() =
        preferences.markDefaultBrowserPromptCompleted()

    val smartLinkStateStore: com.example.smartlink.SmartLinkStateStore
        get() = preferences

    val notificationPreferencesStore: com.example.notifications.NotificationPreferencesStore
        get() = preferences
}
