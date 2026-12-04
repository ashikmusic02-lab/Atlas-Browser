package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.DiscoverItem
import com.example.data.repository.DiscoverUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    uiState: DiscoverUiState,
    filteredItems: List<DiscoverItem>,
    selectedCategory: DiscoverCategory,
    searchQuery: String,
    discoverEnabled: Boolean = true,
    featuredSectionEnabled: Boolean = true,
    isRefreshing: Boolean = false,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onRefresh: () -> Unit,
    onSelectDiscoverItem: (DiscoverItem) -> Unit,
    onQuickOpenItem: (DiscoverItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val isBrowsingUnfiltered = selectedCategory.id == DiscoverCategory.ALL.id && searchQuery.isBlank()
    val allItems = (uiState as? DiscoverUiState.Success)?.allItems.orEmpty()
    val featured = remember(allItems) { allItems.filter { it.isFeatured } }
    val trending = remember(allItems) { allItems.filter { it.isTrending } }
    val heroItem = remember(featured, trending, allItems) {
        featured.firstOrNull() ?: trending.firstOrNull() ?: allItems.firstOrNull()
    }
    val remainingFeatured = remember(featured, heroItem) {
        if (heroItem == null) emptyList() else featured.filterNot { it.id == heroItem.id }
    }
    val recommended = remember(allItems) { allItems.filter { it.isRecommendedWebsite } }
    val latest = remember(allItems, heroItem) {
        allItems
            .filterNot { it.id == heroItem?.id }
            .sortedByDescending { it.publishedAtMillis }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .testTag("discover_pull_to_refresh")
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Discover",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Featured guides, trending stories, and curated web portals",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("discover_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Discover feed"
                            )
                        }
                    }
                }

                if (!discoverEnabled) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("discover_disabled_state")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PauseCircleOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Discover is currently paused",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Discover content visibility is disabled in remote platform configuration. Your browser tabs, bookmarks, and shortcuts remain available.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = onRefresh,
                                    modifier = Modifier.testTag("discover_disabled_refresh_button")
                                ) {
                                    Text("Check for updates")
                                }
                            }
                        }
                    }
                } else {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search articles, topics, or websites") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onSearchQueryChange("") },
                                        modifier = Modifier.testTag("discover_clear_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear search"
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("discover_search_input")
                        )
                    }

                    when (uiState) {
                        is DiscoverUiState.Loading -> {
                            item {
                                DiscoverLoadingState()
                            }
                        }

                        is DiscoverUiState.Error -> {
                            item {
                                DiscoverErrorState(
                                    message = uiState.message,
                                    onRetry = onRefresh
                                )
                            }
                        }

                        is DiscoverUiState.Success -> {
                            val notice = uiState.statusNotice
                            if (!notice.isNullOrBlank()) {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("discover_status_banner")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CloudQueue,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = notice,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = onRefresh,
                                                modifier = Modifier.testTag("discover_status_retry_button")
                                            ) {
                                                Text("Retry")
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(uiState.categories, key = { it.id }) { category ->
                                        FilterChip(
                                            selected = category.id == selectedCategory.id,
                                            onClick = { onSelectCategory(category) },
                                            label = { Text(category.label) },
                                            modifier = Modifier.testTag("discover_filter_${category.id}")
                                        )
                                    }
                                }
                            }

                            if (filteredItems.isEmpty()) {
                                item {
                                    DiscoverEmptyState(
                                        hasSearch = searchQuery.isNotBlank(),
                                        onResetFilters = onClearFilters
                                    )
                                }
                            } else if (isBrowsingUnfiltered) {
                                if (featuredSectionEnabled && heroItem != null) {
                                    item {
                                        DiscoverFeaturedHeroCard(
                                            item = heroItem,
                                            onClick = { onSelectDiscoverItem(heroItem) },
                                            onQuickOpen = { onQuickOpenItem(heroItem) }
                                        )
                                    }

                                    if (remainingFeatured.isNotEmpty()) {
                                        item {
                                            DiscoverSectionHeader(
                                                title = "More Featured",
                                                subtitle = "Hand-picked flagship portals"
                                            )
                                        }
                                        item {
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                items(remainingFeatured, key = { "featured_${it.id}" }) { item ->
                                                    DiscoverFeaturedCard(
                                                        item = item,
                                                        onClick = { onSelectDiscoverItem(item) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (trending.isNotEmpty()) {
                                    item {
                                        DiscoverSectionHeader(
                                            title = "Trending Now",
                                            subtitle = "Popular reads & active discussions"
                                        )
                                    }
                                    item {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            itemsIndexed(trending, key = { _, item -> "trending_${item.id}" }) { index, item ->
                                                DiscoverTrendingCard(
                                                    rank = index + 1,
                                                    item = item,
                                                    onClick = { onSelectDiscoverItem(item) }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (recommended.isNotEmpty()) {
                                    item {
                                        DiscoverSectionHeader(
                                            title = "Recommended Websites",
                                            subtitle = "Essential tools & global references"
                                        )
                                    }
                                    item {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(recommended, key = { "rec_${it.id}" }) { item ->
                                                DiscoverRecommendedSiteTile(
                                                    item = item,
                                                    onClick = { onSelectDiscoverItem(item) },
                                                    onQuickOpen = { onQuickOpenItem(item) }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (latest.isNotEmpty()) {
                                    item {
                                        DiscoverSectionHeader(
                                            title = "Latest Stories",
                                            subtitle = "${latest.size} curated items"
                                        )
                                    }

                                    items(latest, key = { "latest_${it.id}" }) { item ->
                                        DiscoverArticleCard(
                                            item = item,
                                            onClick = { onSelectDiscoverItem(item) },
                                            onQuickOpen = { onQuickOpenItem(item) }
                                        )
                                    }
                                }
                            } else {
                                item {
                                    val headerLabel = buildString {
                                        if (selectedCategory.id != DiscoverCategory.ALL.id) {
                                            append(selectedCategory.label)
                                            append(" · ")
                                        }
                                        append("${filteredItems.size} ")
                                        append(if (filteredItems.size == 1) "result" else "results")
                                    }
                                    Text(
                                        text = headerLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("discover_results_count")
                                    )
                                }

                                items(filteredItems, key = { "filtered_${it.id}" }) { item ->
                                    DiscoverArticleCard(
                                        item = item,
                                        onClick = { onSelectDiscoverItem(item) },
                                        onQuickOpen = { onQuickOpenItem(item) }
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
