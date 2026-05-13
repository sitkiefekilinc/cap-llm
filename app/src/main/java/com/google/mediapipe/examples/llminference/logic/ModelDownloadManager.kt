package com.google.mediapipe.examples.llminference.logic

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.mediapipe.examples.llminference.data.SecureStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

/**
 * App-scoped manager for model downloads.
 *
 * The download runs on a private CoroutineScope, not tied to any Composable
 * lifecycle, so it survives navigation between screens. UI layers observe
 * [states] (or call [stateFor]) to render progress per model.
 */
object ModelDownloadManager {

    sealed class State {
        object Idle : State()
        data class InProgress(val progress: Int) : State()
        data class Error(val message: String, val needsAuth: Boolean = false) : State()
        object Success : State()
    }

    private const val TAG = "ModelDownloadManager"
    private const val UNAUTHORIZED_CODE = 401

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient()

    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()

    private val jobs = mutableMapOf<String, Job>()
    private val lock = Any()

    fun stateFor(modelName: String): State =
        _states.value[modelName] ?: State.Idle

    /**
     * Start a download for [model] if one is not already running. Idempotent:
     * calling twice for the same model while in progress is a no-op.
     */
    fun startDownload(context: Context, model: Model) {
        val appContext = context.applicationContext
        synchronized(lock) {
            if (jobs[model.name]?.isActive == true) return
            update(model.name, State.InProgress(0))
            jobs[model.name] = scope.launch {
                runDownload(appContext, model)
            }
        }
    }

    /** Cancel the in-flight download (if any) for [modelName]. */
    fun cancelDownload(modelName: String) {
        synchronized(lock) {
            jobs[modelName]?.cancel()
            jobs.remove(modelName)
        }
    }

    /** Reset terminal state (Success/Error) back to Idle so the UI dismisses it. */
    fun clearState(modelName: String) {
        update(modelName, State.Idle)
    }

    private suspend fun runDownload(context: Context, model: Model) {
        val urlFileName = Uri.parse(model.url).lastPathSegment ?: ""
        val outputFile: File? = if (urlFileName.isNotEmpty())
            File(context.filesDir, urlFileName) else null

        try {
            if (model.url.isEmpty() || outputFile == null) {
                update(model.name, State.Error("Lütfen modeli manuel olarak şuraya kopyalayın: ${model.path}"))
                return
            }

            val requestBuilder = Request.Builder().url(model.url)

            if (model.needsAuth) {
                val accessToken = SecureStorage.getToken(context)
                if (accessToken.isNullOrEmpty()) {
                    update(
                        model.name,
                        State.Error("Lütfen önce Hugging Face hesabınıza giriş yapın.", needsAuth = true)
                    )
                    return
                }
                requestBuilder.addHeader("Authorization", "Bearer $accessToken")
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == UNAUTHORIZED_CODE) {
                        val token = SecureStorage.getToken(context)
                        if (!token.isNullOrEmpty()) {
                            SecureStorage.removeToken(context)
                        }
                        update(
                            model.name,
                            State.Error(
                                "Erişim reddedildi. Lütfen tekrar giriş yapın ve gerekli izinleri verin.",
                                needsAuth = true
                            )
                        )
                        return
                    }
                    update(model.name, State.Error("İndirme başarısız: ${response.code}"))
                    return
                }

                val contentLength = response.body?.contentLength() ?: -1L
                response.body?.byteStream()?.use { inputStream ->
                    FileOutputStream(outputFile).use { outputStream ->
                        val buffer = ByteArray(8192)
                        var bytesRead = 0
                        var totalBytesRead = 0L
                        var lastReportedPct = -1

                        while (currentCoroutineContext().isActive &&
                            inputStream.read(buffer).also { bytesRead = it } != -1
                        ) {
                            outputStream.write(buffer, 0, bytesRead)
                            totalBytesRead += bytesRead
                            if (contentLength > 0) {
                                val pct = (totalBytesRead * 100 / contentLength).toInt()
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    update(model.name, State.InProgress(pct))
                                }
                            }
                        }
                        outputStream.flush()
                    }
                }
            }

            if (!currentCoroutineContext().isActive) {
                outputFile.delete()
                update(model.name, State.Idle)
                return
            }
            update(model.name, State.Success)
        } catch (e: CancellationException) {
            outputFile?.delete()
            update(model.name, State.Idle)
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Download failed for ${model.name}: ${e.message}", e)
            outputFile?.delete()
            update(model.name, State.Error(e.localizedMessage ?: "Bilinmeyen hata"))
        } finally {
            synchronized(lock) {
                jobs.remove(model.name)
            }
        }
    }

    private fun update(modelName: String, state: State) {
        _states.update { it + (modelName to state) }
    }
}
