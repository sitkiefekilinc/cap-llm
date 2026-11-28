package com.google.mediapipe.examples.llminference.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.activities.LoginActivity
import com.google.mediapipe.examples.llminference.data.AnalysisHistoryStore
import com.google.mediapipe.examples.llminference.data.BenchmarkSet
import com.google.mediapipe.examples.llminference.data.HuggingFaceAuth
import com.google.mediapipe.examples.llminference.data.PromptItem
import com.google.mediapipe.examples.llminference.data.PromptResult
import com.google.mediapipe.examples.llminference.data.PromptResultStore
import com.google.mediapipe.examples.llminference.data.Prompts
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.logic.Model
import com.google.mediapipe.examples.llminference.logic.ModelDownloadManager
import com.google.mediapipe.examples.llminference.logic.Runtime
import com.google.mediapipe.examples.llminference.network.ResultHttpServer
import com.google.mediapipe.examples.llminference.ui.components.CapLlmsLogo
import com.google.mediapipe.examples.llminference.ui.theme.BrandBlue
import com.google.mediapipe.examples.llminference.ui.theme.BrandOrange
import com.google.mediapipe.examples.llminference.ui.theme.BrandPurple
import com.google.mediapipe.examples.llminference.viewmodel.AnalysisTarget
import com.google.mediapipe.examples.llminference.viewmodel.JudgeTarget

