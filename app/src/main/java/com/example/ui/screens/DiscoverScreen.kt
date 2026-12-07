package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
    @Suppress("UNUSED_PARAMETER") featuredSectionEnabled: Boolean = true,
    isRefreshing: Boolean = false,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onRefresh: () -> Unit,
    onSelectDiscoverItem: (DiscoverItem) -> Unit,
    onQuickOpenItem: (DiscoverItem) -> Unit,
    modifier: Modifier = Modifier
) {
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Discover",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Stories and featured websites",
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

                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search stories or topics") },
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

                        if (uiState.allItems.isEmpty()) {
                            item {
                                DiscoverEmptyState(
                                    hasSearch = false,
                                    onResetFilters = onClearFilters,
                                    onRetry = onRefresh
                                )
                            }
                        } else if (filteredItems.isEmpty()) {
                            item {
                                DiscoverEmptyState(
                                    hasSearch = true,
                                    onResetFilters = onClearFilters,
                                    onRetry = onRefresh
                                )
                            }
                        } else {
                            items(filteredItems, key = { "story_${it.id}" }) { item ->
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
