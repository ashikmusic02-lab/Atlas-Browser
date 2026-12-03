package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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

@Composable
fun BrowserTopBar(
    activeTab: BrowserTab,
    tabCount: Int,
    isBookmarked: Boolean,
    searchEngine: SearchEngine,
    suggestions: List<OmniboxSuggestion>,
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
    onOpenHistory: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    var textValue by remember(activeTab.id, activeTab.url, activeTab.isStartPage) {
        val initial = if (activeTab.isStartPage) "" else activeTab.url
        mutableStateOf(TextFieldValue(initial))
    }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab.url, isFocused) {
        if (!isFocused) {
            val synced = if (activeTab.isStartPage) "" else activeTab.url
            textValue = TextFieldValue(synced)
        }
    }

    val isIncognito = activeTab.isIncognito
    val containerBg = if (isIncognito) IncognitoSurface else MaterialTheme.colorScheme.surface
    val pillBg = if (isIncognito) IncognitoSurfaceElevated else MaterialTheme.colorScheme.surfaceVariant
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
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Omnibox Pill
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(24.dp),
                color = pillBg,
                border = BorderStroke(
                    width = if (isFocused) 1.5.dp else 1.dp,
                    color = when {
                        isFocused && isIncognito -> IncognitoAccent
                        isFocused -> MaterialTheme.colorScheme.primary
                        isIncognito -> IncognitoAccent.copy(alpha = 0.25f)
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Security / Incognito / Search Icon
                    when {
                        isIncognito && activeTab.isStartPage -> {
                            Icon(
                                imageVector = Icons.Default.VisibilityOff,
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
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = "Unencrypted HTTP connection",
                                tint = WarningAmber,
                                modifier = Modifier.size(17.dp)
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
                    } else if (!activeTab.isStartPage) {
                        IconButton(
                            onClick = onReloadOrStop,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("omnibox_reload_stop_button")
                        ) {
                            Icon(
                                imageVector = if (activeTab.isLoading) Icons.Default.Close else Icons.Default.Refresh,
                                contentDescription = if (activeTab.isLoading) "Stop loading" else "Reload page",
                                tint = mutedTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Tab Count Switcher Button
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenTabSwitcher)
                    .testTag("tab_switcher_button")
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .border(
                            width = 2.dp,
                            color = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.onSurface,
                            shape = RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (tabCount > 99) "99+" else tabCount.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Browser Menu Button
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
                    DropdownMenuItem(
                        text = { Text("New Tab") },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onNewTab(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("New Incognito Tab") },
                        leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onNewTab(true)
                        }
                    )
                    if (!activeTab.isStartPage) {
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(if (isBookmarked) "Remove Bookmark" else "Bookmark Page") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleBookmark()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Desktop Site") },
                            leadingIcon = { Icon(Icons.Default.Computer, contentDescription = null) },
                            trailingIcon = {
                                Checkbox(
                                    checked = activeTab.isDesktopMode,
                                    onCheckedChange = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleDesktopMode()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Find in Page") },
                            leadingIcon = { Icon(Icons.Default.FindInPage, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenFindInPage()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share Link") },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShareUrl()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Start Page") },
                            leadingIcon = { Icon(Icons.Default.Home, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onGoHome()
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("History") },
                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenHistory()
                        }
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

        // Autocomplete Suggestions
        AnimatedVisibility(visible = isFocused && textValue.text.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = containerBg,
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Direct search suggestion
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

@Composable
fun WebPageControlBar(
    activeTab: BrowserTab,
    isBookmarked: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isIncognito = activeTab.isIncognito
    val bg = if (isIncognito) IncognitoSurface else MaterialTheme.colorScheme.surface
    val fg = if (isIncognito) IncognitoOnSurface else MaterialTheme.colorScheme.onSurface
    val disabledFg = fg.copy(alpha = 0.3f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bg,
        tonalElevation = 2.dp
    ) {
        Column {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = if (isIncognito) IncognitoAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.outlineVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("web_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = fg
                    )
                }
                IconButton(
                    onClick = onForward,
                    enabled = activeTab.canGoForward,
                    modifier = Modifier.testTag("web_forward_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Forward",
                        tint = if (activeTab.canGoForward) fg else disabledFg
                    )
                }
                IconButton(
                    onClick = onHome,
                    modifier = Modifier.testTag("web_home_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Home,
                        contentDescription = "Start Page",
                        tint = fg
                    )
                }
                IconButton(
                    onClick = onToggleBookmark,
                    modifier = Modifier.testTag("web_bookmark_button")
                ) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark page",
                        tint = if (isBookmarked) {
                            if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary
                        } else fg
                    )
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("web_share_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share URL",
                        tint = fg
                    )
                }
            }
        }
    }
}
