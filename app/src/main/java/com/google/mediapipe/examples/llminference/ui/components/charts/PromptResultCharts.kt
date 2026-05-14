package com.google.mediapipe.examples.llminference.ui.components.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.PromptResult
import com.google.mediapipe.examples.llminference.ui.theme.BrandBlue
import com.google.mediapipe.examples.llminference.ui.theme.BrandLime
import com.google.mediapipe.examples.llminference.ui.theme.BrandOrange
import com.google.mediapipe.examples.llminference.ui.theme.BrandPurple

/**
 * Five per-model charts computed straight from the persisted PromptResult list:
 *   1. Dataset accuracy (where `expected` is provided)
 *   2. TPS over prompt sequence (with dataset boundary markers)
 *   3. TTFT histogram
 *   4. Cumulative battery drop
 *   5. Chain-turn average TPS (only when chain prompts exist)
 *
 * Renders nothing if [results] is empty.
 */
@Composable
fun PromptResultCharts(
    modelName: String,
    results: List<PromptResult>,
    modifier: Modifier = Modifier
) {
    if (results.isEmpty()) return

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "Performans Grafikleri — $modelName",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            DatasetAccuracyChart(results)
            Spacer(Modifier.height(14.dp))

            TpsSequenceChart(results)
            Spacer(Modifier.height(14.dp))

            TtftHistogramChart(results)
            Spacer(Modifier.height(14.dp))

            BatteryCumulativeChart(results)

            if (results.any { it.promptItem.type == "chain" }) {
                Spacer(Modifier.height(14.dp))
                ChainTurnChart(results)
            }
        }
    }
}

// ─── 1. Dataset accuracy ─────────────────────────────────────────────────────

@Composable
private fun DatasetAccuracyChart(results: List<PromptResult>) {
    val grouped = results.filter { it.promptItem.expected != null }
        .groupBy { it.promptItem.dataset }
    val accuracies = grouped.mapValues { (_, list) ->
        val correct = list.count {
            it.output.contains(it.promptItem.expected!!, ignoreCase = true)
        }
        Pair(correct, list.size)
    }

    ChartTitle(
        title = "1. Dataset Doğruluk",
        subtitle = "expected içeren cevap oranı"
    )
    if (accuracies.isEmpty()) {
        EmptyChart("Doğruluk hesaplanabilecek dataset yok")
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        accuracies.forEach { (dataset, pair) ->
            val (correct, total) = pair
            val pct = if (total > 0) correct.toFloat() / total else 0f
            HorizontalScoreBar(
                label = dataset,
                fraction = pct,
                rightLabel = "$correct / $total  (${(pct * 100).toInt()}%)",
                barColor = scoreColor(pct)
            )
        }
    }
}

// ─── 2. TPS over sequence ────────────────────────────────────────────────────

@Composable
private fun TpsSequenceChart(results: List<PromptResult>) {
    val values = results.map { it.benchmark.tps.toFloat() }
    val avg = values.average().toFloat()
    val maxV = values.maxOrNull() ?: 0f
    val minV = values.minOrNull() ?: 0f
    val boundaryIdxs = results.mapIndexedNotNull { i, r ->
        if (i == 0) null
        else if (results[i - 1].promptItem.dataset != r.promptItem.dataset) i
        else null
    }

    ChartTitle(
        title = "2. Sıraya Göre TPS",
        subtitle = "warmup, thermal throttle ve dataset etkilerini gösterir"
    )

    val lineColor = BrandBlue
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val boundaryColor = MaterialTheme.colorScheme.outline

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .padding(8.dp)
    ) {
        if (values.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        val range = (maxV - minV).coerceAtLeast(0.01f)
        val stepX = w / (values.size - 1).toFloat()

        // Mid grid line at avg
        val avgY = h - ((avg - minV) / range) * h
        drawLine(
            color = gridColor,
            start = Offset(0f, avgY),
            end = Offset(w, avgY),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
        )

        // Dataset boundaries
        boundaryIdxs.forEach { i ->
            val x = i * stepX
            drawLine(
                color = boundaryColor,
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 4f))
            )
        }

        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = h - ((v - minV) / range) * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineColor, style = Stroke(width = 3f))
    }

    LegendRow(
        "Min" to "%.1f TPS".format(minV),
        "Ort." to "%.1f TPS".format(avg),
        "Max" to "%.1f TPS".format(maxV)
    )
}

// ─── 3. TTFT histogram ───────────────────────────────────────────────────────

