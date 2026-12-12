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
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.ads.AdMobBannerView
import com.example.browser.BrowserDestination
import com.example.browser.DefaultBrowserHelper
import com.example.browser.DefaultBrowserPromptPolicy
import com.example.browser.IncognitoLockState
import com.example.browser.WebPermissionPrompt
import com.example.data.preferences.ThemeMode
import com.example.ui.components.AddBookmarkDialog
import com.example.ui.components.AddShortcutDialog
import com.example.ui.components.BrowserTopBar
import com.example.ui.components.ClearBrowsingDataDialog
import com.example.ui.components.DefaultBrowserPromptSheet
import com.example.ui.components.DownloadConfirmationDialog
import com.example.ui.components.WebPermissionDialog
import com.example.ui.components.WebViewViewport
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.DeviceAuthSupport
import com.example.ui.screens.DiscoverDetailSheet
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HistorySheet
import com.example.ui.screens.HomeStartScreen
import com.example.ui.screens.IncognitoLockOverlay
import com.example.ui.screens.LegalDocument
import com.example.ui.screens.LegalDocumentReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabSwitcherOverlay
import com.example.ui.screens.UjanSplashScreen
import com.example.ui.theme.AtlasBrowserTheme
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoMuted
import com.example.ui.theme.IncognitoOnSurface
import com.example.ui.theme.IncognitoSurface

