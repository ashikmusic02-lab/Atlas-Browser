package com.example.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ads.AdMobManager
import com.example.browser.DisplayShortcut
import com.example.browser.UrlClassifier
import com.example.data.preferences.SearchEngine
import com.example.data.repository.ContinueWhereYouLeftEntry
import com.example.data.repository.DiscoverItem
import com.example.ui.components.AtlasIcons
import com.example.ui.components.SearchEngineBadge
import com.example.ui.components.SiteFavicon
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoMuted
import com.example.ui.theme.IncognitoOnSurface
import com.example.ui.theme.IncognitoSurface
import java.io.File

private val BrandBlueLight = Color(0xFF2B5BD7)
private val BrandBlueDark = Color(0xFF7BA5FF)
private val GradientTileTopLight = Color(0xFFEEF1FF)
private val GradientTileBottomLight = Color(0xFFD9E1FF)
private val SoftBlueBorderLight = Color(0xFFC7D2F6)
private val GradientTileTopDark = Color(0xFF1E263D)
private val GradientTileBottomDark = Color(0xFF273252)
private val SoftBlueBorderDark = Color(0xFF3A4973)
private val CardTextNavy = Color(0xFF1E293B)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeStartScreen(
    isIncognito: Boolean,
    searchEngine: SearchEngine,
    shortcuts: List<DisplayShortcut>,
    continueWhereYouLeft: List<ContinueWhereYouLeftEntry>,
    showContinueSection: Boolean = true,
    screenshotFileFor: (ContinueWhereYouLeftEntry) -> File,
    aiModeUrl: String?,
    discoverEnabled: Boolean = true,
    discoverPreview: List<DiscoverItem>,
    announcementBanner: String? = null,
    maintenanceMode: Boolean = false,
    isIncognitoMultiProfileSupported: Boolean = true,
    onDismissAnnouncement: () -> Unit = {},
    onSuppressIncognitoLock: () -> Unit = {},
    onFocusOmnibox: () -> Unit,
    onSubmitSearchOrUrl: (String) -> Unit,
    onOpenAiMode: () -> Unit,
    onOpenUrl: (String, String?) -> Unit,
    onOpenNewIncognitoTab: () -> Unit,
    onAddShortcutClick: () -> Unit,
    onDeleteShortcut: (Long) -> Unit,
    onSeeAllDiscover: () -> Unit,
    onOpenDiscoverItem: (DiscoverItem) -> Unit = { item -> onOpenUrl(item.destinationUrl, item.title) },
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isIncognito) {
        IncognitoHomeStartView(
            isMultiProfileSupported = isIncognitoMultiProfileSupported,
            modifier = modifier
        )
        return
    }

    val context = LocalContext.current
    var editingShortcuts by remember { mutableStateOf(false) }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                onSubmitSearchOrUrl(spoken)
            }
        }
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val brandAccent = if (isDark) BrandBlueDark else BrandBlueLight
    val tileTopColor = if (isDark) GradientTileTopDark else GradientTileTopLight
    val tileBottomColor = if (isDark) GradientTileBottomDark else GradientTileBottomLight
    val softBorderColor = if (isDark) SoftBlueBorderDark else SoftBlueBorderLight
    val searchContainerColor = if (isDark) Color(0xFF161F33) else Color.White
    val pillContainerColor = if (isDark) Color(0xFF161F33) else Color.White
    val cardTitleColor = if (isDark) MaterialTheme.colorScheme.onSurface else CardTextNavy
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // b) Centered Wordmark
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Explore,
                        contentDescription = null,
                        tint = brandAccent,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Ujan",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = brandAccent
                    )
                }
            }

            // c) Rounded Search Box
            item {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = searchContainerColor,
                    border = BorderStroke(1.dp, softBorderColor),
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .clickable { onFocusOmnibox() }
                        .testTag("home_search_box")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 16.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SearchEngineBadge(searchEngine = searchEngine)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Search ${searchEngine.displayName} or type URL",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
                            color = secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val voiceIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(
                                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                    )
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search")
                                }
                                AdMobManager.suppressNextAppOpen("voice_search")
                                onSuppressIncognitoLock()
                                try {
                                    voiceSearchLauncher.launch(voiceIntent)
                                } catch (_: ActivityNotFoundException) {
                                    onFocusOmnibox()
                                }
                            },
                            modifier = Modifier.testTag("home_voice_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Voice search",
                                tint = brandAccent
                            )
                        }
                    }
                }
            }

            // d) Quick Pill Row: AI Mode (left when enabled) + Incognito (right, or centered when AI Mode hidden)
            item {
                val showAiMode = !aiModeUrl.isNullOrBlank()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (showAiMode) Arrangement.SpaceBetween else Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showAiMode) {
                        HomeActionPill(
                            label = "AI Mode",
                            icon = Icons.Default.AutoAwesome,
                            containerColor = pillContainerColor,
                            borderColor = softBorderColor,
                            iconTint = brandAccent,
                            textColor = cardTitleColor,
                            onClick = onOpenAiMode,
                            modifier = Modifier.testTag("home_ai_mode_pill")
                        )
                    }
                    HomeActionPill(
                        label = "Incognito",
                        icon = AtlasIcons.Incognito,
                        containerColor = pillContainerColor,
                        borderColor = softBorderColor,
                        iconTint = brandAccent,
                        textColor = cardTitleColor,
                        onClick = onOpenNewIncognitoTab,
                        modifier = Modifier.testTag("home_incognito_pill")
                    )
                }
            }

            if (maintenanceMode) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_maintenance_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Build,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Scheduled maintenance is active. Some online features may be temporarily unavailable.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            if (!announcementBanner.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_announcement_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Campaign,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = announcementBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissAnnouncement,
                                modifier = Modifier.testTag("dismiss_announcement_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss announcement",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // e) Quick Access 2x4 Grid (up to 7 shortcuts + "+" tile)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val hasEditableShortcuts = shortcuts.any { !it.isRemote && it.localId != null }
                    if (hasEditableShortcuts && editingShortcuts) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { editingShortcuts = false },
                                modifier = Modifier.testTag("toggle_edit_shortcuts_button")
                            ) {
                                Text("Done")
                            }
                        }
                    }

                    val tileShape = RoundedCornerShape(12.dp)
                    val tileBrush = Brush.verticalGradient(listOf(tileTopColor, tileBottomColor))
                    val rows = (shortcuts.take(7) + listOf<DisplayShortcut?>(null)).chunked(4)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { shortcut ->
                                    if (shortcut == null) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(onClick = onAddShortcutClick)
                                                .testTag("add_shortcut_tile")
                                                .padding(vertical = 2.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .shadow(if (isDark) 0.dp else 2.dp, tileShape)
                                                    .clip(tileShape)
                                                    .background(tileBrush, tileShape)
                                                    .border(1.dp, softBorderColor, tileShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = "Add shortcut",
                                                    tint = brandAccent,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Add",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                color = secondaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    } else {
                                        val localShortcutId = shortcut.localId
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .combinedClickable(
                                                    onClick = {
                                                        if (!editingShortcuts) {
                                                            onOpenUrl(shortcut.url, shortcut.title)
                                                        }
                                                    },
                                                    onLongClick = {
                                                        if (shortcuts.any { !it.isRemote && it.localId != null }) {
                                                            editingShortcuts = !editingShortcuts
                                                        }
                                                    }
                                                )
                                                .testTag("shortcut_tile_${shortcut.key}")
                                                .padding(vertical = 2.dp),
                                            contentAlignment = Alignment.TopCenter
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .shadow(if (isDark) 0.dp else 2.dp, tileShape)
                                                        .clip(tileShape)
                                                        .background(tileBrush, tileShape)
                                                        .border(1.dp, softBorderColor, tileShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    SiteFavicon(
                                                        title = shortcut.title,
                                                        urlOrHost = shortcut.url,
                                                        iconUrl = shortcut.iconUrl,
                                                        accentColor = Color(shortcut.accentHex),
                                                        size = 40.dp,
                                                        shape = tileShape,
                                                        iconPadding = 6.dp,
                                                        drawBackgroundCard = false
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = shortcut.title,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = primaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center
                                                )
                                            }

                                            if (editingShortcuts && !shortcut.isRemote && localShortcutId != null) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(end = 6.dp)
                                                        .size(20.dp)
                                                        .clickable { onDeleteShortcut(localShortcutId) }
                                                        .testTag("delete_shortcut_$localShortcutId")
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Default.Close,
                                                            contentDescription = "Remove ${shortcut.title}",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // f) Continue where you left
            if (showContinueSection && continueWhereYouLeft.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Continue where you left",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = primaryText
                            )
                            TextButton(
                                onClick = onOpenHistory,
                                modifier = Modifier.testTag("home_open_history_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("History")
                            }
                        }

                        val cardShape = RoundedCornerShape(16.dp)
                        val cardBrush = Brush.verticalGradient(listOf(tileTopColor, tileBottomColor))

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(continueWhereYouLeft, key = { it.url }) { entry ->
                                val previewFile = screenshotFileFor(entry)
                                val host = UrlClassifier.extractHost(entry.url).ifBlank { entry.url }
                                Column(
                                    modifier = Modifier
                                        .width(150.dp)
                                        .clip(cardShape)
                                        .background(cardBrush, cardShape)
                                        .border(1.dp, softBorderColor, cardShape)
                                        .clickable { onOpenUrl(entry.url, entry.title) }
                                        .testTag("continue_left_card_${entry.url.hashCode()}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(84.dp)
                                            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(previewFile)
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = entry.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                lineHeight = 15.sp
                                            ),
                                            color = cardTitleColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            SiteFavicon(
                                                title = entry.title,
                                                urlOrHost = entry.url,
                                                iconUrl = entry.faviconUrl,
                                                size = 14.dp,
                                                shape = RoundedCornerShape(4.dp),
                                                iconPadding = 1.dp
                                            )
                                            Text(
                                                text = host,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                                color = secondaryText,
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

            // g) Discover Preview Section (no ad banner, clean uniform 16:9 big cards)
            if (discoverEnabled && discoverPreview.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Discover",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = primaryText
                            )
                            TextButton(
                                onClick = onSeeAllDiscover,
                                modifier = Modifier.testTag("home_see_all_discover_button")
                            ) {
                                Text("See all")
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        discoverPreview.take(3).forEach { item ->
                            DiscoverArticleCard(
                                item = item,
                                onClick = { onOpenDiscoverItem(item) },
                                onQuickOpen = { onOpenDiscoverItem(item) },
                                isIncognito = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: Color,
    borderColor: Color,
    iconTint: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .wrapContentWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(17.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.height(34.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun IncognitoHomeStartView(
    isMultiProfileSupported: Boolean = true,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(IncognitoSurface)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = AtlasIcons.Incognito,
                contentDescription = "Incognito",
                tint = IncognitoAccent,
                modifier = Modifier.size(64.dp)
            )
            Text(
                text = "You've gone Incognito",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = IncognitoOnSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Ujan won't save your browsing history, cookies or site data on this device. Websites, your employer or your internet provider may still see your activity.",
                style = MaterialTheme.typography.bodyMedium,
                color = IncognitoMuted,
                textAlign = TextAlign.Center
            )
            if (!isMultiProfileSupported) {
                Text(
                    text = "This device's WebView version cannot fully separate Incognito cookies. Update Android System WebView for stronger privacy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = IncognitoMuted.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .testTag("incognito_multiprofile_unsupported_notice")
                )
            }
        }
    }
}