@Composable
private fun TtftHistogramChart(results: List<PromptResult>) {
    val values = results.map { it.benchmark.ttftMs }.filter { it > 0 }

    ChartTitle(
        title = "3. TTFT Dağılımı",
        subtitle = "ilk token gecikme süresinin histogram'ı"
    )
    if (values.isEmpty()) {
        EmptyChart("TTFT verisi yok")
        return
    }

    val binCount = 8
    val minV = values.min()
    val maxV = values.max()
    val binSize = ((maxV - minV) / binCount).coerceAtLeast(1L)
    val bins = LongArray(binCount)
    values.forEach { v ->
        val idx = ((v - minV) / binSize).toInt().coerceIn(0, binCount - 1)
        bins[idx]++
    }
    val maxCount = bins.max().coerceAtLeast(1L)

    val barColor = BrandOrange
    val barTrack = MaterialTheme.colorScheme.surfaceVariant

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(barTrack.copy(alpha = 0.4f))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        val w = size.width
        val h = size.height
        val gap = 3f
        val barW = (w - gap * (binCount - 1)) / binCount
        bins.forEachIndexed { i, c ->
            val barH = (c.toFloat() / maxCount) * h
            drawRect(
                color = barColor,
                topLeft = Offset(i * (barW + gap), h - barH),
                size = androidx.compose.ui.geometry.Size(barW, barH)
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("${minV}ms", fontSize = 10.sp, color = Color.Gray)
        Text("medyan ≈ ${values.sorted()[values.size / 2]}ms", fontSize = 10.sp, color = Color.Gray)
        Text("${maxV}ms", fontSize = 10.sp, color = Color.Gray)
    }
}

// ─── 4. Cumulative battery drop ──────────────────────────────────────────────

@Composable
private fun BatteryCumulativeChart(results: List<PromptResult>) {
    var acc = 0f
    val cumulative = results.map { acc += it.benchmark.batteryDrop; acc }
    val total = cumulative.lastOrNull() ?: 0f

    ChartTitle(
        title = "4. Kümülatif Pil Tüketimi",
        subtitle = "prompt sırasına göre toplam batarya düşüşü (%)"
    )

    if (total == 0f) {
        EmptyChart("Pil ölçümü kayıtlı değil")
        return
    }

    val areaColor = MaterialTheme.colorScheme.error
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .padding(8.dp)
    ) {
        if (cumulative.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        val maxV = cumulative.last().coerceAtLeast(0.01f)
        val stepX = w / (cumulative.size - 1).toFloat()

        // baseline
        drawLine(
            color = gridColor,
            start = Offset(0f, h),
            end = Offset(w, h),
            strokeWidth = 1f
        )

        // filled area
        val area = Path()
        area.moveTo(0f, h)
        cumulative.forEachIndexed { i, v ->
            val x = i * stepX
            val y = h - (v / maxV) * h
            area.lineTo(x, y)
        }
        area.lineTo(w, h)
        area.close()
        drawPath(area, color = areaColor.copy(alpha = 0.25f))

        // line on top
        val line = Path()
        cumulative.forEachIndexed { i, v ->
            val x = i * stepX
            val y = h - (v / maxV) * h
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        drawPath(line, color = areaColor, style = Stroke(width = 3f))
    }

    LegendRow(
        "Toplam düşüş" to "%.1f%%".format(total),
        "Prompt başına" to "%.2f%%".format(total / cumulative.size.coerceAtLeast(1)),
        "Prompt sayısı" to "${cumulative.size}"
    )
}

// ─── 5. Chain turn performance ───────────────────────────────────────────────

@Composable
private fun ChainTurnChart(results: List<PromptResult>) {
    val byPos = results
        .filter { it.promptItem.type == "chain" && it.promptItem.chainPos != null }
        .groupBy { it.promptItem.chainPos!! }
        .toSortedMap()

    ChartTitle(
        title = "5. Zincir Tur Performansı",
        subtitle = "bağlam birikince hız nasıl değişiyor"
    )
    if (byPos.isEmpty()) {
        EmptyChart("Zincir verisi yok")
        return
    }

    val tpsPerTurn = byPos.mapValues { (_, list) ->
        list.map { it.benchmark.tps.toFloat() }.average().toFloat()
    }
    val maxTps = tpsPerTurn.values.max().coerceAtLeast(0.01f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tpsPerTurn.forEach { (pos, tps) ->
            val count = byPos[pos]?.size ?: 0
            HorizontalScoreBar(
                label = "Tur $pos",
                fraction = tps / maxTps,
                rightLabel = "%.1f TPS  •  $count örnek".format(tps),
                barColor = BrandPurple
            )
        }
    }
}

// ─── Shared building blocks ──────────────────────────────────────────────────

@Composable
private fun ChartTitle(title: String, subtitle: String) {
    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    Text(subtitle, fontSize = 11.sp, color = Color.Gray)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun EmptyChart(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        contentAlignment = Alignment.Center
    ) {
        Text(message, fontSize = 11.sp, color = Color.Gray)
    }
}

@Composable
private fun HorizontalScoreBar(
    label: String,
    fraction: Float,
    rightLabel: String,
    barColor: Color
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text(rightLabel, fontSize = 11.sp, color = Color.Gray)
        }
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun LegendRow(vararg pairs: Pair<String, String>) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        pairs.forEach { (k, v) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(k, fontSize = 10.sp, color = Color.Gray)
                Text(v, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun scoreColor(fraction: Float): Color = when {
    fraction >= 0.75f -> Color(0xFF2E7D32)
    fraction >= 0.50f -> BrandLime
    fraction >= 0.25f -> BrandOrange
    else              -> Color(0xFFC62828)
}
