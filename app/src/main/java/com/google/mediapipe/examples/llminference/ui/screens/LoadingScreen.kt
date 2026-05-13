package com.google.mediapipe.examples.llminference.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.mediapipe.examples.llminference.R
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.logic.ModelDownloadManager
import com.google.mediapipe.examples.llminference.logic.ModelLoadFailException
import com.google.mediapipe.examples.llminference.logic.ModelSessionCreateFailException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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

    // Kick off a download when the model is missing and nothing is in flight.
    LaunchedEffect(model.name) {
        if (!InferenceModel.modelExists(context) &&
            ModelDownloadManager.stateFor(model.name) !is ModelDownloadManager.State.InProgress
        ) {
            ModelDownloadManager.startDownload(context, model)
        }
    }

    // Observe the manager; flip the "load engine" flag once the file is ready.
    LaunchedEffect(downloadState) {
        if (downloadState is ModelDownloadManager.State.Success) {
            ModelDownloadManager.clearState(model.name)
            shouldLoadEngine = true
        }
    }

    // Load the engine exactly once after shouldLoadEngine becomes true.
    LaunchedEffect(shouldLoadEngine) {
        if (!shouldLoadEngine || isLoadingEngine || engineError != null) return@LaunchedEffect
        isLoadingEngine = true
        try {
            withContext(Dispatchers.IO) { InferenceModel.resetInstance(context) }
            withContext(Dispatchers.Main) { onModelLoaded() }
        } catch (e: ModelLoadFailException) {
            engineError = e.localizedMessage ?: "Bilinmeyen hata"
            withContext(Dispatchers.IO) {
                val f = File(InferenceModel.modelPathFromUrl(context))
                if (f.exists()) f.delete()
            }
        } catch (e: ModelSessionCreateFailException) {
            engineError = e.localizedMessage ?: "Bilinmeyen hata"
        } catch (e: Throwable) {
            engineError = e.localizedMessage ?: "Bilinmeyen hata"
        } finally {
            isLoadingEngine = false
        }
    }

    when {
        engineError != null -> ErrorMessage(engineError!!) {
            engineError = null
            onGoBack()
        }
        downloadState is ModelDownloadManager.State.Error -> ErrorMessage(downloadState.message) {
            ModelDownloadManager.clearState(model.name)
            onGoBack()
        }
        downloadState is ModelDownloadManager.State.InProgress -> DownloadIndicator(
            progress = downloadState.progress,
            onCancel = {
                ModelDownloadManager.cancelDownload(model.name)
                onGoBack()
            },
            onMoveToBackground = onGoBack
        )
        else -> LoadingIndicator()
    }
}

@Composable
fun DownloadIndicator(
    progress: Int,
    onCancel: () -> Unit,
    onMoveToBackground: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Model indiriliyor: $progress%",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        CircularProgressIndicator(progress = { progress / 100f })
        Row(
            modifier = Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onMoveToBackground) {
                Text("Arka Plan")
            }
            Button(onClick = onCancel) {
                Text("İptal")
            }
        }
    }
}

@Composable
fun LoadingIndicator() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.loading_model),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(bottom = 8.dp)
        )
        CircularProgressIndicator()
    }
}

@Composable
fun ErrorMessage(
    errorMessage: String,
    onGoBack: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize()
    ) {
        Text(
            text = errorMessage,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(16.dp)
        )
        Button(onClick = onGoBack, modifier = Modifier.padding(top = 16.dp)) {
            Text("Geri")
        }
    }
}
