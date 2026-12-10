package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.browser.BrowserTab
import com.example.browser.UrlClassifier
import com.example.ui.components.AtlasIcons
import com.example.ui.components.SiteFavicon
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoMuted
import com.example.ui.theme.IncognitoOnSurface
import com.example.ui.theme.IncognitoSurface
import com.example.ui.theme.IncognitoSurfaceElevated

@Composable
fun TabSwitcherOverlay(
    tabs: List<BrowserTab>,
    activeTabId: String,
    tabPreviews: Map<String, Bitmap>,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseAllTabs: (Boolean) -> Unit,
    onShowingIncognitoChanged: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val activeTab = remember(tabs, activeTabId) { tabs.firstOrNull { it.id == activeTabId } }
    var showingIncognito by remember(activeTabId) {
        mutableStateOf(activeTab?.isIncognito ?: false)
    }

    LaunchedEffect(showingIncognito) {
        onShowingIncognitoChanged(showingIncognito)
    }

    val normalTabs = remember(tabs) { tabs.filterNot { it.isIncognito } }
    val incognitoTabs = remember(tabs) { tabs.filter { it.isIncognito } }
    val displayedTabs = if (showingIncognito) incognitoTabs else normalTabs

    val surfaceColor = if (showingIncognito) IncognitoSurface else MaterialTheme.colorScheme.background
    val headerTextColor = if (showingIncognito) IncognitoOnSurface else MaterialTheme.colorScheme.onBackground

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        color = surfaceColor
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Controls: Back, Normal/Incognito Toggle, + New Tab
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_tab_switcher_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Return to current tab",
                        tint = headerTextColor
                    )
                }

                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.weight(1f)
                ) {
                    SegmentedButton(
                        selected = !showingIncognito,
                        onClick = { showingIncognito = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("tab_group_normal")
                    ) {
                        Text(
                            text = "Tabs (${normalTabs.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    SegmentedButton(
                        selected = showingIncognito,
                        onClick = { showingIncognito = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {
                            Icon(
                                imageVector = AtlasIcons.Incognito,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("tab_group_incognito")
                    ) {
                        Text(
                            text = "Incognito (${incognitoTabs.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = { onNewTab(showingIncognito) },
                    modifier = Modifier.testTag("new_tab_switcher_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = if (showingIncognito) "New incognito tab" else "New tab",
                        tint = headerTextColor
                    )
                }
            }

            if (displayedTabs.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { onCloseAllTabs(showingIncognito) },
                        modifier = Modifier.testTag("close_all_tabs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (showingIncognito) "Close incognito tabs" else "Close all tabs")
                    }
                }
            }

            if (displayedTabs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = if (showingIncognito) {
                            IncognitoSurfaceElevated
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.size(76.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (showingIncognito) AtlasIcons.Incognito else Icons.Default.Explore,
                                contentDescription = null,
                                tint = if (showingIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (showingIncognito) "No Incognito tabs open" else "No normal tabs open",
                        style = MaterialTheme.typography.titleMedium,
                        color = headerTextColor
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (showingIncognito) {
                            "Ujan won't save your browsing history, cookies or site data on this device. Websites, your employer or your internet provider may still see your activity."
                        } else {
                            "Open a new tab to start browsing."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (showingIncognito) IncognitoMuted else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = { onNewTab(showingIncognito) },
                        modifier = Modifier.testTag("empty_group_new_tab_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (showingIncognito) "New incognito tab" else "New tab")
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(displayedTabs, key = { it.id }) { tab ->
                        val isSelected = tab.id == activeTabId
                        val isIncognito = tab.isIncognito
                        val cardBg = if (isIncognito) IncognitoSurfaceElevated else MaterialTheme.colorScheme.surface
                        val titleColor = if (isIncognito) IncognitoOnSurface else MaterialTheme.colorScheme.onSurface
                        val subtitleColor = if (isIncognito) IncognitoMuted else MaterialTheme.colorScheme.onSurfaceVariant
                        val previewBitmap = if (!tab.isStartPage && !isIncognito) tabPreviews[tab.id] else null

                        Card(
                            onClick = { onSelectTab(tab.id) },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 3.dp else 1.dp),
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = when {
                                    isSelected && isIncognito -> IncognitoAccent
                                    isSelected -> MaterialTheme.colorScheme.primary
                                    isIncognito -> IncognitoAccent.copy(alpha = 0.25f)
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                                .testTag("tab_card_${tab.id}")
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Tab Card Header (Favicon + Title + Close X)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (tab.isStartPage) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isIncognito) {
                                                    IncognitoAccent.copy(alpha = 0.18f)
                                                } else {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                },
                                                modifier = Modifier.size(22.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = if (isIncognito) AtlasIcons.Incognito else Icons.Default.Explore,
                                                        contentDescription = null,
                                                        tint = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            SiteFavicon(
                                                title = tab.title,
                                                urlOrHost = tab.url,
                                                size = 22.dp,
                                                shape = RoundedCornerShape(6.dp),
                                                iconPadding = 3.dp
                                            )
                                        }

                                        Text(
                                            text = tab.title,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = titleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    IconButton(
                                        onClick = { onCloseTab(tab.id) },
                                        modifier = Modifier.testTag("close_tab_${tab.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Close tab ${tab.title}",
                                            tint = subtitleColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Page Preview Area
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            color = if (isIncognito) {
                                                IncognitoSurface
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (previewBitmap != null) {
                                        Image(
                                            bitmap = previewBitmap.asImageBitmap(),
                                            contentDescription = "Preview of ${tab.title}",
                                            contentScale = ContentScale.Crop,
                                            alignment = Alignment.TopCenter,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else if (tab.isStartPage) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isIncognito) AtlasIcons.Incognito else Icons.Default.Explore,
                                                contentDescription = null,
                                                tint = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(28.dp)
                                            )
                                            Text(
                                                text = if (isIncognito) "Private Start Page" else "Ujan Start Page",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = subtitleColor,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2
                                            )
                                        }
                                    } else {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(12.dp)
                                        ) {
                                            SiteFavicon(
                                                title = tab.title,
                                                urlOrHost = tab.url,
                                                size = 38.dp,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            Text(
                                                text = UrlClassifier.extractHost(tab.url).ifBlank { tab.url },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = subtitleColor,
                                                maxLines = 2,
                                                textAlign = TextAlign.Center,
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
}
