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
    primary              = Color(0xFF5B9FFF),
    onPrimary            = Color(0xFF000D22),
    primaryContainer     = Color(0xFF0D2755),
    onPrimaryContainer   = Color(0xFFB0CCFF),
    secondary            = Color(0xFFB085FF),
    onSecondary          = Color(0xFF0D0020),
    secondaryContainer   = Color(0xFF2A1560),
    onSecondaryContainer = Color(0xFFD4BBFF),
    tertiary             = Color(0xFFFF9B50),
    onTertiary           = Color(0xFF1A0A00),
    tertiaryContainer    = Color(0xFF4A2000),
    onTertiaryContainer  = Color(0xFFFFD0A8),
    background           = Color(0xFF020206),
    onBackground         = Color(0xFFEEF0FF),
    surface              = Color(0xFF08090F),
    onSurface            = Color(0xFFE8EAFF),
    surfaceVariant       = Color(0xFF10131E),
    onSurfaceVariant     = Color(0xFFADB5CC),
    outline              = Color(0xFF242838),
    outlineVariant       = Color(0xFF161A28),
    error                = Color(0xFFFF6B6B),
    onError              = Color(0xFF200000),
    errorContainer       = Color(0xFF3A1010),
    onErrorContainer     = Color(0xFFFFB4B4),
    scrim                = Color(0xFF000000)
)

private val LightColorScheme = lightColorScheme(
    primary              = BrandBlue,
    onPrimary            = Color.White,
    primaryContainer     = Color(0xFFD4E6FF),
    onPrimaryContainer   = BrandBlueDark,
    secondary            = BrandPurple,
    onSecondary          = Color.White,
    secondaryContainer   = Color(0xFFEADDFF),
    onSecondaryContainer = Color(0xFF4A2DA0),
    tertiary             = BrandOrange,
    onTertiary           = Color.White,
    tertiaryContainer    = Color(0xFFFFDDC8),
    onTertiaryContainer  = Color(0xFF7A3A18),
    background           = Color(0xFFF6F8FC),
    onBackground         = Color(0xFF0E1018),
    surface              = Color.White,
    onSurface            = Color(0xFF0E1018),
    surfaceVariant       = Color(0xFFE4EBF5),
    onSurfaceVariant     = Color(0xFF3D4458),
    outline              = Color(0xFFB0BCCC)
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
            window.statusBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
