package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.data.PromptResultStore
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.logic.Model

@Composable
internal fun SelectionRoute(
    onNavigateToChat: () -> Unit = {},
    onNavigateToAnalysis: () -> Unit = {},
    onNavigateToComparison: () -> Unit = {},
    onNavigateToApiKey: () -> Unit = {},
    onNavigateToDialogues: (String) -> Unit = {}
) {
    LazyColumn(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().padding(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Model Seç",
                    style = MaterialTheme.typography.headlineSmall
                )
                TextButton(onClick = onNavigateToApiKey) {
                    Text("⚙ API Anahtarı", fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        items(Model.entries) { model ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = model.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                InferenceModel.model = model
                                onNavigateToChat()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Chat", fontSize = 13.sp)
                        }
                        Button(
                            onClick = {
                                InferenceModel.model = model
                                onNavigateToAnalysis()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            )
                        ) {
                            Text("Analiz", fontSize = 13.sp)
                        }
                    }
                    val hasDialogues = PromptResultStore.results.containsKey(model.name)
                    if (hasDialogues) {
                        OutlinedButton(
                            onClick = { onNavigateToDialogues(model.name) },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            Text("Diyalogları Gör", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onNavigateToComparison,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary
                )
            ) {
                Text("⚖  Tüm Modelleri Karşılaştır")
            }
        }
    }
}