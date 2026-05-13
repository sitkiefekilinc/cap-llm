package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.BatchResult
import com.google.mediapipe.examples.llminference.data.BenchmarkResult
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.viewmodel.BatchViewModel

@Composable
fun BatchTestScreen(
    viewModel: BatchViewModel,
    onBack: () -> Unit,
    onEvaluate: (List<Pair<String, String>>) -> Unit
) {
    val results      by viewModel.testResults.collectAsState()
    val isTesting    by viewModel.isTesting.collectAsState()
    val progress     by viewModel.currentProgress.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Text("Deep Comparative Analysis", style = MaterialTheme.typography.headlineMedium)
            Text("Model: ${InferenceModel.model.name}", color = Color.Gray)
            Spacer(modifier = Modifier.height(16.dp))

            if (isTesting) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("Testing: ${(progress * 100).toInt()}%", modifier = Modifier.padding(8.dp))
            } else {
                Button(onClick = { viewModel.startBatchTest() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Run Analysis")
                }
            }
        }

        // --- CHARTS ---
        if (results.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(24.dp))
                Text("Hız Trendi (TPS)", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                SimpleBarChart(results.map { it.benchmark.tps.toFloat() }, color = MaterialTheme.colorScheme.primary)

                Spacer(modifier = Modifier.height(16.dp))
                Text("Gecikme Trendi — TTFT (ms)", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                SimpleBarChart(results.map { it.benchmark.ttftMs.toFloat() }, color = MaterialTheme.colorScheme.error)

                Spacer(modifier = Modifier.height(16.dp))
                Text("RAM Kullanımı — Δ MB", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                SimpleBarChart(
                    results.map { it.benchmark.ramUsageDeltaMb.toFloat().coerceAtLeast(0f) },
                    color = Color(0xFFFF9800)
                )

                Spacer(modifier = Modifier.height(16.dp))
                Text("Çıktı Token Sayısı", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                SimpleBarChart(
                    results.map { it.benchmark.outputTokens.toFloat() },
                    color = Color(0xFF9C27B0)
                )
            }
        }

        // --- SUMMARY ---
        if (!isTesting && results.isNotEmpty()) {
            item {
                SummaryReportCard(results.map { it.benchmark })
            }
        }

        // --- INDIVIDUAL RESULTS ---
        items(results) { result ->
            BatchResultItem(result)
        }

        // --- EVALUATE BUTTON ---
        if (!isTesting && results.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onEvaluate(results.map { it.prompt to it.answer }) },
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
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Go Back")
            }
        }
    }
}

@Composable
fun SummaryReportCard(results: List<BenchmarkResult>) {
    val avgTps    = results.map { it.tps }.average()
    val avgTtft   = results.map { it.ttftMs }.average()
    val maxRam    = results.maxOf { it.ramUsageDeltaMb }
    val totalTokens = results.sumOf { it.outputTokens }

    Card(
        modifier = Modifier.padding(vertical = 16.dp).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("OVERALL ANALYSIS REPORT", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            Divider(modifier = Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Avg Speed: ${"%.2f".format(avgTps)} TPS")
                    Text("Avg Latency: ${avgTtft.toInt()} ms")
                }
                Column {
                    Text("Peak RAM Delta: ${maxRam} MB")
                    Text("Total Output: $totalTokens tokens")
                }
            }
        }
    }
}

@Composable
fun BatchResultItem(result: BatchResult) {
    val b = result.benchmark
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("Prompt: \"${result.prompt.take(30)}...\"", color = Color.Gray, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${"%.2f".format(b.tps)} TPS", fontWeight = FontWeight.Bold)
                Text("${b.ttftMs}ms TTFT")
            }
            Text("RAM: +${b.ramUsageDeltaMb}MB | 📤 In: ${b.inputTokens} | 📥 Out: ${b.outputTokens}", fontSize = 11.sp)
        }
    }
}

// Keep ResultItem for backward compatibility within this file (used by nothing outside now)
@Composable
fun ResultItem(result: BenchmarkResult) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("Prompt: \"${result.prompt.take(30)}...\"", color = Color.Gray, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${"%.2f".format(result.tps)} TPS", fontWeight = FontWeight.Bold)
                Text("${result.ttftMs}ms TTFT")
            }
            Text("RAM: +${result.ramUsageDeltaMb}MB | 📤 In: ${result.inputTokens} | 📥 Out: ${result.outputTokens}", fontSize = 11.sp)
        }
    }
}

@Composable
fun SimpleBarChart(data: List<Float>, color: Color) {
    if (data.isEmpty()) return
    val maxValue = data.maxOrNull() ?: 1f

    Canvas(modifier = Modifier.fillMaxWidth().height(100.dp).padding(top = 8.dp)) {
        val barWidth = size.width / (data.size * 1.5f)
        val space = barWidth / 2f

        data.forEachIndexed { index, value ->
            val barHeight = (value / maxValue) * size.height
            drawRect(
                color = color,
                topLeft = Offset(x = index * (barWidth + space), y = size.height - barHeight),
                size = Size(width = barWidth, height = barHeight)
            )
        }
        drawLine(color = Color.LightGray, start = Offset(0f, size.height), end = Offset(size.width, size.height), strokeWidth = 2f)
    }
}
