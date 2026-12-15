package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalAccentTheme = staticCompositionLocalOf { AccentTheme.CYAN }

val VelocityShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VelocityClientTheme(
    accentTheme: AccentTheme = AccentTheme.CYAN,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = accentTheme.primary,
        onPrimary = ObsidianBase,
        primaryContainer = accentTheme.primary.copy(alpha = 0.18f),
        onPrimaryContainer = accentTheme.primary,
        secondary = accentTheme.secondary,
        onSecondary = ObsidianBase,
        secondaryContainer = ObsidianContainerHigh,
        onSecondaryContainer = TextPrimary,
        tertiary = StatusEmerald,
        onTertiary = ObsidianBase,
        background = ObsidianBase,
        onBackground = TextPrimary,
        surface = ObsidianSurface,
        onSurface = TextPrimary,
        surfaceVariant = ObsidianContainer,
        onSurfaceVariant = TextSecondary,
        surfaceContainer = ObsidianContainer,
        surfaceContainerHigh = ObsidianContainerHigh,
        outline = ObsidianBorder,
        outlineVariant = Color(0xFF1E2436),
        error = StatusCrimson,
        onError = TextPrimary
    )

    CompositionLocalProvider(LocalAccentTheme provides accentTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VelocityTypography,
            shapes = VelocityShapes,
            content = content
        )
    }
}
