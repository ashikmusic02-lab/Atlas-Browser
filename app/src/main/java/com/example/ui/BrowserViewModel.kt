package com.example.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.SplashTiming
import com.example.ads.AdMobManager
import com.example.ads.AdPolicyEngine
import com.example.ads.AppOpenBridge
import com.example.ads.AppOpenTimingState
import com.example.browser.BrowserDestination
import com.example.browser.BrowserTab
import com.example.browser.DefaultBrowserHelper
import com.example.browser.DisplayShortcut
import com.example.browser.DownloadPrompt
import com.example.browser.FileChooserRequest
import com.example.browser.FindInPageState
import com.example.browser.IncognitoLockState
import com.example.browser.MediaPermissionDecision
import com.example.browser.MediaPermissionMemory
import com.example.browser.OmniboxSuggestion
import com.example.browser.UrlClassifier
import com.example.browser.WebPermissionPrompt
import com.example.browser.WebViewCallbacks
import com.example.browser.WebViewPool
import com.example.data.auth.AuthCancelledException
import com.example.data.auth.AuthRepository
import com.example.data.auth.AuthUiState
import com.example.data.auth.BrowserUser
import com.example.data.auth.FirebaseAuthRepository
import com.example.data.local.BookmarkEntity
import com.example.data.local.BrowserDatabase
import com.example.data.local.DownloadEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.ShortcutEntity
import com.example.data.preferences.BrowserPreferences
import com.example.data.preferences.BrowserSettings
import com.example.data.preferences.DefaultBrowserPromptState
import com.example.data.preferences.PersistedAdState
import com.example.data.preferences.SavedTabsSnapshot
import com.example.data.preferences.SearchEngine
import com.example.data.preferences.ThemeMode
import com.example.data.remote.AdminSyncPolicy
import com.example.data.remote.DeviceCountryResolver
import com.example.data.remote.FirestoreDiscoverContentSource
import com.example.data.remote.FirestoreRemoteConfigRepository
import com.example.data.remote.FirestoreShortcutRepository
import com.example.data.remote.FirestoreUserProfileRepository
import com.example.data.remote.RemoteAppConfig
import com.example.data.remote.RemoteConfigRepository
import com.example.data.remote.RemoteShortcutModel
import com.example.data.remote.RemoteShortcutRepository
import com.example.data.remote.UserProfileRemote
import com.example.data.remote.UserProfileRepository
import com.example.data.repository.BrowserRepository
import com.example.data.repository.ContinueWhereYouLeftEntry
import com.example.data.repository.ContinueWhereYouLeftStore
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.DiscoverItem
import com.example.data.repository.DiscoverRepository
import com.example.data.repository.DiscoverUiState
import com.example.firebase.BrowserAnalyticsTracker
import com.example.firebase.FirebaseAvailability
import com.example.firebase.FirebaseClientProvider
import com.example.firebase.FirebaseFunctionsGateway
import com.example.notifications.FirebaseMessagingGateway
import com.example.notifications.FirebaseNotificationBackendGateway
import com.example.notifications.ForegroundNotificationBus
import com.example.notifications.IncomingNotificationPayload
import com.example.notifications.NotificationChannelManager
import com.example.notifications.NotificationPayloadParser
import com.example.notifications.NotificationPermissionState
import com.example.notifications.NotificationPreferences
import com.example.notifications.NotificationRepository
import com.example.notifications.NotificationTapTarget
import com.example.smartlink.FirebaseSmartLinkRepository
import com.example.smartlink.InstallReferrerSource
import com.example.smartlink.PlayInstallReferrerSource
import com.example.smartlink.SmartLinkAction
import com.example.smartlink.SmartLinkCoordinator
import com.example.smartlink.SmartLinkNotice
import com.example.smartlink.SmartLinkResolver
import com.example.ui.screens.DeviceAuthSupport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(FlowPreview::class)
class BrowserViewModel(
    application: Application,
    private val repository: BrowserRepository,
    private val discoverRepository: DiscoverRepository,
    private val firebaseProvider: FirebaseClientProvider,
    private val authRepository: AuthRepository,
    private val userProfileRepository: UserProfileRepository,
    private val remoteShortcutRepository: RemoteShortcutRepository,
    private val remoteConfigRepository: RemoteConfigRepository,
    private val analyticsTracker: BrowserAnalyticsTracker,
    private val notificationRepository: NotificationRepository,
    smartLinkResolver: SmartLinkResolver,
    installReferrerSource: InstallReferrerSource
) : AndroidViewModel(application), WebViewCallbacks {

    val webViewPool = WebViewPool(application.applicationContext)

    private val _isIncognitoMultiProfileSupported = MutableStateFlow(true)
    val isIncognitoMultiProfileSupported: StateFlow<Boolean> = _isIncognitoMultiProfileSupported.asStateFlow()

    private val incognitoLockState = IncognitoLockState()
    private val mediaPermissionMemory = MediaPermissionMemory()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val initialTab = BrowserTab(title = "Start Page", isStartPage = true)

    private val _tabs = MutableStateFlow(listOf(initialTab))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(initialTab.id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    val activeTab: StateFlow<BrowserTab> = combine(_tabs, _activeTabId) { tabList, id ->
        tabList.firstOrNull { it.id == id } ?: tabList.first()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, initialTab)

    private val _destination = MutableStateFlow(BrowserDestination.HOME)
    val destination: StateFlow<BrowserDestination> = _destination.asStateFlow()

    private val _showTabSwitcher = MutableStateFlow(false)
    val showTabSwitcher: StateFlow<Boolean> = _showTabSwitcher.asStateFlow()

    private val _tabSwitcherShowingIncognito = MutableStateFlow(false)
    val tabSwitcherShowingIncognito: StateFlow<Boolean> = _tabSwitcherShowingIncognito.asStateFlow()

    private val _isIncognitoLocked = MutableStateFlow(false)
    val isIncognitoLocked: StateFlow<Boolean> = _isIncognitoLocked.asStateFlow()

    private val _attemptingOpenIncognito = MutableStateFlow(false)
    private var pendingIncognitoLaunchAfterUnlock: Pair<String?, String?>? = null

    private val _tabPreviews = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val tabPreviews: StateFlow<Map<String, Bitmap>> = _tabPreviews.asStateFlow()

    private val _showHistorySheet = MutableStateFlow(false)
    val showHistorySheet: StateFlow<Boolean> = _showHistorySheet.asStateFlow()

    private val _findInPage = MutableStateFlow(FindInPageState())
    val findInPage: StateFlow<FindInPageState> = _findInPage.asStateFlow()

    private val _pendingDownloadPrompt = MutableStateFlow<DownloadPrompt?>(null)
    val pendingDownloadPrompt: StateFlow<DownloadPrompt?> = _pendingDownloadPrompt.asStateFlow()

    private val _pendingPermissionPrompt = MutableStateFlow<WebPermissionPrompt?>(null)
    val pendingPermissionPrompt: StateFlow<WebPermissionPrompt?> = _pendingPermissionPrompt.asStateFlow()

    private val _pendingFileChooser = MutableStateFlow<FileChooserRequest?>(null)
    val pendingFileChooser: StateFlow<FileChooserRequest?> = _pendingFileChooser.asStateFlow()

    private val _smartLinkNotice = MutableStateFlow<SmartLinkNotice?>(null)
    val smartLinkNotice: StateFlow<SmartLinkNotice?> = _smartLinkNotice.asStateFlow()

    private val _isResolvingSmartLink = MutableStateFlow(false)
    val isResolvingSmartLink: StateFlow<Boolean> = _isResolvingSmartLink.asStateFlow()

    private val _isAppReadyForSplash = MutableStateFlow(false)
    val isAppReadyForSplash: StateFlow<Boolean> = _isAppReadyForSplash.asStateFlow()

    private val _showColdStartSplash = MutableStateFlow(true)
    val showColdStartSplash: StateFlow<Boolean> = _showColdStartSplash.asStateFlow()

    private val _skipSplashMinHoldForExternalLink = MutableStateFlow(false)
    val skipSplashMinHoldForExternalLink: StateFlow<Boolean> = _skipSplashMinHoldForExternalLink.asStateFlow()

    private val _isDefaultBrowser = MutableStateFlow(false)
    val isDefaultBrowser: StateFlow<Boolean> = _isDefaultBrowser.asStateFlow()

    private val _optimisticDefaultBrowserPromptState = MutableStateFlow<DefaultBrowserPromptState?>(null)
    val defaultBrowserPromptState: StateFlow<DefaultBrowserPromptState> = combine(
        repository.defaultBrowserPromptState,
        _optimisticDefaultBrowserPromptState
    ) { persisted, optimistic ->
        if (!persisted.loaded || optimistic == null) {
            persisted
        } else {
            persisted.copy(
                dismissCount = maxOf(persisted.dismissCount, optimistic.dismissCount),
                lastPromptAtMs = maxOf(persisted.lastPromptAtMs, optimistic.lastPromptAtMs),
                completed = persisted.completed || optimistic.completed
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DefaultBrowserPromptState())

    private val _isRequestingDefaultBrowserFromPrompt = MutableStateFlow(false)
    val isRequestingDefaultBrowserFromPrompt: StateFlow<Boolean> =
        _isRequestingDefaultBrowserFromPrompt.asStateFlow()

    fun dismissColdStartSplash() {
        if (!_showColdStartSplash.value) return
        SplashTiming.log("splash dismissed")
        // Defer Chromium WebView feature detection and leftover incognito profile cleanup
        // until the cold-start splash finishes and right before WebViewViewport can mount.
        _isIncognitoMultiProfileSupported.value = webViewPool.isMultiProfileSupported()
        webViewPool.cleanupLeftoverIncognitoProfile()
        _showColdStartSplash.value = false
    }

    fun markLaunchedWithExternalHttpIntent() {
        _skipSplashMinHoldForExternalLink.value = true
    }

    fun refreshDefaultBrowserStatus(): Boolean {
        val current = DefaultBrowserHelper.isDefaultBrowser(getApplication<Application>().applicationContext)
        _isDefaultBrowser.value = current
        return current
    }

    fun refreshDefaultBrowserStatusAsync() {
        viewModelScope.launch(Dispatchers.IO) {
            val current = DefaultBrowserHelper.isDefaultBrowser(getApplication<Application>().applicationContext)
            withContext(Dispatchers.Main) {
                _isDefaultBrowser.value = current
            }
        }
    }

    fun beginDefaultBrowserPromptRequest() {
        _isRequestingDefaultBrowserFromPrompt.value = true
    }

    fun onDefaultBrowserPromptDismissed() {
        val nowMs = System.currentTimeMillis()
        val base = _optimisticDefaultBrowserPromptState.value ?: defaultBrowserPromptState.value
        _optimisticDefaultBrowserPromptState.value = base.copy(
            dismissCount = base.dismissCount + 1,
            lastPromptAtMs = nowMs
        )
        viewModelScope.launch(Dispatchers.IO) {
            repository.recordDefaultBrowserPromptDismissed(nowMs)
        }
    }

    fun onDefaultBrowserRequestResult(fromPromptSheet: Boolean, resultCode: Int) {
        val isDefaultNow = refreshDefaultBrowserStatus()
        if (resultCode == Activity.RESULT_OK || isDefaultNow) {
            val base = _optimisticDefaultBrowserPromptState.value ?: defaultBrowserPromptState.value
            _optimisticDefaultBrowserPromptState.value = base.copy(completed = true)
            viewModelScope.launch(Dispatchers.IO) {
                repository.markDefaultBrowserPromptCompleted()
            }
            emitSnackbar("Ujan is now your default browser")
        } else if (fromPromptSheet) {
            onDefaultBrowserPromptDismissed()
        }
        if (fromPromptSheet) {
            _isRequestingDefaultBrowserFromPrompt.value = false
        }
    }

    private fun recordWebPageOpenedIfValid(url: String) {
        if (!UrlClassifier.isValidExternalHttpUrl(url)) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.markWebPageOpened()
        }
    }

    val notificationPreferences: StateFlow<NotificationPreferences> =
        notificationRepository.notificationPreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, NotificationPreferences())

    private val _notificationPermissionState = MutableStateFlow(NotificationPermissionState())
    val notificationPermissionState: StateFlow<NotificationPermissionState> =
        _notificationPermissionState.asStateFlow()

    private val _foregroundNotification = MutableStateFlow<IncomingNotificationPayload?>(null)
    val foregroundNotification: StateFlow<IncomingNotificationPayload?> =
        _foregroundNotification.asStateFlow()

    private val _omniboxDraft = MutableStateFlow("")
    private val _omniboxFocused = MutableStateFlow(false)

    private val _selectedDiscoverCategory = MutableStateFlow(DiscoverCategory.ALL)
    val selectedDiscoverCategory: StateFlow<DiscoverCategory> = _selectedDiscoverCategory.asStateFlow()

    private val _discoverSearchQuery = MutableStateFlow("")
    val discoverSearchQuery: StateFlow<String> = _discoverSearchQuery.asStateFlow()

    private val _discoverUiState = MutableStateFlow<DiscoverUiState>(DiscoverUiState.Loading)
    val discoverUiState: StateFlow<DiscoverUiState> = _discoverUiState.asStateFlow()

    private val _isDiscoverRefreshing = MutableStateFlow(false)
    val isDiscoverRefreshing: StateFlow<Boolean> = _isDiscoverRefreshing.asStateFlow()

    private val _selectedDiscoverDetailItem = MutableStateFlow<DiscoverItem?>(null)
    val selectedDiscoverDetailItem: StateFlow<DiscoverItem?> = _selectedDiscoverDetailItem.asStateFlow()

    private val continueWhereYouLeftStore = ContinueWhereYouLeftStore(application.cacheDir)

    private val _continueWhereYouLeft = MutableStateFlow<List<ContinueWhereYouLeftEntry>>(emptyList())
    val continueWhereYouLeft: StateFlow<List<ContinueWhereYouLeftEntry>> = _continueWhereYouLeft.asStateFlow()

    fun continueWhereYouLeftFile(entry: ContinueWhereYouLeftEntry) =
        continueWhereYouLeftStore.getScreenshotFile(entry)

    data class FullscreenWebViewState(
        val view: View,
        val callback: WebChromeClient.CustomViewCallback
    )

    private val _fullscreenWebView = MutableStateFlow<FullscreenWebViewState?>(null)
    val fullscreenWebView: StateFlow<FullscreenWebViewState?> = _fullscreenWebView.asStateFlow()

    private val _remoteAppConfig = MutableStateFlow(RemoteAppConfig())
    val remoteAppConfig: StateFlow<RemoteAppConfig> = _remoteAppConfig.asStateFlow()

    val aiModeUrl: StateFlow<String?> = _remoteAppConfig
        .combine(_remoteAppConfig) { config, _ -> AdminSyncPolicy.resolveAiModeUrl(config) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AdminSyncPolicy.resolveAiModeUrl(RemoteAppConfig()))

    private val _isRemoteConfigVerified = MutableStateFlow(false)
    val isRemoteConfigVerified: StateFlow<Boolean> = _isRemoteConfigVerified.asStateFlow()

    val effectiveAdConfig: StateFlow<RemoteAppConfig> = combine(
        _isRemoteConfigVerified,
        _remoteAppConfig
    ) { verified, config ->
        AdPolicyEngine.resolveEffectiveAdConfig(verified, config)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AdPolicyEngine.resolveEffectiveAdConfig(false, RemoteAppConfig())
    )

    private val _dismissedAnnouncement = MutableStateFlow<String?>(null)
    val activeAnnouncementBanner: StateFlow<String?> = combine(
        _remoteAppConfig,
        _dismissedAnnouncement
    ) { config, dismissed ->
        AdminSyncPolicy.resolveActiveAnnouncement(config, dismissed)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val discoverItems: StateFlow<List<DiscoverItem>> = combine(
        _discoverUiState,
        _selectedDiscoverCategory,
        _discoverSearchQuery
    ) { state, category, query ->
        when (state) {
            is DiscoverUiState.Success -> discoverRepository.filterItems(
                items = state.allItems,
                selectedCategory = category,
                searchQuery = query
            )
            else -> emptyList()
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val discoverPreviewItems: StateFlow<List<DiscoverItem>> = combine(
        _discoverUiState,
        _remoteAppConfig
    ) { state, config ->
        AdminSyncPolicy.resolveDiscoverPreview(state, config)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val settings: StateFlow<BrowserSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, BrowserSettings())

    private data class IncognitoVisibilitySnapshot(
        val destination: BrowserDestination,
        val activeTabIsIncognito: Boolean,
        val tabSwitcherVisible: Boolean,
        val tabSwitcherShowingIncognito: Boolean
    )

    private val incognitoVisibilitySnapshot: StateFlow<IncognitoVisibilitySnapshot> = combine(
        _destination,
        activeTab,
        _showTabSwitcher,
        _tabSwitcherShowingIncognito
    ) { dest, tab, switcherVisible, switcherIncog ->
        IncognitoVisibilitySnapshot(
            destination = dest,
            activeTabIsIncognito = tab.isIncognito,
            tabSwitcherVisible = switcherVisible,
            tabSwitcherShowingIncognito = switcherIncog
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        IncognitoVisibilitySnapshot(BrowserDestination.HOME, false, false, false)
    )

    val showIncognitoLockOverlay: StateFlow<Boolean> = combine(
        settings,
        _tabs,
        incognitoVisibilitySnapshot,
        _isIncognitoLocked,
        _attemptingOpenIncognito
    ) { currentSettings, tabList, vis, locked, attemptingOpen ->
        locked && incognitoLockState.shouldShowLockOverlay(
            lockEnabled = currentSettings.lockIncognitoWhenLeaving,
            hasIncognitoTabs = tabList.any { it.isIncognito },
            destinationIsHome = vis.destination == BrowserDestination.HOME,
            activeTabIsIncognito = vis.activeTabIsIncognito,
            tabSwitcherVisible = vis.tabSwitcherVisible,
            tabSwitcherShowingIncognito = vis.tabSwitcherShowingIncognito,
            attemptingOpenIncognito = attemptingOpen
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = repository.recentHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentSites: StateFlow<List<HistoryEntity>> = repository.distinctRecentSites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = repository.downloads
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val shortcuts: StateFlow<List<ShortcutEntity>> = repository.shortcuts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val firebaseAvailability: FirebaseAvailability
        get() = firebaseProvider.availability

    private val _remoteShortcuts = MutableStateFlow<List<RemoteShortcutModel>>(emptyList())

    val displayShortcuts: StateFlow<List<DisplayShortcut>> = combine(
        shortcuts,
        _remoteShortcuts,
        _remoteAppConfig
    ) { localList, remoteList, config ->
        AdminSyncPolicy.resolveDisplayShortcuts(localList, remoteList, config)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _authUiState = MutableStateFlow<AuthUiState>(AuthUiState.SignedOut)
    val authUiState: StateFlow<AuthUiState> = _authUiState.asStateFlow()

    private val _cachedProfile = MutableStateFlow<UserProfileRemote?>(null)

    val isActiveUrlBookmarked: StateFlow<Boolean> = combine(activeTab, bookmarks) { tab, list ->
        !tab.isStartPage && tab.url.isNotBlank() && list.any { it.url == tab.url }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val omniboxSuggestions: StateFlow<List<OmniboxSuggestion>> = combine(
        _omniboxDraft,
        _omniboxFocused,
        bookmarks,
        history
    ) { query, focused, bmList, histList ->
        if (!focused || query.isBlank()) {
            emptyList()
        } else {
            val q = query.trim().lowercase()
            val bmMatches = bmList
                .filter { it.title.lowercase().contains(q) || it.url.lowercase().contains(q) }
                .take(3)
                .map { OmniboxSuggestion(it.title, it.url, isBookmark = true) }
            val seenUrls = bmMatches.map { it.url }.toMutableSet()
            val histMatches = histList
                .filter {
                    (it.title.lowercase().contains(q) || it.url.lowercase().contains(q)) &&
                        seenUrls.add(it.url)
                }
                .take(4)
                .map { OmniboxSuggestion(it.title, it.url, isBookmark = false) }
            bmMatches + histMatches
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val smartLinkCoordinator = SmartLinkCoordinator(
        smartLinkResolver = smartLinkResolver,
        installReferrerSource = installReferrerSource,
        stateStore = repository.smartLinkStateStore,
        configuredSmartLinkDomain = { BuildConfig.SMART_LINK_DOMAIN },
        firebaseProjectId = { firebaseProvider.availability.projectId }
    )

    private val lastRecordedHistoryByTab = mutableMapOf<String, String>()
    private val pendingUserPageLoadTabIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val backNavigatingTabIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile
    private var pendingPostFirstLaunchSmartLinkAd = false
    @Volatile
    private var persistedAdState = PersistedAdState()
    private val pendingExternalLaunchUrls = mutableListOf<String>()
    private val pendingNotificationTapData = mutableListOf<Map<String, String>>()
    private val consumedNotificationTapKeys = java.util.Collections.synchronizedSet(linkedSetOf<String>())
    private var sessionRestored = false

    private fun canLockIncognitoWithDeviceAuth(): Boolean {
        return DeviceAuthSupport.canAuthenticateWithDeviceLock(
            getApplication<Application>().applicationContext
        )
    }

    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            val activityChangingConfig =
                AdMobManager.currentResumedActivity()?.isChangingConfigurations == true
            val lockEnabledWithDeviceAuth =
                settings.value.lockIncognitoWhenLeaving && canLockIncognitoWithDeviceAuth()
            val lockedNow = incognitoLockState.onAppBackgrounded(
                lockEnabled = lockEnabledWithDeviceAuth,
                hasIncognitoTabs = _tabs.value.any { it.isIncognito },
                isChangingConfigurations = activityChangingConfig
            )
            _isIncognitoLocked.value = lockedNow
            if (lockedNow) {
                webViewPool.pauseIncognitoWebViews()
            }
        }

        override fun onStart(owner: LifecycleOwner) {
            val lockEnabledWithDeviceAuth =
                settings.value.lockIncognitoWhenLeaving && canLockIncognitoWithDeviceAuth()
            incognitoLockState.onAppForegrounded(
                lockEnabled = lockEnabledWithDeviceAuth,
                hasIncognitoTabs = _tabs.value.any { it.isIncognito }
            )
            _isIncognitoLocked.value = incognitoLockState.isLocked
            if (!incognitoLockState.isLocked) {
                _attemptingOpenIncognito.value = false
                pendingIncognitoLaunchAfterUnlock = null
            }
        }
    }

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)

        AdMobManager.setAppOpenBridge(object : AppOpenBridge {
            override suspend fun readAppOpenTiming(): AppOpenTimingState {
                val state = if (persistedAdState.firstLaunchBaselineAtMs > 0L) {
                    persistedAdState
                } else {
                    repository.loadOrInitAdState().also { persistedAdState = it }
                }
                return AppOpenTimingState(
                    lastAppOpenAdAtMs = state.lastAppOpenAdAtMs,
                    firstLaunchBaselineAtMs = state.firstLaunchBaselineAtMs
                )
            }

            override suspend fun onAppOpenAdDisplayed(nowMs: Long) {
                persistedAdState = repository.recordFullScreenAdShown(nowMs, isAppOpen = true)
            }
        })

        viewModelScope.launch(Dispatchers.IO) {
            val appContext = getApplication<Application>().applicationContext
            var skipDeferredSmartLink = false
            try {
                // Phase 1: Local-only startup work on Dispatchers.IO (DB, DataStore, files, local IPC)
                repository.incrementAppLaunchCount()
                val loadedAdState = repository.loadOrInitAdState()
                repository.seedDefaultShortcutsIfEmpty()
                val loadedContinue = continueWhereYouLeftStore.loadEntries()
                repository.settings.first()
                val savedSnapshot = repository.loadSavedTabsSnapshot()
                runCatching { refreshDownloadStatusesInternal() }
                val defaultBrowserStatus = DefaultBrowserHelper.isDefaultBrowser(appContext)
                val notifPermState = NotificationChannelManager.readPermissionState(appContext)

                withContext(Dispatchers.Main) {
                    persistedAdState = loadedAdState
                    _continueWhereYouLeft.value = loadedContinue
                    _isDefaultBrowser.value = defaultBrowserStatus
                    _notificationPermissionState.value = notifPermState
                    skipDeferredSmartLink = applySavedTabsSnapshotOnMain(savedSnapshot)
                    markAppReadyForSplash()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("UjanSplash", "Local startup failed cleanly: ${e.message}")
            } finally {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    markAppReadyForSplash()
                }
            }

            // Phase 2: Network, Firebase, and heavy deferred work AFTER isAppReadyForSplash = true
            val isFirebaseConfigured = firebaseProvider.availability.isConfigured
            withContext(Dispatchers.Main) {
                if (!isFirebaseConfigured) {
                    _authUiState.value = AuthUiState.FirebaseNotConfigured(
                        firebaseProvider.availability.statusMessage
                    )
                    AdMobManager.syncRemoteConfig(
                        context = appContext,
                        isRemoteVerified = false,
                        config = RemoteAppConfig()
                    )
                }
            }

            launch {
                withTimeoutOrNull(10_000L) {
                    loadRemoteAppConfigInternal()
                }
            }
            launch {
                withTimeoutOrNull(10_000L) {
                    loadDiscoverFeedInternal(forceRefresh = false)
                }
            }
            launch {
                withTimeoutOrNull(10_000L) {
                    loadRemoteShortcutsInternal()
                }
            }
            launch {
                withTimeoutOrNull(10_000L) {
                    checkDeferredSmartLinkIfFirstLaunch(
                        skipNavigationDueToDirectIntent = skipDeferredSmartLink
                    )
                }
            }
            launch {
                if (isFirebaseConfigured) {
                    startRemoteSyncObservers()
                    authRepository.initializeObserver()
                    launch {
                        authRepository.currentUser.collect { user ->
                            syncAuthUserState(user)
                        }
                    }
                    if (authRepository.availability.hasGoogleWebClientId) {
                        withTimeoutOrNull(10_000L) {
                            authRepository.attemptSilentSignIn(appContext)
                        }
                    }
                }
                // Defer FCM topic/token network sync until after cold-start splash exits
                _showColdStartSplash.first { !it }
                val state = _notificationPermissionState.value
                notificationRepository.syncTopicSubscriptions(state.canReceiveSystemNotifications)
                notificationRepository.refreshTokenIfPermitted(state.canReceiveSystemNotifications)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            combine(_tabs, _activeTabId) { tabList, activeId -> tabList to activeId }
                .drop(1)
                .debounce(400)
                .collect { (tabList, activeId) ->
                    if (sessionRestored) {
                        repository.saveNormalTabsSnapshot(tabList, activeId)
                    }
                }
        }

        viewModelScope.launch {
            ForegroundNotificationBus.foregroundEvents.collect { payload ->
                _foregroundNotification.value = payload
            }
        }
    }

    private fun markAppReadyForSplash() {
        if (!_isAppReadyForSplash.value) {
            SplashTiming.log("ready flag set")
            _isAppReadyForSplash.value = true
        }
    }

    private fun applySavedTabsSnapshotOnMain(snapshot: SavedTabsSnapshot): Boolean {
        val savedTabs = snapshot.tabs
        if (savedTabs.isNotEmpty() && _tabs.value == listOf(initialTab)) {
            _tabs.value = savedTabs
            _activeTabId.value = snapshot.activeTabId
                ?.takeIf { id -> savedTabs.any { it.id == id } }
                ?: savedTabs.last().id
        }
        val queuedUrls = synchronized(pendingExternalLaunchUrls) {
            val copy = pendingExternalLaunchUrls.toList()
            pendingExternalLaunchUrls.clear()
            copy
        }
        val queuedNotifs = synchronized(pendingNotificationTapData) {
            val copy = pendingNotificationTapData.toList()
            pendingNotificationTapData.clear()
            copy
        }
        sessionRestored = true
        queuedUrls.forEach { externalUrl ->
            if (smartLinkCoordinator.parseSmartLink(externalUrl) == null) {
                _attemptingOpenIncognito.value = false
                pendingIncognitoLaunchAfterUnlock = null
                _selectedDiscoverDetailItem.value = null
                createNewTab(
                    incognito = false,
                    initialUrl = externalUrl,
                    titleHint = null,
                    isUserInitiated = true,
                    bypassSmartLinkDeferral = true
                )
            } else {
                openIncomingUrl(externalUrl)
            }
        }
        queuedNotifs.forEach { notifData ->
            handleNotificationTap(notifData)
        }
        return queuedUrls.isNotEmpty() || queuedNotifs.isNotEmpty()
    }

    fun selectDestination(dest: BrowserDestination) {
        val targetDest = if (dest == BrowserDestination.DISCOVER && !_remoteAppConfig.value.discoverEnabled) {
            BrowserDestination.HOME
        } else {
            dest
        }
        if (targetDest != BrowserDestination.HOME && _destination.value == BrowserDestination.HOME) {
            captureContinueWhereYouLeftSnapshot(activeTab.value)
        }
        _destination.value = targetDest
        _showTabSwitcher.value = false
        _showHistorySheet.value = false
        if (targetDest != BrowserDestination.DISCOVER) {
            _selectedDiscoverDetailItem.value = null
        }
        if (targetDest == BrowserDestination.DOWNLOADS) {
            refreshDownloadStatuses()
        }
        analyticsTracker.logScreenView(targetDest.name, activeTab.value.isIncognito)
    }

    fun selectDiscoverCategory(category: DiscoverCategory) {
        _selectedDiscoverCategory.value = category
        analyticsTracker.logDiscoverCategorySelected(category.id, activeTab.value.isIncognito)
    }

    fun updateDiscoverSearchQuery(query: String) {
        _discoverSearchQuery.value = query
    }

    fun clearDiscoverFilters() {
        _selectedDiscoverCategory.value = DiscoverCategory.ALL
        _discoverSearchQuery.value = ""
    }

    fun dismissAnnouncementBanner() {
        _dismissedAnnouncement.value = _remoteAppConfig.value.announcementBanner?.trim()
    }

    fun refreshDiscover() {
        val hasExistingSuccess = _discoverUiState.value is DiscoverUiState.Success
        if (!hasExistingSuccess) {
            _discoverUiState.value = DiscoverUiState.Loading
        }
        _isDiscoverRefreshing.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                loadRemoteAppConfigInternal()
                loadDiscoverFeedInternal(forceRefresh = true)
                loadRemoteShortcutsInternal()
            } finally {
                _isDiscoverRefreshing.value = false
            }
        }
    }

    private fun startRemoteSyncObservers() {
        viewModelScope.launch(Dispatchers.IO) {
            remoteConfigRepository.observePublicConfigState().collect { state ->
                withContext(Dispatchers.Main) {
                    applyRemoteConfigState(
                        isRemoteVerified = state.isRemoteVerified,
                        config = state.config
                    )
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            remoteShortcutRepository.observeActiveShortcuts().collect { activeShortcuts ->
                withContext(Dispatchers.Main) {
                    _remoteShortcuts.value = activeShortcuts
                }
            }
        }
    }

    fun openDiscoverDetail(item: DiscoverItem?) {
        _selectedDiscoverDetailItem.value = item
    }

    fun openDiscoverDestination(
        item: DiscoverItem,
        inNewTab: Boolean = false,
        activity: Activity? = null
    ) {
        _selectedDiscoverDetailItem.value = null
        analyticsTracker.logDiscoverItemOpened(item.id, item.category.id, activeTab.value.isIncognito)
        if (!item.isSponsored) {
            proceedOpenDiscoverItem(item, inNewTab, countForPageRule = true, bypassSmartLinkDeferral = false)
            return
        }

        val effConfig = effectiveAdConfig.value
        val shouldTrySponsoredInterstitial =
            AdPolicyEngine.shouldTriggerSponsoredTapInterstitial(effConfig) &&
                canShowInterstitialSafely(allowModalBypass = true)

        if (!shouldTrySponsoredInterstitial) {
            proceedOpenDiscoverItem(item, inNewTab, countForPageRule = true, bypassSmartLinkDeferral = false)
            return
        }

        if (BuildConfig.DEBUG) {
            Log.d("AtlasAds", "sponsored_post_tap | requesting_interstitial id=${item.id}")
        }
        AdMobManager.showInterstitialOrWaitThenOpen(
            activity = activity ?: AdMobManager.currentResumedActivity(),
            lastInterstitialShownAtMs = persistedAdState.lastInterstitialShownAtMs,
            fullScreenTimestampsMs = persistedAdState.fullScreenTimestampsMs,
            reason = "sponsored_discover_tap",
            timeoutMs = 1_000L,
            canStillShow = { canShowInterstitialSafely(allowModalBypass = true) },
            onAdShown = ::handleInterstitialShown,
            onProceed = { adWasShown ->
                if (adWasShown) {
                    pendingPostFirstLaunchSmartLinkAd = false
                }
                proceedOpenDiscoverItem(
                    item = item,
                    inNewTab = inNewTab,
                    countForPageRule = !adWasShown,
                    bypassSmartLinkDeferral = true
                )
            }
        )
    }

    private fun proceedOpenDiscoverItem(
        item: DiscoverItem,
        inNewTab: Boolean,
        countForPageRule: Boolean = true,
        bypassSmartLinkDeferral: Boolean = false
    ) {
        if (inNewTab) {
            createNewTab(
                incognito = false,
                initialUrl = item.destinationUrl,
                titleHint = item.title,
                isUserInitiated = countForPageRule,
                bypassSmartLinkDeferral = bypassSmartLinkDeferral
            )
        } else {
            loadUrlInActiveTab(
                url = item.destinationUrl,
                titleHint = item.title,
                isUserInitiated = countForPageRule,
                bypassSmartLinkDeferral = bypassSmartLinkDeferral
            )
        }
    }

    fun signInWithGoogle(activityContext: android.content.Context) {
        if (!authRepository.availability.isConfigured) {
            Log.w("Auth", "Google Sign-In unavailable: service configuration absent.")
            _authUiState.value = AuthUiState.FirebaseNotConfigured(authRepository.availability.statusMessage)
            emitSnackbar("Sign-in is currently unavailable.")
            return
        }
        if (!authRepository.availability.hasGoogleWebClientId) {
            Log.w("Auth", "Google Sign-In unavailable: web client ID missing.")
            val msg = "Sign-in is currently unavailable."
            _authUiState.value = AuthUiState.Error(msg)
            emitSnackbar(msg)
            return
        }
        val hostActivity = findActivity(activityContext)
        if (hostActivity == null || hostActivity.isFinishing || hostActivity.isDestroyed) {
            val msg = "Unable to start Google Sign-In right now. Please try again."
            Log.e("Auth", "Google Sign-In aborted: no live host Activity available")
            _authUiState.value = AuthUiState.Error(msg)
            emitSnackbar(msg)
            return
        }
        AdMobManager.suppressNextAppOpen("google_sign_in")
        suppressIncognitoLock("google_sign_in")
        _authUiState.value = AuthUiState.Loading
        viewModelScope.launch {
            try {
                val result = authRepository.signInWithGoogle(hostActivity)
                result.fold(
                    onSuccess = { user ->
                        syncAuthUserState(user)
                        emitSnackbar("Signed in as ${user.displayName ?: user.email ?: "Ujan User"}")
                    },
                    onFailure = { error ->
                        if (error is AuthCancelledException) {
                            _authUiState.value = AuthUiState.SignedOut
                        } else {
                            Log.e("Auth", "Google Sign-In failed in ViewModel", error)
                            val message = error.localizedMessage?.takeIf { it.isNotBlank() }
                                ?: "Google Sign-In failed"
                            _authUiState.value = AuthUiState.Error(message)
                            emitSnackbar(message)
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("Auth", "Unexpected crash prevented during Google Sign-In", t)
                val message = t.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Google Sign-In failed. Please try again."
                _authUiState.value = AuthUiState.Error(message)
                emitSnackbar(message)
            }
        }
    }

    private tailrec fun findActivity(context: Context?): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    fun signOut(context: android.content.Context) {
        viewModelScope.launch {
            authRepository.signOut(context).fold(
                onSuccess = {
                    _cachedProfile.value = null
                    _authUiState.value = if (authRepository.availability.isConfigured) {
                        AuthUiState.SignedOut
                    } else {
                        AuthUiState.FirebaseNotConfigured(authRepository.availability.statusMessage)
                    }
                    emitSnackbar("Signed out")
                },
                onFailure = { error ->
                    emitSnackbar(error.localizedMessage ?: "Failed to sign out")
                }
            )
        }
    }

    private suspend fun syncAuthUserState(user: BrowserUser?) {
        if (!authRepository.availability.isConfigured) {
            _authUiState.value = AuthUiState.FirebaseNotConfigured(authRepository.availability.statusMessage)
            return
        }
        if (user == null) {
            _cachedProfile.value = null
            _authUiState.value = AuthUiState.SignedOut
            return
        }
        _authUiState.value = AuthUiState.SignedIn(user, _cachedProfile.value)
        val currentSettings = settings.value
        val profileResult = userProfileRepository.ensureProfileExists(
            user = user,
            preferredTheme = currentSettings.themeMode.name,
            preferredSearchEngine = currentSettings.searchEngine.name
        )
        profileResult.onSuccess { profile ->
            _cachedProfile.value = profile
            if (authRepository.currentUser.value?.uid == user.uid) {
                _authUiState.value = AuthUiState.SignedIn(user, profile)
            }
        }
    }

    private suspend fun loadRemoteAppConfigInternal() {
        if (!firebaseProvider.availability.isConfigured) {
            withContext(Dispatchers.Main) {
                _isRemoteConfigVerified.value = false
                AdMobManager.syncRemoteConfig(
                    context = getApplication<Application>().applicationContext,
                    isRemoteVerified = false,
                    config = RemoteAppConfig()
                )
            }
            return
        }
        val state = remoteConfigRepository.fetchPublicConfigState()
        withContext(Dispatchers.Main) {
            applyRemoteConfigState(
                isRemoteVerified = state.isRemoteVerified,
                config = state.config
            )
        }
    }

    private fun applyRemoteConfigState(
        isRemoteVerified: Boolean,
        config: RemoteAppConfig
    ) {
        _isRemoteConfigVerified.value = isRemoteVerified
        _remoteAppConfig.value = config
        if (!config.discoverEnabled && _destination.value == BrowserDestination.DISCOVER) {
            _selectedDiscoverDetailItem.value = null
            _destination.value = BrowserDestination.HOME
        }
        AdMobManager.syncRemoteConfig(
            context = getApplication<Application>().applicationContext,
            isRemoteVerified = isRemoteVerified,
            config = config
        )
    }

    private suspend fun loadRemoteShortcutsInternal() {
        if (!firebaseProvider.availability.isConfigured) return
        remoteShortcutRepository.fetchActiveShortcuts()
            .onSuccess { list -> _remoteShortcuts.value = list }
    }

    private suspend fun loadDiscoverFeedInternal(forceRefresh: Boolean = false) {
        val result = discoverRepository.loadDiscoverFeed(
            forceRefresh = forceRefresh,
            respectEmptyRemoteCatalog = true
        )
        result.fold(
            onSuccess = { feed ->
                val currentCategoryStillExists = feed.categories.any {
                    it.id == _selectedDiscoverCategory.value.id
                }
                if (!currentCategoryStillExists) {
                    _selectedDiscoverCategory.value = DiscoverCategory.ALL
                }
                val openDetail = _selectedDiscoverDetailItem.value
                if (openDetail != null && feed.items.none { it.id == openDetail.id }) {
                    _selectedDiscoverDetailItem.value = null
                }
                _discoverUiState.value = DiscoverUiState.Success(
                    categories = feed.categories,
                    allItems = feed.items,
                    sourceLabel = feed.sourceLabel,
                    isUsingFallback = false,
                    statusNotice = null
                )
            },
            onFailure = { error ->
                Log.w("Discover", "Failed loading Discover stories: ${error.message}")
                _discoverUiState.value = DiscoverUiState.Error(
                    message = "Couldn't load stories. Check your connection."
                )
            }
        )
    }

    fun openAiMode() {
        val url = aiModeUrl.value ?: return
        val tab = activeTab.value
        if (tab.isStartPage) {
            loadUrlInActiveTab(url, titleHint = "AI Mode", isUserInitiated = true)
        } else {
            createNewTab(
                incognito = tab.isIncognito,
                initialUrl = url,
                titleHint = "AI Mode",
                isUserInitiated = true
            )
        }
    }

    fun setTabSwitcherVisible(visible: Boolean, activity: Activity? = null) {
        val wasVisible = _showTabSwitcher.value
        if (visible) {
            capturePreviewForTab(activeTab.value.id)
            captureContinueWhereYouLeftSnapshot(activeTab.value)
            _tabSwitcherShowingIncognito.value = activeTab.value.isIncognito
        } else {
            _tabSwitcherShowingIncognito.value = false
        }
        _showTabSwitcher.value = visible
        if (visible && !wasVisible && !(activeTab.value.isIncognito && _isIncognitoLocked.value)) {
            tryShowInterstitialAtNaturalBreak(activity, "open_tab_switcher")
        }
    }

    fun updateTabSwitcherShowingIncognito(showing: Boolean) {
        _tabSwitcherShowingIncognito.value = showing
    }

    fun suppressIncognitoLock(reason: String = "") {
        incognitoLockState.suppressLockOnce()
    }

    fun computeShouldSecureWindow(): Boolean {
        val currentSettings = settings.value
        val tabList = _tabs.value
        val switcherVisible = _showTabSwitcher.value
        val switcherIncog = _tabSwitcherShowingIncognito.value
        val destIsHome = _destination.value == BrowserDestination.HOME
        val activeIncog = activeTab.value.isIncognito
        val overlayVisible = _isIncognitoLocked.value && incognitoLockState.shouldShowLockOverlay(
            lockEnabled = currentSettings.lockIncognitoWhenLeaving,
            hasIncognitoTabs = tabList.any { it.isIncognito },
            destinationIsHome = destIsHome,
            activeTabIsIncognito = activeIncog,
            tabSwitcherVisible = switcherVisible,
            tabSwitcherShowingIncognito = switcherIncog,
            attemptingOpenIncognito = _attemptingOpenIncognito.value
        )
        return IncognitoLockState.shouldSetFlagSecure(
            blockScreenshotsInIncognito = currentSettings.blockScreenshotsInIncognito,
            lockOverlayVisible = overlayVisible,
            destinationIsHome = destIsHome,
            activeTabIsIncognito = activeIncog,
            tabSwitcherVisible = switcherVisible,
            tabSwitcherShowingIncognito = switcherIncog
        )
    }

    fun onIncognitoUnlockSucceeded() {
        incognitoLockState.onUnlockSucceeded()
        _isIncognitoLocked.value = false
        _attemptingOpenIncognito.value = false
        val pendingLaunch = pendingIncognitoLaunchAfterUnlock
        pendingIncognitoLaunchAfterUnlock = null
        if (pendingLaunch != null) {
            performCreateNewTab(
                incognito = true,
                initialUrl = pendingLaunch.first,
                titleHint = pendingLaunch.second,
                isUserInitiated = !pendingLaunch.first.isNullOrBlank(),
                activity = AdMobManager.currentResumedActivity()
            )
        } else {
            val current = activeTab.value
            if (current.isIncognito && !current.isStartPage && _destination.value == BrowserDestination.HOME) {
                webViewPool.resumeTab(current.id)
            }
        }
    }

    fun onIncognitoUnlockFailedOrCancelled() {
        incognitoLockState.onUnlockFailedOrCancelled()
    }

    fun useNormalTabsFromLockOverlay() {
        _attemptingOpenIncognito.value = false
        pendingIncognitoLaunchAfterUnlock = null
        _tabSwitcherShowingIncognito.value = false
        _showTabSwitcher.value = false
        _destination.value = BrowserDestination.HOME
        performCreateNewTab(
            incognito = false,
            initialUrl = null,
            titleHint = null,
            isUserInitiated = false,
            activity = null
        )
    }

    fun onBackFromIncognitoLockOverlay(): Boolean {
        if (_attemptingOpenIncognito.value) {
            _attemptingOpenIncognito.value = false
            pendingIncognitoLaunchAfterUnlock = null
            return true
        }
        if (_showTabSwitcher.value && _tabSwitcherShowingIncognito.value && !activeTab.value.isIncognito) {
            _tabSwitcherShowingIncognito.value = false
            return true
        }
        return false
    }

    fun pauseIncognitoWebViews() {
        webViewPool.pauseIncognitoWebViews()
    }

    private fun capturePreviewForTab(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (tab.isStartPage || tab.isIncognito || tab.errorMessage != null) return
        val bitmap = webViewPool.captureTabPreview(tabId) ?: return
        _tabPreviews.update { current -> current + (tabId to bitmap) }
    }

    private fun captureContinueWhereYouLeftSnapshot(tab: BrowserTab) {
        if (tab.isIncognito ||
            tab.isStartPage ||
            tab.errorMessage != null ||
            !UrlClassifier.isValidExternalHttpUrl(tab.url)
        ) {
            return
        }
        val bitmap = webViewPool.captureTabPreview(
            tabId = tab.id,
            targetWidthPx = ContinueWhereYouLeftStore.TARGET_WIDTH_PX
        ) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val updated = continueWhereYouLeftStore.savePageSnapshot(
                url = tab.url,
                title = tab.title,
                faviconUrl = null,
                sourceBitmap = bitmap
            )
            _continueWhereYouLeft.value = updated
        }
    }

    fun setHistorySheetVisible(visible: Boolean) {
        _showHistorySheet.value = visible
    }

    fun updateOmniboxFocus(focused: Boolean, draft: String) {
        _omniboxFocused.value = focused
        _omniboxDraft.value = draft
    }

    fun updateOmniboxDraft(draft: String) {
        _omniboxDraft.value = draft
    }

    fun submitOmniboxInput(rawInput: String) {
        val currentSettings = settings.value
        val resolved = UrlClassifier.resolveInput(
            rawInput = rawInput,
            searchEngine = currentSettings.searchEngine,
            httpsOnly = currentSettings.httpsOnly
        )
        loadUrlInActiveTab(resolved, isUserInitiated = true)
    }

    fun openIncomingUrl(url: String) {
        if (!UrlClassifier.isValidExternalHttpUrl(url)) return
        if (!sessionRestored) {
            synchronized(pendingExternalLaunchUrls) {
                pendingExternalLaunchUrls.add(url)
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isResolvingSmartLink.value = smartLinkCoordinator.parseSmartLink(url) != null
            try {
                val action = smartLinkCoordinator.handleIncomingUrl(url)
                applySmartLinkAction(action, forceNewNormalTab = true)
            } finally {
                _isResolvingSmartLink.value = false
            }
        }
    }

    fun retrySmartLink(linkId: String) {
        _smartLinkNotice.value = null
        viewModelScope.launch(Dispatchers.IO) {
            _isResolvingSmartLink.value = true
            try {
                val action = smartLinkCoordinator.retrySmartLink(linkId)
                applySmartLinkAction(action)
            } finally {
                _isResolvingSmartLink.value = false
            }
        }
    }

    fun dismissSmartLinkNotice() {
        _smartLinkNotice.value = null
    }

    fun dismissForegroundNotification() {
        _foregroundNotification.value = null
    }

    fun openForegroundNotification(payload: IncomingNotificationPayload) {
        _foregroundNotification.value = null
        val dataMap = buildMap {
            put(NotificationPayloadParser.EXTRA_NOTIFICATION_ID, payload.notificationId)
            payload.campaignId?.let { put(NotificationPayloadParser.EXTRA_CAMPAIGN_ID, it) }
            put(NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE, payload.type.wireValue)
            put(NotificationPayloadParser.EXTRA_TARGET_TOPIC, payload.topic.topicName)
            put(NotificationPayloadParser.EXTRA_TITLE, payload.title)
            payload.destinationUrl?.let { put(NotificationPayloadParser.EXTRA_DESTINATION_URL, it) }
            payload.smartLinkId?.let { put(NotificationPayloadParser.EXTRA_SMART_LINK_ID, it) }
            put(NotificationPayloadParser.EXTRA_ACTIVE, payload.active.toString())
        }
        handleNotificationTap(dataMap)
    }

    fun handleNotificationTap(data: Map<String, String>) {
        if (data.isEmpty()) return
        if (!sessionRestored) {
            synchronized(pendingNotificationTapData) {
                pendingNotificationTapData.add(data)
            }
            return
        }

        val tapKey = data[NotificationPayloadParser.EXTRA_TAP_NONCE]
            ?: data[NotificationPayloadParser.EXTRA_NOTIFICATION_ID]?.let { "notif_$it" }
            ?: data.entries.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }

        if (!consumedNotificationTapKeys.add(tapKey)) {
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val target = NotificationPayloadParser.resolveTapTarget(data)
            when (target) {
                is NotificationTapTarget.OpenSmartLink -> {
                    notificationRepository.recordNotificationOpened(
                        notificationId = target.notificationId,
                        campaignId = target.campaignId,
                        smartLinkId = target.smartLinkId
                    )
                    analyticsTracker.logNotificationOpened(
                        notificationId = target.notificationId,
                        campaignId = target.campaignId,
                        notificationType = data[NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE],
                        isIncognito = activeTab.value.isIncognito
                    )
                    _isResolvingSmartLink.value = true
                    try {
                        val action = smartLinkCoordinator.openSmartLinkById(target.smartLinkId)
                        applySmartLinkAction(action)
                    } finally {
                        _isResolvingSmartLink.value = false
                    }
                }
                is NotificationTapTarget.OpenDestinationUrl -> {
                    notificationRepository.recordNotificationOpened(
                        notificationId = target.notificationId,
                        campaignId = target.campaignId,
                        smartLinkId = null
                    )
                    analyticsTracker.logNotificationOpened(
                        notificationId = target.notificationId,
                        campaignId = target.campaignId,
                        notificationType = data[NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE],
                        isIncognito = activeTab.value.isIncognito
                    )
                    openUrlPreservingTabsOnMain(target.url, titleHint = target.titleHint)
                }
                is NotificationTapTarget.OpenDiscoverFeed -> {
                    notificationRepository.recordNotificationOpened(
                        notificationId = target.notificationId,
                        campaignId = target.campaignId,
                        smartLinkId = null
                    )
                    analyticsTracker.logNotificationOpened(
                        notificationId = target.notificationId,
                        campaignId = target.campaignId,
                        notificationType = data[NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE],
                        isIncognito = activeTab.value.isIncognito
                    )
                    withContext(Dispatchers.Main) {
                        selectDestination(BrowserDestination.DISCOVER)
                    }
                    refreshDiscover()
                }
                is NotificationTapTarget.InvalidOrInactive -> {
                    _smartLinkNotice.value = SmartLinkNotice(
                        linkId = target.notificationId.orEmpty(),
                        title = "Notification Unavailable",
                        message = target.reason,
                        canRetry = false
                    )
                }
            }
        }
    }

    fun refreshNotificationPermissionState() {
        viewModelScope.launch(Dispatchers.IO) {
            val state = NotificationChannelManager.readPermissionState(
                getApplication<Application>().applicationContext
            )
            withContext(Dispatchers.Main) {
                _notificationPermissionState.value = state
            }
            notificationRepository.syncTopicSubscriptions(state.canReceiveSystemNotifications)
            notificationRepository.refreshTokenIfPermitted(state.canReceiveSystemNotifications)
        }
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        refreshNotificationPermissionState()
        emitSnackbar(
            if (granted) "Notifications enabled" else "Notification permission denied"
        )
    }

    fun updateGeneralNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.notificationPreferencesStore.setGeneralNotificationsEnabled(enabled)
            notificationRepository.syncTopicSubscriptions(_notificationPermissionState.value.canReceiveSystemNotifications)
        }
    }

    fun updateDiscoverNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.notificationPreferencesStore.setDiscoverNotificationsEnabled(enabled)
            notificationRepository.syncTopicSubscriptions(_notificationPermissionState.value.canReceiveSystemNotifications)
        }
    }

    fun updatePromotionalNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.notificationPreferencesStore.setPromotionalNotificationsEnabled(enabled)
            notificationRepository.syncTopicSubscriptions(_notificationPermissionState.value.canReceiveSystemNotifications)
        }
    }

    private suspend fun checkDeferredSmartLinkIfFirstLaunch(
        skipNavigationDueToDirectIntent: Boolean
    ) {
        val action = smartLinkCoordinator.checkDeferredSmartLinkOnFirstLaunch(
            skipNavigationDueToDirectIntent = skipNavigationDueToDirectIntent
        ) ?: return
        applySmartLinkAction(action)
    }

    private suspend fun applySmartLinkAction(
        action: SmartLinkAction,
        forceNewNormalTab: Boolean = false
    ) {
        when (action) {
            is SmartLinkAction.IgnoredDuplicate -> Unit
            is SmartLinkAction.OpenStandardUrl -> {
                if (forceNewNormalTab) {
                    openInNewNormalTabOnMain(
                        url = action.url,
                        titleHint = null,
                        isUserInitiated = true,
                        bypassSmartLinkDeferral = true
                    )
                } else {
                    openUrlPreservingTabsOnMain(
                        url = action.url,
                        titleHint = null,
                        isUserInitiated = true,
                        bypassSmartLinkDeferral = true
                    )
                }
            }
            is SmartLinkAction.Navigate -> {
                analyticsTracker.logSmartLinkOpened(
                    linkId = action.linkId,
                    campaignName = action.campaignName,
                    isDeferred = action.isDeferred,
                    isIncognito = activeTab.value.isIncognito
                )
                val openTarget: suspend (Boolean) -> Unit = { userInitiated ->
                    if (forceNewNormalTab) {
                        openInNewNormalTabOnMain(
                            url = action.destinationUrl,
                            titleHint = action.titleHint,
                            isUserInitiated = userInitiated,
                            bypassSmartLinkDeferral = true
                        )
                    } else {
                        openUrlPreservingTabsOnMain(
                            url = action.destinationUrl,
                            titleHint = action.titleHint,
                            isUserInitiated = userInitiated,
                            bypassSmartLinkDeferral = true
                        )
                    }
                }
                val decision = AdPolicyEngine.resolveSmartLinkAdDecision(
                    showAd = action.showAd,
                    firstSessionDone = persistedAdState.firstSessionDone
                )
                when (decision) {
                    AdPolicyEngine.SmartLinkAdDecision.NONE_COUNT_PAGE -> {
                        openTarget(true)
                        markFirstSessionDoneIfNeeded()
                    }
                    AdPolicyEngine.SmartLinkAdDecision.DEFER_TO_NEXT_NAVIGATION -> {
                        pendingPostFirstLaunchSmartLinkAd = true
                        openTarget(true)
                        markFirstSessionDoneIfNeeded()
                    }
                    AdPolicyEngine.SmartLinkAdDecision.SHOW_NOW -> {
                        val effConfig = effectiveAdConfig.value
                        if (effConfig.adsEnabled &&
                            effConfig.interstitialEnabled &&
                            canShowInterstitialSafely(allowModalBypass = true)
                        ) {
                            AdMobManager.showInterstitialOrWaitThenOpen(
                                activity = AdMobManager.currentResumedActivity(),
                                lastInterstitialShownAtMs = persistedAdState.lastInterstitialShownAtMs,
                                fullScreenTimestampsMs = persistedAdState.fullScreenTimestampsMs,
                                reason = "smart_link_open",
                                timeoutMs = 1_000L,
                                canStillShow = { canShowInterstitialSafely(allowModalBypass = true) },
                                onAdShown = ::handleInterstitialShown,
                                onProceed = { adWasShown ->
                                    if (adWasShown) {
                                        pendingPostFirstLaunchSmartLinkAd = false
                                    }
                                    viewModelScope.launch {
                                        openTarget(!adWasShown)
                                        markFirstSessionDoneIfNeeded()
                                    }
                                }
                            )
                        } else {
                            openTarget(true)
                            markFirstSessionDoneIfNeeded()
                        }
                    }
                }
                if (action.isDeferred) {
                    emitSnackbar(action.titleHint?.let { "Opened: $it" } ?: "Opened link")
                }
            }
            is SmartLinkAction.ShowNotice -> {
                _smartLinkNotice.value = action.notice
            }
        }
    }

    private suspend fun openInNewNormalTabOnMain(
        url: String,
        titleHint: String?,
        isUserInitiated: Boolean = true,
        bypassSmartLinkDeferral: Boolean = false
    ) {
        withContext(Dispatchers.Main) {
            _attemptingOpenIncognito.value = false
            pendingIncognitoLaunchAfterUnlock = null
            _selectedDiscoverDetailItem.value = null
            createNewTab(
                incognito = false,
                initialUrl = url,
                titleHint = titleHint,
                isUserInitiated = isUserInitiated,
                bypassSmartLinkDeferral = bypassSmartLinkDeferral
            )
        }
    }

    private suspend fun openUrlPreservingTabsOnMain(
        url: String,
        titleHint: String?,
        isUserInitiated: Boolean = true,
        bypassSmartLinkDeferral: Boolean = false
    ) {
        withContext(Dispatchers.Main) {
            val tab = activeTab.value
            if (tab.isStartPage && !tab.isIncognito) {
                loadUrlInActiveTab(
                    url = url,
                    titleHint = titleHint,
                    isUserInitiated = isUserInitiated,
                    bypassSmartLinkDeferral = bypassSmartLinkDeferral
                )
            } else {
                _attemptingOpenIncognito.value = false
                pendingIncognitoLaunchAfterUnlock = null
                createNewTab(
                    incognito = false,
                    initialUrl = url,
                    titleHint = titleHint,
                    isUserInitiated = isUserInitiated,
                    bypassSmartLinkDeferral = bypassSmartLinkDeferral
                )
            }
        }
    }

    fun loadUrlInActiveTab(
        url: String,
        titleHint: String? = null,
        isUserInitiated: Boolean = false,
        bypassSmartLinkDeferral: Boolean = false
    ) {
        if (isUserInitiated && !bypassSmartLinkDeferral && consumePendingFirstSessionSmartLinkAdIfEligible()) {
            AdMobManager.showInterstitialOrWaitThenOpen(
                activity = AdMobManager.currentResumedActivity(),
                lastInterstitialShownAtMs = persistedAdState.lastInterstitialShownAtMs,
                fullScreenTimestampsMs = persistedAdState.fullScreenTimestampsMs,
                reason = "smart_link_second_navigation",
                timeoutMs = 1_000L,
                canStillShow = { canShowInterstitialSafely(allowModalBypass = true) },
                onAdShown = ::handleInterstitialShown,
                onProceed = { adWasShown ->
                    performLoadUrlInActiveTab(
                        url = url,
                        titleHint = titleHint,
                        isUserInitiated = !adWasShown
                    )
                }
            )
            return
        }
        performLoadUrlInActiveTab(url = url, titleHint = titleHint, isUserInitiated = isUserInitiated)
    }

    private fun performLoadUrlInActiveTab(
        url: String,
        titleHint: String? = null,
        isUserInitiated: Boolean = false
    ) {
        val tab = activeTab.value
        backNavigatingTabIds.remove(tab.id)
        val normalizedUrl = if (settings.value.httpsOnly && url.startsWith("http://")) {
            "https://" + url.removePrefix("http://")
        } else {
            url
        }
        if (isUserInitiated) {
            pendingUserPageLoadTabIds.add(tab.id)
        } else {
            pendingUserPageLoadTabIds.remove(tab.id)
        }
        _destination.value = BrowserDestination.HOME
        _showTabSwitcher.value = false
        _showHistorySheet.value = false
        _findInPage.value = FindInPageState()

        updateTab(tab.id) {
            it.copy(
                url = normalizedUrl,
                title = titleHint ?: UrlClassifier.extractHost(normalizedUrl).ifBlank { normalizedUrl },
                isStartPage = false,
                isLoading = true,
                progress = 10,
                errorMessage = null,
                failingUrl = null
            )
        }
        recordWebPageOpenedIfValid(normalizedUrl)
        webViewPool.loadUrl(tab.id, normalizedUrl, settings.value)
    }

    fun createNewTab(
        incognito: Boolean,
        initialUrl: String? = null,
        titleHint: String? = null,
        isUserInitiated: Boolean = false,
        activity: Activity? = null,
        bypassSmartLinkDeferral: Boolean = false
    ) {
        if (incognito &&
            _isIncognitoLocked.value &&
            settings.value.lockIncognitoWhenLeaving &&
            _tabs.value.any { it.isIncognito }
        ) {
            pendingIncognitoLaunchAfterUnlock = initialUrl to titleHint
            _attemptingOpenIncognito.value = true
            return
        }
        if (isUserInitiated &&
            !initialUrl.isNullOrBlank() &&
            !bypassSmartLinkDeferral &&
            consumePendingFirstSessionSmartLinkAdIfEligible()
        ) {
            AdMobManager.showInterstitialOrWaitThenOpen(
                activity = activity ?: AdMobManager.currentResumedActivity(),
                lastInterstitialShownAtMs = persistedAdState.lastInterstitialShownAtMs,
                fullScreenTimestampsMs = persistedAdState.fullScreenTimestampsMs,
                reason = "smart_link_second_navigation",
                timeoutMs = 1_000L,
                canStillShow = { canShowInterstitialSafely(allowModalBypass = true) },
                onAdShown = ::handleInterstitialShown,
                onProceed = { adWasShown ->
                    performCreateNewTab(
                        incognito = incognito,
                        initialUrl = initialUrl,
                        titleHint = titleHint,
                        isUserInitiated = !adWasShown,
                        activity = activity
                    )
                }
            )
            return
        }
        performCreateNewTab(
            incognito = incognito,
            initialUrl = initialUrl,
            titleHint = titleHint,
            isUserInitiated = isUserInitiated,
            activity = activity
        )
    }

    private fun performCreateNewTab(
        incognito: Boolean,
        initialUrl: String? = null,
        titleHint: String? = null,
        isUserInitiated: Boolean = false,
        activity: Activity? = null
    ) {
        captureContinueWhereYouLeftSnapshot(activeTab.value)
        val currentSettings = settings.value
        val normalizedInitialUrl = initialUrl?.takeIf { it.isNotBlank() }?.let { raw ->
            if (currentSettings.httpsOnly && raw.startsWith("http://")) {
                "https://" + raw.removePrefix("http://")
            } else {
                raw
            }
        }
        val newTab = BrowserTab(
            title = titleHint
                ?: normalizedInitialUrl?.let { UrlClassifier.extractHost(it).ifBlank { it } }
                ?: if (incognito) "Incognito Tab" else "Start Page",
            url = normalizedInitialUrl ?: "",
            isStartPage = normalizedInitialUrl.isNullOrBlank(),
            isIncognito = incognito,
            isDesktopMode = currentSettings.defaultDesktopMode,
            isLoading = !normalizedInitialUrl.isNullOrBlank()
        )
        if (isUserInitiated && !normalizedInitialUrl.isNullOrBlank()) {
            pendingUserPageLoadTabIds.add(newTab.id)
        }
        _tabs.update { it + newTab }
        _activeTabId.value = newTab.id
        _destination.value = BrowserDestination.HOME
        _tabSwitcherShowingIncognito.value = false
        _showTabSwitcher.value = false
        _showHistorySheet.value = false
        _findInPage.value = FindInPageState()
        if (!normalizedInitialUrl.isNullOrBlank()) {
            recordWebPageOpenedIfValid(normalizedInitialUrl)
        }

        if (!incognito && normalizedInitialUrl.isNullOrBlank() && activity != null) {
            tryShowInterstitialAtNaturalBreak(activity, "empty_new_tab")
        }
    }

    fun selectTab(tabId: String, activity: Activity? = null) {
        val target = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val wasDifferentTab = tabId != _activeTabId.value
        if (wasDifferentTab) {
            captureContinueWhereYouLeftSnapshot(activeTab.value)
        }
        _activeTabId.value = tabId
        _destination.value = BrowserDestination.HOME
        _tabSwitcherShowingIncognito.value = false
        _showTabSwitcher.value = false
        _findInPage.value = FindInPageState()
        val lockedIncognitoTarget = target.isIncognito && _isIncognitoLocked.value
        if (wasDifferentTab && !lockedIncognitoTarget && !(target.isIncognito && target.isStartPage)) {
            tryShowInterstitialAtNaturalBreak(activity, "switch_tab")
        }
    }

    fun closeTab(tabId: String) {
        val currentList = _tabs.value
        val target = currentList.firstOrNull { it.id == tabId } ?: return
        val remaining = currentList.filterNot { it.id == tabId }

        val hasRemainingIncognito = remaining.any { it.isIncognito }
        webViewPool.removeTab(tabId, target.isIncognito, hasRemainingIncognito)
        lastRecordedHistoryByTab.remove(tabId)
        pendingUserPageLoadTabIds.remove(tabId)
        _tabPreviews.update { it - tabId }

        incognitoLockState.onIncognitoTabsChanged(hasRemainingIncognito)
        _isIncognitoLocked.value = incognitoLockState.isLocked
        if (!hasRemainingIncognito) {
            mediaPermissionMemory.clearIncognito()
            clearPendingIncognitoPermissionPrompt()
            _attemptingOpenIncognito.value = false
            pendingIncognitoLaunchAfterUnlock = null
        }

        if (remaining.isEmpty()) {
            val replacement = BrowserTab(
                title = "Start Page",
                isStartPage = true,
                isDesktopMode = settings.value.defaultDesktopMode
            )
            _tabs.value = listOf(replacement)
            _activeTabId.value = replacement.id
            _tabSwitcherShowingIncognito.value = false
            _showTabSwitcher.value = false
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                _activeTabId.value = remaining.last().id
            }
        }
    }

    fun closeAllTabs(incognitoOnly: Boolean = false) {
        val currentList = _tabs.value
        val toClose = if (incognitoOnly) currentList.filter { it.isIncognito } else currentList
        val remaining = if (incognitoOnly) currentList.filterNot { it.isIncognito } else emptyList()
        val hasRemainingIncognito = remaining.any { it.isIncognito }

        webViewPool.removeTabsBatch(toClose, hasRemainingIncognito)
        toClose.forEach { tab ->
            lastRecordedHistoryByTab.remove(tab.id)
            pendingUserPageLoadTabIds.remove(tab.id)
        }
        val closedIds = toClose.map { it.id }.toSet()
        _tabPreviews.update { it - closedIds }

        incognitoLockState.onIncognitoTabsChanged(hasRemainingIncognito)
        _isIncognitoLocked.value = incognitoLockState.isLocked
        if (!hasRemainingIncognito) {
            mediaPermissionMemory.clearIncognito()
            clearPendingIncognitoPermissionPrompt()
            _attemptingOpenIncognito.value = false
            pendingIncognitoLaunchAfterUnlock = null
        }

        if (remaining.isEmpty()) {
            val replacement = BrowserTab(
                title = "Start Page",
                isStartPage = true,
                isDesktopMode = settings.value.defaultDesktopMode
            )
            _tabs.value = listOf(replacement)
            _activeTabId.value = replacement.id
        } else {
            _tabs.value = remaining
            if (remaining.none { it.id == _activeTabId.value }) {
                _activeTabId.value = remaining.last().id
            }
        }
        _tabSwitcherShowingIncognito.value = false
        _showTabSwitcher.value = false
    }

    fun goBackInActiveTab(activity: Activity? = null): Boolean {
        val tab = activeTab.value
        if (tab.isStartPage) return false
        pendingUserPageLoadTabIds.remove(tab.id)
        val wv = webViewPool.getWebView(tab.id)
        return if (wv != null && wv.canGoBack()) {
            backNavigatingTabIds.add(tab.id)
            updateTab(tab.id) { it.copy(errorMessage = null, failingUrl = null) }
            wv.goBack()
            true
        } else {
            goHomeInActiveTab(activity, fromBackNavigation = true)
            true
        }
    }

    fun goForwardInActiveTab() {
        val tab = activeTab.value
        pendingUserPageLoadTabIds.remove(tab.id)
        backNavigatingTabIds.remove(tab.id)
        val wv = webViewPool.getWebView(tab.id) ?: return
        if (wv.canGoForward()) {
            updateTab(tab.id) { it.copy(errorMessage = null, failingUrl = null) }
            wv.goForward()
        }
    }

    fun reloadOrStopActiveTab() {
        val tab = activeTab.value
        if (tab.isStartPage) return
        pendingUserPageLoadTabIds.remove(tab.id)
        backNavigatingTabIds.remove(tab.id)
        val wv = webViewPool.getWebView(tab.id) ?: return
        if (tab.isLoading) {
            wv.stopLoading()
            updateTab(tab.id) { it.copy(isLoading = false, progress = 100) }
        } else {
            updateTab(tab.id) { it.copy(errorMessage = null, failingUrl = null, isLoading = true) }
            wv.reload()
        }
    }

    fun retryFailedPage() {
        val tab = activeTab.value
        val url = tab.failingUrl ?: tab.url
        if (url.isNotBlank()) {
            loadUrlInActiveTab(url, isUserInitiated = false)
        }
    }

    fun goHomeInActiveTab(activity: Activity? = null, fromBackNavigation: Boolean = false) {
        val tab = activeTab.value
        val wasBrowsingWebPage = !tab.isStartPage
        if (wasBrowsingWebPage) {
            captureContinueWhereYouLeftSnapshot(tab)
        }
        val remainingIncognito = _tabs.value.any { it.isIncognito }
        webViewPool.removeTab(tab.id, tab.isIncognito, remainingIncognito)
        lastRecordedHistoryByTab.remove(tab.id)
        pendingUserPageLoadTabIds.remove(tab.id)
        backNavigatingTabIds.remove(tab.id)
        _tabPreviews.update { it - tab.id }
        _findInPage.value = FindInPageState()
        updateTab(tab.id) {
            it.copy(
                title = if (it.isIncognito) "Incognito Tab" else "Start Page",
                url = "",
                isStartPage = true,
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                errorMessage = null,
                failingUrl = null
            )
        }
        if (wasBrowsingWebPage && !tab.isIncognito && !fromBackNavigation) {
            tryShowInterstitialAtNaturalBreak(activity, "leave_page_to_home")
        }
    }

    fun toggleDesktopModeForActiveTab() {
        val tab = activeTab.value
        pendingUserPageLoadTabIds.remove(tab.id)
        val nextDesktop = !tab.isDesktopMode
        updateTab(tab.id) {
            it.copy(
                isDesktopMode = nextDesktop,
                isLoading = !tab.isStartPage,
                progress = if (tab.isStartPage) 0 else 15,
                errorMessage = null,
                failingUrl = null
            )
        }
        val wv = webViewPool.getWebView(tab.id)
        if (wv != null && !tab.isStartPage) {
            webViewPool.applySettings(wv, tab.copy(isDesktopMode = nextDesktop), settings.value)
            val currentUrl = wv.url ?: tab.url
            val rewritten = if (nextDesktop) UrlClassifier.rewriteForDesktopMode(currentUrl) else null
            if (rewritten != null && rewritten != currentUrl) {
                webViewPool.loadUrl(tab.id, rewritten, settings.value)
            } else if (!wv.url.isNullOrBlank()) {
                wv.reload()
            } else if (tab.url.isNotBlank()) {
                webViewPool.loadUrl(tab.id, tab.url, settings.value)
            }
        }
        emitSnackbar(if (nextDesktop) "Desktop site enabled" else "Mobile site enabled")
    }

    fun addToHomeScreenForActiveTab(context: Context) {
        val tab = activeTab.value
        if (tab.isStartPage || !UrlClassifier.isValidExternalHttpUrl(tab.url)) return
        val host = UrlClassifier.extractHost(tab.url).ifBlank { "Page" }
        val title = tab.title.ifBlank { host }.take(40)
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            emitSnackbar("Home screen shortcuts are not supported on this device")
            return
        }
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(tab.url)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "atlas_pin_${tab.url.hashCode()}")
            .setShortLabel(title)
            .setLongLabel(title)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()
        val requested = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        if (requested) {
            emitSnackbar("Added to Home screen")
        }
    }

    fun exitFullscreenVideo(): Boolean {
        val current = _fullscreenWebView.value ?: return false
        _fullscreenWebView.value = null
        runCatching { current.callback.onCustomViewHidden() }
        return true
    }

    private fun canShowInterstitialSafely(allowModalBypass: Boolean = false): Boolean {
        if (_showColdStartSplash.value) {
            return false
        }
        val hasActiveDownloads = _pendingDownloadPrompt.value != null ||
            downloads.value.any { it.status == "RUNNING" || it.status == "QUEUED" }
        if (_fullscreenWebView.value != null || hasActiveDownloads) {
            return false
        }
        if (_pendingPermissionPrompt.value != null ||
            _pendingFileChooser.value != null ||
            _smartLinkNotice.value != null
        ) {
            return false
        }
        if (!allowModalBypass && _selectedDiscoverDetailItem.value != null) {
            return false
        }
        return true
    }

    private fun consumePendingFirstSessionSmartLinkAdIfEligible(): Boolean {
        if (!pendingPostFirstLaunchSmartLinkAd) return false
        pendingPostFirstLaunchSmartLinkAd = false
        val effConfig = effectiveAdConfig.value
        return effConfig.adsEnabled &&
            effConfig.interstitialEnabled &&
            canShowInterstitialSafely(allowModalBypass = true)
    }

    private fun markFirstSessionDoneIfNeeded() {
        if (!persistedAdState.firstSessionDone) {
            persistedAdState = persistedAdState.copy(firstSessionDone = true)
            viewModelScope.launch(Dispatchers.IO) {
                repository.markFirstSessionDone()
            }
        }
    }

    private fun handleInterstitialShown(shownAtMs: Long) {
        val updatedTimestamps = AdPolicyEngine.pruneRollingHourTimestamps(
            persistedAdState.fullScreenTimestampsMs + shownAtMs,
            shownAtMs
        )
        persistedAdState = persistedAdState.copy(
            userPageOpenCount = 0,
            interstitialDue = false,
            lastInterstitialShownAtMs = shownAtMs,
            lastFullScreenAdAtMs = shownAtMs,
            fullScreenTimestampsMs = updatedTimestamps
        )
        viewModelScope.launch(Dispatchers.IO) {
            repository.recordInterstitialShown(shownAtMs)
        }
    }

    private fun tryShowInterstitialAtNaturalBreak(activity: Activity?, reason: String) {
        val targetActivity = activity ?: AdMobManager.currentResumedActivity() ?: return
        if (!persistedAdState.interstitialDue) return
        if (!canShowInterstitialSafely(allowModalBypass = false)) {
            if (BuildConfig.DEBUG) {
                Log.d("AtlasAds", "interstitial_skipped | reason=video_download_or_modal break=$reason")
            }
            return
        }
        AdMobManager.tryShowInterstitialIfReady(
            activity = targetActivity,
            lastInterstitialShownAtMs = persistedAdState.lastInterstitialShownAtMs,
            fullScreenTimestampsMs = persistedAdState.fullScreenTimestampsMs,
            reason = reason,
            onAdShown = ::handleInterstitialShown,
            onAdDismissed = {}
        )
    }

    fun toggleFindInPage(visible: Boolean) {
        val tab = activeTab.value
        if (!visible) {
            webViewPool.getWebView(tab.id)?.clearMatches()
            _findInPage.value = FindInPageState(isVisible = false)
        } else {
            _findInPage.value = FindInPageState(isVisible = true)
        }
    }

    fun updateFindQuery(query: String) {
        _findInPage.update { it.copy(query = query) }
        val wv = webViewPool.getWebView(activeTab.value.id) ?: return
        if (query.isBlank()) {
            wv.clearMatches()
            _findInPage.update { it.copy(activeMatchIndex = 0, totalMatches = 0) }
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNextMatch(forward: Boolean) {
        webViewPool.getWebView(activeTab.value.id)?.findNext(forward)
    }

    fun toggleBookmarkForActiveTab() {
        val tab = activeTab.value
        if (tab.isStartPage || tab.url.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val host = UrlClassifier.extractHost(tab.url)
            val added = repository.toggleBookmark(tab.url, tab.title, host)
            emitSnackbar(if (added) "Bookmark saved" else "Bookmark removed")
        }
    }

    fun addManualBookmark(title: String, rawUrl: String, folder: String) {
        val resolved = UrlClassifier.resolveInput(rawUrl, settings.value.searchEngine, false)
        val host = UrlClassifier.extractHost(resolved)
        viewModelScope.launch(Dispatchers.IO) {
            repository.addBookmark(resolved, title.ifBlank { host }, host, folder.ifBlank { "General" })
            emitSnackbar("Bookmark added")
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteBookmark(id)
        }
    }

    fun addShortcut(title: String, rawUrl: String) {
        val resolved = UrlClassifier.resolveInput(rawUrl, settings.value.searchEngine, false)
        val host = UrlClassifier.extractHost(resolved)
        val palette = listOf(0xFF2563EB, 0xFF0891B2, 0xFFEA580C, 0xFF059669, 0xFF7C3AED, 0xFFDC2626)
        val accent = palette[(title.length + host.length) % palette.size]
        viewModelScope.launch(Dispatchers.IO) {
            repository.addShortcut(title.ifBlank { host }, resolved, accent)
            emitSnackbar("Shortcut added to Home")
        }
    }

    fun deleteShortcut(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteShortcut(id)
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteHistoryItem(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearHistory()
            _continueWhereYouLeft.value = continueWhereYouLeftStore.clearAll()
            emitSnackbar("Browsing history cleared")
        }
    }

    fun confirmDownload(prompt: DownloadPrompt) {
        _pendingDownloadPrompt.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val systemId = webViewPool.enqueueSystemDownload(prompt)
                repository.recordDownload(
                    DownloadEntity(
                        systemDownloadId = systemId,
                        fileName = prompt.suggestedFileName,
                        url = prompt.url,
                        mimeType = prompt.mimeType,
                        totalBytes = prompt.contentLength,
                        status = "RUNNING"
                    )
                )
                emitSnackbar("Downloading ${prompt.suggestedFileName}")
                repeat(10) {
                    delay(2000)
                    refreshDownloadStatusesInternal()
                    val stillRunning = repository.getAllDownloadsOnce()
                        .any { it.systemDownloadId == systemId && (it.status == "RUNNING" || it.status == "QUEUED") }
                    if (!stillRunning) return@launch
                }
            } catch (e: Exception) {
                emitSnackbar("Download failed: ${e.message ?: "Unable to start"}")
            }
        }
    }

    fun dismissDownloadPrompt() {
        _pendingDownloadPrompt.value = null
    }

    fun refreshDownloadStatuses() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshDownloadStatusesInternal()
        }
    }

    private suspend fun refreshDownloadStatusesInternal() {
        val all = repository.getAllDownloadsOnce()
        for (item in all) {
            if (item.systemDownloadId > 0L && (item.status == "RUNNING" || item.status == "QUEUED")) {
                val result = webViewPool.queryDownloadStatus(item.systemDownloadId)
                if (result != null) {
                    val (status, totalBytes, localUri) = result
                    repository.updateDownloadStatus(
                        systemDownloadId = item.systemDownloadId,
                        status = status,
                        totalBytes = if (totalBytes > 0) totalBytes else item.totalBytes,
                        localUri = localUri ?: item.localUri
                    )
                } else {
                    repository.updateDownloadStatus(
                        systemDownloadId = item.systemDownloadId,
                        status = "FAILED",
                        totalBytes = item.totalBytes,
                        localUri = item.localUri
                    )
                }
            }
        }
    }

    fun deleteDownloadRecord(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteDownload(id)
        }
    }

    fun resolvePermissionPrompt(allow: Boolean, rememberBlockDecision: Boolean = true) {
        runOnMainThread {
            val prompt = _pendingPermissionPrompt.value ?: return@runOnMainThread
            _pendingPermissionPrompt.value = null
            when (prompt) {
                is WebPermissionPrompt.Geolocation -> {
                    prompt.callback.invoke(prompt.origin, allow, false)
                }
                is WebPermissionPrompt.MediaCapture -> {
                    if (allow) {
                        val allowCamera = prompt.needsCamera && hasOsPermission(Manifest.permission.CAMERA)
                        val allowMicrophone = prompt.needsMicrophone && hasOsPermission(Manifest.permission.RECORD_AUDIO)
                        if (allowCamera || allowMicrophone) {
                            mediaPermissionMemory.recordDecision(
                                origin = prompt.origin,
                                isIncognito = prompt.isIncognito,
                                needsCamera = allowCamera,
                                needsMicrophone = allowMicrophone,
                                allowed = true
                            )
                            prompt.requests.forEach { request ->
                                grantMediaRequestSafely(
                                    request = request,
                                    allowCamera = allowCamera,
                                    allowMicrophone = allowMicrophone
                                )
                            }
                        } else {
                            prompt.requests.forEach(::denyMediaRequestSafely)
                        }
                    } else {
                        if (rememberBlockDecision) {
                            mediaPermissionMemory.recordDecision(
                                origin = prompt.origin,
                                isIncognito = prompt.isIncognito,
                                needsCamera = prompt.needsCamera,
                                needsMicrophone = prompt.needsMicrophone,
                                allowed = false
                            )
                        }
                        prompt.requests.forEach(::denyMediaRequestSafely)
                    }
                }
            }
        }
    }

    fun deliverFileChooserResult(uris: Array<Uri>?) {
        val pending = _pendingFileChooser.value ?: return
        _pendingFileChooser.value = null
        pending.filePathCallback.onReceiveValue(uris)
    }

    fun updateSearchEngine(engine: SearchEngine) {
        viewModelScope.launch { repository.setSearchEngine(engine) }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun updateJavaScriptEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setJavaScriptEnabled(enabled)
            refreshAllWebViewSettings()
        }
    }

    fun updateBlockPopups(enabled: Boolean) {
        viewModelScope.launch {
            repository.setBlockPopups(enabled)
            refreshAllWebViewSettings()
        }
    }

    fun updateHttpsOnly(enabled: Boolean) {
        viewModelScope.launch {
            repository.setHttpsOnly(enabled)
            refreshAllWebViewSettings()
        }
    }

    fun updateDoNotTrack(enabled: Boolean) {
        viewModelScope.launch { repository.setDoNotTrack(enabled) }
    }

    fun updateDefaultDesktopMode(enabled: Boolean) {
        viewModelScope.launch { repository.setDefaultDesktopMode(enabled) }
    }

    fun updateAskLocationPermission(enabled: Boolean) {
        viewModelScope.launch { repository.setAskLocationPermission(enabled) }
    }

    fun updateAskCameraMicPermission(enabled: Boolean) {
        viewModelScope.launch { repository.setAskCameraMicPermission(enabled) }
    }

    fun updateBlockScreenshotsInIncognito(enabled: Boolean) {
        viewModelScope.launch { repository.setBlockScreenshotsInIncognito(enabled) }
    }

    fun updateLockIncognitoWhenLeaving(enabled: Boolean) {
        incognitoLockState.onSettingChanged(enabled)
        _isIncognitoLocked.value = incognitoLockState.isLocked
        if (!enabled) {
            _attemptingOpenIncognito.value = false
            pendingIncognitoLaunchAfterUnlock = null
        }
        viewModelScope.launch { repository.setLockIncognitoWhenLeaving(enabled) }
    }

    fun clearBrowsingData(clearHistory: Boolean, clearCookies: Boolean, clearCache: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (clearHistory) {
                repository.clearHistory()
            }
            _continueWhereYouLeft.value = continueWhereYouLeftStore.clearAll()
        }
        webViewPool.clearAllBrowserData(clearCookies = clearCookies, clearCache = clearCache)
        emitSnackbar("Selected browsing data cleared")
    }

    private fun refreshAllWebViewSettings() {
        val currentSettings = settings.value
        _tabs.value.forEach { tab ->
            webViewPool.getWebView(tab.id)?.let { wv ->
                webViewPool.applySettings(wv, tab, currentSettings)
            }
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _tabs.update { list ->
            list.map { if (it.id == tabId) transform(it) else it }
        }
    }

    private fun emitSnackbar(message: String) {
        viewModelScope.launch {
            _snackbarEvents.emit(message)
        }
    }

    // --- WebViewCallbacks ---

    override fun onPageStarted(tabId: String, url: String) {
        recordWebPageOpenedIfValid(url)
        updateTab(tabId) {
            if (it.isStartPage) it
            else it.copy(
                url = url,
                isLoading = true,
                progress = 15,
                errorMessage = null,
                failingUrl = null
            )
        }
    }

    override fun onUserLinkNavigation(tabId: String, url: String) {
        if (url.isBlank()) return
        backNavigatingTabIds.remove(tabId)
        pendingUserPageLoadTabIds.add(tabId)
        if (tabId == _activeTabId.value && consumePendingFirstSessionSmartLinkAdIfEligible()) {
            AdMobManager.showInterstitialOrWaitThenOpen(
                activity = AdMobManager.currentResumedActivity(),
                lastInterstitialShownAtMs = persistedAdState.lastInterstitialShownAtMs,
                fullScreenTimestampsMs = persistedAdState.fullScreenTimestampsMs,
                reason = "smart_link_second_navigation_link",
                timeoutMs = 1_000L,
                canStillShow = { canShowInterstitialSafely(allowModalBypass = true) },
                onAdShown = ::handleInterstitialShown,
                onProceed = { adWasShown ->
                    if (adWasShown) {
                        pendingUserPageLoadTabIds.remove(tabId)
                    }
                }
            )
        }
    }

    override fun onPageFinished(
        tabId: String,
        url: String,
        title: String?,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (tab.isStartPage) return
        val wasBackNavigation = backNavigatingTabIds.remove(tabId)
        val wasUserInitiated = pendingUserPageLoadTabIds.remove(tabId) && !wasBackNavigation
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: UrlClassifier.extractHost(url)
        updateTab(tabId) {
            it.copy(
                url = url,
                title = resolvedTitle,
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
        capturePreviewForTab(tabId)
        val refreshedTab = _tabs.value.firstOrNull { it.id == tabId } ?: tab
        if (tabId == _activeTabId.value &&
            _destination.value == BrowserDestination.HOME &&
            !refreshedTab.isIncognito &&
            refreshedTab.errorMessage == null &&
            UrlClassifier.isValidExternalHttpUrl(url)
        ) {
            captureContinueWhereYouLeftSnapshot(refreshedTab)
        }
        if (tab.errorMessage == null && UrlClassifier.isValidExternalHttpUrl(url)) {
            markFirstSessionDoneIfNeeded()
        }
        if (wasUserInitiated &&
            tabId == _activeTabId.value &&
            tab.errorMessage == null &&
            _destination.value == BrowserDestination.HOME
        ) {
            val effConfig = effectiveAdConfig.value
            val (nextCount, nextDue) = AdPolicyEngine.onUserMainFramePageLoaded(
                currentCount = persistedAdState.userPageOpenCount,
                currentlyDue = persistedAdState.interstitialDue,
                frequency = effConfig.interstitialFrequency
            )
            persistedAdState = persistedAdState.copy(
                userPageOpenCount = nextCount,
                interstitialDue = nextDue
            )
            viewModelScope.launch(Dispatchers.IO) {
                repository.saveInterstitialCounterState(nextCount, nextDue)
            }
            if (BuildConfig.DEBUG) {
                Log.d(
                    "AtlasAds",
                    "user_page_load_counted | count=$nextCount freq=${effConfig.interstitialFrequency} due=$nextDue"
                )
            }
        }
        if (!tab.isIncognito && tab.errorMessage == null && lastRecordedHistoryByTab[tabId] != url) {
            lastRecordedHistoryByTab[tabId] = url
            viewModelScope.launch(Dispatchers.IO) {
                repository.recordHistoryVisit(
                    url = url,
                    title = resolvedTitle,
                    host = UrlClassifier.extractHost(url)
                )
            }
        }
    }

    override fun onProgressChanged(tabId: String, progress: Int, title: String?) {
        updateTab(tabId) { tab ->
            if (tab.isStartPage) tab
            else tab.copy(
                progress = progress,
                isLoading = progress in 1..99,
                title = title?.takeIf { it.isNotBlank() } ?: tab.title
            )
        }
    }

    override fun onReceivedError(tabId: String, failingUrl: String, description: String) {
        pendingUserPageLoadTabIds.remove(tabId)
        updateTab(tabId) {
            it.copy(
                isLoading = false,
                progress = 100,
                errorMessage = description,
                failingUrl = failingUrl
            )
        }
    }

    override fun onFindResult(tabId: String, activeMatchOrdinal: Int, numberOfMatches: Int) {
        if (tabId == activeTab.value.id) {
            _findInPage.update {
                it.copy(
                    activeMatchIndex = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0,
                    totalMatches = numberOfMatches
                )
            }
        }
    }

    override fun onDownloadRequested(prompt: DownloadPrompt) {
        _pendingDownloadPrompt.value = prompt
    }

    override fun onGeolocationPrompt(origin: String, callback: GeolocationPermissions.Callback) {
        if (!settings.value.askLocationPermission) {
            callback.invoke(origin, false, false)
            return
        }
        runOnMainThread {
            _pendingPermissionPrompt.value?.let(::answerPromptDenied)
            _pendingPermissionPrompt.value = WebPermissionPrompt.Geolocation(origin, callback)
        }
    }

    override fun onPermissionPrompt(request: PermissionRequest, isIncognito: Boolean) {
        runOnMainThread {
            if (!settings.value.askCameraMicPermission) {
                denyMediaRequestSafely(request)
                return@runOnMainThread
            }
            val resources = request.resources
            val needsCamera = resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
            val needsMic = resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
            if (!needsCamera && !needsMic) {
                denyMediaRequestSafely(request)
                return@runOnMainThread
            }

            val origin = request.origin?.toString().orEmpty()
            val hasCameraOs = hasOsPermission(Manifest.permission.CAMERA)
            val hasMicOs = hasOsPermission(Manifest.permission.RECORD_AUDIO)

            when (
                mediaPermissionMemory.evaluate(
                    origin = origin,
                    isIncognito = isIncognito,
                    needsCamera = needsCamera,
                    needsMicrophone = needsMic,
                    hasCameraOsPermission = hasCameraOs,
                    hasMicrophoneOsPermission = hasMicOs
                )
            ) {
                MediaPermissionDecision.GrantImmediately -> {
                    grantMediaRequestSafely(
                        request = request,
                        allowCamera = needsCamera && hasCameraOs,
                        allowMicrophone = needsMic && hasMicOs
                    )
                }
                MediaPermissionDecision.DenySilently -> {
                    denyMediaRequestSafely(request)
                }
                MediaPermissionDecision.ShowPrompt -> {
                    val existing = _pendingPermissionPrompt.value
                    if (existing is WebPermissionPrompt.MediaCapture &&
                        existing.isIncognito == isIncognito &&
                        MediaPermissionMemory.sameOrigin(existing.origin, origin)
                    ) {
                        if (existing.requests.none { it === request }) {
                            _pendingPermissionPrompt.value = existing.copy(
                                needsCamera = existing.needsCamera || needsCamera,
                                needsMicrophone = existing.needsMicrophone || needsMic,
                                requests = existing.requests + request
                            )
                        }
                    } else {
                        if (existing != null) {
                            answerPromptDenied(existing)
                        }
                        _pendingPermissionPrompt.value = WebPermissionPrompt.MediaCapture(
                            origin = origin,
                            isIncognito = isIncognito,
                            needsCamera = needsCamera,
                            needsMicrophone = needsMic,
                            requests = listOf(request)
                        )
                    }
                }
            }
        }
    }

    override fun onPermissionRequestCanceled(request: PermissionRequest) {
        runOnMainThread {
            val current = _pendingPermissionPrompt.value as? WebPermissionPrompt.MediaCapture ?: return@runOnMainThread
            if (current.requests.none { it === request || it == request }) return@runOnMainThread
            val remaining = current.requests.filterNot { it === request || it == request }
            if (remaining.isEmpty()) {
                _pendingPermissionPrompt.value = null
            } else {
                _pendingPermissionPrompt.value = current.copy(
                    needsCamera = remaining.any { PermissionRequest.RESOURCE_VIDEO_CAPTURE in it.resources },
                    needsMicrophone = remaining.any { PermissionRequest.RESOURCE_AUDIO_CAPTURE in it.resources },
                    requests = remaining
                )
            }
        }
    }

    private fun clearPendingIncognitoPermissionPrompt() {
        runOnMainThread {
            val current = _pendingPermissionPrompt.value
            if (current is WebPermissionPrompt.MediaCapture && current.isIncognito) {
                _pendingPermissionPrompt.value = null
                answerPromptDenied(current)
            }
        }
    }

    private fun answerPromptDenied(prompt: WebPermissionPrompt) {
        when (prompt) {
            is WebPermissionPrompt.Geolocation -> {
                runCatching { prompt.callback.invoke(prompt.origin, false, false) }
            }
            is WebPermissionPrompt.MediaCapture -> {
                prompt.requests.forEach(::denyMediaRequestSafely)
            }
        }
    }

    private fun grantMediaRequestSafely(
        request: PermissionRequest,
        allowCamera: Boolean,
        allowMicrophone: Boolean
    ) {
        val toGrant = MediaPermissionMemory.filterGrantableResources(
            requestedResources = request.resources,
            allowCamera = allowCamera,
            allowMicrophone = allowMicrophone
        )
        runCatching {
            if (toGrant.isNotEmpty()) {
                request.grant(toGrant)
            } else {
                request.deny()
            }
        }
    }

    private fun denyMediaRequestSafely(request: PermissionRequest) {
        runCatching { request.deny() }
    }

    private fun hasOsPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication<Application>().applicationContext,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    override fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        allowMultiple: Boolean,
        acceptTypes: Array<String>
    ) {
        _pendingFileChooser.value?.filePathCallback?.onReceiveValue(null)
        _pendingFileChooser.value = FileChooserRequest(
            filePathCallback = filePathCallback,
            allowMultiple = allowMultiple,
            acceptTypes = acceptTypes
        )
    }

    override fun onEnterFullscreenView(view: View, callback: WebChromeClient.CustomViewCallback) {
        _fullscreenWebView.value = FullscreenWebViewState(view = view, callback = callback)
    }

    override fun onExitFullscreenView() {
        _fullscreenWebView.value = null
    }

    override fun onOpenExternalUrl(url: String) {
        loadUrlInActiveTab(url)
    }

    override fun isHttpsOnlyEnabled(): Boolean = settings.value.httpsOnly

    override fun onExternalSystemLaunch(reason: String) {
        suppressIncognitoLock(reason)
    }

    fun onActivityPause() {
        incognitoLockState.onActivityPaused()
        if (_destination.value == BrowserDestination.HOME) {
            captureContinueWhereYouLeftSnapshot(activeTab.value)
        }
        webViewPool.pauseAll()
    }

    fun onActivityResume() {
        incognitoLockState.onActivityResumed()
        val current = activeTab.value
        val lockedIncognito = current.isIncognito && _isIncognitoLocked.value
        if (!current.isStartPage && _destination.value == BrowserDestination.HOME && !lockedIncognito) {
            webViewPool.resumeTab(current.id)
        }
    }

    fun showMessage(message: String) {
        emitSnackbar(message)
    }

    override fun onCleared() {
        super.onCleared()
        _pendingPermissionPrompt.value?.let(::answerPromptDenied)
        _pendingPermissionPrompt.value = null
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processLifecycleObserver)
        AdMobManager.setAppOpenBridge(null)
        _tabPreviews.value = emptyMap()
        (authRepository as? FirebaseAuthRepository)?.release()
        webViewPool.destroyAll()
    }
}

class BrowserViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val db = BrowserDatabase.getInstance(application)
        val prefs = BrowserPreferences(application)
        val repo = BrowserRepository(
            bookmarkDao = db.bookmarkDao(),
            historyDao = db.historyDao(),
            downloadDao = db.downloadDao(),
            shortcutDao = db.shortcutDao(),
            preferences = prefs
        )
        val firebaseProvider = FirebaseClientProvider(application)
        val functionsGateway = FirebaseFunctionsGateway(firebaseProvider)
        val remoteDiscoverSource = FirestoreDiscoverContentSource(
            firebaseProvider = firebaseProvider,
            deviceCountryProvider = { DeviceCountryResolver.resolveCountryCode(application) }
        )
        val discoverRepo = DiscoverRepository(
            remoteSource = remoteDiscoverSource,
            isRemoteConfigured = { firebaseProvider.availability.isConfigured }
        )
        return BrowserViewModel(
            application = application,
            repository = repo,
            discoverRepository = discoverRepo,
            firebaseProvider = firebaseProvider,
            authRepository = FirebaseAuthRepository(firebaseProvider),
            userProfileRepository = FirestoreUserProfileRepository(firebaseProvider),
            remoteShortcutRepository = FirestoreShortcutRepository(firebaseProvider),
            remoteConfigRepository = FirestoreRemoteConfigRepository(firebaseProvider),
            analyticsTracker = BrowserAnalyticsTracker(firebaseProvider),
            notificationRepository = NotificationRepository(
                preferencesStore = prefs,
                fcmGateway = FirebaseMessagingGateway(firebaseProvider),
                backendGateway = FirebaseNotificationBackendGateway(functionsGateway)
            ),
            smartLinkResolver = FirebaseSmartLinkRepository(firebaseProvider, functionsGateway),
            installReferrerSource = PlayInstallReferrerSource(application)
        ) as T
    }
}
