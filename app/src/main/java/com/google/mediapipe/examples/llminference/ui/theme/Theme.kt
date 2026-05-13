package com.google.mediapipe.examples.llminference.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary           = BrandBlueLight,
    onPrimary         = Color.White,
    primaryContainer  = BrandBlueDark,
    onPrimaryContainer = Color.White,
    secondary         = BrandPurple,
    onSecondary       = Color.White,
    tertiary          = BrandOrange,
    onTertiary        = Color.White,
    background        = Color(0xFF0E1116),
    onBackground      = Color.White,
    surface           = Color(0xFF161A22),
    onSurface         = Color.White,
    surfaceVariant    = Color(0xFF222838),
    onSurfaceVariant  = Color(0xFFD0D6E2)
)

private val LightColorScheme = lightColorScheme(
    primary           = BrandBlue,
    onPrimary         = Color.White,
    primaryContainer  = Color(0xFFD9E5FB),
    onPrimaryContainer = BrandBlueDark,
    secondary         = BrandPurple,
    onSecondary       = Color.White,
    secondaryContainer = Color(0xFFE7DCFE),
    onSecondaryContainer = Color(0xFF4A2DA0),
    tertiary          = BrandOrange,
    onTertiary        = Color.White,
    tertiaryContainer = Color(0xFFFFD9C4),
    onTertiaryContainer = Color(0xFF7A3A18),
    background        = Color(0xFFF7F9FC),
    onBackground      = Color(0xFF101218),
    surface           = Color.White,
    onSurface         = Color(0xFF101218),
    surfaceVariant    = Color(0xFFE5ECF6),
    onSurfaceVariant  = Color(0xFF3D4458)
)

@Composable
fun LLMInferenceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.primary.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
