package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.preferences.SearchEngine

object AtlasIcons {

    /**
     * Custom Chrome-style detective hat-and-glasses incognito icon.
     */
    val Incognito: ImageVector by lazy {
        ImageVector.Builder(
            name = "Incognito",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Detective hat crown
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(7.15f, 11.1f)
                lineTo(8.55f, 4.9f)
                curveTo(8.75f, 4.05f, 9.5f, 3.5f, 10.35f, 3.65f)
                lineTo(12f, 4.0f)
                lineTo(13.65f, 3.65f)
                curveTo(14.5f, 3.5f, 15.25f, 4.05f, 15.45f, 4.9f)
                lineTo(16.85f, 11.1f)
                close()
            }
            // Wide hat brim
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(2.5f, 12.2f)
                curveTo(2.5f, 11.65f, 2.95f, 11.2f, 3.5f, 11.2f)
                lineTo(20.5f, 11.2f)
                curveTo(21.05f, 11.2f, 21.5f, 11.65f, 21.5f, 12.2f)
                curveTo(21.5f, 12.75f, 21.05f, 13.2f, 20.5f, 13.2f)
                lineTo(3.5f, 13.2f)
                curveTo(2.95f, 13.2f, 2.5f, 12.75f, 2.5f, 12.2f)
                close()
            }
            // Left eyeglass outer rim with hollow center (EvenOdd)
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            ) {
                // Outer circle center (7.5, 17.0), radius 3.1
                moveTo(7.5f, 13.9f)
                arcTo(3.1f, 3.1f, 0f, true, true, 7.49f, 13.9f)
                close()
                // Inner cutout center (7.5, 17.0), radius 1.65
                moveTo(7.5f, 15.35f)
                arcTo(1.65f, 1.65f, 0f, true, true, 7.49f, 15.35f)
                close()
            }
            // Right eyeglass outer rim with hollow center (EvenOdd)
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            ) {
                // Outer circle center (16.5, 17.0), radius 3.1
                moveTo(16.5f, 13.9f)
                arcTo(3.1f, 3.1f, 0f, true, true, 16.49f, 13.9f)
                close()
                // Inner cutout center (16.5, 17.0), radius 1.65
                moveTo(16.5f, 15.35f)
                arcTo(1.65f, 1.65f, 0f, true, true, 16.49f, 15.35f)
                close()
            }
            // Nose bridge connecting glasses
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(10.1f, 16.1f)
                curveTo(10.8f, 15.4f, 13.2f, 15.4f, 13.9f, 16.1f)
                lineTo(13.9f, 17.5f)
                curveTo(13.1f, 16.85f, 10.9f, 16.85f, 10.1f, 17.5f)
                close()
            }
        }.build()
    }
}

@Composable
fun SearchEngineBadge(
    searchEngine: SearchEngine,
    modifier: Modifier = Modifier
) {
    if (searchEngine == SearchEngine.GOOGLE) {
        Image(
            painter = painterResource(id = R.drawable.ic_site_google),
            contentDescription = searchEngine.displayName,
            contentScale = ContentScale.Fit,
            modifier = modifier.size(20.dp)
        )
    } else {
        Box(
            modifier = modifier.size(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = searchEngine.displayName,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

