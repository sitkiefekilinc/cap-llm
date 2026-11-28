package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.BenchmarkSet
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.ui.theme.BrandBlue
import com.google.mediapipe.examples.llminference.ui.theme.BrandPurple
import com.google.mediapipe.examples.llminference.viewmodel.AnalysisState
import com.google.mediapipe.examples.llminference.viewmodel.AnalysisViewModel
import com.google.mediapipe.examples.llminference.viewmodel.SetProgress

@Composable
fun AnalysisScreen(
    viewModel: AnalysisViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(Unit) { viewModel.prepare(InferenceModel.model) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        BrandBlue.copy(alpha = 0.06f),
                        BrandPurple.copy(alpha = 0.03f),
                        MaterialTheme.colorScheme.background.copy(alpha = 0f)
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Model Analysis",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        InferenceModel.model.name.replace("_", " "),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(40.dp))

            when (val s = state) {
                is AnalysisState.Choice -> ChoicePanel(
                    state = s,
                    onSelectTarget = { viewModel.selectTarget(it) },
                    onRunFresh = { viewModel.runFresh() },
                    onResume = { viewModel.resume() },
                    onUseCached = { viewModel.useCached() },
                    onBack = onBack
                )

                is AnalysisState.RunningPrompts -> ProgressPanel(
                    title = "Running Prompts",
                    subtitle = s.scopeLabel,
                    current = s.current,
                    total = s.total,
                    color = MaterialTheme.colorScheme.primary
                )

                is AnalysisState.Done -> {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, BrandBlue.copy(alpha = 0.4f)),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(0.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = BrandBlue
                            )
                            Text(
                                "Results Saved",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${s.answeredCount} of ${s.promptCount} prompts answered for ${s.modelName.replace("_", " ")}",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                s.scopeLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BrandBlue
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    s.exportPath,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "Open the Colab notebook and load this file to run the judge pipeline and see results.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 18.sp
                            )
                            Button(
                                onClick = onBack,
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)
                            ) { Text("Back to Home", fontWeight = FontWeight.Bold) }
                        }
                    }
                }

                is AnalysisState.Error -> {
                    ElevatedCard(
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "Something went wrong",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                s.message,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onBack,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Go Back") }
                        }
                    }
                }

                AnalysisState.Idle -> {}
            }
        }
    }
}

@Composable
private fun ProgressPanel(
    title: String,
    subtitle: String,
    current: Int,
    total: Int,
    color: androidx.compose.ui.graphics.Color
) {
    val progress = if (total > 0) current.toFloat() / total else 0f
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(120.dp),
                strokeWidth = 8.dp,
                color = color,
                trackColor = color.copy(alpha = 0.12f)
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = color
                )
                Text("$current/$total", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            subtitle,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = color,
            trackColor = color.copy(alpha = 0.12f)
        )
    }
}

@Composable
private fun ChoicePanel(
    state: AnalysisState.Choice,
    onSelectTarget: (String?) -> Unit,
    onRunFresh: () -> Unit,
    onResume: () -> Unit,
    onUseCached: () -> Unit,
    onBack: () -> Unit
) {
    val scopeName = state.target?.let { BenchmarkSet.of(it)?.shortLabel ?: it }
    val scopeTotal = state.target
        ?.let { t -> state.sets.firstOrNull { it.id == t }?.total }
        ?: state.sets.sumOf { it.total }
    val rerunLabel =
        if (scopeName != null) "Re-run all $scopeTotal $scopeName prompts"
        else "Re-run the full $scopeTotal-prompt suite"

    Card(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Choose analysis mode",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Run one benchmark set at a time or the whole suite, then export the results to the Downloads folder. " +
                    "Answers for sets you do not run are kept as they are.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp
            )

            BenchmarkSetPicker(
                sets = state.sets,
                selected = state.target,
                onSelect = onSelectTarget
            )

            Spacer(Modifier.height(4.dp))

            if (state.resumableCount > 0) {
                Button(
                    onClick = onResume,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        "Run missing prompts (${state.resumableCount})",
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onRunFresh,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(rerunLabel, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Button(
                    onClick = onRunFresh,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(rerunLabel, fontWeight = FontWeight.Bold)
                }
            }

            OutlinedButton(
                onClick = onUseCached,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                enabled = state.hasCached
            ) {
                Text(
                    if (state.hasCached) "Export previous results" else "No saved results",
                    fontWeight = FontWeight.SemiBold
                )
            }

            TextButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Back") }
        }
    }
}

/**
 * Scope selector: "All" plus one row per benchmark set, each showing how many of
 * its 20 prompts already have a usable answer for this model.
 */
@Composable
private fun BenchmarkSetPicker(
    sets: List<SetProgress>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Benchmark set",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val allDone = sets.sumOf { it.done }
        val allTotal = sets.sumOf { it.total }
        SetPickerRow(
            label = "All benchmark sets",
            accent = MaterialTheme.colorScheme.primary,
            done = allDone,
            total = allTotal,
            selected = selected == null,
            onClick = { onSelect(null) }
        )

        sets.forEach { set ->
            SetPickerRow(
                label = set.label,
                accent = datasetColor(set.id),
                done = set.done,
                total = set.total,
                selected = selected == set.id,
                onClick = { onSelect(set.id) }
            )
        }
    }
}

@Composable
private fun SetPickerRow(
    label: String,
    accent: androidx.compose.ui.graphics.Color,
    done: Int,
    total: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) accent else accent.copy(alpha = 0.35f))
            )
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "$done/$total",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (done == total && total > 0) accent
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
