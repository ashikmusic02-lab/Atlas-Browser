package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.browser.BrowserTab
import com.example.notifications.NotificationPreferences
import com.example.notifications.NotificationPreferencesStore
import com.example.smartlink.SmartLinkStateStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.browserDataStore: DataStore<Preferences> by preferencesDataStore(name = "atlas_browser_prefs")

enum class SearchEngine(
    val displayName: String,
    val searchUrlTemplate: String,
    val homeUrl: String
) {
    GOOGLE("Google", "https://www.google.com/search?q=%s", "https://www.google.com"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s", "https://duckduckgo.com"),
    BING("Bing", "https://www.bing.com/search?q=%s", "https://www.bing.com"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s", "https://search.brave.com")
}

enum class ThemeMode(val displayName: String) {
    SYSTEM("System Default"),
    LIGHT("Light"),
    DARK("Dark")
}

data class BrowserSettings(
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val javaScriptEnabled: Boolean = true,
    val blockPopups: Boolean = true,
    val httpsOnly: Boolean = false,
    val doNotTrack: Boolean = true,
    val defaultDesktopMode: Boolean = false,
    val askLocationPermission: Boolean = true,
    val askCameraMicPermission: Boolean = true,
    val blockScreenshotsInIncognito: Boolean = true,
    val lockIncognitoWhenLeaving: Boolean = false
)

data class SavedTabsSnapshot(
    val tabs: List<BrowserTab>,
    val activeTabId: String?
)

data class PersistedAdState(
    val userPageOpenCount: Int = 0,
    val interstitialDue: Boolean = false,
    val sponsoredTapCount: Int = 0,
    val lastInterstitialShownAtMs: Long = 0L,
    val lastFullScreenAdAtMs: Long = 0L,
    val fullScreenTimestampsMs: List<Long> = emptyList(),
    val lastAppOpenAdAtMs: Long = 0L,
    val firstLaunchBaselineAtMs: Long = 0L,
    val firstSessionDone: Boolean = false
)

data class DefaultBrowserPromptState(
    val loaded: Boolean = false,
    val appLaunchCount: Int = 0,
    val hasOpenedWebPage: Boolean = false,
    val dismissCount: Int = 0,
    val lastPromptAtMs: Long = 0L,
    val completed: Boolean = false
)

class BrowserPreferences(private val context: Context) : SmartLinkStateStore, NotificationPreferencesStore {
    private object Keys {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val JAVASCRIPT_ENABLED = booleanPreferencesKey("javascript_enabled")
        val BLOCK_POPUPS = booleanPreferencesKey("block_popups")
        val HTTPS_ONLY = booleanPreferencesKey("https_only")
        val DO_NOT_TRACK = booleanPreferencesKey("do_not_track")
        val DEFAULT_DESKTOP_MODE = booleanPreferencesKey("default_desktop_mode")
        val ASK_LOCATION_PERMISSION = booleanPreferencesKey("ask_location_permission")
        val ASK_CAMERA_MIC_PERMISSION = booleanPreferencesKey("ask_camera_mic_permission")
        val BLOCK_SCREENSHOTS_IN_INCOGNITO = booleanPreferencesKey("block_screenshots_in_incognito")
        val LOCK_INCOGNITO_WHEN_LEAVING = booleanPreferencesKey("lock_incognito_when_leaving")
        val SAVED_TABS_JSON = stringPreferencesKey("saved_tabs_json")
        val SAVED_ACTIVE_TAB_ID = stringPreferencesKey("saved_active_tab_id")
        val INSTALL_REFERRER_COMPLETED = booleanPreferencesKey("install_referrer_completed")
        val INSTALL_REFERRER_ATTEMPTS = intPreferencesKey("install_referrer_attempts")
        val CONSUMED_DEFERRED_LINK_ID = stringPreferencesKey("consumed_deferred_link_id")
        val INSTALL_NONCE = stringPreferencesKey("install_nonce")
        val NOTIF_GENERAL_ENABLED = booleanPreferencesKey("notif_general_enabled")
        val NOTIF_DISCOVER_ENABLED = booleanPreferencesKey("notif_discover_enabled")
        val NOTIF_PROMOTIONS_ENABLED = booleanPreferencesKey("notif_promotions_enabled")
        val FCM_TOKEN_HASH = stringPreferencesKey("fcm_token_hash")
        val RECENT_NOTIFICATION_IDS = stringPreferencesKey("recent_notification_ids")
        val AD_USER_PAGE_OPEN_COUNT = intPreferencesKey("ad_user_page_open_count")
        val AD_INTERSTITIAL_DUE = booleanPreferencesKey("ad_interstitial_due")
        val AD_SPONSORED_TAP_COUNT = intPreferencesKey("ad_sponsored_tap_count")
        val AD_LAST_INTERSTITIAL_AT_MS = longPreferencesKey("ad_last_interstitial_at_ms")
        val AD_LAST_FULLSCREEN_AT_MS = longPreferencesKey("ad_last_fullscreen_at_ms")
        val AD_FULLSCREEN_TIMESTAMPS = stringPreferencesKey("ad_fullscreen_timestamps")
        val AD_LAST_APP_OPEN_AT_MS = longPreferencesKey("ad_last_app_open_at_ms")
        val AD_FIRST_LAUNCH_BASELINE_AT_MS = longPreferencesKey("ad_first_launch_baseline_at_ms")
        val AD_FIRST_SESSION_DONE = booleanPreferencesKey("ad_first_session_done")
        val DEFAULT_BROWSER_LAUNCH_COUNT = intPreferencesKey("default_browser_launch_count")
        val DEFAULT_BROWSER_OPENED_PAGE = booleanPreferencesKey("default_browser_opened_page")
        val DEFAULT_BROWSER_DISMISS_COUNT = intPreferencesKey("default_browser_dismiss_count")
        val DEFAULT_BROWSER_LAST_PROMPT_AT_MS = longPreferencesKey("default_browser_last_prompt_at_ms")
        val DEFAULT_BROWSER_PROMPT_COMPLETED = booleanPreferencesKey("default_browser_prompt_completed")
    }

    val settingsFlow: Flow<BrowserSettings> = context.browserDataStore.data.map { prefs ->
        BrowserSettings(
            searchEngine = prefs[Keys.SEARCH_ENGINE]?.let { name ->
                SearchEngine.entries.firstOrNull { it.name == name }
            } ?: SearchEngine.GOOGLE,
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                ThemeMode.entries.firstOrNull { it.name == name }
            } ?: ThemeMode.SYSTEM,
            javaScriptEnabled = prefs[Keys.JAVASCRIPT_ENABLED] ?: true,
            blockPopups = prefs[Keys.BLOCK_POPUPS] ?: true,
            httpsOnly = prefs[Keys.HTTPS_ONLY] ?: false,
            doNotTrack = prefs[Keys.DO_NOT_TRACK] ?: true,
            defaultDesktopMode = prefs[Keys.DEFAULT_DESKTOP_MODE] ?: false,
            askLocationPermission = prefs[Keys.ASK_LOCATION_PERMISSION] ?: true,
            askCameraMicPermission = prefs[Keys.ASK_CAMERA_MIC_PERMISSION] ?: true,
            blockScreenshotsInIncognito = prefs[Keys.BLOCK_SCREENSHOTS_IN_INCOGNITO] ?: true,
            lockIncognitoWhenLeaving = prefs[Keys.LOCK_INCOGNITO_WHEN_LEAVING] ?: false
        )
    }

    suspend fun saveNormalTabsSnapshot(tabs: List<BrowserTab>, activeTabId: String) {
        val normalTabs = tabs.filterNot { it.isIncognito }
        val jsonArray = JSONArray()
        normalTabs.forEach { tab ->
            jsonArray.put(
                JSONObject().apply {
                    put("id", tab.id)
                    put("title", tab.title)
                    put("url", tab.url)
                    put("isStartPage", tab.isStartPage)
                    put("isDesktopMode", tab.isDesktopMode)
                }
            )
        }
        val persistedActiveId = normalTabs.firstOrNull { it.id == activeTabId }?.id
            ?: normalTabs.lastOrNull()?.id.orEmpty()

        context.browserDataStore.edit { prefs ->
            prefs[Keys.SAVED_TABS_JSON] = jsonArray.toString()
            prefs[Keys.SAVED_ACTIVE_TAB_ID] = persistedActiveId
        }
    }

    suspend fun loadSavedTabsSnapshot(): SavedTabsSnapshot {
        val prefs = context.browserDataStore.data.first()
        val raw = prefs[Keys.SAVED_TABS_JSON].orEmpty()
        val activeId = prefs[Keys.SAVED_ACTIVE_TAB_ID]
        if (raw.isBlank()) return SavedTabsSnapshot(emptyList(), null)

        val restored = mutableListOf<BrowserTab>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val url = obj.optString("url", "")
                val isStart = obj.optBoolean("isStartPage", url.isBlank())
                restored.add(
                    BrowserTab(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        title = obj.optString("title", "Start Page"),
                        url = url,
                        isStartPage = isStart,
                        isIncognito = false,
                        isDesktopMode = obj.optBoolean("isDesktopMode", false),
                        isLoading = !isStart && url.isNotBlank()
                    )
                )
            }
        } catch (_: Exception) {
            return SavedTabsSnapshot(emptyList(), null)
        }
        return SavedTabsSnapshot(restored, activeId)
    }

    override suspend fun getOrCreateInstallNonce(): String {
        val existing = context.browserDataStore.data.first()[Keys.INSTALL_NONCE]
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString()
        context.browserDataStore.edit { prefs ->
            if (prefs[Keys.INSTALL_NONCE].isNullOrBlank()) {
                prefs[Keys.INSTALL_NONCE] = generated
            }
        }
        return context.browserDataStore.data.first()[Keys.INSTALL_NONCE] ?: generated
    }

    override suspend fun hasCompletedInstallReferrerCheck(): Boolean {
        return context.browserDataStore.data.first()[Keys.INSTALL_REFERRER_COMPLETED] ?: false
    }

    override suspend fun getInstallReferrerAttemptCount(): Int {
        return context.browserDataStore.data.first()[Keys.INSTALL_REFERRER_ATTEMPTS] ?: 0
    }

    override suspend fun incrementInstallReferrerAttempt(): Int {
        var next = 1
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.INSTALL_REFERRER_ATTEMPTS] ?: 0
            next = current + 1
            prefs[Keys.INSTALL_REFERRER_ATTEMPTS] = next
        }
        return next
    }

    override suspend fun markInstallReferrerCompleted(consumedLinkId: String?) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.INSTALL_REFERRER_COMPLETED] = true
            if (!consumedLinkId.isNullOrBlank()) {
                prefs[Keys.CONSUMED_DEFERRED_LINK_ID] = consumedLinkId
            }
        }
    }

    override suspend fun getConsumedDeferredLinkId(): String? {
        return context.browserDataStore.data.first()[Keys.CONSUMED_DEFERRED_LINK_ID]
    }

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.browserDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.browserDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setJavaScriptEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.JAVASCRIPT_ENABLED] = enabled }
    }

    suspend fun setBlockPopups(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BLOCK_POPUPS] = enabled }
    }

    suspend fun setHttpsOnly(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.HTTPS_ONLY] = enabled }
    }

    suspend fun setDoNotTrack(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.DO_NOT_TRACK] = enabled }
    }

    suspend fun setDefaultDesktopMode(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.DEFAULT_DESKTOP_MODE] = enabled }
    }

    suspend fun setAskLocationPermission(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.ASK_LOCATION_PERMISSION] = enabled }
    }

    suspend fun setAskCameraMicPermission(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.ASK_CAMERA_MIC_PERMISSION] = enabled }
    }

    suspend fun setBlockScreenshotsInIncognito(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BLOCK_SCREENSHOTS_IN_INCOGNITO] = enabled }
    }

    suspend fun setLockIncognitoWhenLeaving(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.LOCK_INCOGNITO_WHEN_LEAVING] = enabled }
    }

    override val notificationPreferencesFlow: Flow<NotificationPreferences> =
        context.browserDataStore.data.map { prefs ->
            NotificationPreferences(
                generalEnabled = prefs[Keys.NOTIF_GENERAL_ENABLED] ?: true,
                discoverEnabled = prefs[Keys.NOTIF_DISCOVER_ENABLED] ?: true,
                promotionsEnabled = prefs[Keys.NOTIF_PROMOTIONS_ENABLED] ?: false
            )
        }

    override suspend fun getNotificationPreferencesOnce(): NotificationPreferences {
        return notificationPreferencesFlow.first()
    }

    override suspend fun setGeneralNotificationsEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.NOTIF_GENERAL_ENABLED] = enabled }
    }

    override suspend fun setDiscoverNotificationsEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.NOTIF_DISCOVER_ENABLED] = enabled }
    }

    override suspend fun setPromotionalNotificationsEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.NOTIF_PROMOTIONS_ENABLED] = enabled }
    }

    override suspend fun getLastSyncedFcmTokenHash(): String? {
        return context.browserDataStore.data.first()[Keys.FCM_TOKEN_HASH]
    }

    override suspend fun setLastSyncedFcmTokenHash(tokenHash: String) {
        context.browserDataStore.edit { it[Keys.FCM_TOKEN_HASH] = tokenHash }
    }

    override suspend fun getRecentNotificationIds(): Set<String> {
        val raw = context.browserDataStore.data.first()[Keys.RECENT_NOTIFICATION_IDS].orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.split('|').filter { it.isNotBlank() }.toSet()
    }

    override suspend fun markNotificationIdSeen(notificationId: String) {
        val clean = notificationId.trim()
        if (clean.isEmpty()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_NOTIFICATION_IDS]
                .orEmpty()
                .split('|')
                .filter { it.isNotBlank() && it != clean }
                .toMutableList()
            current.add(clean)
            val bounded = if (current.size > 40) current.takeLast(40) else current
            prefs[Keys.RECENT_NOTIFICATION_IDS] = bounded.joinToString("|")
        }
    }

    suspend fun loadOrInitAdState(nowMs: Long = System.currentTimeMillis()): PersistedAdState {
        val current = context.browserDataStore.data.first()
        var baseline = current[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] ?: 0L
        if (baseline <= 0L) {
            baseline = nowMs
            context.browserDataStore.edit { prefs ->
                if ((prefs[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] ?: 0L) <= 0L) {
                    prefs[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] = baseline
                }
            }
        }
        val rawTimestamps = current[Keys.AD_FULLSCREEN_TIMESTAMPS].orEmpty()
        val parsedTimestamps = rawTimestamps
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > nowMs - 3_600_000L && it <= nowMs }

        val lastInterstitial = current[Keys.AD_LAST_INTERSTITIAL_AT_MS] ?: 0L
        return PersistedAdState(
            userPageOpenCount = current[Keys.AD_USER_PAGE_OPEN_COUNT] ?: 0,
            interstitialDue = current[Keys.AD_INTERSTITIAL_DUE] ?: false,
            sponsoredTapCount = current[Keys.AD_SPONSORED_TAP_COUNT] ?: 0,
            lastInterstitialShownAtMs = lastInterstitial,
            lastFullScreenAdAtMs = current[Keys.AD_LAST_FULLSCREEN_AT_MS] ?: 0L,
            fullScreenTimestampsMs = parsedTimestamps,
            lastAppOpenAdAtMs = current[Keys.AD_LAST_APP_OPEN_AT_MS] ?: 0L,
            firstLaunchBaselineAtMs = baseline,
            firstSessionDone = current[Keys.AD_FIRST_SESSION_DONE] ?: false
        )
    }

    suspend fun saveInterstitialCounterState(pageOpenCount: Int, due: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.AD_USER_PAGE_OPEN_COUNT] = pageOpenCount.coerceAtLeast(0)
            prefs[Keys.AD_INTERSTITIAL_DUE] = due
        }
    }

    suspend fun markFirstSessionDone() {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.AD_FIRST_SESSION_DONE] = true
        }
    }

    suspend fun recordInterstitialShown(nowMs: Long): PersistedAdState {
        var updatedState = PersistedAdState()
        context.browserDataStore.edit { prefs ->
            val existing = prefs[Keys.AD_FULLSCREEN_TIMESTAMPS]
                .orEmpty()
                .split(',')
                .mapNotNull { it.trim().toLongOrNull() }
                .filter { it > nowMs - 3_600_000L && it <= nowMs }
                .toMutableList()
            existing.add(nowMs)
            val bounded = if (existing.size > 20) existing.takeLast(20) else existing
            prefs[Keys.AD_USER_PAGE_OPEN_COUNT] = 0
            prefs[Keys.AD_INTERSTITIAL_DUE] = false
            prefs[Keys.AD_LAST_INTERSTITIAL_AT_MS] = nowMs
            prefs[Keys.AD_LAST_FULLSCREEN_AT_MS] = nowMs
            prefs[Keys.AD_FULLSCREEN_TIMESTAMPS] = bounded.joinToString(",")
            val baseline = prefs[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] ?: nowMs
            if ((prefs[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] ?: 0L) <= 0L) {
                prefs[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] = baseline
            }
            updatedState = PersistedAdState(
                userPageOpenCount = 0,
                interstitialDue = false,
                sponsoredTapCount = prefs[Keys.AD_SPONSORED_TAP_COUNT] ?: 0,
                lastInterstitialShownAtMs = nowMs,
                lastFullScreenAdAtMs = nowMs,
                fullScreenTimestampsMs = bounded,
                lastAppOpenAdAtMs = prefs[Keys.AD_LAST_APP_OPEN_AT_MS] ?: 0L,
                firstLaunchBaselineAtMs = baseline,
                firstSessionDone = prefs[Keys.AD_FIRST_SESSION_DONE] ?: false
            )
        }
        return updatedState
    }

    suspend fun recordFullScreenAdShown(nowMs: Long, isAppOpen: Boolean): PersistedAdState {
        var updatedState = PersistedAdState()
        context.browserDataStore.edit { prefs ->
            val existing = prefs[Keys.AD_FULLSCREEN_TIMESTAMPS]
                .orEmpty()
                .split(',')
                .mapNotNull { it.trim().toLongOrNull() }
                .filter { it > nowMs - 3_600_000L && it <= nowMs }
                .toMutableList()
            existing.add(nowMs)
            val bounded = if (existing.size > 20) existing.takeLast(20) else existing
            prefs[Keys.AD_LAST_FULLSCREEN_AT_MS] = nowMs
            prefs[Keys.AD_FULLSCREEN_TIMESTAMPS] = bounded.joinToString(",")
            if (isAppOpen) {
                prefs[Keys.AD_LAST_APP_OPEN_AT_MS] = nowMs
            }
            val baseline = prefs[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] ?: nowMs
            if ((prefs[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] ?: 0L) <= 0L) {
                prefs[Keys.AD_FIRST_LAUNCH_BASELINE_AT_MS] = baseline
            }
            updatedState = PersistedAdState(
                userPageOpenCount = prefs[Keys.AD_USER_PAGE_OPEN_COUNT] ?: 0,
                interstitialDue = prefs[Keys.AD_INTERSTITIAL_DUE] ?: false,
                sponsoredTapCount = prefs[Keys.AD_SPONSORED_TAP_COUNT] ?: 0,
                lastInterstitialShownAtMs = prefs[Keys.AD_LAST_INTERSTITIAL_AT_MS] ?: 0L,
                lastFullScreenAdAtMs = nowMs,
                fullScreenTimestampsMs = bounded,
                lastAppOpenAdAtMs = if (isAppOpen) nowMs else (prefs[Keys.AD_LAST_APP_OPEN_AT_MS] ?: 0L),
                firstLaunchBaselineAtMs = baseline,
                firstSessionDone = prefs[Keys.AD_FIRST_SESSION_DONE] ?: false
            )
        }
        return updatedState
    }

    val defaultBrowserPromptStateFlow: Flow<DefaultBrowserPromptState> =
        context.browserDataStore.data.map { prefs ->
            DefaultBrowserPromptState(
                loaded = true,
                appLaunchCount = prefs[Keys.DEFAULT_BROWSER_LAUNCH_COUNT] ?: 0,
                hasOpenedWebPage = prefs[Keys.DEFAULT_BROWSER_OPENED_PAGE] ?: false,
                dismissCount = prefs[Keys.DEFAULT_BROWSER_DISMISS_COUNT] ?: 0,
                lastPromptAtMs = prefs[Keys.DEFAULT_BROWSER_LAST_PROMPT_AT_MS] ?: 0L,
                completed = prefs[Keys.DEFAULT_BROWSER_PROMPT_COMPLETED] ?: false
            )
        }

    suspend fun incrementAppLaunchCount(): Int {
        var next = 1
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.DEFAULT_BROWSER_LAUNCH_COUNT] ?: 0
            next = current + 1
            prefs[Keys.DEFAULT_BROWSER_LAUNCH_COUNT] = next
        }
        return next
    }

    suspend fun markWebPageOpened() {
        val alreadyMarked = context.browserDataStore.data.first()[Keys.DEFAULT_BROWSER_OPENED_PAGE] ?: false
        if (alreadyMarked) return
        context.browserDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_BROWSER_OPENED_PAGE] = true
        }
    }

    suspend fun recordDefaultBrowserPromptDismissed(nowMs: Long = System.currentTimeMillis()) {
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.DEFAULT_BROWSER_DISMISS_COUNT] ?: 0
            prefs[Keys.DEFAULT_BROWSER_DISMISS_COUNT] = current + 1
            prefs[Keys.DEFAULT_BROWSER_LAST_PROMPT_AT_MS] = nowMs
        }
    }

    suspend fun markDefaultBrowserPromptCompleted() {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_BROWSER_PROMPT_COMPLETED] = true
        }
    }
}
