package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val UltronColorScheme = darkColorScheme(
    primary = UltronCrimson,
    onPrimary = UltronVoid,
    primaryContainer = UltronCrimsonDeep,
    onPrimaryContainer = UltronTextPrimary,
    secondary = UltronCyan,
    onSecondary = UltronVoid,
    secondaryContainer = UltronCyanContainer,
    onSecondaryContainer = UltronCyan,
    tertiary = UltronEmerald,
    onTertiary = UltronVoid,
    tertiaryContainer = UltronEmeraldContainer,
    onTertiaryContainer = UltronEmerald,
    background = UltronVoid,
    onBackground = UltronTextPrimary,
    surface = UltronObsidian,
    onSurface = UltronTextPrimary,
    surfaceVariant = UltronSurface,
    onSurfaceVariant = UltronTextSecondary,
    surfaceContainerLowest = UltronVoid,
    surfaceContainerLow = UltronObsidian,
    surfaceContainer = UltronSurface,
    surfaceContainerHigh = UltronSurfaceElevated,
    surfaceContainerHighest = UltronSurfaceBright,
    outline = UltronBorder,
    outlineVariant = UltronSurfaceBright,
    error = UltronError,
    onError = UltronVoid,
    errorContainer = UltronErrorContainer,
    onErrorContainer = UltronCrimsonSoft,
)

val UltronShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun UltronTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = UltronColorScheme,
        typography = UltronTypography,
        shapes = UltronShapes,
        content = content,
    )
}
