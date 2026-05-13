package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.viewmodel.SequenceResult
import com.google.mediapipe.examples.llminference.viewmodel.SequenceViewModel

@Composable
fun SequenceTestScreen(
    viewModel: SequenceViewModel,
    onBack: () -> Unit,
    onEvaluate: (List<Pair<String, String>>) -> Unit
) {
    val results by viewModel.results.collectAsState()
    val isTesting by viewModel.isTesting.collectAsState()
    val currentStep by viewModel.currentStep.collectAsState()
    val totalSteps = viewModel.sequenceQuestions.size

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Text("Sequence Analysis", style = MaterialTheme.typography.headlineMedium)
            Text("Model: ${InferenceModel.model.name}", color = Color.Gray, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "3 related questions: General → Specific → Niche",
                fontSize = 12.sp,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (isTesting) {
                val progress = currentStep.toFloat() / totalSteps
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Step $currentStep / $totalSteps",
                    modifier = Modifier.padding(bottom = 4.dp),
                    fontWeight = FontWeight.Medium
                )
                Text(
                    viewModel.sequenceQuestions[currentStep - 1],
                    fontSize = 12.sp,
                    color = Color.Gray,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Button(
                    onClick = { viewModel.startSequenceTest() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary
                    )
                ) {
                    Text("Run Sequence")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Sorular henüz çalışmadıysa önizleme göster
        if (!isTesting && results.isEmpty()) {
            items(viewModel.sequenceQuestions.mapIndexed { i, q -> Pair(i + 1, q) }) { (num, question) ->
                QuestionPreviewItem(stepNumber = num, question = question, total = totalSteps)
            }
        }

        // Tamamlanan adım sonuçları
        items(results) { result ->
            SequenceStepCard(result = result, total = totalSteps)
        }

        // Özet rapor (tüm adımlar tamamlandıysa)
        if (!isTesting && results.size == totalSteps) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                SequenceSummaryCard(results = results)
                Spacer(modifier = Modifier.height(12.dp))
                SequenceChartSection(results = results)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onEvaluate(results.map { it.question to it.answer }) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.tertiary
                    )
                ) {
                    Text("Çıktı Kalitesini Hesapla (Gemma 3n Yargıç)")
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary
                )
            ) {
                Text("Go Back")
            }
        }
    }
}

@Composable
private fun QuestionPreviewItem(stepNumber: Int, question: String, total: Int) {
    val labelColors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.tertiary
    )
    val labels = listOf("General", "Specific", "Niche")

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(labelColors[stepNumber - 1].copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("$stepNumber", fontWeight = FontWeight.Bold, color = labelColors[stepNumber - 1], fontSize = 14.sp)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    labels[stepNumber - 1],
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = labelColors[stepNumber - 1]
                )
                Text(question, fontSize = 13.sp, color = Color.Gray)
            }
        }
    }
}

@Composable
fun SequenceStepCard(result: SequenceResult, total: Int) {
    val labelColors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.tertiary
    )
    val labels = listOf("General", "Specific", "Niche")
    val stepIndex = result.stepNumber - 1

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Başlık satırı
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(labelColors[stepIndex], CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${result.stepNumber}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    labels[stepIndex],
                    fontWeight = FontWeight.Bold,
                    color = labelColors[stepIndex],
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Soru
            Text(result.question, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(6.dp))

            // Cevap
            if (result.answer.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        result.answer.take(300) + if (result.answer.length > 300) "…" else "",
                        modifier = Modifier.padding(10.dp),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))

            // Metrikler
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricChip(label = "TTFT", value = "${result.benchmark.ttftMs}ms")
                MetricChip(label = "TPS", value = "${"%.1f".format(result.benchmark.tps)}")
                MetricChip(label = "RAM", value = "+${result.benchmark.ramUsageDeltaMb}MB")
                MetricChip(label = "Tokens", value = "${result.benchmark.outputTokens}")
            }
        }
    }
}

@Composable
private fun MetricChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, color = Color.Gray)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SequenceChartSection(results: List<SequenceResult>) {
    val labels = listOf("General", "Specific", "Niche")

    data class ChartSpec(val title: String, val values: List<Float>, val barColor: Color, val higherIsBetter: Boolean, val unit: String)

    val charts = listOf(
        ChartSpec(
            "Hız — TPS (Saniyede Token)  •  Yüksek = İyi ★",
            results.map { it.benchmark.tps.toFloat() },
            Color(0xFF4CAF50), true, "TPS"
        ),
        ChartSpec(
            "İlk Token Gecikmesi — TTFT (ms)  •  Düşük = İyi ★",
            results.map { it.benchmark.ttftMs.toFloat() },
            Color(0xFFF44336), false, "ms"
        ),
        ChartSpec(
            "RAM Kullanımı — Δ MB  •  Düşük = İyi ★",
            results.map { it.benchmark.ramUsageDeltaMb.toFloat().coerceAtLeast(0f) },
            Color(0xFFFF9800), false, "MB"
        )
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Performans Grafikleri", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
        charts.forEach { spec ->
            val maxVal = spec.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
            val bestVal = if (spec.higherIsBetter) spec.values.maxOrNull() else spec.values.minOrNull()

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(spec.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    spec.values.forEachIndexed { i, v ->
                        val isWinner = v == bestVal
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Text(
                                text = labels[i],
                                fontSize = 11.sp,
                                modifier = Modifier.width(68.dp),
                                fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Normal
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                val fraction = if (spec.higherIsBetter) v / maxVal
                                               else (maxVal - v + 0.01f) / maxVal
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (isWinner) spec.barColor else spec.barColor.copy(alpha = 0.45f))
                                )
                            }
                            val displayVal = when (spec.unit) {
                                "TPS" -> "${"%.1f".format(v)} TPS"
                                else  -> "${v.toLong()} ${spec.unit}"
                            }
                            Text(
                                text = displayVal,
                                fontSize = 11.sp,
                                fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.width(72.dp).padding(start = 6.dp),
                                color = if (isWinner) spec.barColor else Color.Unspecified
                            )
                            Text(
                                text = if (isWinner) "★" else " ",
                                color = spec.barColor,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SequenceSummaryCard(results: List<SequenceResult>) {
    val avgTps = results.map { it.benchmark.tps }.average()
    val totalTime = results.sumOf { it.benchmark.totalTimeMs }
    val totalTokens = results.sumOf { it.benchmark.outputTokens }
    val peakRam = results.maxOf { it.benchmark.ramUsageDeltaMb }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("SEQUENCE SUMMARY", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Avg Speed: ${"%.2f".format(avgTps)} TPS", fontSize = 13.sp)
                    Text("Total Time: ${totalTime / 1000}s", fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Total Output: $totalTokens tok", fontSize = 13.sp)
                    Text("Peak RAM: +${peakRam}MB", fontSize = 13.sp)
                }
            }
        }
    }
}
