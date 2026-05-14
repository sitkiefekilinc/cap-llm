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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.PromptResult

/**
 * Comparison-mode charts shown when more than one model was analyzed:
 *   1. Win matrix — per-metric leader table with medals
 *   2. Pareto scatter — average TPS (X) vs accuracy (Y); dominant models go top-right
 *   3. Dataset × model grouped bar — accuracy per dataset, model bars side by side
 *   4. Multi-line cumulative battery — one line per model over the 100-prompt sequence
 *
 * Renders nothing if [perModelResults] holds fewer than two models with data.
 */
@Composable
fun ComparisonCharts(
    perModelResults: Map<String, List<PromptResult>>,
    modifier: Modifier = Modifier
) {
    val data = perModelResults.filterValues { it.isNotEmpty() }
    if (data.size < 2) return

    val models = data.keys.toList()
    val colors = models.mapIndexed { i, _ -> MODEL_COLORS[i % MODEL_COLORS.size] }

    Card(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(
                "Karşılaştırma Grafikleri",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            WinMatrixTable(data, models)
            Spacer(Modifier.height(18.dp))

            ParetoScatter(data, models, colors)
            Spacer(Modifier.height(18.dp))

            DatasetGroupedBar(data, models, colors)
            Spacer(Modifier.height(18.dp))

            BatteryMultiLine(data, models, colors)
        }
    }
}

// ─── 1. Win matrix ───────────────────────────────────────────────────────────

private data class MetricRow(
    val name: String,
    val higherIsBetter: Boolean,
    val values: Map<String, Double>,
    val format: (Double) -> String
)

