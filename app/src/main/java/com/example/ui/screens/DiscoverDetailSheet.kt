package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import com.example.browser.UrlClassifier
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.DiscoverItem
import com.example.data.repository.GoogleDriveUrlHelper
import com.example.data.repository.OpenGraphThumbnailResolver
import com.example.data.repository.YouTubeThumbnailHelper
import com.example.ui.components.SiteFavicon
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun rememberShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerOffset"
    )
    val baseColor = MaterialTheme.colorScheme.surfaceVariant
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerHighest
    return Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(translateAnim - 300f, 0f),
        end = Offset(translateAnim, 300f)
    )
}

data class CategoryVisualStyle(
    val startColor: Color,
    val endColor: Color,
    val icon: ImageVector
)

fun discoverCategoryVisualStyle(category: DiscoverCategory): CategoryVisualStyle {
    return when (category.id.lowercase()) {
        "tech", "technology", "ai" -> CategoryVisualStyle(
            startColor = Color(0xFF1D4ED8),
            endColor = Color(0xFF0F766E),
            icon = Icons.Default.Memory
        )
        "science" -> CategoryVisualStyle(
            startColor = Color(0xFF0369A1),
            endColor = Color(0xFF4338CA),
            icon = Icons.Default.Science
        )
        "news", "world" -> CategoryVisualStyle(
            startColor = Color(0xFF1E3A8A),
            endColor = Color(0xFF0284C7),
            icon = Icons.Default.Newspaper
        )
        "business", "finance" -> CategoryVisualStyle(
            startColor = Color(0xFF065F46),
            endColor = Color(0xFF0F766E),
            icon = Icons.Default.AccountBalance
        )
        "entertainment", "media", "culture" -> CategoryVisualStyle(
            startColor = Color(0xFF7E22CE),
            endColor = Color(0xFFBE185D),
            icon = Icons.Default.Movie
        )
        "sports" -> CategoryVisualStyle(
            startColor = Color(0xFFB45309),
            endColor = Color(0xFFDC2626),
            icon = Icons.Default.SportsSoccer
        )
        "productivity", "tools" -> CategoryVisualStyle(
            startColor = Color(0xFF334155),
            endColor = Color(0xFF1D4ED8),
            icon = Icons.Default.WorkOutline
        )
        "learning", "education", "guides" -> CategoryVisualStyle(
            startColor = Color(0xFF0F766E),
            endColor = Color(0xFF0284C7),
            icon = Icons.Default.AutoStories
        )
        else -> CategoryVisualStyle(
            startColor = Color(0xFF1E40AF),
            endColor = Color(0xFF0E7490),
            icon = Icons.Default.Explore
        )
    }
}