@Composable
internal fun SelectionRoute(
    onNavigateToChat: () -> Unit = {},
    onNavigateToAnalysis: () -> Unit = {},
    onNavigateToComparison: () -> Unit = {},
    onNavigateToPrompts: () -> Unit = {},
    onNavigateToDialogues: (String) -> Unit = {},
    onNavigateToJudge: () -> Unit = {},
    onNavigateToApiKey: () -> Unit = {}
) {
    val context = LocalContext.current
    val isLoggedIn by HuggingFaceAuth.isLoggedIn.collectAsState()
    val downloadStates by ModelDownloadManager.states.collectAsState()
    val serverRunning by ResultHttpServer.running.collectAsState()
    val prompts = remember { Prompts.items(context) }
    // Prompt counts per set, used to render each model's per-set progress.
    val setSizes = remember(prompts) {
        BenchmarkSet.entries.associate { set -> set.id to prompts.count { it.dataset == set.id } }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // ── Hero header ───────────────────────────────────────────────────────
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                BrandBlue.copy(alpha = 0.18f),
                                BrandPurple.copy(alpha = 0.10f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0f)
                            )
                        )
                    )
                    .padding(vertical = 36.dp, horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CapLlmsLogo(size = 80.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "CAP-LLMs",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "Comparative Analysis of Private LLMs",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ── Section row ───────────────────────────────────────────────────────
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Models",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "${Model.entries.size} on-device models  •  ${prompts.size} prompts " +
                            "in ${BenchmarkSet.entries.size} sets",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onNavigateToApiKey) {
                    Text("API Key", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // ── Model cards ───────────────────────────────────────────────────────
        items(Model.entries) { model ->
            val isDownloaded = ModelDownloadManager.isFullyDownloaded(context, model.name)
            val downloadState = downloadStates[model.name] ?: ModelDownloadManager.State.Idle
            var showAuthDialog by remember { mutableStateOf(false) }
            var setsExpanded by remember { mutableStateOf(false) }

            if (showAuthDialog) {
                AlertDialog(
                    onDismissRequest = { showAuthDialog = false },
                    icon = { Icon(Icons.Default.Lock, null) },
                    title = { Text("Sign in required") },
                    text = {
                        Text(
                            "This model is hosted on Hugging Face and requires authentication. " +
                            "Please sign in before downloading."
                        )
                    },
                    confirmButton = {
                        Button(onClick = {
                            showAuthDialog = false
                            context.startActivity(Intent(context, LoginActivity::class.java))
                        }) { Text("Sign in") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showAuthDialog = false }) { Text("Cancel") }
                    }
                )
            }

            val accentColor = if (model.runtime == Runtime.LITERT_LM) BrandPurple else BrandBlue

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                    // Left accent strip
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(
                                Brush.verticalGradient(
                                    listOf(accentColor, accentColor.copy(alpha = 0.2f))
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Title + runtime badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = model.name.replace("_", " "),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (model.thinking) RuntimePill("Thinking", BrandOrange)
                                RuntimePill(
                                    if (model.runtime == Runtime.LITERT_LM) "LiteRT" else "MediaPipe",
                                    accentColor
                                )
                            }
                        }

                        // Download + auth status row
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModelStatusChip(
                                isDownloaded = isDownloaded,
                                state = downloadState,
                                onDownload = {
                                    if (model.needsAuth && !isLoggedIn) showAuthDialog = true
                                    else ModelDownloadManager.startDownload(context, model)
                                },
                                onCancel = { ModelDownloadManager.cancelDownload(context, model.name) },
                                onRetry = {
                                    ModelDownloadManager.clearState(model.name)
                                    if (model.needsAuth && !isLoggedIn) showAuthDialog = true
                                    else ModelDownloadManager.startDownload(context, model)
                                },
                                onDelete = { ModelDownloadManager.deleteModel(context, model.name) },
                                modifier = Modifier.weight(1f)
                            )
                            if (model.needsAuth) {
                                AuthPill(isLoggedIn) {
                                    context.startActivity(Intent(context, LoginActivity::class.java))
                                }
                            }
                        }

                        // Progress bar
                        if (downloadState is ModelDownloadManager.State.InProgress) {
                            LinearProgressIndicator(
                                progress = { downloadState.progress / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = accentColor,
                                trackColor = accentColor.copy(alpha = 0.12f)
                            )
                        }

                        // Action buttons
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { InferenceModel.model = model; onNavigateToChat() },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(vertical = 11.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) { Text("Chat", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }

                            Button(
                                onClick = {
                                    InferenceModel.model = model
                                    AnalysisTarget.dataset = null
                                    onNavigateToAnalysis()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(vertical = 11.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                            ) { Text("Run All", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        }

                        // Per-set benchmark runs. Each set is 20 prompts, so a
                        // model can be benchmarked in short passes instead of one
                        // long run that has to survive 100 generations in a row.
                        BenchmarkSetRunner(
                            prompts = prompts,
                            modelResults = PromptResultStore.results[model.name],
                            setSizes = setSizes,
                            expanded = setsExpanded,
                            onToggle = { setsExpanded = !setsExpanded },
                            onRunSet = { datasetId ->
                                InferenceModel.model = model
                                AnalysisTarget.dataset = datasetId
                                onNavigateToAnalysis()
                            }
                        )

                        if (PromptResultStore.results.containsKey(model.name)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onNavigateToDialogues(model.name) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(vertical = 9.dp),
                                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        "Dialogues",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentColor
                                    )
                                }

                                // Re-scores the answers already on disk with the
                                // judge model — no prompts are run again.
                                Button(
                                    onClick = {
                                        JudgeTarget.modelName = model.name
                                        onNavigateToJudge()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(vertical = 9.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accentColor.copy(alpha = 0.16f),
                                        contentColor = accentColor
                                    )
                                ) {
                                    Text(
                                        "Analyze Results",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── Dashboard server card ─────────────────────────────────────────────
        item {
            Spacer(Modifier.height(8.dp))
            DashboardServerCard(
                running = serverRunning,
                ipPort = "${ResultHttpServer.localIp(context)}:${ResultHttpServer.PORT}",
                onToggle = {
                    if (serverRunning) ResultHttpServer.stop()
                    else ResultHttpServer.start(context)
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        // ── Compare all + View Prompts footer ────────────────────────────────
        item {
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onNavigateToComparison,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(50),
                    color = Color.Transparent
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(listOf(BrandBlue, BrandPurple)),
                                RoundedCornerShape(50)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Compare All Models",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.White,
                            letterSpacing = (-0.2).sp
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        JudgeTarget.modelName = null
                        onNavigateToJudge()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(50),
                    enabled = PromptResultStore.results.isNotEmpty(),
                    border = BorderStroke(1.dp, BrandBlue.copy(alpha = 0.5f))
                ) {
                    Text(
                        "Analyze Saved Results (All Models)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = BrandBlue
                    )
                }

                OutlinedButton(
                    onClick = onNavigateToPrompts,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Text(
                        "View Benchmark Prompts",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/**
 * Collapsible per-set benchmark launcher shown on every model card.
 *
 * Each row is one of the five 20-prompt sets with a "answered / total" count for
 * this model, so an interrupted suite can be finished a set at a time. Running a
 * set leaves the other four sets' saved answers untouched.
 */
@Composable
private fun BenchmarkSetRunner(
    prompts: List<PromptItem>,
    modelResults: List<PromptResult>?,
    setSizes: Map<String, Int>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRunSet: (String) -> Unit
) {
    // Counted against the *current* prompt list rather than the raw cache, so a
    // history file written before a dataset change can never report more answers
    // than the set actually has.
    val answered: Map<String, Int> = remember(modelResults, prompts) {
        val aligned = AnalysisHistoryStore.alignToPrompts(prompts, modelResults)
        BenchmarkSet.entries.associate { set ->
            set.id to prompts.indices.count { i ->
                prompts[i].dataset == set.id &&
                    aligned[i]?.let { !AnalysisHistoryStore.isIncompleteOutput(it.output) } == true
            }
        }
    }
    val totalDone = answered.values.sum()
    val totalAll = setSizes.values.sum()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            onClick = onToggle,
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Benchmark sets",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "$totalDone/$totalAll",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (expanded) {
            BenchmarkSet.entries.forEach { set ->
                val total = setSizes[set.id] ?: 0
                if (total == 0) return@forEach
                val done = answered[set.id] ?: 0
                val color = datasetColor(set.id)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            set.shortLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (done == total) "complete" else "$done of $total answered",
                            fontSize = 10.sp,
                            color = if (done == total) color
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { onRunSet(set.id) },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            if (done == 0) "Run" else "Re-run",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = color
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardServerCard(
    running: Boolean,
    ipPort: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = if (running) BrandBlue else MaterialTheme.colorScheme.outline
    Card(
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(accentColor.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (running) Icons.Default.Wifi else Icons.Default.WifiOff,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = accentColor
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Desktop Dashboard",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (running) ipPort else "Server offline",
                    fontSize = 11.sp,
                    color = if (running) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (running) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            Surface(
                onClick = onToggle,
                shape = RoundedCornerShape(50),
                color = if (running)
                    MaterialTheme.colorScheme.errorContainer
                else
                    MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (running)
                    MaterialTheme.colorScheme.onErrorContainer
                else
                    MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Text(
                    if (running) "Stop" else "Start",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun RuntimePill(label: String, color: Color) {
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            label,
            fontSize = 10.sp,
            color = color,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp
        )
    }
}

@Composable
private fun AuthPill(isLoggedIn: Boolean, onSignIn: () -> Unit) {
    if (isLoggedIn) {
        Box(
            modifier = Modifier
                .background(Color(0xFF1A4D1F).copy(alpha = 0.7f), RoundedCornerShape(50))
                .padding(horizontal = 9.dp, vertical = 5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.Default.LockOpen, null,
                    modifier = Modifier.size(11.dp),
                    tint = Color(0xFF4ADE80)
                )
                Text("Auth", fontSize = 10.sp, color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
            }
        }
    } else {
        Surface(
            onClick = onSignIn,
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.Lock, null, modifier = Modifier.size(11.dp))
                Text("Sign in", fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ModelStatusChip(
    isDownloaded: Boolean,
    state: ModelDownloadManager.State,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        state is ModelDownloadManager.State.InProgress -> AssistChip(
            onClick = onCancel,
            label = { Text("${state.progress}% — tap to cancel", fontSize = 11.sp) },
            leadingIcon = { Icon(Icons.Default.Close, null, modifier = Modifier.size(14.dp)) },
            modifier = modifier
        )
        state is ModelDownloadManager.State.Error -> Column(modifier = modifier) {
            AssistChip(
                onClick = onRetry,
                label = { Text("Error — tap to retry", fontSize = 11.sp) },
                leadingIcon = {
                    Icon(
                        Icons.Default.ErrorOutline, null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    labelColor = MaterialTheme.colorScheme.error
                )
            )
            Text(
                state.message,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        isDownloaded -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(Color(0xFF1A4D1F).copy(alpha = 0.7f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Default.CheckCircle, null,
                        modifier = Modifier.size(12.dp),
                        tint = Color(0xFF4ADE80)
                    )
                    Text(
                        "Installed",
                        fontSize = 11.sp,
                        color = Color(0xFF4ADE80),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.Delete, null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            }
        }
        else -> AssistChip(
            onClick = onDownload,
            label = { Text("Download", fontSize = 11.sp) },
            leadingIcon = { Icon(Icons.Default.Download, null, modifier = Modifier.size(14.dp)) },
            modifier = modifier
        )
    }
}
