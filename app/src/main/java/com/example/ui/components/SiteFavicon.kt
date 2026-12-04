package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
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
    iconPadding: Dp = (size.value * 0.16f).coerceIn(4f, 10f).dp,
    shadowElevation: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resolvedIconUrl = remember(urlOrHost, iconUrl) {
        faviconUrlFor(urlOrHost = urlOrHost, customIconUrl = iconUrl)
    }
    val initialLetter = remember(title, urlOrHost) {
        val label = title.trim().ifBlank { UrlClassifier.extractHost(urlOrHost).trim() }
        label.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
    }

    if (resolvedIconUrl == null) {
        FaviconLetterFallback(
            letter = initialLetter,
            accentColor = accentColor,
            size = size,
            shape = shape,
            shadowElevation = shadowElevation,
            modifier = modifier
        )
        return
    }

    val imageRequest = remember(context, resolvedIconUrl) {
        ImageRequest.Builder(context)
            .data(resolvedIconUrl)
            .crossfade(true)
            .build()
    }

    SubcomposeAsyncImage(
        model = imageRequest,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
        loading = {
            FaviconLetterFallback(
                letter = initialLetter,
                accentColor = accentColor,
                size = size,
                shape = shape,
                shadowElevation = shadowElevation
            )
        },
        error = {
            FaviconLetterFallback(
                letter = initialLetter,
                accentColor = accentColor,
                size = size,
                shape = shape,
                shadowElevation = shadowElevation
            )
        },
        success = {
            val imageScope = this
            Surface(
                shape = shape,
                color = Color.White,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                shadowElevation = shadowElevation,
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(iconPadding),
                    contentAlignment = Alignment.Center
                ) {
                    imageScope.SubcomposeAsyncImageContent(
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
    )
}

@Composable
private fun FaviconLetterFallback(
    letter: String,
    accentColor: Color,
    size: Dp,
    shape: Shape,
    shadowElevation: Dp,
    modifier: Modifier = Modifier
) {
    val fontSizeSp = (size.value * 0.42f).coerceIn(13f, 22f).sp
    Surface(
        shape = shape,
        color = accentColor,
        shadowElevation = shadowElevation,
        modifier = modifier.size(size)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(accentColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = letter,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = fontSizeSp
                ),
                color = Color.White
            )
        }
    }
}