@Composable
fun AtlasBrowserApp(viewModel: BrowserViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val showTabSwitcher by viewModel.showTabSwitcher.collectAsStateWithLifecycle()
    val tabPreviews by viewModel.tabPreviews.collectAsStateWithLifecycle()
    val showHistorySheet by viewModel.showHistorySheet.collectAsStateWithLifecycle()
    val findInPage by viewModel.findInPage.collectAsStateWithLifecycle()
    val suggestions by viewModel.omniboxSuggestions.collectAsStateWithLifecycle()
    val isBookmarked by viewModel.isActiveUrlBookmarked.collectAsStateWithLifecycle()
    val displayShortcuts by viewModel.displayShortcuts.collectAsStateWithLifecycle()
    val continueWhereYouLeft by viewModel.continueWhereYouLeft.collectAsStateWithLifecycle()
    val aiModeUrl by viewModel.aiModeUrl.collectAsStateWithLifecycle()
    val fullscreenWebView by viewModel.fullscreenWebView.collectAsStateWithLifecycle()
    val authUiState by viewModel.authUiState.collectAsStateWithLifecycle()
    val discoverUiState by viewModel.discoverUiState.collectAsStateWithLifecycle()
    val isDiscoverRefreshing by viewModel.isDiscoverRefreshing.collectAsStateWithLifecycle()
    val discoverItems by viewModel.discoverItems.collectAsStateWithLifecycle()
    val discoverPreviewItems by viewModel.discoverPreviewItems.collectAsStateWithLifecycle()
    val selectedDiscoverCategory by viewModel.selectedDiscoverCategory.collectAsStateWithLifecycle()
    val discoverSearchQuery by viewModel.discoverSearchQuery.collectAsStateWithLifecycle()
    val selectedDiscoverDetail by viewModel.selectedDiscoverDetailItem.collectAsStateWithLifecycle()
    val remoteAppConfig by viewModel.remoteAppConfig.collectAsStateWithLifecycle()
    val remoteConfigVerified by viewModel.isRemoteConfigVerified.collectAsStateWithLifecycle()
    val effectiveAdConfig by viewModel.effectiveAdConfig.collectAsStateWithLifecycle()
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
    val showColdStartSplash by viewModel.showColdStartSplash.collectAsStateWithLifecycle()
    val isAppReadyForSplash by viewModel.isAppReadyForSplash.collectAsStateWithLifecycle()
    val skipSplashMinHoldForExternalLink by viewModel.skipSplashMinHoldForExternalLink.collectAsStateWithLifecycle()
    val isDefaultBrowser by viewModel.isDefaultBrowser.collectAsStateWithLifecycle()
    val defaultBrowserPromptState by viewModel.defaultBrowserPromptState.collectAsStateWithLifecycle()
    val isRequestingDefaultBrowserFromPrompt by viewModel.isRequestingDefaultBrowserFromPrompt.collectAsStateWithLifecycle()
    val isInterstitialLoadingOrShowing by com.example.ads.AdMobManager.isInterstitialLoadingOrShowing.collectAsStateWithLifecycle()
    val tabSwitcherShowingIncognito by viewModel.tabSwitcherShowingIncognito.collectAsStateWithLifecycle()
    val isIncognitoLocked by viewModel.isIncognitoLocked.collectAsStateWithLifecycle()
    val showIncognitoLockOverlay by viewModel.showIncognitoLockOverlay.collectAsStateWithLifecycle()
    val isIncognitoMultiProfileSupported by viewModel.isIncognitoMultiProfileSupported.collectAsStateWithLifecycle()
    val hostActivity = remember(context) { context.findActivity() }

    val snackbarHostState = remember { SnackbarHostState() }
    var showAddShortcutDialog by remember { mutableStateOf(false) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var activeLegalDocument by remember { mutableStateOf<LegalDocument?>(null) }
    var pendingDefaultBrowserFromPrompt by remember { mutableStateOf(false) }
    var omniboxFocusTrigger by remember { mutableIntStateOf(0) }
    var lastBackPressTimeMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(remoteAppConfig.discoverEnabled, destination) {
        if (!remoteAppConfig.discoverEnabled && destination == BrowserDestination.DISCOVER) {
            viewModel.selectDestination(BrowserDestination.HOME)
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
        com.example.ads.AdMobManager.suppressNextAppOpen("file_picker")
        viewModel.suppressIncognitoLock("file_picker")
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
        val anyGranted = results.values.any { it }
        if (anyGranted) {
            viewModel.resolvePermissionPrompt(allow = true)
        } else {
            viewModel.resolvePermissionPrompt(allow = false, rememberBlockDecision = false)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onNotificationPermissionResult(granted)
    }

    val confirmCredentialLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onIncognitoUnlockSucceeded()
        } else {
            viewModel.onIncognitoUnlockFailedOrCancelled()
        }
    }

    val defaultBrowserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val fromPrompt = pendingDefaultBrowserFromPrompt
        pendingDefaultBrowserFromPrompt = false
        viewModel.onDefaultBrowserRequestResult(
            fromPromptSheet = fromPrompt,
            resultCode = result.resultCode
        )
    }

    val launchDefaultBrowserRequest: (Boolean) -> Unit = { fromPromptSheet ->
        pendingDefaultBrowserFromPrompt = fromPromptSheet
        if (fromPromptSheet) {
            viewModel.beginDefaultBrowserPromptRequest()
        }
        DefaultBrowserHelper.launchDefaultBrowserRequest(
            context = context,
            launcher = defaultBrowserLauncher,
            onBeforeSystemLaunch = {
                com.example.ads.AdMobManager.suppressNextAppOpen("default_browser")
                viewModel.suppressIncognitoLock("default_browser")
            },
            onFallbackMessage = { msg ->
                pendingDefaultBrowserFromPrompt = false
                if (fromPromptSheet) {
                    viewModel.onDefaultBrowserRequestResult(
                        fromPromptSheet = true,
                        resultCode = Activity.RESULT_CANCELED
                    )
                }
                viewModel.showMessage(msg)
            }
        )
    }

    val triggerIncognitoUnlockPrompt: () -> Unit = {
        val fragmentActivity = hostActivity as? FragmentActivity
        if (fragmentActivity != null) {
            DeviceAuthSupport.launchIncognitoAuthPrompt(
                activity = fragmentActivity,
                confirmCredentialLauncher = confirmCredentialLauncher,
                onStartSystemPrompt = {
                    com.example.ads.AdMobManager.suppressNextAppOpen("biometric_prompt")
                    viewModel.suppressIncognitoLock("biometric_prompt")
                },
                onSuccess = viewModel::onIncognitoUnlockSucceeded,
                onFailureOrCancel = viewModel::onIncognitoUnlockFailedOrCancelled
            )
        }
    }

    var hasAutoPromptedLockOverlay by remember { mutableStateOf(false) }
    LaunchedEffect(showIncognitoLockOverlay, showColdStartSplash) {
        if (showIncognitoLockOverlay && !showColdStartSplash) {
            if (!hasAutoPromptedLockOverlay) {
                hasAutoPromptedLockOverlay = true
                triggerIncognitoUnlockPrompt()
            }
        } else if (!showIncognitoLockOverlay) {
            hasAutoPromptedLockOverlay = false
        }
    }

    LaunchedEffect(isIncognitoLocked, showIncognitoLockOverlay) {
        if (isIncognitoLocked || showIncognitoLockOverlay) {
            viewModel.pauseIncognitoWebViews()
        }
    }

    val shouldSecureWindow = IncognitoLockState.shouldSetFlagSecure(
        blockScreenshotsInIncognito = settings.blockScreenshotsInIncognito,
        lockOverlayVisible = showIncognitoLockOverlay,
        destinationIsHome = destination == BrowserDestination.HOME,
        activeTabIsIncognito = activeTab.isIncognito,
        tabSwitcherVisible = showTabSwitcher,
        tabSwitcherShowingIncognito = tabSwitcherShowingIncognito
    )
    val mainActivity = hostActivity as? MainActivity
    LaunchedEffect(mainActivity, shouldSecureWindow) {
        mainActivity?.updateSecureWindowFlag(shouldSecureWindow)
    }

    val requestOrOpenNotificationSettings: () -> Unit = {
        val currentState = notificationPermissionState
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !currentState.osPermissionGranted) {
            com.example.ads.AdMobManager.suppressNextAppOpen("notification_permission")
            viewModel.suppressIncognitoLock("notification_permission")
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            com.example.ads.AdMobManager.suppressNextAppOpen("notification_settings")
            viewModel.suppressIncognitoLock("notification_settings")
            runCatching { context.startActivity(settingsIntent) }
                .onFailure { runCatching { context.startActivity(fallbackIntent) } }
        }
    }

    val shareActivePage: () -> Unit = {
        if (!activeTab.isStartPage && activeTab.url.isNotBlank()) {
            com.example.ads.AdMobManager.suppressNextAppOpen("share_sheet")
            viewModel.suppressIncognitoLock("share_sheet")
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                putExtra(Intent.EXTRA_TEXT, activeTab.url)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share link"))
        }
    }

    val isBrowsingWebPage = destination == BrowserDestination.HOME && !activeTab.isStartPage

    // Section 9: Adaptive Banner appears ONLY on website pages, never on Home, Discover, or during splash
    val showBottomBannerSlot = !showColdStartSplash &&
        isBrowsingWebPage &&
        remoteConfigVerified &&
        effectiveAdConfig.adsEnabled &&
        effectiveAdConfig.bannerEnabled

    // Back navigation priority order:
    // 1. Fullscreen WebView video
    BackHandler(enabled = fullscreenWebView != null) {
        viewModel.exitFullscreenVideo()
    }
    // 2. Discover detail sheet
    BackHandler(enabled = fullscreenWebView == null && selectedDiscoverDetail != null) {
        viewModel.openDiscoverDetail(null)
    }
    // 3. Find in page bar
    BackHandler(enabled = fullscreenWebView == null && selectedDiscoverDetail == null && findInPage.isVisible) {
        viewModel.toggleFindInPage(false)
    }
    // 4. Secondary app tabs -> return to Home
    BackHandler(
        enabled = fullscreenWebView == null &&
            activeLegalDocument == null &&
            selectedDiscoverDetail == null &&
            !findInPage.isVisible &&
            destination != BrowserDestination.HOME
    ) {
        viewModel.selectDestination(BrowserDestination.HOME)
    }
    // 5. WebView back / return to Home
    BackHandler(
        enabled = fullscreenWebView == null &&
            activeLegalDocument == null &&
            selectedDiscoverDetail == null &&
            !findInPage.isVisible &&
            destination == BrowserDestination.HOME &&
            !activeTab.isStartPage &&
            !showTabSwitcher &&
            !showHistorySheet
    ) {
        viewModel.goBackInActiveTab(hostActivity)
    }
    // 6. Double-back on Home screen exits safely
    BackHandler(
        enabled = fullscreenWebView == null &&
            activeLegalDocument == null &&
            selectedDiscoverDetail == null &&
            !findInPage.isVisible &&
            destination == BrowserDestination.HOME &&
            activeTab.isStartPage &&
            !showTabSwitcher &&
            !showHistorySheet
    ) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressTimeMs <= 2000L) {
            hostActivity?.finish()
        } else {
            lastBackPressTimeMs = now
            Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
        }
    }

    val isDarkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val componentActivity = hostActivity as? ComponentActivity
    LaunchedEffect(componentActivity, showColdStartSplash, showIncognitoLockOverlay, isDarkTheme) {
        componentActivity?.let { activity ->
            if (showColdStartSplash || showIncognitoLockOverlay || isDarkTheme) {
                activity.enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                )
            } else {
                activity.enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    ),
                    navigationBarStyle = SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                )
            }
        }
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
                                focusTrigger = omniboxFocusTrigger,
                                onFocusChanged = viewModel::updateOmniboxFocus,
                                onDraftChanged = viewModel::updateOmniboxDraft,
                                onSubmitInput = viewModel::submitOmniboxInput,
                                onReloadOrStop = viewModel::reloadOrStopActiveTab,
                                onOpenTabSwitcher = { viewModel.setTabSwitcherVisible(true, hostActivity) },
                                onNewTab = { incognito -> viewModel.createNewTab(incognito = incognito, activity = hostActivity) },
                                onToggleBookmark = viewModel::toggleBookmarkForActiveTab,
                                onToggleDesktopMode = viewModel::toggleDesktopModeForActiveTab,
                                onOpenFindInPage = { viewModel.toggleFindInPage(true) },
                                onShareUrl = shareActivePage,
                                onAddToHomeScreen = { viewModel.addToHomeScreenForActiveTab(context) },
                                onOpenHistory = { viewModel.setHistorySheetVisible(true) },
                                onOpenDownloads = { viewModel.selectDestination(BrowserDestination.DOWNLOADS) },
                                onOpenBookmarks = { viewModel.selectDestination(BrowserDestination.BOOKMARKS) },
                                onClearBrowsingData = { showClearDataDialog = true },
                                onOpenSettings = { viewModel.selectDestination(BrowserDestination.SETTINGS) },
                                onShowMessage = viewModel::showMessage,
                                onSuppressIncognitoLock = { viewModel.suppressIncognitoLock("omnibox_share") },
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
                    if (isBrowsingWebPage) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AdMobBannerView(
                                enabled = showBottomBannerSlot,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bottom_banner_ad_slot")
                            )
                            if (showBottomBannerSlot) {
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            AtlasWebsiteBottomBar(
                                canGoBack = true,
                                canGoForward = activeTab.canGoForward,
                                tabCount = tabs.size,
                                isIncognito = activeTab.isIncognito,
                                onBack = { viewModel.goBackInActiveTab(hostActivity) },
                                onForward = viewModel::goForwardInActiveTab,
                                onHome = { viewModel.goHomeInActiveTab(hostActivity) },
                                onShare = shareActivePage,
                                onOpenTabs = { viewModel.setTabSwitcherVisible(true, hostActivity) }
                            )
                        }
                    } else if (!useNavigationRail) {
                        AtlasBottomNavigationBar(
                            current = destination,
                            discoverEnabled = remoteAppConfig.discoverEnabled,
                            onSelect = viewModel::selectDestination
                        )
                    } else {
                        Spacer(modifier = Modifier.navigationBarsPadding())
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail && !isBrowsingWebPage) {
                        AtlasNavigationRail(
                            current = destination,
                            discoverEnabled = remoteAppConfig.discoverEnabled,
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
                                        searchEngine = settings.searchEngine,
                                        shortcuts = displayShortcuts,
                                        continueWhereYouLeft = continueWhereYouLeft,
                                        showContinueSection = remoteAppConfig.showContinueSection,
                                        screenshotFileFor = viewModel::continueWhereYouLeftFile,
                                        aiModeUrl = aiModeUrl,
                                        discoverEnabled = remoteAppConfig.discoverEnabled,
                                        discoverPreview = discoverPreviewItems,
                                        announcementBanner = activeAnnouncementBanner,
                                        maintenanceMode = remoteAppConfig.maintenanceMode,
                                        isIncognitoMultiProfileSupported = isIncognitoMultiProfileSupported,
                                        onDismissAnnouncement = viewModel::dismissAnnouncementBanner,
                                        onSuppressIncognitoLock = { viewModel.suppressIncognitoLock("voice_search") },
                                        onFocusOmnibox = { omniboxFocusTrigger += 1 },
                                        onSubmitSearchOrUrl = viewModel::submitOmniboxInput,
                                        onOpenAiMode = viewModel::openAiMode,
                                        onOpenUrl = { url, title ->
                                            viewModel.loadUrlInActiveTab(url, title, isUserInitiated = true)
                                        },
                                        onOpenNewIncognitoTab = {
                                            viewModel.createNewTab(incognito = true, activity = hostActivity)
                                        },
                                        onAddShortcutClick = { showAddShortcutDialog = true },
                                        onDeleteShortcut = viewModel::deleteShortcut,
                                        onSeeAllDiscover = {
                                            viewModel.selectDestination(BrowserDestination.DISCOVER)
                                        },
                                        onOpenDiscoverItem = { item ->
                                            viewModel.openDiscoverDestination(
                                                item = item,
                                                inNewTab = false,
                                                activity = hostActivity
                                            )
                                        },
                                        onOpenHistory = {
                                            viewModel.setHistorySheetVisible(true)
                                        }
                                    )
                                } else if (!showColdStartSplash && !(activeTab.isIncognito && showIncognitoLockOverlay)) {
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
                                        onGoHome = { viewModel.goHomeInActiveTab(hostActivity) },
                                        isIncognitoLocked = isIncognitoLocked
                                    )
                                }
                            }

                            BrowserDestination.DISCOVER -> {
                                if (remoteAppConfig.discoverEnabled) {
                                    DiscoverScreen(
                                        uiState = discoverUiState,
                                        filteredItems = discoverItems,
                                        selectedCategory = selectedDiscoverCategory,
                                        searchQuery = discoverSearchQuery,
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
                                            viewModel.openDiscoverDestination(
                                                item = item,
                                                inNewTab = false,
                                                activity = hostActivity
                                            )
                                        }
                                    )
                                }
                            }

                            BrowserDestination.DOWNLOADS -> {
                                DownloadsScreen(
                                    downloads = downloads,
                                    onRefresh = viewModel::refreshDownloadStatuses,
                                    onDeleteRecord = viewModel::deleteDownloadRecord,
                                    onSuppressIncognitoLock = { viewModel.suppressIncognitoLock("downloads_external") }
                                )
                            }

                            BrowserDestination.BOOKMARKS -> {
                                BookmarksScreen(
                                    bookmarks = bookmarks,
                                    onOpenUrl = { url, title ->
                                        viewModel.loadUrlInActiveTab(url, title, isUserInitiated = true)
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
                                        viewModel.signInWithGoogle(hostActivity ?: context)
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
                                            com.example.ads.AdMobManager.suppressNextAppOpen("notification_permission")
                                            viewModel.suppressIncognitoLock("notification_permission")
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onToggleDiscoverNotifications = { enabled ->
                                        viewModel.updateDiscoverNotificationsEnabled(enabled)
                                        if (enabled &&
                                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !notificationPermissionState.osPermissionGranted
                                        ) {
                                            com.example.ads.AdMobManager.suppressNextAppOpen("notification_permission")
                                            viewModel.suppressIncognitoLock("notification_permission")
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
                                    onToggleBlockScreenshotsInIncognito = viewModel::updateBlockScreenshotsInIncognito,
                                    onToggleLockIncognitoWhenLeaving = viewModel::updateLockIncognitoWhenLeaving,
                                    onOpenHistory = { viewModel.setHistorySheetVisible(true) },
                                    onOpenClearDataDialog = { showClearDataDialog = true },
                                    onOpenPrivacyPolicy = {
                                        activeLegalDocument = LegalDocument.PRIVACY_POLICY
                                    },
                                    onOpenTermsAndConditions = {
                                        activeLegalDocument = LegalDocument.TERMS_AND_CONDITIONS
                                    },
                                    isDefaultBrowser = isDefaultBrowser,
                                    onRequestDefaultBrowser = {
                                        launchDefaultBrowserRequest(false)
                                    },
                                    onShowMessage = viewModel::showMessage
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
                    tabPreviews = tabPreviews,
                    onSelectTab = { tabId -> viewModel.selectTab(tabId, hostActivity) },
                    onCloseTab = viewModel::closeTab,
                    onNewTab = { incognito -> viewModel.createNewTab(incognito = incognito, activity = hostActivity) },
                    onCloseAllTabs = { incognitoOnly ->
                        viewModel.closeAllTabs(incognitoOnly = incognitoOnly)
                    },
                    onShowingIncognitoChanged = viewModel::updateTabSwitcherShowingIncognito,
                    onDismiss = { viewModel.setTabSwitcherVisible(false) }
                )
            }

            if (showHistorySheet) {
                HistorySheet(
                    history = history,
                    onOpenUrl = { url, title ->
                        viewModel.loadUrlInActiveTab(url, title, isUserInitiated = true)
                    },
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
                                    com.example.ads.AdMobManager.suppressNextAppOpen("location_permission")
                                    viewModel.suppressIncognitoLock("location_permission")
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
                                    com.example.ads.AdMobManager.suppressNextAppOpen("media_permission")
                                    viewModel.suppressIncognitoLock("media_permission")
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
                    isIncognito = activeTab.isIncognito,
                    onDismiss = { viewModel.openDiscoverDetail(null) },
                    onOpenInBrowser = { item ->
                        viewModel.openDiscoverDestination(
                            item = item,
                            inNewTab = false,
                            activity = hostActivity
                        )
                    },
                    onOpenInNewTab = { item ->
                        viewModel.openDiscoverDestination(
                            item = item,
                            inNewTab = true,
                            activity = hostActivity
                        )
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

            activeLegalDocument?.let { legalDoc ->
                LegalDocumentReaderScreen(
                    document = legalDoc,
                    onBack = { activeLegalDocument = null },
                    onOpenHttpUrlInNewTab = { url ->
                        activeLegalDocument = null
                        viewModel.createNewTab(
                            incognito = activeTab.isIncognito,
                            initialUrl = url,
                            isUserInitiated = true,
                            activity = hostActivity
                        )
                    },
                    onOpenMailto = { mailtoUri ->
                        com.example.ads.AdMobManager.suppressNextAppOpen("legal_mailto")
                        viewModel.suppressIncognitoLock("legal_mailto")
                        val mailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse(mailtoUri))
                        runCatching { context.startActivity(mailIntent) }
                            .onFailure {
                                viewModel.showMessage("No email app found")
                            }
                    }
                )
            }

            fullscreenWebView?.let { fsState ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .zIndex(100f)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                (fsState.view.parent as? ViewGroup)?.removeView(fsState.view)
                                addView(
                                    fsState.view,
                                    ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (showIncognitoLockOverlay) {
                BackHandler(enabled = true) {
                    if (!viewModel.onBackFromIncognitoLockOverlay()) {
                        hostActivity?.moveTaskToBack(true)
                    }
                }
                IncognitoLockOverlay(
                    onUnlockClick = triggerIncognitoUnlockPrompt,
                    onUseNormalTabsClick = viewModel::useNormalTabsFromLockOverlay,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(150f)
                )
            }

            val isHomeStartVisible = destination == BrowserDestination.HOME &&
                activeTab.isStartPage &&
                !activeTab.isIncognito &&
                !showTabSwitcher &&
                !showHistorySheet &&
                !showIncognitoLockOverlay &&
                fullscreenWebView == null &&
                activeLegalDocument == null &&
                selectedDiscoverDetail == null &&
                pendingDownload == null &&
                pendingPermission == null &&
                smartLinkNotice == null &&
                !showAddShortcutDialog &&
                !showAddBookmarkDialog &&
                !showClearDataDialog

            val showDefaultBrowserSheet = !isRequestingDefaultBrowserFromPrompt &&
                DefaultBrowserPromptPolicy.shouldShow(
                    stateLoaded = defaultBrowserPromptState.loaded,
                    splashFinished = !showColdStartSplash,
                    isDefaultBrowser = isDefaultBrowser,
                    isHomeStartVisible = isHomeStartVisible,
                    isInterstitialLoadingOrShowing = isInterstitialLoadingOrShowing,
                    appLaunchCount = defaultBrowserPromptState.appLaunchCount,
                    hasOpenedWebPage = defaultBrowserPromptState.hasOpenedWebPage,
                    promptCompleted = defaultBrowserPromptState.completed,
                    dismissCount = defaultBrowserPromptState.dismissCount,
                    lastPromptAtMs = defaultBrowserPromptState.lastPromptAtMs,
                    nowMs = System.currentTimeMillis()
                )

            if (showDefaultBrowserSheet) {
                DefaultBrowserPromptSheet(
                    onSetAsDefault = { launchDefaultBrowserRequest(true) },
                    onDismiss = viewModel::onDefaultBrowserPromptDismissed
                )
            }

            if (showColdStartSplash) {
                BackHandler(enabled = true) {}
                UjanSplashScreen(
                    isAppReady = isAppReadyForSplash,
                    onFinished = viewModel::dismissColdStartSplash,
                    skipMinimumWait = skipSplashMinHoldForExternalLink,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(200f)
                )
            }
        }
    }
}

@Composable
private fun AtlasWebsiteBottomBar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabCount: Int,
    isIncognito: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onShare: () -> Unit,
    onOpenTabs: () -> Unit
) {
    val bgColor = if (isIncognito) IncognitoSurface else MaterialTheme.colorScheme.surface
    val activeTint = if (isIncognito) IncognitoOnSurface else MaterialTheme.colorScheme.onSurface
    val disabledTint = (if (isIncognito) IncognitoMuted else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.35f)
    val dividerColor = if (isIncognito) IncognitoAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.outlineVariant

    Surface(
        color = bgColor,
        tonalElevation = if (isIncognito) 0.dp else 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = canGoBack,
                    modifier = Modifier.testTag("website_bar_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = if (canGoBack) activeTint else disabledTint
                    )
                }

                IconButton(
                    onClick = onForward,
                    enabled = canGoForward,
                    modifier = Modifier.testTag("website_bar_forward")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Forward",
                        tint = if (canGoForward) activeTint else disabledTint
                    )
                }

                IconButton(
                    onClick = onHome,
                    modifier = Modifier.testTag("website_bar_home")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Home,
                        contentDescription = "Home",
                        tint = activeTint
                    )
                }

                IconButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("website_bar_share")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share",
                        tint = activeTint
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenTabs)
                        .testTag("website_bar_tabs")
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .border(
                                width = 2.dp,
                                color = if (isIncognito) IncognitoAccent else activeTint,
                                shape = RoundedCornerShape(6.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (tabCount > 99) "99" else tabCount.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = if (isIncognito) IncognitoAccent else activeTint
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AtlasBottomNavigationBar(
    current: BrowserDestination,
    discoverEnabled: Boolean,
    onSelect: (BrowserDestination) -> Unit
) {
    val destinations = remember(discoverEnabled) {
        BrowserDestination.visibleEntries(discoverEnabled)
    }
    NavigationBar {
        destinations.forEach { dest ->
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
                label = { Text(dest.navLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("bottom_nav_${dest.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun AtlasNavigationRail(
    current: BrowserDestination,
    discoverEnabled: Boolean,
    onSelect: (BrowserDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val destinations = remember(discoverEnabled) {
        BrowserDestination.visibleEntries(discoverEnabled)
    }
    NavigationRail(modifier = modifier) {
        destinations.forEach { dest ->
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
                label = { Text(dest.navLabel) },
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
