package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.examples.llminference.R
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.logic.ModelDownloadManager
import com.google.mediapipe.examples.llminference.logic.ModelLoadFailException
import com.google.mediapipe.examples.llminference.logic.ModelSessionCreateFailException
import com.google.mediapipe.examples.llminference.ui.theme.BrandBlue
import com.google.mediapipe.examples.llminference.ui.theme.BrandPurple
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LoadingRoute(
    onModelLoaded: () -> Unit = { },
    onGoBack: () -> Unit = {}
) {
    val context = LocalContext.current.applicationContext
    val model = InferenceModel.model

    val states by ModelDownloadManager.states.collectAsState()
    val downloadState = states[model.name] ?: ModelDownloadManager.State.Idle

    var engineError by remember(model.name) { mutableStateOf<String?>(null) }
    var isLoadingEngine by remember(model.name) { mutableStateOf(false) }
    var shouldLoadEngine by remember(model.name) {
        mutableStateOf(InferenceModel.modelExists(context))
    }

    LaunchedEffect(model.name) {
        if (!InferenceModel.modelExists(context) &&
            ModelDownloadManager.stateFor(model.name) !is ModelDownloadManager.State.InProgress
        ) {
            ModelDownloadManager.startDownload(context, model)
        }
    }

    LaunchedEffect(downloadState) {
        if (downloadState is ModelDownloadManager.State.Success) {
            ModelDownloadManager.clearState(model.name)
            shouldLoadEngine = true
        }
    }

    LaunchedEffect(shouldLoadEngine) {
        if (!shouldLoadEngine || isLoadingEngine || engineError != null) return@LaunchedEffect
        isLoadingEngine = true
        try {
            withContext(Dispatchers.IO) { InferenceModel.resetInstance(context) }
            withContext(Dispatchers.Main) { onModelLoaded() }
        } catch (e: ModelLoadFailException) {
            engineError = e.localizedMessage ?: "Unknown error"
        } catch (e: ModelSessionCreateFailException) {
            engineError = e.localizedMessage ?: "Unknown error"
        } catch (e: Throwable) {
            engineError = e.localizedMessage ?: "Unknown error"
        } finally {
            isLoadingEngine = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        BrandBlue.copy(alpha = 0.08f),
                        BrandPurple.copy(alpha = 0.04f),
                        Color.Transparent
                    )
                )
            )
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        when {
            engineError != null -> ErrorMessage(
                errorMessage = engineError!!,
                onGoBack = { engineError = null; onGoBack() },
                onDeleteAndRedownload = {
                    ModelDownloadManager.deleteModel(context, model.name)
                    engineError = null
                    onGoBack()
                }
            )
            downloadState is ModelDownloadManager.State.Error -> ErrorMessage(
                errorMessage = downloadState.message,
                onGoBack = { ModelDownloadManager.clearState(model.name); onGoBack() }
            )
            downloadState is ModelDownloadManager.State.InProgress -> DownloadIndicator(
                modelName = model.name.replace("_", " "),
                progress = downloadState.progress,
                onCancel = { ModelDownloadManager.cancelDownload(context, model.name); onGoBack() },
                onMoveToBackground = onGoBack
            )
            else -> LoadingIndicator(modelName = model.name.replace("_", " "))
        }
    }
}

@Composable
fun DownloadIndicator(
    modelName: String,
    progress: Int,
    onCancel: () -> Unit,
    onMoveToBackground: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.size(108.dp),
                    strokeWidth = 6.dp,
                    color = BrandBlue,
                    trackColor = BrandBlue.copy(alpha = 0.10f)
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "$progress%",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = BrandBlue
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "Downloading",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .background(BrandBlue.copy(alpha = 0.12f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Text(
                        modelName,
                        fontSize = 12.sp,
                        color = BrandBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50)),
                color = BrandBlue,
                trackColor = BrandBlue.copy(alpha = 0.10f)
            )

            Text(
                "Download continues if you navigate away.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onMoveToBackground,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) { Text("Background", fontWeight = FontWeight.SemiBold) }

                Button(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Text("Cancel", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
fun LoadingIndicator(modelName: String = "") {
    Card(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(
            modifier = Modifier.padding(40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(64.dp),
                strokeWidth = 4.dp,
                color = BrandBlue,
                trackColor = BrandBlue.copy(alpha = 0.10f)
            )
            Text(
                stringResource(R.string.loading_model),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (modelName.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .background(BrandBlue.copy(alpha = 0.12f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Text(
                        modelName,
                        fontSize = 12.sp,
                        color = BrandBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun ErrorMessage(
    errorMessage: String,
    onGoBack: () -> Unit,
    onDeleteAndRedownload: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f),
                        RoundedCornerShape(50)
                    )
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    "Error",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp
                )
            }
            Text(
                errorMessage,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )
            if (onDeleteAndRedownload != null) {
                Button(
                    onClick = onDeleteAndRedownload,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Text("Delete & Re-download", fontWeight = FontWeight.Bold) }
            }
            OutlinedButton(
                onClick = onGoBack,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) { Text("Back", fontWeight = FontWeight.SemiBold) }
        }
    }
}
