package com.google.mediapipe.examples.llminference.ui.theme

import androidx.compose.ui.graphics.Color

// ── Brand palette (CAP-LLMs logo) ─────────────────────────────────────────────
// Derived directly from the logo: cobalt blue background, purple→orange "CAP"
// gradient, lime-green outline, blue "LLMS" badge.
val BrandBlue       = Color(0xFF0E5FE0)
val BrandBlueDark   = Color(0xFF0A47A8)
val BrandBlueLight  = Color(0xFF4A8BF0)
val BrandPurple     = Color(0xFF8B5CF6)
val BrandOrange     = Color(0xFFF08A4B)
val BrandLime       = Color(0xFFC4E63E)

// Backwards-compatible aliases (kept so existing imports still resolve).
val Purple80     = BrandPurple
val PurpleGrey80 = Color(0xFFB8C5E0)
val Pink80       = BrandOrange

val Purple40     = BrandBlue
val PurpleGrey40 = BrandPurple
val Pink40       = BrandOrange