@Composable
fun DiscoverThumbnail(
    item: DiscoverItem,
    height: Dp? = null,
    shape: Shape = RoundedCornerShape(16.dp),
    showEditorialFallback: Boolean = true,
    isIncognito: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sizeModifier = if (height != null) {
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
    } else {
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
    }

    val rawThumbnailUrl = item.thumbnailUrl?.trim()?.takeIf { it.isNotBlank() }
    val remoteUrl = remember(rawThumbnailUrl) {
        rawThumbnailUrl?.let { GoogleDriveUrlHelper.convertShareUrlIfNeeded(it) }
    }
    val ytUrls = remember(remoteUrl, item.destinationUrl) {
        if (remoteUrl == null) YouTubeThumbnailHelper.thumbnailUrlsFor(item.destinationUrl) else null
    }
    val shouldResolveOg =
        remoteUrl == null &&
            ytUrls == null &&
            item.localArtworkRes == null &&
            !isIncognito

    var resolvedOgUrl by remember(item.destinationUrl, shouldResolveOg) {
        mutableStateOf(
            if (shouldResolveOg) {
                OpenGraphThumbnailResolver.getCachedIfValid(context, item.destinationUrl)
            } else {
                null
            }
        )
    }

    LaunchedEffect(item.destinationUrl, shouldResolveOg) {
        if (shouldResolveOg && resolvedOgUrl == null) {
            resolvedOgUrl = OpenGraphThumbnailResolver.resolve(context, item.destinationUrl)
        }
    }

    if (remoteUrl != null) {
        val imageRequest = remember(context, remoteUrl) {
            ImageRequest.Builder(context)
                .data(remoteUrl)
                .crossfade(true)
                .build()
        }
        SubcomposeAsyncImage(
            model = imageRequest,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = sizeModifier,
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(rememberShimmerBrush())
                )
            },
            error = {
                DiscoverThumbnailFallback(
                    item = item,
                    showEditorialFallback = showEditorialFallback,
                    modifier = Modifier.fillMaxSize()
                )
            },
            success = {
                SubcomposeAsyncImageContent(
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        )
    } else if (ytUrls != null) {
        val primaryYtRequest = remember(context, ytUrls.maxResUrl) {
            ImageRequest.Builder(context)
                .data(ytUrls.maxResUrl)
                .crossfade(true)
                .build()
        }
        val fallbackYtRequest = remember(context, ytUrls.hqFallbackUrl) {
            ImageRequest.Builder(context)
                .data(ytUrls.hqFallbackUrl)
                .crossfade(true)
                .build()
        }
        SubcomposeAsyncImage(
            model = primaryYtRequest,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = sizeModifier,
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(rememberShimmerBrush())
                )
            },
            error = {
                SubcomposeAsyncImage(
                    model = fallbackYtRequest,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(rememberShimmerBrush())
                        )
                    },
                    error = {
                        DiscoverThumbnailFallback(
                            item = item,
                            showEditorialFallback = showEditorialFallback,
                            modifier = Modifier.fillMaxSize()
                        )
                    },
                    success = {
                        SubcomposeAsyncImageContent(
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                )
            },
            success = {
                SubcomposeAsyncImageContent(
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        )
    } else if (resolvedOgUrl != null) {
        val ogUrl = resolvedOgUrl
        var imageLoaded by remember(ogUrl) { mutableStateOf(false) }
        val fadeAlpha by animateFloatAsState(
            targetValue = if (imageLoaded) 1f else 0f,
            animationSpec = tween(durationMillis = 280),
            label = "ogThumbnailFade"
        )
        val ogRequest = remember(context, ogUrl) {
            ImageRequest.Builder(context)
                .data(ogUrl)
                .build()
        }
        Box(modifier = sizeModifier) {
            DiscoverThumbnailFallback(
                item = item,
                showEditorialFallback = showEditorialFallback,
                modifier = Modifier.fillMaxSize()
            )
            AsyncImage(
                model = ogRequest,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                onSuccess = { imageLoaded = true },
                onError = { imageLoaded = false },
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(fadeAlpha)
            )
        }
    } else {
        DiscoverThumbnailFallback(
            item = item,
            showEditorialFallback = showEditorialFallback,
            modifier = sizeModifier
        )
    }
}

@Composable
private fun DiscoverThumbnailFallback(
    item: DiscoverItem,
    showEditorialFallback: Boolean,
    modifier: Modifier = Modifier
) {
    val localRes = item.localArtworkRes
    if (localRes != null) {
        Image(
            painter = painterResource(id = localRes),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
        return
    }

    if (!showEditorialFallback) {
        Spacer(modifier = modifier)
        return
    }

    val style = remember(item.category) { discoverCategoryVisualStyle(item.category) }
    Box(
        modifier = modifier.background(
            Brush.linearGradient(colors = listOf(style.startColor, style.endColor))
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            SiteFavicon(
                title = item.sourceName,
                urlOrHost = item.destinationUrl,
                size = 48.dp,
                shape = RoundedCornerShape(14.dp),
                iconPadding = 6.dp
            )
            Text(
                text = item.sourceName,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiscoverDetailSheet(
    item: DiscoverItem,
    isIncognito: Boolean = false,
    onDismiss: () -> Unit,
    onOpenInBrowser: (DiscoverItem) -> Unit,
    onOpenInNewTab: (DiscoverItem) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val host = UrlClassifier.extractHost(item.destinationUrl).ifBlank { item.destinationUrl }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("discover_detail_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Content Details",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("discover_detail_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close details"
                    )
                }
            }

            DiscoverThumbnail(
                item = item,
                height = null,
                shape = RoundedCornerShape(16.dp),
                showEditorialFallback = true,
                isIncognito = isIncognito
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = item.category.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                if (item.isFeatured) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Featured",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (item.isTrending) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Trending",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }

                if (item.isSponsored) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "Sponsored",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = item.sourceName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "·",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "${item.publishedDateLabel} · ${item.readTimeLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = item.description,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = host,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = item.destinationUrl,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onOpenInBrowser(item) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("discover_detail_open_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open in Browser")
                }

                OutlinedButton(
                    onClick = { onOpenInNewTab(item) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("discover_detail_new_tab_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AddBox,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open in New Tab")
                }
            }
        }
    }
}
