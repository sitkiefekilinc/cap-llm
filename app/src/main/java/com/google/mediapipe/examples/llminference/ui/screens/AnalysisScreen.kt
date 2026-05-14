package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.viewmodel.AnalysisState
import com.google.mediapipe.examples.llminference.viewmodel.AnalysisViewModel

@Composable
fun AnalysisScreen(
    viewModel: AnalysisViewModel,
    onBack: () -> Unit,
    onResultReady: () -> Unit
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.prepare(InferenceModel.model)
    }

    LaunchedEffect(state) {
        if (state is AnalysisState.Done) onResultReady()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                "Model Analysis",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(InferenceModel.model.name, color = Color.Gray, fontSize = 13.sp)
            Spacer(Modifier.height(24.dp))
        }

        item {
            when (val s = state) {
                is AnalysisState.Choice -> ChoicePanel(
                    hasCached = s.hasCached,
                    onRunFresh = { viewModel.runFresh() },
                    onUseCached = { viewModel.useCached() },
                    onBack = onBack
                )

                is AnalysisState.RunningPrompts -> {
                    val progress = if (s.total > 0) s.current.toFloat() / s.total else 0f
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Running prompts…", fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("${s.current} / ${s.total}", fontSize = 13.sp, color = Color.Gray)
                    }
                }

                is AnalysisState.JudgingCode -> {
                    val progress = if (s.total > 0) s.current.toFloat() / s.total else 0f
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Judging human_eval answers with Gemini…",
                            fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("${s.current} / ${s.total} code answers judged",
                            fontSize = 12.sp, color = Color.Gray)
                    }
                }

                is AnalysisState.SendingToApi -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Sending to Gemini…", fontWeight = FontWeight.Medium)
                        Text(
                            if (s.stage.isNotBlank()) s.stage else "Analyzing, please wait",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }

                is AnalysisState.Error -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Text(
                            "Error: ${s.message}",
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                        Text("Back")
                    }
                }

                is AnalysisState.Done -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(8.dp))
                        Text("Redirecting to results…")
                    }
                }

                AnalysisState.Idle -> {}
            }
        }
    }
}

@Composable
private fun ChoicePanel(
    hasCached: Boolean,
    onRunFresh: () -> Unit,
    onUseCached: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Pick an analysis mode",
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Run the prompts from scratch, or send the most recently saved results for this model to Gemini.",
            fontSize = 12.sp,
            color = Color.Gray
        )
        Spacer(Modifier.height(4.dp))

        Button(
            onClick = onRunFresh,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Run prompts again") }

        OutlinedButton(
            onClick = onUseCached,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (hasCached) "Use previous results"
                else "Use previous results (none saved)"
            )
        }

        TextButton(onClick = onBack) { Text("Back") }
    }
}
