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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.PromptResult
import com.google.mediapipe.examples.llminference.ui.theme.BrandLime
import com.google.mediapipe.examples.llminference.ui.theme.BrandOrange
import com.google.mediapipe.examples.llminference.ui.theme.BrandPurple

/**
 * Per-model charts computed straight from the persisted PromptResult list:
 *   1. Dataset accuracy (where `expected` is provided)
 *   2. Context retention commentary (Gemini text describing chain coherence)
 *   3. TTFT histogram
 *   4. Cumulative battery drop
 *   5. Chain-turn average TPS (only when chain prompts exist)
 *
 * The Gemini-generated [contextRetention] string replaces the old per-prompt
 * sequence chart — it's a free-form qualitative read on how well the model
 * preserved information across multi-turn conversation chains.
 */
@Composable
fun PromptResultCharts(
    modelName: String,
    results: List<PromptResult>,
    contextRetention: String = "",
    modifier: Modifier = Modifier
) {
    if (results.isEmpty()) return

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "Performance Charts — $modelName",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            DatasetAccuracyChart(results)
            Spacer(Modifier.height(14.dp))

            ContextRetentionCard(contextRetention, results)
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
        val correct = list.count { isCorrect(it) }
        Pair(correct, list.size)
    }

    ChartTitle(
        title = "1. Dataset Accuracy",
        subtitle = "share of answers that solved the problem"
    )
    if (accuracies.isEmpty()) {
        EmptyChart("No dataset with checkable expected answers")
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

// ─── 2. Context retention commentary ─────────────────────────────────────────

@Composable
private fun ContextRetentionCard(commentary: String, results: List<PromptResult>) {
    val chainCount = results.filter { it.promptItem.type == "chain" }
        .groupBy { it.promptItem.chainId ?: "" }
        .filter { it.key.isNotEmpty() }.size

    ChartTitle(
        title = "2. Context Retention",
        subtitle = "Gemini's read on how well the model carried context across turns"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (commentary.isBlank()) {
                Text(
                    "No commentary available yet — run a fresh analysis to populate this.",
                    fontSize = 12.sp,
                    fontStyle = FontStyle.Italic,
                    color = Color.Gray
                )
            } else {
                Text(
                    commentary,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            if (chainCount > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Based on $chainCount conversation chain(s) from tr_benchmark.",
                    fontSize = 10.sp,
                    color = Color.Gray
                )
            }
        }
    }
}

// ─── 3. TTFT histogram ───────────────────────────────────────────────────────

@Composable
private fun TtftHistogramChart(results: List<PromptResult>) {
    val values = results.map { it.benchmark.ttftMs }.filter { it > 0 }

    ChartTitle(
        title = "3. TTFT Distribution",
        subtitle = "histogram of time-to-first-token across prompts"
    )
    if (values.isEmpty()) {
        EmptyChart("No TTFT data")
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
        Text("median ≈ ${values.sorted()[values.size / 2]}ms", fontSize = 10.sp, color = Color.Gray)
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
        title = "4. Cumulative Battery Drain",
        subtitle = "total battery percentage drop across the run"
    )

    if (total == 0f) {
        EmptyChart("No battery readings recorded")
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

        drawLine(
            color = gridColor,
            start = Offset(0f, h),
            end = Offset(w, h),
            strokeWidth = 1f
        )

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

        val line = Path()
        cumulative.forEachIndexed { i, v ->
            val x = i * stepX
            val y = h - (v / maxV) * h
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        drawPath(line, color = areaColor, style = Stroke(width = 3f))
    }

    LegendRow(
        "Total drop" to "%.1f%%".format(total),
        "Per prompt" to "%.2f%%".format(total / cumulative.size.coerceAtLeast(1)),
        "Prompt count" to "${cumulative.size}"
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
        title = "5. Chain-Turn Performance",
        subtitle = "how speed changes as conversation context grows"
    )
    if (byPos.isEmpty()) {
        EmptyChart("No chain data")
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
                label = "Turn $pos",
                fraction = tps / maxTps,
                rightLabel = "%.1f TPS  •  $count samples".format(tps),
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

/**
 * Per-prompt correctness rule. For `human_eval` we trust the Gemini-judged
 * `codeCorrect` flag when available; otherwise we fall back to a case-
 * insensitive substring match against `expected`.
 */
internal fun isCorrect(r: PromptResult): Boolean {
    if (r.promptItem.dataset == "human_eval" && r.codeCorrect != null) return r.codeCorrect
    val expected = r.promptItem.expected ?: return false
    return r.output.contains(expected, ignoreCase = true)
}

private fun scoreColor(fraction: Float): Color = when {
    fraction >= 0.75f -> Color(0xFF2E7D32)
    fraction >= 0.50f -> BrandLime
    fraction >= 0.25f -> BrandOrange
    else              -> Color(0xFFC62828)
}
