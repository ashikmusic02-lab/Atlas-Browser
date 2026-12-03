package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.BrowserDestination
import com.example.browser.WebPermissionPrompt
import com.example.data.preferences.ThemeMode
import com.example.ui.components.AddBookmarkDialog
import com.example.ui.components.AddShortcutDialog
import com.example.ui.components.BrowserTopBar
import com.example.ui.components.ClearBrowsingDataDialog
import com.example.ui.components.DownloadConfirmationDialog
import com.example.ui.components.WebPageControlBar
import com.example.ui.components.WebPermissionDialog
import com.example.ui.components.WebViewViewport
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.DiscoverDetailSheet
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HistorySheet
import com.example.ui.screens.HomeStartScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabSwitcherOverlay
import com.example.ui.theme.AtlasBrowserTheme

@Composable
fun AtlasBrowserApp(viewModel: BrowserViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val showTabSwitcher by viewModel.showTabSwitcher.collectAsStateWithLifecycle()
    val showHistorySheet by viewModel.showHistorySheet.collectAsStateWithLifecycle()
    val findInPage by viewModel.findInPage.collectAsStateWithLifecycle()
    val suggestions by viewModel.omniboxSuggestions.collectAsStateWithLifecycle()
    val isBookmarked by viewModel.isActiveUrlBookmarked.collectAsStateWithLifecycle()
    val displayShortcuts by viewModel.displayShortcuts.collectAsStateWithLifecycle()
    val authUiState by viewModel.authUiState.collectAsStateWithLifecycle()
    val recentSites by viewModel.recentSites.collectAsStateWithLifecycle()
    val discoverUiState by viewModel.discoverUiState.collectAsStateWithLifecycle()
    val isDiscoverRefreshing by viewModel.isDiscoverRefreshing.collectAsStateWithLifecycle()
    val discoverItems by viewModel.discoverItems.collectAsStateWithLifecycle()
    val discoverPreviewItems by viewModel.discoverPreviewItems.collectAsStateWithLifecycle()
    val selectedDiscoverCategory by viewModel.selectedDiscoverCategory.collectAsStateWithLifecycle()
    val discoverSearchQuery by viewModel.discoverSearchQuery.collectAsStateWithLifecycle()
    val selectedDiscoverDetail by viewModel.selectedDiscoverDetailItem.collectAsStateWithLifecycle()
    val remoteAppConfig by viewModel.remoteAppConfig.collectAsStateWithLifecycle()
    val activeAnnouncementBanner by viewModel.activeAnnouncementBanner.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val pendingDownload by viewModel.pendingDownloadPrompt.collectAsStateWithLifecycle()
    val pendingPermission by viewModel.pendingPermissionPrompt.collectAsStateWithLifecycle()
    val pendingFileChooser by viewModel.pendingFileChooser.collectAsStateWithLifecycle()
    val smartLinkNotice by viewModel.smartLinkNotice.collectAsStateWithLifecycle()
    val isResolvingSmartLink by viewModel.isResolvingSmartLink.collectAsStateWithLifecycle()
    val notificationPreferences by viewModel.notificationPreferences.collectAsStateWithLifecycle()
    val notificationPermissionState by viewModel.notificationPermissionState.collectAsStateWithLifecycle()
    val foregroundNotification by viewModel.foregroundNotification.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showAddShortcutDialog by remember { mutableStateOf(false) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Zero-permission Storage Access Framework file pickers for WebView <input type="file">
    val singleDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.deliverFileChooserResult(uri?.let { arrayOf(it) })
    }

    val multiDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.deliverFileChooserResult(
            if (uris.isEmpty()) null else uris.toTypedArray()
        )
    }

    LaunchedEffect(pendingFileChooser) {
        val req = pendingFileChooser ?: return@LaunchedEffect
        val mimeFilter = req.acceptTypes.filter { it.isNotBlank() }.toTypedArray()
            .ifEmpty { arrayOf("*/*") }
        if (req.allowMultiple) {
            multiDocLauncher.launch(mimeFilter)
        } else {
            singleDocLauncher.launch(mimeFilter)
        }
    }

    // Runtime permission launchers for site permission requests
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.resolvePermissionPrompt(granted)
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        viewModel.resolvePermissionPrompt(allGranted)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onNotificationPermissionResult(granted)
    }

    val requestOrOpenNotificationSettings: () -> Unit = {
        val currentState = notificationPermissionState
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !currentState.osPermissionGranted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            runCatching { context.startActivity(settingsIntent) }
                .onFailure { runCatching { context.startActivity(fallbackIntent) } }
        }
    }

    val shareActivePage: () -> Unit = {
        if (!activeTab.isStartPage && activeTab.url.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                putExtra(Intent.EXTRA_TEXT, activeTab.url)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share link"))
        }
    }

    // Back navigation handling
    BackHandler(enabled = selectedDiscoverDetail != null) {
        viewModel.openDiscoverDetail(null)
    }
    BackHandler(enabled = selectedDiscoverDetail == null && findInPage.isVisible) {
        viewModel.toggleFindInPage(false)
    }
    BackHandler(
        enabled = selectedDiscoverDetail == null &&
            !findInPage.isVisible &&
            destination != BrowserDestination.HOME
    ) {
        viewModel.selectDestination(BrowserDestination.HOME)
    }
    BackHandler(
        enabled = !findInPage.isVisible &&
            destination == BrowserDestination.HOME &&
            !activeTab.isStartPage &&
            !showTabSwitcher &&
            !showHistorySheet
    ) {
        viewModel.goBackInActiveTab()
    }

    val isDarkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    AtlasBrowserTheme(darkTheme = isDarkTheme) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    Column {
                        if (destination == BrowserDestination.HOME) {
                            BrowserTopBar(
                                activeTab = activeTab,
                                tabCount = tabs.size,
                                isBookmarked = isBookmarked,
                                searchEngine = settings.searchEngine,
                                suggestions = suggestions,
                                onFocusChanged = viewModel::updateOmniboxFocus,
                                onDraftChanged = viewModel::updateOmniboxDraft,
                                onSubmitInput = viewModel::submitOmniboxInput,
                                onReloadOrStop = viewModel::reloadOrStopActiveTab,
                                onOpenTabSwitcher = { viewModel.setTabSwitcherVisible(true) },
                                onNewTab = { incognito -> viewModel.createNewTab(incognito) },
                                onToggleBookmark = viewModel::toggleBookmarkForActiveTab,
                                onToggleDesktopMode = viewModel::toggleDesktopModeForActiveTab,
                                onOpenFindInPage = { viewModel.toggleFindInPage(true) },
                                onShareUrl = shareActivePage,
                                onOpenHistory = { viewModel.setHistorySheetVisible(true) },
                                onGoHome = viewModel::goHomeInActiveTab,
                                modifier = Modifier.statusBarsPadding()
                            )
                        }
                        if (isResolvingSmartLink) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (destination != BrowserDestination.HOME) {
                                            Modifier.statusBarsPadding()
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .testTag("smart_link_loading_progress")
                            )
                        }
                        foregroundNotification?.let { fgPayload ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (destination != BrowserDestination.HOME && !isResolvingSmartLink) {
                                            Modifier.statusBarsPadding()
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("foreground_notification_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Notifications,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = fgPayload.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = fgPayload.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = { viewModel.openForegroundNotification(fgPayload) },
                                        modifier = Modifier.testTag("foreground_notification_open")
                                    ) {
                                        Text("Open")
                                    }
                                    TextButton(
                                        onClick = viewModel::dismissForegroundNotification,
                                        modifier = Modifier.testTag("foreground_notification_dismiss")
                                    ) {
                                        Text("Dismiss")
                                    }
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    Column {
                        if (destination == BrowserDestination.HOME && !activeTab.isStartPage) {
                            WebPageControlBar(
                                activeTab = activeTab,
                                isBookmarked = isBookmarked,
                                onBack = { viewModel.goBackInActiveTab() },
                                onForward = viewModel::goForwardInActiveTab,
                                onHome = viewModel::goHomeInActiveTab,
                                onToggleBookmark = viewModel::toggleBookmarkForActiveTab,
                                onShare = shareActivePage
                            )
                        }
                        if (!useNavigationRail) {
                            AtlasBottomNavigationBar(
                                current = destination,
                                onSelect = viewModel::selectDestination
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail) {
                        AtlasNavigationRail(
                            current = destination,
                            onSelect = viewModel::selectDestination,
                            modifier = Modifier.fillMaxHeight()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(
                                if (destination != BrowserDestination.HOME) {
                                    Modifier.statusBarsPadding()
                                } else Modifier
                            )
                    ) {
                        when (destination) {
                            BrowserDestination.HOME -> {
                                if (activeTab.isStartPage) {
                                    HomeStartScreen(
                                        isIncognito = activeTab.isIncognito,
                                        shortcuts = displayShortcuts,
                                        recentSites = recentSites,
                                        discoverPreview = discoverPreviewItems,
                                        announcementBanner = activeAnnouncementBanner,
                                        maintenanceMode = remoteAppConfig.maintenanceMode,
                                        onDismissAnnouncement = viewModel::dismissAnnouncementBanner,
                                        onOpenUrl = { url, title ->
                                            viewModel.loadUrlInActiveTab(url, title)
                                        },
                                        onOpenNewIncognitoTab = {
                                            viewModel.createNewTab(incognito = true)
                                        },
                                        onAddShortcutClick = { showAddShortcutDialog = true },
                                        onDeleteShortcut = viewModel::deleteShortcut,
                                        onSeeAllDiscover = {
                                            viewModel.selectDestination(BrowserDestination.DISCOVER)
                                        },
                                        onOpenHistory = {
                                            viewModel.setHistorySheetVisible(true)
                                        }
                                    )
                                } else {
                                    WebViewViewport(
                                        tab = activeTab,
                                        settings = settings,
                                        webViewPool = viewModel.webViewPool,
                                        callbacks = viewModel,
                                        findInPage = findInPage,
                                        onFindQueryChange = viewModel::updateFindQuery,
                                        onFindNext = viewModel::findNextMatch,
                                        onCloseFindInPage = { viewModel.toggleFindInPage(false) },
                                        onRetry = viewModel::retryFailedPage,
                                        onGoHome = viewModel::goHomeInActiveTab
                                    )
                                }
                            }

                            BrowserDestination.DISCOVER -> {
                                DiscoverScreen(
                                    uiState = discoverUiState,
                                    filteredItems = discoverItems,
                                    selectedCategory = selectedDiscoverCategory,
                                    searchQuery = discoverSearchQuery,
                                    discoverEnabled = remoteAppConfig.discoverEnabled,
                                    featuredSectionEnabled = remoteAppConfig.featuredSectionEnabled,
                                    isRefreshing = isDiscoverRefreshing,
                                    onSelectCategory = viewModel::selectDiscoverCategory,
                                    onSearchQueryChange = viewModel::updateDiscoverSearchQuery,
                                    onClearFilters = viewModel::clearDiscoverFilters,
                                    onRefresh = viewModel::refreshDiscover,
                                    onSelectDiscoverItem = { item ->
                                        viewModel.openDiscoverDetail(item)
                                    },
                                    onQuickOpenItem = { item ->
                                        viewModel.openDiscoverDestination(item, inNewTab = false)
                                    }
                                )
                            }

                            BrowserDestination.DOWNLOADS -> {
                                DownloadsScreen(
                                    downloads = downloads,
                                    onRefresh = viewModel::refreshDownloadStatuses,
                                    onDeleteRecord = viewModel::deleteDownloadRecord
                                )
                            }

                            BrowserDestination.BOOKMARKS -> {
                                BookmarksScreen(
                                    bookmarks = bookmarks,
                                    onOpenUrl = { url, title ->
                                        viewModel.loadUrlInActiveTab(url, title)
                                    },
                                    onDeleteBookmark = viewModel::deleteBookmark,
                                    onAddBookmarkClick = { showAddBookmarkDialog = true },
                                    onOpenHistory = { viewModel.setHistorySheetVisible(true) }
                                )
                            }

                            BrowserDestination.SETTINGS -> {
                                SettingsScreen(
                                    settings = settings,
                                    notificationPreferences = notificationPreferences,
                                    notificationPermissionState = notificationPermissionState,
                                    authUiState = authUiState,
                                    firebaseAvailability = viewModel.firebaseAvailability,
                                    onGoogleSignIn = {
                                        viewModel.signInWithGoogle(context.findActivity() ?: context)
                                    },
                                    onSignOut = { viewModel.signOut(context) },
                                    onSyncCloud = viewModel::refreshDiscover,
                                    onRequestNotificationPermission = requestOrOpenNotificationSettings,
                                    onToggleGeneralNotifications = { enabled ->
                                        viewModel.updateGeneralNotificationsEnabled(enabled)
                                        if (enabled &&
                                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !notificationPermissionState.osPermissionGranted
                                        ) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onToggleDiscoverNotifications = { enabled ->
                                        viewModel.updateDiscoverNotificationsEnabled(enabled)
                                        if (enabled &&
                                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !notificationPermissionState.osPermissionGranted
                                        ) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onTogglePromotionalNotifications = { enabled ->
                                        viewModel.updatePromotionalNotificationsEnabled(enabled)
                                        if (enabled &&
                                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !notificationPermissionState.osPermissionGranted
                                        ) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onSelectSearchEngine = viewModel::updateSearchEngine,
                                    onSelectThemeMode = viewModel::updateThemeMode,
                                    onToggleJavaScript = viewModel::updateJavaScriptEnabled,
                                    onToggleBlockPopups = viewModel::updateBlockPopups,
                                    onToggleHttpsOnly = viewModel::updateHttpsOnly,
                                    onToggleDoNotTrack = viewModel::updateDoNotTrack,
                                    onToggleDefaultDesktopMode = viewModel::updateDefaultDesktopMode,
                                    onToggleAskLocation = viewModel::updateAskLocationPermission,
                                    onToggleAskCameraMic = viewModel::updateAskCameraMicPermission,
                                    onOpenHistory = { viewModel.setHistorySheetVisible(true) },
                                    onOpenClearDataDialog = { showClearDataDialog = true }
                                )
                            }
                        }
                    }
                }
            }

            if (showTabSwitcher) {
                TabSwitcherOverlay(
                    tabs = tabs,
                    activeTabId = activeTab.id,
                    onSelectTab = viewModel::selectTab,
                    onCloseTab = viewModel::closeTab,
                    onNewTab = { incognito -> viewModel.createNewTab(incognito) },
                    onCloseAllTabs = { viewModel.closeAllTabs(incognitoOnly = false) },
                    onDismiss = { viewModel.setTabSwitcherVisible(false) }
                )
            }

            if (showHistorySheet) {
                HistorySheet(
                    history = history,
                    onOpenUrl = { url, title -> viewModel.loadUrlInActiveTab(url, title) },
                    onDeleteItem = viewModel::deleteHistoryItem,
                    onClearAll = viewModel::clearHistory,
                    onDismiss = { viewModel.setHistorySheetVisible(false) }
                )
            }

            pendingDownload?.let { prompt ->
                DownloadConfirmationDialog(
                    prompt = prompt,
                    onConfirm = { viewModel.confirmDownload(prompt) },
                    onDismiss = viewModel::dismissDownloadPrompt
                )
            }

            pendingPermission?.let { prompt ->
                WebPermissionDialog(
                    prompt = prompt,
                    onAllow = {
                        when (prompt) {
                            is WebPermissionPrompt.Geolocation -> {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    viewModel.resolvePermissionPrompt(true)
                                } else {
                                    locationPermissionLauncher.launch(
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                }
                            }
                            is WebPermissionPrompt.MediaCapture -> {
                                val needed = buildList {
                                    if (prompt.needsCamera) add(Manifest.permission.CAMERA)
                                    if (prompt.needsMicrophone) add(Manifest.permission.RECORD_AUDIO)
                                }
                                val missing = needed.filter {
                                    ContextCompat.checkSelfPermission(context, it) !=
                                        PackageManager.PERMISSION_GRANTED
                                }
                                if (missing.isEmpty()) {
                                    viewModel.resolvePermissionPrompt(true)
                                } else {
                                    mediaPermissionLauncher.launch(missing.toTypedArray())
                                }
                            }
                        }
                    },
                    onDeny = { viewModel.resolvePermissionPrompt(false) }
                )
            }

            if (showAddShortcutDialog) {
                AddShortcutDialog(
                    onAdd = { title, url ->
                        viewModel.addShortcut(title, url)
                        showAddShortcutDialog = false
                    },
                    onDismiss = { showAddShortcutDialog = false }
                )
            }

            if (showAddBookmarkDialog) {
                AddBookmarkDialog(
                    initialTitle = if (!activeTab.isStartPage) activeTab.title else "",
                    initialUrl = if (!activeTab.isStartPage) activeTab.url else "",
                    onAdd = { title, url, folder ->
                        viewModel.addManualBookmark(title, url, folder)
                        showAddBookmarkDialog = false
                    },
                    onDismiss = { showAddBookmarkDialog = false }
                )
            }

            if (showClearDataDialog) {
                ClearBrowsingDataDialog(
                    onClear = { clearHistory, clearCookies, clearCache ->
                        viewModel.clearBrowsingData(clearHistory, clearCookies, clearCache)
                        showClearDataDialog = false
                    },
                    onDismiss = { showClearDataDialog = false }
                )
            }

            selectedDiscoverDetail?.let { detailItem ->
                DiscoverDetailSheet(
                    item = detailItem,
                    onDismiss = { viewModel.openDiscoverDetail(null) },
                    onOpenInBrowser = { item ->
                        viewModel.openDiscoverDestination(item, inNewTab = false)
                    },
                    onOpenInNewTab = { item ->
                        viewModel.openDiscoverDestination(item, inNewTab = true)
                    }
                )
            }

            smartLinkNotice?.let { notice ->
                AlertDialog(
                    onDismissRequest = viewModel::dismissSmartLinkNotice,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.LinkOff,
                            contentDescription = null
                        )
                    },
                    title = { Text(notice.title) },
                    text = { Text(notice.message) },
                    confirmButton = {
                        if (notice.canRetry) {
                            TextButton(
                                onClick = { viewModel.retrySmartLink(notice.linkId) },
                                modifier = Modifier.testTag("smart_link_retry_button")
                            ) {
                                Text("Retry")
                            }
                        } else {
                            TextButton(
                                onClick = viewModel::dismissSmartLinkNotice,
                                modifier = Modifier.testTag("smart_link_ok_button")
                            ) {
                                Text("OK")
                            }
                        }
                    },
                    dismissButton = if (notice.canRetry) {
                        {
                            TextButton(
                                onClick = viewModel::dismissSmartLinkNotice,
                                modifier = Modifier.testTag("smart_link_dismiss_button")
                            ) {
                                Text("Dismiss")
                            }
                        }
                    } else null
                )
            }
        }
    }
}


@Composable
private fun AtlasBottomNavigationBar(
    current: BrowserDestination,
    onSelect: (BrowserDestination) -> Unit
) {
    NavigationBar {
        BrowserDestination.entries.forEach { dest ->
            val selected = current == dest
            val (selectedIcon, unselectedIcon) = destinationIcons(dest)
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(dest) },
                icon = {
                    Icon(
                        imageVector = if (selected) selectedIcon else unselectedIcon,
                        contentDescription = dest.label
                    )
                },
                label = { Text(dest.label, maxLines = 1) },
                modifier = Modifier.testTag("bottom_nav_${dest.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun AtlasNavigationRail(
    current: BrowserDestination,
    onSelect: (BrowserDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationRail(modifier = modifier) {
        BrowserDestination.entries.forEach { dest ->
            val selected = current == dest
            val (selectedIcon, unselectedIcon) = destinationIcons(dest)
            NavigationRailItem(
                selected = selected,
                onClick = { onSelect(dest) },
                icon = {
                    Icon(
                        imageVector = if (selected) selectedIcon else unselectedIcon,
                        contentDescription = dest.label
                    )
                },
                label = { Text(dest.label) },
                modifier = Modifier.testTag("rail_nav_${dest.name.lowercase()}")
            )
        }
    }
}

private fun destinationIcons(dest: BrowserDestination) = when (dest) {
    BrowserDestination.HOME -> Icons.Filled.Home to Icons.Outlined.Home
    BrowserDestination.DISCOVER -> Icons.Filled.Explore to Icons.Outlined.Explore
    BrowserDestination.DOWNLOADS -> Icons.Filled.Download to Icons.Outlined.Download
    BrowserDestination.BOOKMARKS -> Icons.Filled.Bookmark to Icons.Outlined.BookmarkBorder
    BrowserDestination.SETTINGS -> Icons.Filled.Settings to Icons.Outlined.Settings
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
