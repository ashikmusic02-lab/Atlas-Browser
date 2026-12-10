package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.browser.BrowserTab
import com.example.browser.OmniboxSuggestion
import com.example.browser.UrlClassifier
import com.example.data.preferences.SearchEngine
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoMuted
import com.example.ui.theme.IncognitoOnSurface
import com.example.ui.theme.IncognitoSurface
import com.example.ui.theme.IncognitoSurfaceElevated
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SecureGreen
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.delay

@Composable
fun BrowserTopBar(
    activeTab: BrowserTab,
    tabCount: Int,
    isBookmarked: Boolean,
    searchEngine: SearchEngine,
    suggestions: List<OmniboxSuggestion>,
    focusTrigger: Int = 0,
    onFocusChanged: (Boolean, String) -> Unit,
    onDraftChanged: (String) -> Unit,
    onSubmitInput: (String) -> Unit,
    onReloadOrStop: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onNewTab: (Boolean) -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onShareUrl: () -> Unit,
    onAddToHomeScreen: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onClearBrowsingData: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    onSuppressIncognitoLock: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val clipboardManager = LocalClipboardManager.current
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    var textValue by remember(activeTab.id, activeTab.url, activeTab.isStartPage) {
        val initial = if (activeTab.isStartPage) "" else activeTab.url
        mutableStateOf(TextFieldValue(initial))
    }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(focusTrigger) {
        if (focusTrigger > 0) {
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(activeTab.url, isFocused) {
        if (!isFocused) {
            val synced = if (activeTab.isStartPage) "" else activeTab.url
            textValue = TextFieldValue(synced)
        }
    }

    // Re-apply full selection shortly after focus gain so pointer-up never collapses selection
    LaunchedEffect(isFocused) {
        if (isFocused) {
            val initial = if (activeTab.isStartPage) "" else activeTab.url
            textValue = TextFieldValue(
                text = initial,
                selection = TextRange(0, initial.length)
            )
            delay(30)
            if (isFocused && textValue.text.isNotEmpty()) {
                textValue = textValue.copy(selection = TextRange(0, textValue.text.length))
            }
        }
    }

    val isIncognito = activeTab.isIncognito
    val containerBg = if (isIncognito) IncognitoSurface else MaterialTheme.colorScheme.surface
    val pillBg = if (isIncognito) IncognitoSurfaceElevated else MaterialTheme.colorScheme.surfaceContainerHigh
    val primaryTextColor = if (isIncognito) IncognitoOnSurface else MaterialTheme.colorScheme.onSurface
    val mutedTextColor = if (isIncognito) IncognitoMuted else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerBg)
            .then(modifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Chrome-style Pill Address Bar
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
                shape = RoundedCornerShape(23.dp),
                color = pillBg,
                border = BorderStroke(
                    width = if (isFocused) 1.5.dp else 1.dp,
                    color = when {
                        isFocused && isIncognito -> IncognitoAccent
                        isFocused -> MaterialTheme.colorScheme.primary
                        isIncognito -> IncognitoAccent.copy(alpha = 0.25f)
                        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        isIncognito && activeTab.isStartPage -> {
                            Icon(
                                imageVector = AtlasIcons.Incognito,
                                contentDescription = "Incognito mode",
                                tint = IncognitoAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        activeTab.isStartPage -> {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = mutedTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        UrlClassifier.isSecureUrl(activeTab.url) -> {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Secure HTTPS connection",
                                tint = SecureGreen,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = "Unencrypted HTTP connection",
                                tint = WarningAmber,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val displayHost = if (!isFocused && !activeTab.isStartPage) {
                            UrlClassifier.extractHost(activeTab.url).ifBlank { activeTab.url }
                        } else {
                            ""
                        }

                        BasicTextField(
                            value = if (isFocused) textValue else TextFieldValue(""),
                            onValueChange = { next ->
                                textValue = next
                                onDraftChanged(next.text)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = primaryTextColor,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 13.sp
                            ),
                            cursorBrush = SolidColor(
                                if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary
                            ),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    val submitted = textValue.text.trim()
                                    if (submitted.isNotEmpty()) {
                                        onSubmitInput(submitted)
                                    }
                                    isFocused = false
                                    focusManager.clearFocus()
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("omnibox_input")
                                .onFocusChanged { state ->
                                    isFocused = state.isFocused
                                    if (state.isFocused) {
                                        val initial = if (activeTab.isStartPage) "" else activeTab.url
                                        textValue = TextFieldValue(
                                            text = initial,
                                            selection = TextRange(0, initial.length)
                                        )
                                    }
                                    onFocusChanged(state.isFocused, textValue.text)
                                },
                            decorationBox = { innerTextField ->
                                if (!isFocused && !activeTab.isStartPage) {
                                    Text(
                                        text = displayHost,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { focusRequester.requestFocus() }
                                    )
                                } else if (textValue.text.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.omnibox_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = mutedTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        )
                    }

                    if (isFocused && textValue.text.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                textValue = TextFieldValue("")
                                onDraftChanged("")
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("omnibox_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear address bar",
                                tint = mutedTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else if (!activeTab.isStartPage && !isFocused) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (activeTab.url.isNotBlank()) {
                                        clipboardManager.setText(AnnotatedString(activeTab.url))
                                        onShowMessage("Link copied")
                                    }
                                },
                                modifier = Modifier
                                    .size(30.dp)
                                    .testTag("omnibox_pill_copy_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Copy link",
                                    tint = mutedTextColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = onShareUrl,
                                modifier = Modifier
                                    .size(30.dp)
                                    .testTag("omnibox_pill_share_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share page",
                                    tint = mutedTextColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = onReloadOrStop,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("omnibox_reload_stop_button")
                            ) {
                                Icon(
                                    imageVector = if (activeTab.isLoading) Icons.Default.Close else Icons.Default.Refresh,
                                    contentDescription = if (activeTab.isLoading) "Stop loading" else "Reload page",
                                    tint = mutedTextColor,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }

            // "+" New Tab Button is shown only on the Home / start page
            if (activeTab.isStartPage) {
                IconButton(
                    onClick = {
                        isFocused = false
                        focusManager.clearFocus()
                        onNewTab(false)
                    },
                    modifier = Modifier.testTag("top_new_tab_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "New tab",
                        tint = primaryTextColor
                    )
                }
            }

            // Tab Count Switcher Button
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = {
                        isFocused = false
                        focusManager.clearFocus()
                        onOpenTabSwitcher()
                    })
                    .testTag("tab_switcher_button")
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .border(
                            width = 2.dp,
                            color = if (isIncognito) IncognitoAccent else primaryTextColor,
                            shape = RoundedCornerShape(7.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (tabCount > 99) "99" else tabCount.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        color = if (isIncognito) IncognitoAccent else primaryTextColor
                    )
                }
            }

            // 4-group Overflow Menu
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("browser_overflow_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Browser menu",
                        tint = primaryTextColor
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    val onWebPage = !activeTab.isStartPage

                    // Group 1: Tabs
                    DropdownMenuItem(
                        text = { Text("New tab") },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onNewTab(false)
                        },
                        modifier = Modifier.testTag("menu_item_new_tab")
                    )
                    DropdownMenuItem(
                        text = { Text("New incognito tab") },
                        leadingIcon = { Icon(AtlasIcons.Incognito, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onNewTab(true)
                        },
                        modifier = Modifier.testTag("menu_item_incognito_tab")
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    // Group 2: Library & Data
                    DropdownMenuItem(
                        text = { Text("History") },
                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenHistory()
                        },
                        modifier = Modifier.testTag("menu_item_history")
                    )
                    DropdownMenuItem(
                        text = { Text("Downloads") },
                        leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenDownloads()
                        },
                        modifier = Modifier.testTag("menu_item_downloads")
                    )
                    DropdownMenuItem(
                        text = { Text("Bookmarks") },
                        leadingIcon = { Icon(Icons.Default.Bookmarks, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenBookmarks()
                        },
                        modifier = Modifier.testTag("menu_item_bookmarks")
                    )
                    DropdownMenuItem(
                        text = { Text("Clear browsing data") },
                        leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onClearBrowsingData()
                        },
                        modifier = Modifier.testTag("menu_item_clear_browsing_data")
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    // Group 3: Page Actions
                    DropdownMenuItem(
                        text = { Text(if (isBookmarked) "Remove bookmark" else "Add bookmark") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = null
                            )
                        },
                        enabled = onWebPage,
                        onClick = {
                            menuExpanded = false
                            onToggleBookmark()
                        },
                        modifier = Modifier.testTag("menu_item_toggle_bookmark")
                    )
                    DropdownMenuItem(
                        text = { Text("Find in page") },
                        leadingIcon = { Icon(Icons.Default.FindInPage, contentDescription = null) },
                        enabled = onWebPage,
                        onClick = {
                            menuExpanded = false
                            onOpenFindInPage()
                        },
                        modifier = Modifier.testTag("menu_item_find_in_page")
                    )
                    DropdownMenuItem(
                        text = { Text("Desktop site") },
                        leadingIcon = { Icon(Icons.Default.Computer, contentDescription = null) },
                        trailingIcon = {
                            Checkbox(
                                checked = activeTab.isDesktopMode,
                                onCheckedChange = null,
                                enabled = onWebPage
                            )
                        },
                        enabled = onWebPage,
                        onClick = {
                            menuExpanded = false
                            onToggleDesktopMode()
                        },
                        modifier = Modifier.testTag("menu_item_desktop_site")
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Home screen") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = null) },
                        enabled = onWebPage,
                        onClick = {
                            menuExpanded = false
                            onAddToHomeScreen()
                        },
                        modifier = Modifier.testTag("menu_item_add_to_home_screen")
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    // Group 4: Settings
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenSettings()
                        },
                        modifier = Modifier.testTag("menu_item_settings")
                    )
                }
            }
        }

        // Page Loading Progress
        if (activeTab.isLoading && !activeTab.isStartPage) {
            LinearProgressIndicator(
                progress = { (activeTab.progress.coerceIn(5, 100)) / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary,
                trackColor = pillBg
            )
        } else {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = if (isIncognito) IncognitoAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.outlineVariant
            )
        }

        // Focused Address Bar Actions (Copy, Share, Paste & Go) + Autocomplete Suggestions
        AnimatedVisibility(visible = isFocused) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = containerBg,
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val clipboardText = clipboardManager.getText()?.text?.trim().orEmpty()
                    val activeText = textValue.text.trim()
                    val urlForCopyOrShare = if (activeText.isNotEmpty()) activeText else activeTab.url

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OmniboxActionPill(
                            label = "Copy",
                            icon = Icons.Default.ContentCopy,
                            enabled = urlForCopyOrShare.isNotBlank(),
                            isIncognito = isIncognito,
                            onClick = {
                                if (urlForCopyOrShare.isNotBlank()) {
                                    clipboardManager.setText(AnnotatedString(urlForCopyOrShare))
                                    onShowMessage("Link copied")
                                }
                            },
                            modifier = Modifier.testTag("omnibox_action_copy")
                        )

                        OmniboxActionPill(
                            label = "Share",
                            icon = Icons.Default.Share,
                            enabled = urlForCopyOrShare.isNotBlank(),
                            isIncognito = isIncognito,
                            onClick = {
                                isFocused = false
                                focusManager.clearFocus()
                                if (!activeTab.isStartPage && urlForCopyOrShare == activeTab.url) {
                                    onShareUrl()
                                } else if (urlForCopyOrShare.isNotBlank()) {
                                    onSuppressIncognitoLock()
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, urlForCopyOrShare)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share link"))
                                }
                            },
                            modifier = Modifier.testTag("omnibox_action_share")
                        )

                        OmniboxActionPill(
                            label = "Paste & Go",
                            icon = Icons.Default.ContentPaste,
                            enabled = clipboardText.isNotBlank(),
                            isIncognito = isIncognito,
                            onClick = {
                                if (clipboardText.isNotBlank()) {
                                    onSubmitInput(clipboardText)
                                    isFocused = false
                                    focusManager.clearFocus()
                                } else {
                                    onShowMessage("Clipboard is empty")
                                }
                            },
                            modifier = Modifier.testTag("omnibox_action_paste_go")
                        )
                    }

                    if (textValue.text.isNotBlank()) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val q = textValue.text.trim()
                                    onSubmitInput(q)
                                    isFocused = false
                                    focusManager.clearFocus()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Search ${searchEngine.displayName} for \"${textValue.text.trim()}\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = primaryTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        suggestions.forEach { suggestion ->
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSubmitInput(suggestion.url)
                                        isFocused = false
                                        focusManager.clearFocus()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (suggestion.isBookmark) Icons.Default.Bookmark else Icons.Default.Public,
                                    contentDescription = null,
                                    tint = if (suggestion.isBookmark) MaterialTheme.colorScheme.primary else mutedTextColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = suggestion.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = suggestion.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mutedTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OmniboxActionPill(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    isIncognito: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        !enabled -> if (isIncognito) IncognitoSurfaceElevated.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        isIncognito -> IncognitoSurfaceElevated
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val fgColor = when {
        !enabled -> (if (isIncognito) IncognitoMuted else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.45f)
        isIncognito -> IncognitoOnSurface
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (isIncognito) IncognitoAccent.copy(alpha = 0.25f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier.minimumInteractiveComponentSize()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fgColor
            )
        }
    }
}
