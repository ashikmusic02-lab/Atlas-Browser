package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.browser.DisplayShortcut
import com.example.data.local.HistoryEntity
import com.example.data.repository.DiscoverItem
import com.example.ui.components.SiteFavicon
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoMuted
import com.example.ui.theme.IncognitoOnSurface
import com.example.ui.theme.IncognitoSurface
import com.example.ui.theme.IncognitoSurfaceElevated

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeStartScreen(
    isIncognito: Boolean,
    shortcuts: List<DisplayShortcut>,
    recentSites: List<HistoryEntity>,
    discoverPreview: List<DiscoverItem>,
    announcementBanner: String? = null,
    maintenanceMode: Boolean = false,
    onDismissAnnouncement: () -> Unit = {},
    onOpenUrl: (String, String?) -> Unit,
    onOpenNewIncognitoTab: () -> Unit,
    onAddShortcutClick: () -> Unit,
    onDeleteShortcut: (Long) -> Unit,
    onSeeAllDiscover: () -> Unit,
    onOpenDiscoverItem: (DiscoverItem) -> Unit = { item -> onOpenUrl(item.destinationUrl, item.title) },
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingShortcuts by remember { mutableStateOf(false) }

    val screenBg = if (isIncognito) IncognitoSurface else MaterialTheme.colorScheme.background
    val primaryText = if (isIncognito) IncognitoOnSurface else MaterialTheme.colorScheme.onBackground
    val secondaryText = if (isIncognito) IncognitoMuted else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Editorial Brand Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isIncognito) Icons.Default.VisibilityOff else Icons.Default.Explore,
                                contentDescription = null,
                                tint = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Text(
                                text = if (isIncognito) "Incognito" else "Atlas",
                                style = MaterialTheme.typography.headlineMedium,
                                color = primaryText
                            )
                        }
                        Text(
                            text = if (isIncognito) {
                                "Private session — activity is not saved"
                            } else {
                                "Global web observatory"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryText
                        )
                    }

                    if (!isIncognito) {
                        AssistChip(
                            onClick = onOpenNewIncognitoTab,
                            label = { Text("Incognito") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("home_incognito_chip")
                        )
                    }
                }
            }

            // Incognito Privacy Notice Card
            if (isIncognito) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = IncognitoSurfaceElevated,
                        border = BorderStroke(1.dp, IncognitoAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = IncognitoAccent,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "You've gone Incognito",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = IncognitoOnSurface
                                )
                                Text(
                                    text = "Atlas won't save your browsing history, cookies, or site cache once you close all Incognito tabs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = IncognitoMuted
                                )
                            }
                        }
                    }
                }
            }

            if (!isIncognito && maintenanceMode) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_maintenance_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Build,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Scheduled platform maintenance is active. Local browsing remains available.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            if (!isIncognito && !announcementBanner.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_announcement_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Campaign,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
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

            // Quick Access Shortcuts Section
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Quick Access",
                            style = MaterialTheme.typography.titleMedium,
                            color = primaryText
                        )
                        val hasEditableShortcuts = shortcuts.any { !it.isRemote && it.localId != null }
                        if (hasEditableShortcuts) {
                            TextButton(
                                onClick = { editingShortcuts = !editingShortcuts },
                                modifier = Modifier.testTag("toggle_edit_shortcuts_button")
                            ) {
                                Text(if (editingShortcuts) "Done" else "Edit")
                            }
                        }
                    }

                    val rows = (shortcuts + listOf<DisplayShortcut?>(null)).chunked(4)
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { shortcut ->
                                    if (shortcut == null) {
                                        // Add Shortcut Tile
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable(onClick = onAddShortcutClick)
                                                .testTag("add_shortcut_tile")
                                                .padding(vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = if (isIncognito) {
                                                    IncognitoSurfaceElevated
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                },
                                                modifier = Modifier.size(52.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Default.Add,
                                                        contentDescription = "Add shortcut",
                                                        tint = primaryText
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = "Add",
                                                style = MaterialTheme.typography.bodySmall,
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
                                                .clip(RoundedCornerShape(16.dp))
                                                .combinedClickable(
                                                    onClick = {
                                                        if (!editingShortcuts) {
                                                            onOpenUrl(shortcut.url, shortcut.title)
                                                        }
                                                    },
                                                    onLongClick = {
                                                        if (shortcuts.any { !it.isRemote && it.localId != null }) {
                                                            editingShortcuts = true
                                                        }
                                                    }
                                                )
                                                .testTag("shortcut_tile_${shortcut.key}")
                                                .padding(vertical = 6.dp),
                                            contentAlignment = Alignment.TopCenter
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                SiteFavicon(
                                                    title = shortcut.title,
                                                    urlOrHost = shortcut.url,
                                                    iconUrl = shortcut.iconUrl,
                                                    accentColor = Color(shortcut.accentHex),
                                                    size = 52.dp,
                                                    shape = RoundedCornerShape(16.dp),
                                                    shadowElevation = 2.dp
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = shortcut.title,
                                                    style = MaterialTheme.typography.bodySmall.copy(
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
                                                        .size(22.dp)
                                                        .clickable { onDeleteShortcut(localShortcutId) }
                                                        .testTag("delete_shortcut_$localShortcutId")
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Default.Close,
                                                            contentDescription = "Remove ${shortcut.title}",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(14.dp)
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

            // Recently Visited Strip (hidden in Incognito)
            if (!isIncognito && recentSites.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recently Visited",
                                style = MaterialTheme.typography.titleMedium,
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

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(recentSites, key = { it.id }) { site ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .width(164.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onOpenUrl(site.url, site.title) }
                                        .testTag("recent_site_card_${site.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        SiteFavicon(
                                            title = site.title,
                                            urlOrHost = site.url,
                                            size = 34.dp,
                                            shape = RoundedCornerShape(10.dp),
                                            iconPadding = 5.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = site.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = site.host,
                                                style = MaterialTheme.typography.bodySmall,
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

            // Discover Preview Section
            if (discoverPreview.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Discover",
                                style = MaterialTheme.typography.titleMedium,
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

                        val lead = discoverPreview.first()
                        Card(
                            onClick = { onOpenDiscoverItem(lead) },
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isIncognito) IncognitoSurfaceElevated else MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isIncognito) IncognitoAccent.copy(alpha = 0.25f) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_discover_lead_card")
                        ) {
                            Column {
                                if (lead.localArtworkRes != null || !lead.thumbnailUrl.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(150.dp)
                                    ) {
                                        DiscoverThumbnail(
                                            item = lead,
                                            height = 150.dp,
                                            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(
                                                            Color.Transparent,
                                                            Color.Black.copy(alpha = 0.55f)
                                                        )
                                                    )
                                                )
                                        )
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primary
                                            ) {
                                                Text(
                                                    text = lead.category.label.uppercase(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                            if (lead.isSponsored) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer
                                                ) {
                                                    Text(
                                                        text = "Sponsored",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (lead.isSponsored && lead.localArtworkRes == null && lead.thumbnailUrl.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                text = "Sponsored",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = lead.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = primaryText
                                    )
                                    Text(
                                        text = lead.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = secondaryText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${lead.sourceName} · ${lead.publishedDateLabel}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        discoverPreview.drop(1).take(2).forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isIncognito) IncognitoSurfaceElevated else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isIncognito) IncognitoAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onOpenDiscoverItem(item) }
                                    .testTag("home_discover_card_${item.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (item.localArtworkRes != null || !item.thumbnailUrl.isNullOrBlank()) {
                                        Box(modifier = Modifier.size(64.dp)) {
                                            DiscoverThumbnail(
                                                item = item,
                                                height = 64.dp,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = item.sourceName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (item.isSponsored) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer
                                                ) {
                                                    Text(
                                                        text = "Sponsored",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = primaryText,
                                            maxLines = 2,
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
}
