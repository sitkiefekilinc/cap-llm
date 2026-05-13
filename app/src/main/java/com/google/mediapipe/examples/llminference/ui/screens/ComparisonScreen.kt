package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.Prompts
import com.google.mediapipe.examples.llminference.viewmodel.ComparisonState
import com.google.mediapipe.examples.llminference.viewmodel.ComparisonViewModel

@Composable
fun ComparisonScreen(
    viewModel: ComparisonViewModel,
    onBack: () -> Unit,
    onResultReady: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val totalPrompts = remember { Prompts.items(context).size }

    LaunchedEffect(Unit) { viewModel.prepare() }

    LaunchedEffect(state) {
        if (state is ComparisonState.Done) onResultReady()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Tüm Model Karşılaştırması",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                "${viewModel.models.size} model  ×  $totalPrompts prompt",
                color = Color.Gray,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(8.dp))
        }

        item {
            when (val s = state) {
                ComparisonState.Idle -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                    }
                }

                is ComparisonState.Choice -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Sıra ile çalışacak modeller:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                Spacer(Modifier.height(4.dp))
                                viewModel.models.forEachIndexed { i, model ->
                                    val cached = s.cachedModelNames.contains(model.name)
                                    Text(
                                        "${i + 1}. ${model.name}" + if (cached) "  • kayıtlı" else "",
                                        fontSize = 12.sp,
                                        color = if (cached) MaterialTheme.colorScheme.primary else Color.Unspecified
                                    )
                                }
                            }
                        }
                        Text(
                            "Yeni çalıştırırsan modeller sırayla tüm prompt'ları çalıştıracak. Kayıtlıları kullanırsan yalnızca daha önce kaydedilmiş model sonuçları Gemini'ye gönderilir.",
                            fontSize = 11.sp,
                            color = Color.Gray
                        )
                        Button(
                            onClick = { viewModel.runFresh() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Prompt'ları tekrar çalıştır")
                        }
                        OutlinedButton(
                            onClick = { viewModel.useCached() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (s.cachedModelNames.isNotEmpty())
                                    "Önceki sonuçları kullan (${s.cachedModelNames.size} model)"
                                else
                                    "Önceki sonuçları kullan (kayıt yok)"
                            )
                        }
                    }
                }

                is ComparisonState.RunningModel -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Model ${s.modelIndex + 1} / ${s.totalModels}",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            s.modelName,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 13.sp
                        )
                        LinearProgressIndicator(
                            progress = { s.modelIndex.toFloat() / s.totalModels },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Prompt: ${s.promptsDone} / ${s.totalPrompts}",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                        LinearProgressIndicator(
                            progress = {
                                if (s.totalPrompts > 0) s.promptsDone.toFloat() / s.totalPrompts else 0f
                            },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                ComparisonState.SendingToApi -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Gemini'ye gönderiliyor…", fontWeight = FontWeight.Medium)
                        Text(
                            "Karşılaştırmalı analiz yapılıyor",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }

                is ComparisonState.Done -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(8.dp))
                        Text("Sonuç ekranına yönlendiriliyor…")
                    }
                }

                is ComparisonState.Error -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Text(
                            "Hata: ${s.message}",
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.reset() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Tekrar Dene")
                    }
                }
            }
        }

        item {
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Geri")
            }
        }
    }
}
