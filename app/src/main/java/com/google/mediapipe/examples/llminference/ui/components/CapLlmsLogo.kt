package com.google.mediapipe.examples.llminference.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.ui.theme.BrandBlue
import com.google.mediapipe.examples.llminference.ui.theme.BrandLime
import com.google.mediapipe.examples.llminference.ui.theme.BrandOrange
import com.google.mediapipe.examples.llminference.ui.theme.BrandPurple

/**
 * The CAP-LLMs brand logo, rendered with Compose primitives:
 *   - cobalt-blue rounded plate
 *   - lime-outlined "CAP" with a purple-to-orange gradient fill
 *   - rotated lime "LLMS" badge overlapping the CAP word mark
 *
 * Use [size] to tune scale; the typography and badge dimensions follow it.
 */
@Composable
fun CapLlmsLogo(
    modifier: Modifier = Modifier,
    size: Dp = 96.dp
) {
    val capFontSize = (size.value * 0.74f).sp
    val capStrokeWidth = (size.value * 0.06f).coerceAtLeast(3f)
    val badgeFontSize = (size.value * 0.18f).sp
    val plateCorner = size * 0.10f
    val capGradient = Brush.linearGradient(
        colors = listOf(BrandPurple, BrandOrange)
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(plateCorner))
            .background(BrandBlue)
            .padding(horizontal = size * 0.20f, vertical = size * 0.18f),
        contentAlignment = Alignment.Center
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            // Lime stroked CAP underneath
            Text(
                text = "CAP",
                fontSize = capFontSize,
                fontWeight = FontWeight.Black,
                style = TextStyle(
                    color = BrandLime,
                    drawStyle = Stroke(
                        width = capStrokeWidth,
                        join = StrokeJoin.Round
                    )
                )
            )
            // Gradient-filled CAP on top
            Text(
                text = "CAP",
                fontSize = capFontSize,
                fontWeight = FontWeight.Black,
                style = TextStyle(brush = capGradient)
            )

            // "LLMS" badge: lime pill rotated and pinned to the bottom-right
            // corner of the CAP word mark, mimicking the source artwork.
            Box(
                modifier = Modifier
                    .rotate(-12f)
                    .offset(x = size * 0.06f, y = size * 0.04f)
                    .clip(RoundedCornerShape(size * 0.04f))
                    .background(BrandLime)
                    .padding(
                        horizontal = size * 0.06f,
                        vertical = size * 0.015f
                    )
            ) {
                Text(
                    text = "LLMS",
                    fontSize = badgeFontSize,
                    fontWeight = FontWeight.ExtraBold,
                    color = BrandBlue,
                    style = TextStyle(letterSpacing = 0.5.sp)
                )
            }
        }
    }
}
