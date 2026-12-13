package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val XAuraDarkColorScheme = darkColorScheme(
    primary = AuraCyan,
    onPrimary = Color(0xFF02161E),
    primaryContainer = AuraCyanContainer,
    onPrimaryContainer = AuraCyan,
    secondary = AuraViolet,
    onSecondary = Color(0xFF140B2E),
    secondaryContainer = AuraVioletContainer,
    onSecondaryContainer = AuraViolet,
    tertiary = AuraEmerald,
    onTertiary = Color(0xFF021E15),
    tertiaryContainer = AuraEmeraldContainer,
    onTertiaryContainer = AuraEmerald,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1A253B),
    error = AuraRose,
    onError = Color(0xFF2B0610),
    errorContainer = AuraRoseContainer,
    onErrorContainer = AuraRose
)

private val XAuraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun XAuraTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = XAuraDarkColorScheme,
        typography = AppTypography,
        shapes = XAuraShapes,
        content = content
    )
}