@Composable
private fun WinMatrixTable(data: Map<String, List<PromptResult>>, models: List<String>) {
    CmpChartTitle("1. Win-Matrix Tablosu", "her metrikte lider 🏆 ile işaretli")

    val rows = mutableListOf<MetricRow>()
    rows += MetricRow(
        "Hız (TPS)", true,
        data.mapValues { (_, r) -> r.map { it.benchmark.tps }.average() },
        { "%.1f".format(it) }
    )
    rows += MetricRow(
        "TTFT (ms)", false,
        data.mapValues { (_, r) -> r.map { it.benchmark.ttftMs.toDouble() }.average() },
        { "${it.toInt()}" }
    )
    rows += MetricRow(
        "RAM Δ (MB)", false,
        data.mapValues { (_, r) -> r.map { it.benchmark.ramUsageDeltaMb.toDouble() }.average() },
        { "${it.toInt()}" }
    )
    rows += MetricRow(
        "Pil (%)", false,
        data.mapValues { (_, r) -> r.sumOf { it.benchmark.batteryDrop.toDouble() } },
        { "%.1f".format(it) }
    )
    listOf("gsm8k", "human_eval", "mmlu_stem").forEach { ds ->
        val accs = data.mapValues { (_, r) ->
            val filtered = r.filter { it.promptItem.dataset == ds && it.promptItem.expected != null }
            if (filtered.isEmpty()) 0.0
            else filtered.count {
                it.output.contains(it.promptItem.expected!!, ignoreCase = true)
            } * 100.0 / filtered.size
        }
        rows += MetricRow("$ds (%)", true, accs, { "%.0f".format(it) })
    }

    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Spacer(Modifier.weight(1.4f))
            models.forEach { name ->
                Text(
                    name.take(10),
                    modifier = Modifier.weight(1f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider()
        rows.forEachIndexed { idx, metric ->
            val winner = if (metric.higherIsBetter)
                metric.values.maxByOrNull { it.value }?.key
            else
                metric.values.minByOrNull { it.value }?.key
            val rowBg = if (idx % 2 == 1)
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            else Color.Transparent
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(rowBg)
                    .padding(vertical = 5.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    metric.name,
                    modifier = Modifier.weight(1.4f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                models.forEach { name ->
                    val v = metric.values[name] ?: 0.0
                    val isWinner = winner == name
                    Text(
                        text = if (isWinner) "🏆 ${metric.format(v)}" else metric.format(v),
                        modifier = Modifier.weight(1f),
                        fontSize = 11.sp,
                        fontWeight = if (isWinner) FontWeight.ExtraBold else FontWeight.Normal,
                        color = if (isWinner) Color(0xFF2E7D32) else Color.Unspecified,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// ─── 2. Pareto scatter ───────────────────────────────────────────────────────

private data class ParetoPoint(
    val name: String,
    val tps: Float,
    val accuracy: Float,
    val color: Color
)

@Composable
private fun ParetoScatter(
    data: Map<String, List<PromptResult>>,
    models: List<String>,
    colors: List<Color>
) {
    val points = models.mapIndexed { i, name ->
        val results = data[name]!!
        val avgTps = results.map { it.benchmark.tps }.average().toFloat()
        val checked = results.filter { it.promptItem.expected != null }
        val accuracy = if (checked.isEmpty()) 0f
        else checked.count { it.output.contains(it.promptItem.expected!!, ignoreCase = true) }
            .toFloat() / checked.size * 100f
        ParetoPoint(name, avgTps, accuracy, colors[i])
    }

    CmpChartTitle(
        "2. Pareto: Hız vs Doğruluk",
        "sağ-üst köşedeki modeller hem hızlı hem doğru"
    )

    val maxTps = (points.maxOf { it.tps }).coerceAtLeast(1f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .padding(start = 32.dp, end = 8.dp, top = 8.dp, bottom = 22.dp)
    ) {
        val w = size.width
        val h = size.height

        // Quadrant guide at 50% accuracy
        val midY = h / 2f
        drawLine(
            color = gridColor,
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
        )
        val midX = w / 2f
        drawLine(
            color = gridColor,
            start = Offset(midX, 0f),
            end = Offset(midX, h),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
        )

        // Axis labels (0 / max)
        val axisStyle = TextStyle(fontSize = 9.sp, color = labelColor)
        drawText(
            measurer.measure(AnnotatedString("0%"), axisStyle),
            topLeft = Offset(-26f, h - 14f)
        )
        drawText(
            measurer.measure(AnnotatedString("100%"), axisStyle),
            topLeft = Offset(-30f, -4f)
        )
        drawText(
            measurer.measure(AnnotatedString("0"), axisStyle),
            topLeft = Offset(0f, h + 4f)
        )
        drawText(
            measurer.measure(AnnotatedString("${"%.0f".format(maxTps)} TPS"), axisStyle),
            topLeft = Offset(w - 48f, h + 4f)
        )

        // Points + labels
        points.forEach { p ->
            val x = (p.tps / maxTps) * w
            val y = h - (p.accuracy / 100f) * h
            drawCircle(p.color, radius = 9f, center = Offset(x, y))
            drawCircle(Color.White, radius = 9f, center = Offset(x, y), style = Stroke(width = 2f))

            val layout = measurer.measure(
                AnnotatedString(p.name.take(14)),
                TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = p.color)
            )
            val lx = (x + 12f).coerceAtMost(w - layout.size.width)
            val ly = (y - layout.size.height / 2f).coerceIn(0f, h - layout.size.height)
            drawText(layout, topLeft = Offset(lx, ly))
        }
    }
}

// ─── 3. Dataset × model grouped bar ──────────────────────────────────────────

@Composable
private fun DatasetGroupedBar(
    data: Map<String, List<PromptResult>>,
    models: List<String>,
    colors: List<Color>
) {
    val datasets = listOf("gsm8k", "human_eval", "mmlu_stem")
    val grid: Map<String, Map<String, Float>> = models.associateWith { name ->
        datasets.associateWith { ds ->
            val r = data[name]!!.filter {
                it.promptItem.dataset == ds && it.promptItem.expected != null
            }
            if (r.isEmpty()) 0f
            else r.count {
                it.output.contains(it.promptItem.expected!!, ignoreCase = true)
            }.toFloat() / r.size
        }
    }
    val hasAny = grid.values.any { ds -> ds.values.any { it > 0f } }

    CmpChartTitle(
        "3. Dataset × Model Doğruluk",
        "her dataset için modellerin doğruluk oranı"
    )

    if (!hasAny) {
        CmpEmptyChart("expected içeren cevap kaydı yok")
        return
    }

    val labelColor = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 18.dp)
    ) {
        val w = size.width
        val h = size.height
        val groupW = w / datasets.size
        val gap = groupW * 0.18f
        val totalBarsW = groupW - gap * 2
        val barW = totalBarsW / models.size

        datasets.forEachIndexed { di, ds ->
            val groupStartX = di * groupW + gap
            models.forEachIndexed { mi, m ->
                val acc = grid[m]?.get(ds) ?: 0f
                val x = groupStartX + mi * barW
                val barH = acc * h
                drawRect(
                    color = colors[mi],
                    topLeft = Offset(x, h - barH),
                    size = Size(barW * 0.92f, barH)
                )
            }
            // Dataset label below group
            val layout = measurer.measure(
                AnnotatedString(ds),
                TextStyle(fontSize = 10.sp, color = labelColor)
            )
            val lx = di * groupW + groupW / 2f - layout.size.width / 2f
            drawText(layout, topLeft = Offset(lx, h + 2f))
        }
    }

    CmpModelLegend(models = models, colors = colors)
}

// ─── 4. Multi-line cumulative battery ────────────────────────────────────────

@Composable
private fun BatteryMultiLine(
    data: Map<String, List<PromptResult>>,
    models: List<String>,
    colors: List<Color>
) {
    val series = models.mapIndexed { i, name ->
        var acc = 0f
        val cum = data[name]!!.map { acc += it.benchmark.batteryDrop; acc }
        Triple(name, cum, colors[i])
    }
    val maxLen = series.maxOf { it.second.size }
    val maxVal = series.maxOf { it.second.lastOrNull() ?: 0f }

    CmpChartTitle(
        "4. Kümülatif Pil Tüketimi",
        "tüm modellerin batarya düşüş eğrisi tek grafikte"
    )

    if (maxVal == 0f) {
        CmpEmptyChart("Pil ölçümü kayıtlı değil")
        return
    }

    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .padding(8.dp)
    ) {
        val w = size.width
        val h = size.height

        // baseline
        drawLine(
            color = gridColor,
            start = Offset(0f, h),
            end = Offset(w, h),
            strokeWidth = 1f
        )

        series.forEach { (_, cum, color) ->
            if (cum.size < 2) return@forEach
            val stepX = w / (maxLen - 1).coerceAtLeast(1).toFloat()
            val path = Path()
            cum.forEachIndexed { i, v ->
                val x = i * stepX
                val y = h - (v / maxVal) * h
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = color, style = Stroke(width = 3f))
        }
    }

    // Legend with final totals
    Column(modifier = Modifier.padding(top = 6.dp)) {
        series.forEach { (name, cum, color) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 14.dp, height = 4.dp)
                        .background(color, RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    name,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Toplam: %.1f%%".format(cum.lastOrNull() ?: 0f),
                    fontSize = 11.sp,
                    color = Color.Gray
                )
            }
        }
    }
}

// ─── Local helpers (kept here to avoid leaking siblings' privates) ───────────

@Composable
private fun CmpChartTitle(title: String, subtitle: String) {
    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    Text(subtitle, fontSize = 11.sp, color = Color.Gray)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun CmpEmptyChart(message: String) {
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
private fun CmpModelLegend(models: List<String>, colors: List<Color>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        models.forEachIndexed { i, name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(colors[i], RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    name.take(12),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

private val MODEL_COLORS = listOf(
    Color(0xFF0E5FE0), // brand blue
    Color(0xFFF08A4B), // brand orange
    Color(0xFF8B5CF6), // brand purple
    Color(0xFF2E7D32), // green
    Color(0xFFC62828), // red
    Color(0xFF00838F)  // teal
)
