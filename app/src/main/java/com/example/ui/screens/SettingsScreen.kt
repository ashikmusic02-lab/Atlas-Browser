package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.CrashReporter
import com.example.data.auth.AuthUiState
import com.example.data.preferences.BrowserSettings
import com.example.data.preferences.SearchEngine
import com.example.data.preferences.ThemeMode
import com.example.firebase.FirebaseAvailability
import com.example.notifications.NotificationPermissionState
import com.example.notifications.NotificationPreferences

@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    notificationPreferences: NotificationPreferences,
    notificationPermissionState: NotificationPermissionState,
    authUiState: AuthUiState,
    firebaseAvailability: FirebaseAvailability,
    onGoogleSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSyncCloud: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onToggleGeneralNotifications: (Boolean) -> Unit,
    onToggleDiscoverNotifications: (Boolean) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleJavaScript: (Boolean) -> Unit,
    onToggleBlockPopups: (Boolean) -> Unit,
    onToggleHttpsOnly: (Boolean) -> Unit,
    onToggleDoNotTrack: (Boolean) -> Unit,
    onToggleDefaultDesktopMode: (Boolean) -> Unit,
    onToggleAskLocation: (Boolean) -> Unit,
    onToggleAskCameraMic: (Boolean) -> Unit,
    onToggleBlockScreenshotsInIncognito: (Boolean) -> Unit,
    onToggleLockIncognitoWhenLeaving: (Boolean) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenClearDataDialog: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenTermsAndConditions: () -> Unit,
    isDefaultBrowser: Boolean = false,
    onRequestDefaultBrowser: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showSearchEnginePicker by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showDeviceLockRequiredDialog by remember { mutableStateOf(false) }
    var showCrashReportDialog by remember { mutableStateOf(false) }
    var crashReportText by remember(context) {
        mutableStateOf(CrashReporter.readCrashReport(context))
    }
    var canUseDeviceLock by remember(context) {
        mutableStateOf(DeviceAuthSupport.canAuthenticateWithDeviceLock(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canUseDeviceLock = DeviceAuthSupport.canAuthenticateWithDeviceLock(context)
                crashReportText = CrashReporter.readCrashReport(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Search, privacy controls, and browser behavior",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Account & Sync
            item {
                val syncSubtitle = when (authUiState) {
                    is AuthUiState.SignedIn -> "Account synced"
                    else -> "Sign in to enable"
                }
                SettingsSectionCard(title = "Account & Sync") {
                    AccountSyncSectionContent(
                        authUiState = authUiState,
                        onGoogleSignIn = onGoogleSignIn,
                        onSignOut = onSignOut
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsValueRow(
                        icon = Icons.Default.CloudSync,
                        title = "Sync",
                        subtitle = syncSubtitle,
                        onClick = onSyncCloud,
                        testTag = "settings_sync_cloud_button"
                    )
                }
            }

            // Notifications & Topic Subscriptions
            item {
                SettingsSectionCard(title = "Notifications") {
                    SettingsValueRow(
                        icon = Icons.Default.NotificationsActive,
                        title = if (notificationPermissionState.canReceiveSystemNotifications) {
                            "Device Notifications Enabled"
                        } else {
                            "Allow Device Notifications"
                        },
                        subtitle = if (notificationPermissionState.canReceiveSystemNotifications) {
                            "Android permission granted for alerts and topic updates"
                        } else {
                            "Tap to allow Android notifications and manage topics below"
                        },
                        onClick = onRequestNotificationPermission,
                        testTag = "setting_notification_permission"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.Notifications,
                        title = "General & Service Updates",
                        subtitle = "Browser updates, new features, and service announcements",
                        checked = notificationPreferences.generalEnabled,
                        onCheckedChange = onToggleGeneralNotifications,
                        testTag = "setting_notif_general"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.Explore,
                        title = "Discover Updates",
                        subtitle = "New stories and featured articles",
                        checked = notificationPreferences.discoverEnabled,
                        onCheckedChange = onToggleDiscoverNotifications,
                        testTag = "setting_notif_discover"
                    )
                }
            }

            // General & Appearance
            item {
                SettingsSectionCard(title = "General & Appearance") {
                    SettingsValueRow(
                        icon = Icons.Default.Search,
                        title = "Search Engine",
                        subtitle = settings.searchEngine.displayName,
                        onClick = { showSearchEnginePicker = true },
                        testTag = "setting_search_engine"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsValueRow(
                        icon = Icons.Default.DarkMode,
                        title = "Theme",
                        subtitle = settings.themeMode.displayName,
                        onClick = { showThemePicker = true },
                        testTag = "setting_theme_mode"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.Computer,
                        title = "Default Desktop Mode",
                        subtitle = "Request desktop layouts for new tabs",
                        checked = settings.defaultDesktopMode,
                        onCheckedChange = onToggleDefaultDesktopMode,
                        testTag = "setting_default_desktop"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsValueRow(
                        icon = Icons.Default.OpenInBrowser,
                        title = "Default browser",
                        subtitle = if (isDefaultBrowser) {
                            "Ujan is your default browser"
                        } else {
                            "Not set - tap to set as default"
                        },
                        onClick = onRequestDefaultBrowser,
                        testTag = "setting_default_browser"
                    )
                }
            }

            // Privacy & Security
            item {
                SettingsSectionCard(title = "Privacy & Security") {
                    SettingsSwitchRow(
                        icon = Icons.Default.Https,
                        title = "HTTPS-Only Mode",
                        subtitle = "Automatically upgrade HTTP URLs to HTTPS",
                        checked = settings.httpsOnly,
                        onCheckedChange = onToggleHttpsOnly,
                        testTag = "setting_https_only"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.PrivacyTip,
                        title = "Send Do Not Track",
                        subtitle = "Include DNT: 1 header on web requests",
                        checked = settings.doNotTrack,
                        onCheckedChange = onToggleDoNotTrack,
                        testTag = "setting_do_not_track"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.Shield,
                        title = "Block Pop-ups",
                        subtitle = "Prevent sites from automatically opening windows",
                        checked = settings.blockPopups,
                        onCheckedChange = onToggleBlockPopups,
                        testTag = "setting_block_popups"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.Code,
                        title = "JavaScript",
                        subtitle = "Allow websites to run interactive scripts",
                        checked = settings.javaScriptEnabled,
                        onCheckedChange = onToggleJavaScript,
                        testTag = "setting_javascript"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.VisibilityOff,
                        title = "Block screenshots in Incognito",
                        subtitle = "Prevent screenshots, screen recording, and app switcher previews in Incognito",
                        checked = settings.blockScreenshotsInIncognito,
                        onCheckedChange = onToggleBlockScreenshotsInIncognito,
                        testTag = "setting_block_screenshots_incognito"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.Lock,
                        title = "Lock Incognito tabs when I leave the app",
                        subtitle = "Require fingerprint, face, or screen lock when returning to Incognito",
                        checked = settings.lockIncognitoWhenLeaving && canUseDeviceLock,
                        onCheckedChange = { wantEnable ->
                            if (!wantEnable) {
                                onToggleLockIncognitoWhenLeaving(false)
                            } else {
                                val available = DeviceAuthSupport.canAuthenticateWithDeviceLock(context)
                                canUseDeviceLock = available
                                if (available) {
                                    onToggleLockIncognitoWhenLeaving(true)
                                } else {
                                    showDeviceLockRequiredDialog = true
                                }
                            }
                        },
                        testTag = "setting_lock_incognito_when_leaving"
                    )
                }
            }

            // Site Permissions
            item {
                SettingsSectionCard(title = "Website Permissions") {
                    SettingsSwitchRow(
                        icon = Icons.Default.LocationOn,
                        title = "Location Requests",
                        subtitle = "Ask before sharing location with websites",
                        checked = settings.askLocationPermission,
                        onCheckedChange = onToggleAskLocation,
                        testTag = "setting_ask_location"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsSwitchRow(
                        icon = Icons.Default.Videocam,
                        title = "Camera & Microphone",
                        subtitle = "Ask before sites access camera or audio",
                        checked = settings.askCameraMicPermission,
                        onCheckedChange = onToggleAskCameraMic,
                        testTag = "setting_ask_camera_mic"
                    )
                }
            }

            // History & Data
            item {
                SettingsSectionCard(title = "Browsing Data") {
                    SettingsValueRow(
                        icon = Icons.Default.History,
                        title = "Browsing History",
                        subtitle = "View and manage visited websites",
                        onClick = onOpenHistory,
                        testTag = "setting_open_history"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsValueRow(
                        icon = Icons.Default.DeleteSweep,
                        title = "Clear Browsing Data",
                        subtitle = "Remove history, cookies, and cached files",
                        onClick = onOpenClearDataDialog,
                        testTag = "setting_clear_browsing_data"
                    )
                }
            }

            // About
            item {
                SettingsSectionCard(title = "About") {
                    SettingsValueRow(
                        icon = Icons.Default.Policy,
                        title = "Privacy Policy",
                        subtitle = "How Ujan Browser handles your data",
                        onClick = onOpenPrivacyPolicy,
                        testTag = "setting_privacy_policy"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsValueRow(
                        icon = Icons.Default.Description,
                        title = "Terms & Conditions",
                        subtitle = "Terms for using Ujan Browser",
                        onClick = onOpenTermsAndConditions,
                        testTag = "setting_terms_and_conditions"
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                    SettingsInfoRow(
                        icon = Icons.Default.Info,
                        title = "App Version",
                        subtitle = "Ujan Browser ${BuildConfig.VERSION_NAME}",
                        testTag = "setting_app_version"
                    )
                    if (!crashReportText.isNullOrEmpty()) {
                        HorizontalDivider(thickness = 0.5.dp)
                        SettingsValueRow(
                            icon = Icons.Default.BugReport,
                            title = "Last crash report",
                            subtitle = "View saved stack trace on this device",
                            onClick = { showCrashReportDialog = true },
                            testTag = "setting_last_crash_report"
                        )
                    }
                }
            }
        }
    }

    if (showSearchEnginePicker) {
        AlertDialog(
            onDismissRequest = { showSearchEnginePicker = false },
            title = { Text("Default Search Engine") },
            text = {
                Column {
                    SearchEngine.entries.forEach { engine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectSearchEngine(engine)
                                    showSearchEnginePicker = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = engine == settings.searchEngine,
                                onClick = {
                                    onSelectSearchEngine(engine)
                                    showSearchEnginePicker = false
                                }
                            )
                            Text(
                                text = engine.displayName,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSearchEnginePicker = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showThemePicker) {
        AlertDialog(
            onDismissRequest = { showThemePicker = false },
            title = { Text("Appearance") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectThemeMode(mode)
                                    showThemePicker = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = mode == settings.themeMode,
                                onClick = {
                                    onSelectThemeMode(mode)
                                    showThemePicker = false
                                }
                            )
                            Text(
                                text = mode.displayName,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemePicker = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showDeviceLockRequiredDialog) {
        AlertDialog(
            onDismissRequest = { showDeviceLockRequiredDialog = false },
            title = { Text("Screen lock required") },
            text = { Text(DeviceAuthSupport.MESSAGE_DEVICE_LOCK_REQUIRED) },
            confirmButton = {
                TextButton(onClick = { showDeviceLockRequiredDialog = false }) {
                    Text("OK")
                }
            }
        )
    }

    val activeCrashText = crashReportText
    if (showCrashReportDialog && !activeCrashText.isNullOrEmpty()) {
        AlertDialog(
            onDismissRequest = { showCrashReportDialog = false },
            title = { Text("Last crash report") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(
                        text = activeCrashText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        ),
                        modifier = Modifier.testTag("crash_report_text")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText("Ujan Crash Report", activeCrashText)
                        )
                        onShowMessage("Crash report copied")
                    },
                    modifier = Modifier.testTag("crash_report_copy_button")
                ) {
                    Text("Copy")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        CrashReporter.clearCrashReport(context)
                        crashReportText = null
                        showCrashReportDialog = false
                        onShowMessage("Crash report cleared")
                    },
                    modifier = Modifier.testTag("crash_report_clear_button")
                ) {
                    Text("Clear")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsValueRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .testTag(testTag)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
