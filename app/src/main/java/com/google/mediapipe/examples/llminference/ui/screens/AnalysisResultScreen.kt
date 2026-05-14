package com.google.mediapipe.examples.llminference.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.*
import com.google.mediapipe.examples.llminference.pdf.PdfReportGenerator
import com.google.mediapipe.examples.llminference.ui.components.charts.ComparisonCharts
import com.google.mediapipe.examples.llminference.ui.components.charts.PromptResultCharts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CHART_COLORS = listOf(
    Color(0xFF4CAF50),
    Color(0xFFF44336),
    Color(0xFFFF9800),
    Color(0xFF2196F3),
    Color(0xFF9C27B0)
)

@Composable
fun AnalysisResultScreen(
    onBack: () -> Unit,
    onOpenDialogueChat: (String) -> Unit = {}
) {
    val result = AnalysisResultStore.result
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfBusy by remember { mutableStateOf(false) }

    if (result == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No results found", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onBack) { Text("Back") }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Analysis Results",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
        }

        // Özet kartı
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Summary", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    // "Best Model" only makes sense when more than one model
                    // was compared; hidden in single-model analysis.
                    if (result.models.size > 1 &&
                        result.summary.bestOverall.isNotBlank() &&
                        result.summary.bestOverall != "-"
                    ) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Best Model: ${result.summary.bestOverall}",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(result.summary.recommendation, fontSize = 13.sp)
                }
            }
        }

        // Grafikler
        result.charts.forEachIndexed { i, chart ->
            item {
                AnalysisBarChart(chart = chart, barColor = CHART_COLORS[i % CHART_COLORS.size])
            }
        }

        // Karşılaştırma grafikleri (yalnızca birden fazla model varsa)
        if (result.models.size > 1) {
            val perModelData = result.models
                .mapNotNull { m ->
                    PromptResultStore.results[m.name]
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { m.name to it }
                }
                .toMap()
            if (perModelData.size > 1) {
                item {
                    ComparisonCharts(perModelResults = perModelData)
                }
            }
        }

        // Model kartları + grafikleri
        result.models.forEach { model ->
            item {
                ModelAnalysisCard(
                    model = model,
                    onOpenDialogueChat = { onOpenDialogueChat(model.name) }
                )
            }
            val perPromptResults = PromptResultStore.results[model.name].orEmpty()
            if (perPromptResults.isNotEmpty()) {
                item {
                    PromptResultCharts(
                        modelName = model.name,
                        results = perPromptResults,
                        contextRetention = result.contextRetention[model.name].orEmpty()
                    )
                }
            }
        }

        // Bulgular
        if (result.insights.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Key Findings", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                        result.insights.forEach { insight ->
                            Row(modifier = Modifier.padding(vertical = 4.dp)) {
                                Text(
                                    "• ",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 14.sp
                                )
                                Text(insight, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (pdfBusy) return@OutlinedButton
                        pdfBusy = true
                        scope.launch {
                            val uri = try {
                                withContext(Dispatchers.IO) {
                                    val perModel = result.models
                                        .mapNotNull { m ->
                                            PromptResultStore.results[m.name]
                                                ?.takeIf { it.isNotEmpty() }
                                                ?.let { m.name to it }
                                        }
                                        .toMap()
                                    PdfReportGenerator(context).generate(result, perModel)
                                }
                            } catch (e: Throwable) {
                                android.util.Log.e("AnalysisResultScreen", "PDF generation crashed", e)
                                null
                            }
                            pdfBusy = false
                            if (uri != null) {
                                Toast.makeText(
                                    context,
                                    "PDF saved to Downloads folder",
                                    Toast.LENGTH_LONG
                                ).show()
                                runCatching {
                                    val open = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, "application/pdf")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(open)
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    "Could not generate PDF",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    enabled = !pdfBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (pdfBusy) "Preparing PDF…" else "📄  Download PDF Report")
                }
                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Back")
                }
            }
        }
    }
}

@Composable
private fun AnalysisBarChart(chart: ChartData, barColor: Color) {
    val values = chart.data.map { it.value }
    val maxVal = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
    val bestVal = if (chart.higherIsBetter) values.maxOrNull() else values.minOrNull()

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(chart.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            chart.data.forEach { entry ->
                val isWinner = entry.value == bestVal
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Text(
                        text = entry.label.take(14),
                        fontSize = 11.sp,
                        modifier = Modifier.width(100.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Normal
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        val fraction = if (chart.higherIsBetter) entry.value / maxVal
                                       else (maxVal - entry.value + 0.01f) / maxVal
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isWinner) barColor else barColor.copy(alpha = 0.45f))
                        )
                    }
                    Text(
                        text = "${"%.1f".format(entry.value)} ${chart.unit}",
                        fontSize = 11.sp,
                        fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.width(72.dp).padding(start = 6.dp),
                        color = if (isWinner) barColor else Color.Unspecified
                    )
                    Text(if (isWinner) "★" else " ", color = barColor, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ModelAnalysisCard(
    model: ModelAnalysis,
    onOpenDialogueChat: () -> Unit
) {
    val hasDialogues = PromptResultStore.results[model.name]?.isNotEmpty() == true
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    model.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "★ ${"%.1f".format(model.qualityScore)}",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF4CAF50),
                    fontSize = 13.sp
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricItem("Speed", "${"%.1f".format(model.avgTps)} TPS")
                MetricItem("TTFT", "${model.avgTtftMs}ms")
                MetricItem("RAM", "+${model.avgRamMb}MB")
                MetricItem("Tokens", "${model.totalTokens}")
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricItem("Context\nCoherence", "${"%.1f".format(model.chainCoherenceScore)}/10")
                MetricItem("Accuracy", "${"%.1f".format(model.accuracyScore)}/10")
                MetricItem("Quality", "${"%.1f".format(model.qualityScore)}/10")
            }
            if (model.strengths.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Strengths", fontSize = 11.sp, color = Color.Gray)
                model.strengths.forEach { s ->
                    Text("✓  $s", fontSize = 12.sp, color = Color(0xFF4CAF50))
                }
            }
            if (model.weaknesses.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Weaknesses", fontSize = 11.sp, color = Color.Gray)
                model.weaknesses.forEach { w ->
                    Text("✗  $w", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
            if (model.datasetScores.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(6.dp))
                Text("Dataset Scores", fontSize = 11.sp, color = Color.Gray)
                Spacer(Modifier.height(4.dp))
                model.datasetScores.forEach { ds ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(ds.dataset, fontSize = 12.sp)
                        Text(
                            "${"%.1f".format(ds.score)}/10",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (hasDialogues) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenDialogueChat,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("💬  View as Chat", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun MetricItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, color = Color.Gray)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}