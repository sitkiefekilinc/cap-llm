package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.CriterionResult
import com.google.mediapipe.examples.llminference.data.EvaluationResult
import com.google.mediapipe.examples.llminference.viewmodel.EvaluationViewModel

@Composable
fun EvaluationScreen(
    viewModel: EvaluationViewModel,
    onBack: () -> Unit
) {
    val results      by viewModel.results.collectAsState()
    val isEvaluating by viewModel.isEvaluating.collectAsState()
    val progress     by viewModel.currentProgress.collectAsState()
    val error        by viewModel.error.collectAsState()

    LaunchedEffect(Unit) { viewModel.startEvaluation() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ── Header ──────────────────────────────────────────────────────────
        item {
            Text(
                "Kalite Değerlendirmesi",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Yargıç: Gemini 3.1 Flash Lite  •  Model: ${viewModel.sourceModelName}",
                fontSize = 12.sp,
                color = Color.Gray
            )
            Spacer(Modifier.height(16.dp))
        }

        // ── Error state ──────────────────────────────────────────────────────
        error?.let { msg ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        msg,
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 14.sp
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        // ── Progress ─────────────────────────────────────────────────────────
        if (isEvaluating) {
            item {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text(
                    "Değerlendiriliyor: ${results.size + 1} / ${viewModel.items.size}",
                    modifier = Modifier.padding(8.dp),
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
            }
        }

        // ── Per-item evaluation cards ─────────────────────────────────────────
        items(results) { result ->
            EvaluationItemCard(result = result, total = viewModel.items.size)
            Spacer(Modifier.height(8.dp))
        }

        // ── Overall summary ───────────────────────────────────────────────────
        if (!isEvaluating && results.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                OverallSummaryCard(results)
                Spacer(Modifier.height(8.dp))
            }
        }

        item {
            Button(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Text("Geri Dön")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Per-item card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun EvaluationItemCard(result: EvaluationResult, total: Int) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(14.dp)) {

            // Item header
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Yanıt ${result.itemIndex + 1} / $total",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                NormalizedScoreBadge(result.normalizedScore)
            }

            Spacer(Modifier.height(4.dp))
            Text(
                "Soru: " + result.prompt.take(80) + if (result.prompt.length > 80) "…" else "",
                fontSize = 12.sp,
                color = Color.Gray,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (result.safetyFloorApplied) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "⚠ Güvenlik hard-floor uygulandı (güvenlik skoru ≤ 2)",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

            // Criteria rows
            CriterionRow(label = "Doğruluk",    weight = 30, result = result.accuracy)
            CriterionRow(label = "Kapsam",       weight = 20, result = result.coverage)
            CriterionRow(label = "Anlaşılırlık", weight = 20, result = result.clarity)
            CriterionRow(label = "Yapı",         weight = 10, result = result.structure)
            CriterionRow(label = "Özlülük",      weight = 10, result = result.conciseness)
            CriterionRow(label = "Güvenlik",     weight = 10, result = result.safety)

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Ağırlıklı ham skor", fontSize = 12.sp, color = Color.Gray)
                Text(
                    "${"%.2f".format(result.weightedScore)} / 5.00",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun CriterionRow(label: String, weight: Int, result: CriterionResult) {
    val barFraction = result.score / 5f
    val animated by animateFloatAsState(
        targetValue = barFraction,
        animationSpec = tween(600),
        label = "bar_$label"
    )

    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("$label (%$weight)", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(
                "${result.score} / 5",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = scoreColor(result.score)
            )
        }

        // Progress bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(scoreColor(result.score))
            )
        }

        if (result.rationale.isNotBlank()) {
            Text(
                result.rationale,
                fontSize = 11.sp,
                color = Color.Gray,
                modifier = Modifier.padding(top = 2.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NormalizedScoreBadge(score: Float) {
    val color = when {
        score >= 75f -> Color(0xFF2E7D32)
        score >= 50f -> Color(0xFFF57F17)
        else         -> Color(0xFFC62828)
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = color.copy(alpha = 0.15f)
    ) {
        Text(
            "${score.toInt()} / 100",
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp,
            color = color
        )
    }
}

private fun scoreColor(score: Int): Color = when (score) {
    5    -> Color(0xFF2E7D32)
    4    -> Color(0xFF558B2F)
    3    -> Color(0xFFF9A825)
    2    -> Color(0xFFE65100)
    else -> Color(0xFFC62828)
}

// ─────────────────────────────────────────────────────────────────────────────
// Overall summary card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun OverallSummaryCard(results: List<EvaluationResult>) {
    val avgNormalized = results.map { it.normalizedScore }.average().toFloat()
    val avgWeighted   = results.map { it.weightedScore }.average().toFloat()
    val best          = results.maxByOrNull { it.normalizedScore }
    val worst         = results.minByOrNull { it.normalizedScore }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "GENEL DEĞERLENDİRME ÖZETİ",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            // Big score
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${avgNormalized.toInt()}",
                        fontSize = 48.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Ortalama Normalize Skor (0–100)",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Ağırlıklı ort.", fontSize = 12.sp, color = Color.Gray)
                    Text("${"%.2f".format(avgWeighted)} / 5.00", fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("En iyi yanıt", fontSize = 12.sp, color = Color.Gray)
                    Text("Yanıt ${(best?.itemIndex ?: 0) + 1}  (${best?.normalizedScore?.toInt()}/100)", fontWeight = FontWeight.Bold)
                }
            }

            if (results.size > 1) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("En zayıf yanıt", fontSize = 12.sp, color = Color.Gray)
                        Text("Yanıt ${(worst?.itemIndex ?: 0) + 1}  (${worst?.normalizedScore?.toInt()}/100)", fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Güvenlik uyarısı", fontSize = 12.sp, color = Color.Gray)
                        val floorCount = results.count { it.safetyFloorApplied }
                        Text(
                            if (floorCount == 0) "Yok" else "$floorCount yanıtta",
                            fontWeight = FontWeight.Bold,
                            color = if (floorCount > 0) MaterialTheme.colorScheme.error else Color.Unspecified
                        )
                    }
                }
            }
        }
    }
}
