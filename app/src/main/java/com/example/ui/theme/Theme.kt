package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = AtlasPrimaryDark,
    onPrimary = AtlasOnPrimaryDark,
    primaryContainer = AtlasPrimaryContainerDark,
    onPrimaryContainer = AtlasOnPrimaryContainerDark,
    secondary = AtlasSecondaryDark,
    onSecondary = AtlasOnSecondaryDark,
    secondaryContainer = AtlasSecondaryContainerDark,
    onSecondaryContainer = AtlasOnSecondaryContainerDark,
    tertiary = AtlasTertiaryDark,
    onTertiary = AtlasOnTertiaryDark,
    tertiaryContainer = AtlasTertiaryContainerDark,
    onTertiaryContainer = AtlasOnTertiaryContainerDark,
    background = AtlasBackgroundDark,
    onBackground = AtlasOnBackgroundDark,
    surface = AtlasSurfaceDark,
    onSurface = AtlasOnSurfaceDark,
    surfaceVariant = AtlasSurfaceVariantDark,
    onSurfaceVariant = AtlasOnSurfaceVariantDark,
    outline = AtlasOutlineDark,
    outlineVariant = AtlasOutlineVariantDark,
    error = ErrorCrimson
)

private val LightColorScheme = lightColorScheme(
    primary = AtlasPrimaryLight,
    onPrimary = AtlasOnPrimaryLight,
    primaryContainer = AtlasPrimaryContainerLight,
    onPrimaryContainer = AtlasOnPrimaryContainerLight,
    secondary = AtlasSecondaryLight,
    onSecondary = AtlasOnSecondaryLight,
    secondaryContainer = AtlasSecondaryContainerLight,
    onSecondaryContainer = AtlasOnSecondaryContainerLight,
    tertiary = AtlasTertiaryLight,
    onTertiary = AtlasOnTertiaryLight,
    tertiaryContainer = AtlasTertiaryContainerLight,
    onTertiaryContainer = AtlasOnTertiaryContainerLight,
    background = AtlasBackgroundLight,
    onBackground = AtlasOnBackgroundLight,
    surface = AtlasSurfaceLight,
    onSurface = AtlasOnSurfaceLight,
    surfaceVariant = AtlasSurfaceVariantLight,
    onSurfaceVariant = AtlasOnSurfaceVariantLight,
    outline = AtlasOutlineLight,
    outlineVariant = AtlasOutlineVariantLight,
    error = ErrorCrimson
)

val AtlasShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AtlasBrowserTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AtlasTypography,
        shapes = AtlasShapes,
        content = content
    )
}
