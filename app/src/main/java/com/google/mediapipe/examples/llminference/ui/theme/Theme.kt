package com.google.mediapipe.examples.llminference.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val AppColorScheme = darkColorScheme(
    primary = TealPrimary,
    onPrimary = DarkNavy,
    primaryContainer = Color(0xFF003D30),
    onPrimaryContainer = TealLight,
    secondary = TealLight,
    onSecondary = DarkNavy,
    secondaryContainer = DarkCard,
    onSecondaryContainer = TextPrimary,
    tertiary = GreenAccent,
    onTertiary = DarkNavy,
    tertiaryContainer = Color(0xFF1B3A2D),
    onTertiaryContainer = GreenAccent,
    background = DarkNavy,
    onBackground = TextPrimary,
    surface = DarkSurface,
    onSurface = TextPrimary,
    surfaceVariant = DarkCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainer = DarkCard,
    outline = DarkBorder,
    error = ErrorRed,
    onError = TextPrimary,
    errorContainer = Color(0xFF3D1515),
    onErrorContainer = ErrorRed,
)

@Composable
fun LLMInferenceTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = DarkNavy.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
    }

    MaterialTheme(
        colorScheme = AppColorScheme,
        typography = Typography,
        content = content
    )
}
