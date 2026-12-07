package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.UrlClassifier
import kotlin.math.absoluteValue

private val FAVICON_ACCENT_PALETTE = listOf(
    Color(0xFF2563EB),
    Color(0xFF0891B2),
    Color(0xFFEA580C),
    Color(0xFF059669),
    Color(0xFF7C3AED),
    Color(0xFFDC2626),
    Color(0xFF0D9488),
    Color(0xFF4F46E5)
)

fun deterministicAccentColor(seed: String): Color {
    val clean = seed.trim().lowercase()
    if (clean.isEmpty()) return FAVICON_ACCENT_PALETTE.first()
    val index = clean.hashCode().absoluteValue % FAVICON_ACCENT_PALETTE.size
    return FAVICON_ACCENT_PALETTE[index]
}

fun faviconUrlFor(urlOrHost: String, customIconUrl: String? = null): String? {
    val override = customIconUrl?.trim()
    if (!override.isNullOrBlank() &&
        (override.startsWith("https://") || override.startsWith("http://"))
    ) {
        return override
    }
    val host = UrlClassifier.extractHost(urlOrHost).trim()
    if (host.isBlank() || !host.contains('.')) return null
    return "https://www.google.com/s2/favicons?domain=${Uri.encode(host)}&sz=128"
}

@Composable
fun SiteFavicon(
    title: String,
    urlOrHost: String,
    iconUrl: String? = null,
    accentColor: Color = deterministicAccentColor(urlOrHost.ifBlank { title }),
    size: Dp = 40.dp,
    shape: Shape = RoundedCornerShape(12.dp),
    iconPadding: Dp = if (size >= 30.dp) 6.dp else (size.value * 0.14f).coerceIn(1f, 5f).dp,
    shadowElevation: Dp = 0.dp,
    drawBackgroundCard: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bundledRes = remember(urlOrHost) {
        SiteIconResolver.bundledLogoResOrNull(urlOrHost)
    }

    val initialLetter = remember(title, urlOrHost) {
        val label = title.trim().ifBlank { UrlClassifier.extractHost(urlOrHost).trim() }
        val firstAlnum = label.firstOrNull { it.isLetterOrDigit() } ?: label.firstOrNull()
        firstAlnum?.uppercaseChar()?.toString() ?: "W"
    }

    if (bundledRes != null) {
        TileFrame(
            size = size,
            shape = shape,
            shadowElevation = shadowElevation,
            drawBackgroundCard = drawBackgroundCard,
            modifier = modifier
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(iconPadding),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = bundledRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        return
    }

    val cacheKey = remember(urlOrHost, iconUrl) {
        SiteIconResolver.cacheKeyFor(urlOrHost = urlOrHost, customIconUrl = iconUrl)
    }

    var resolvedBitmap by remember(cacheKey) {
        mutableStateOf<Bitmap?>(cacheKey?.let { SiteIconResolver.getCachedFromMemory(it) })
    }

    LaunchedEffect(cacheKey) {
        if (cacheKey != null && resolvedBitmap == null) {
            resolvedBitmap = SiteIconResolver.resolveAndCache(
                context = context,
                urlOrHost = urlOrHost,
                customIconUrl = iconUrl
            )
        }
    }

    val bitmap = resolvedBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
    if (bitmap == null) {
        FaviconLetterTile(
            letter = initialLetter,
            accentColor = accentColor,
            size = size,
            shape = shape,
            shadowElevation = shadowElevation,
            modifier = modifier
        )
        return
    }

    val isSmallBitmap = bitmap.width < 48 && bitmap.height < 48
    TileFrame(
        size = size,
        shape = shape,
        shadowElevation = shadowElevation,
        drawBackgroundCard = drawBackgroundCard,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(iconPadding),
            contentAlignment = Alignment.Center
        ) {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            if (isSmallBitmap) {
                val maxAvailableDp = (size - iconPadding * 2).coerceAtLeast(10.dp)
                val naturalWidthDp = with(density) { bitmap.width.toDp() }.coerceAtMost(maxAvailableDp)
                val naturalHeightDp = with(density) { bitmap.height.toDp() }.coerceAtMost(maxAvailableDp)
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.size(width = naturalWidthDp, height = naturalHeightDp)
                )
            } else {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun TileFrame(
    size: Dp,
    shape: Shape,
    shadowElevation: Dp,
    drawBackgroundCard: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (!drawBackgroundCard) {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
        return
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val containerColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        Color.White
    }
    val borderColor = if (isDark) {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    }

    Surface(
        shape = shape,
        color = containerColor,
        border = BorderStroke(0.5.dp, borderColor),
        shadowElevation = shadowElevation,
        modifier = modifier.size(size)
    ) {
        content()
    }
}

@Composable
private fun FaviconLetterTile(
    letter: String,
    accentColor: Color,
    size: Dp,
    shape: Shape,
    shadowElevation: Dp,
    modifier: Modifier = Modifier
) {
    val fontSizeSp = (size.value * 0.44f).coerceIn(9f, 22f).sp
    val lighterTop = Color(
        red = (accentColor.red + 0.14f).coerceAtMost(1f),
        green = (accentColor.green + 0.14f).coerceAtMost(1f),
        blue = (accentColor.blue + 0.14f).coerceAtMost(1f),
        alpha = 1f
    )
    Surface(
        shape = shape,
        color = accentColor,
        shadowElevation = shadowElevation,
        modifier = modifier.size(size)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(lighterTop, accentColor))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = letter,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp
                ),
                color = Color.White
            )
        }
    }
}
