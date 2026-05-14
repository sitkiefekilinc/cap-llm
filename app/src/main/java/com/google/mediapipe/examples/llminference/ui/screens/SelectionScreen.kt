package com.google.mediapipe.examples.llminference.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.activities.LoginActivity
import com.google.mediapipe.examples.llminference.data.HuggingFaceAuth
import com.google.mediapipe.examples.llminference.data.PromptResultStore
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.logic.Model
import com.google.mediapipe.examples.llminference.logic.ModelDownloadManager
import com.google.mediapipe.examples.llminference.logic.Runtime
import com.google.mediapipe.examples.llminference.ui.components.CapLlmsLogo

@Composable
internal fun SelectionRoute(
    onNavigateToChat: () -> Unit = {},
    onNavigateToAnalysis: () -> Unit = {},
    onNavigateToComparison: () -> Unit = {},
    onNavigateToApiKey: () -> Unit = {},
    onNavigateToDialogues: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isLoggedIn by HuggingFaceAuth.isLoggedIn.collectAsState()
    val downloadStates by ModelDownloadManager.states.collectAsState()
    val isLiteRtSupported = InferenceModel.isLiteRtSupported()

    LazyColumn(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().padding(16.dp)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CapLlmsLogo(size = 120.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "CAP-LLMs",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Comparative Analysis of Private LLMs",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Select Model",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onNavigateToApiKey) {
                    Text("⚙ API Key", fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        items(Model.entries) { model ->
            // Cheap on-disk check; re-evaluated on every recomposition so the
            // status reflects the latest filesystem state after a download.
            val isDownloaded = InferenceModel.modelExistsFor(context, model)
            val downloadState = downloadStates[model.name] ?: ModelDownloadManager.State.Idle
            val runtimeSupported = model.runtime != Runtime.LITERT_LM || isLiteRtSupported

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

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DownloadStatusChip(
                            isDownloaded = isDownloaded,
                            state = downloadState,
                            onDownload = { ModelDownloadManager.startDownload(context, model) },
                            onCancel = { ModelDownloadManager.cancelDownload(model.name) },
                            onDismissError = { ModelDownloadManager.clearState(model.name) },
                            modifier = Modifier.weight(1f)
                        )
                        AuthStatusChip(
                            needsAuth = model.needsAuth,
                            isLoggedIn = isLoggedIn,
                            onRequestAuth = {
                                val intent = Intent(context, LoginActivity::class.java)
                                context.startActivity(intent)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (downloadState is ModelDownloadManager.State.InProgress) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { downloadState.progress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                InferenceModel.model = model
                                onNavigateToChat()
                            },
                            modifier = Modifier.weight(1f),
                            enabled = runtimeSupported
                        ) {
                            Text("Chat", fontSize = 13.sp)
                        }
                        Button(
                            onClick = {
                                InferenceModel.model = model
                                onNavigateToAnalysis()
                            },
                            modifier = Modifier.weight(1f),
                            enabled = runtimeSupported,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            )
                        ) {
                            Text("Analyze", fontSize = 13.sp)
                        }
                    }

                    if (!runtimeSupported) {
                        Text(
                            text = "This LiteRT-LM model is unsupported on this device ABI.",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        )
                    }
                    val hasDialogues = PromptResultStore.results.containsKey(model.name)
                    if (hasDialogues) {
                        OutlinedButton(
                            onClick = { onNavigateToDialogues(model.name) },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            Text("View Dialogues", fontSize = 12.sp)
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
                Text("⚖  Compare All Models")
            }
        }
    }
}

@Composable
private fun DownloadStatusChip(
    isDownloaded: Boolean,
    state: ModelDownloadManager.State,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        state is ModelDownloadManager.State.InProgress -> AssistChip(
            onClick = onCancel,
            label = { Text("Downloading ${state.progress}%", fontSize = 11.sp) },
            leadingIcon = {
                Icon(Icons.Default.Close, contentDescription = null)
            },
            modifier = modifier
        )
        state is ModelDownloadManager.State.Error -> AssistChip(
            onClick = onDismissError,
            label = { Text("Error: retry", fontSize = 11.sp) },
            leadingIcon = {
                Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                labelColor = MaterialTheme.colorScheme.error
            ),
            modifier = modifier
        )
        isDownloaded -> AssistChip(
            onClick = {},
            enabled = false,
            label = { Text("Installed", fontSize = 11.sp) },
            leadingIcon = {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF2E7D32)
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                disabledLabelColor = Color(0xFF2E7D32),
                disabledLeadingIconContentColor = Color(0xFF2E7D32)
            ),
            modifier = modifier
        )
        else -> AssistChip(
            onClick = onDownload,
            label = { Text("Download", fontSize = 11.sp) },
            leadingIcon = {
                Icon(Icons.Default.Download, contentDescription = null)
            },
            modifier = modifier
        )
    }
}

@Composable
private fun AuthStatusChip(
    needsAuth: Boolean,
    isLoggedIn: Boolean,
    onRequestAuth: () -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        !needsAuth -> AssistChip(
            onClick = {},
            enabled = false,
            label = { Text("No auth needed", fontSize = 11.sp) },
            leadingIcon = { Icon(Icons.Default.LockOpen, contentDescription = null) },
            modifier = modifier
        )
        isLoggedIn -> AssistChip(
            onClick = {},
            enabled = false,
            label = { Text("Authenticated", fontSize = 11.sp) },
            leadingIcon = {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF2E7D32)
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                disabledLabelColor = Color(0xFF2E7D32),
                disabledLeadingIconContentColor = Color(0xFF2E7D32)
            ),
            modifier = modifier
        )
        else -> AssistChip(
            onClick = onRequestAuth,
            label = { Text("Sign in", fontSize = 11.sp) },
            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
            modifier = modifier
        )
    }
}
