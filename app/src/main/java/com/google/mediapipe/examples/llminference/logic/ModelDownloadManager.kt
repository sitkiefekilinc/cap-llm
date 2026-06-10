package com.google.mediapipe.examples.llminference.logic

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.mediapipe.examples.llminference.data.SecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Model downloader using OkHttp streaming so we can:
 *   1. Pass Authorization headers through HuggingFace CDN redirects
 *   2. Resume partial downloads with HTTP Range requests
 *
 * Partial files are kept on cancel so the next startDownload() call
 * resumes from where it left off. The scope is object-level (not tied
 * to any UI) so downloads continue while the app is in the background.
 * If the process is killed the partial file is preserved and picked up
 * by resumeActiveDownloads() on the next launch.
 */
object ModelDownloadManager {

    sealed class State {
        object Idle : State()
        data class InProgress(val progress: Int) : State()
        data class Error(val message: String, val needsAuth: Boolean = false) : State()
        object Success : State()
    }

    private const val TAG = "ModelDownloadManager"
    private const val PREFS = "dm_downloads"
    private const val KEY_IN_PROGRESS = "in_progress_models"
    private const val KEY_KNOWN_PARTIAL = "known_partial_models"

    // App-level scope — outlives any Activity/ViewModel.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()

    private val activeJobs = mutableMapOf<String, Job>()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun stateFor(modelName: String): State = _states.value[modelName] ?: State.Idle

    fun isFullyDownloaded(context: Context, modelName: String): Boolean {
        val ctx = context.applicationContext
        val model = Model.entries.find { it.name == modelName } ?: return false
        // A model side-loaded via `adb push` to its fixed /data/local/tmp path
        // counts as present (no HTTP download exists for it). This is how the
        // self-quantized int4 Phi-4 .litertlm is delivered — see Model.kt.
        File(model.path).let { if (it.exists() && it.length() > 1_048_576L) return true }
        val file = destFileFor(ctx, model) ?: return false
        if (!file.exists() || file.length() <= 1_048_576L) return false
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val partial = prefs.getStringSet(KEY_KNOWN_PARTIAL, emptySet()) ?: emptySet()
        return !partial.contains(modelName)
    }

    /**
     * Call once from MainActivity on startup. Resumes any download that was
     * in progress when the process was last killed.
     */
    fun resumeActiveDownloads(context: Context) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val inProgress = prefs.getStringSet(KEY_IN_PROGRESS, emptySet()) ?: return
        inProgress.forEach { modelName ->
            val model = Model.entries.find { it.name == modelName } ?: return@forEach
            val destFile = destFileFor(ctx, model) ?: return@forEach
            if (destFile.exists() && destFile.length() > 0) {
                Log.d(TAG, "Resuming ${model.name} — partial ${destFile.length()} bytes")
                val token = if (model.needsAuth) SecureStorage.getToken(ctx) else null
                if (model.needsAuth && token.isNullOrEmpty()) {
                    // Can't resume without auth — leave as idle, user must sign in first
                    removeFromInProgress(ctx, modelName)
                    return@forEach
                }
                update(model.name, State.InProgress(0))
                launchDownload(ctx, model, destFile, token)
            } else {
                removeFromInProgress(ctx, modelName)
            }
        }
    }

    fun startDownload(context: Context, model: Model) {
        val ctx = context.applicationContext

        if (activeJobs[model.name]?.isActive == true) return  // already running

        if (model.needsAuth) {
            val token = SecureStorage.getToken(ctx)
            if (token.isNullOrEmpty()) {
                update(model.name, State.Error("Hugging Face'e giriş yapın.", needsAuth = true))
                return
            }
        }

        val urlFileName = Uri.parse(model.url).lastPathSegment ?: run {
            update(model.name, State.Error("Geçersiz model URL'si"))
            return
        }
        val storageDir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val destFile = File(storageDir, urlFileName)
        val token = if (model.needsAuth) SecureStorage.getToken(ctx) else null

        addToInProgress(ctx, model.name)
        update(model.name, State.InProgress(0))
        launchDownload(ctx, model, destFile, token)
    }

    /**
     * Stop the active download but KEEP the partial file so the next
     * startDownload() call can resume from where it left off.
     */
    fun cancelDownload(context: Context, modelName: String) {
        activeJobs[modelName]?.cancel()
        activeJobs.remove(modelName)
        removeFromInProgress(context.applicationContext, modelName)
        addToKnownPartial(context.applicationContext, modelName)
        update(modelName, State.Idle)
        Log.d(TAG, "Cancelled $modelName — partial file kept for future resume")
    }

    /**
     * Delete the downloaded (or partial) file and reset state entirely.
     * Use this when the user explicitly wants to free up space.
     */
    fun deleteModel(context: Context, modelName: String) {
        activeJobs[modelName]?.cancel()
        activeJobs.remove(modelName)
        removeFromInProgress(context.applicationContext, modelName)
        removeFromKnownPartial(context.applicationContext, modelName)
        val model = Model.entries.find { it.name == modelName } ?: return
        destFileFor(context.applicationContext, model)?.delete()
        update(modelName, State.Idle)
        Log.d(TAG, "Deleted model file for $modelName")
    }

    fun clearState(modelName: String) {
        update(modelName, State.Idle)
    }

    // ── Core download logic ───────────────────────────────────────────────────

    private fun launchDownload(context: Context, model: Model, destFile: File, token: String?) {
        activeJobs[model.name]?.cancel()
        activeJobs[model.name] = scope.launch {
            // Capture isActive as a lambda so it can be used inside non-suspend use{} blocks.
            val checkActive: () -> Boolean = { isActive }
            try {
                download(context, model, destFile, token, checkActive)
            } catch (e: Exception) {
                if (checkActive()) {
                    Log.e(TAG, "${model.name}: unexpected error: ${e.message}", e)
                    update(model.name, State.Error(e.message ?: "Bilinmeyen hata"))
                }
                // If !checkActive() the job was cancelled — partial file already kept
            }
        }
    }

    private suspend fun download(
        context: Context,
        model: Model,
        destFile: File,
        token: String?,
        checkActive: () -> Boolean
    ) {
        val partialSize = if (destFile.exists()) destFile.length() else 0L

        val reqBuilder = Request.Builder().url(model.url)
        if (!token.isNullOrEmpty()) {
            reqBuilder.addHeader("Authorization", "Bearer $token")
        }
        if (partialSize > 0) {
            reqBuilder.addHeader("Range", "bytes=$partialSize-")
            Log.d(TAG, "${model.name}: Range resume from $partialSize bytes")
        }

        val response = httpClient.newCall(reqBuilder.build()).execute()
        val code = response.code

        // 416 = Range Not Satisfiable → server says the partial is already at/past EOF,
        // meaning the file is actually complete. Mark success without re-downloading.
        if (code == 416) {
            Log.d(TAG, "${model.name}: 416 — partial file is already complete")
            response.close()
            removeFromInProgress(context, model.name)
            removeFromKnownPartial(context, model.name)
            update(model.name, State.Success)
            return
        }

        if (!response.isSuccessful && code != 206) {
            response.close()
            val msg = when (code) {
                401, 403 -> "Kimlik doğrulama hatası — HF girişini kontrol edin"
                404      -> "Model dosyası bulunamadı (404)"
                else     -> "Sunucu hatası ($code)"
            }
            update(model.name, State.Error(msg, needsAuth = model.needsAuth && code in 401..403))
            return
        }

        val body = response.body ?: run {
            response.close()
            update(model.name, State.Error("Sunucudan boş yanıt alındı"))
            return
        }

        // Calculate total file size for progress
        val totalBytes: Long = when (code) {
            206 -> {
                // Content-Range: bytes start-end/total
                val total = response.header("Content-Range")
                    ?.substringAfterLast("/")?.toLongOrNull()
                total ?: (partialSize + body.contentLength())
            }
            else -> body.contentLength()
        }
        val appendMode = code == 206

        Log.d(TAG, "${model.name}: starting stream, total=$totalBytes bytes, append=$appendMode")

        body.byteStream().use { input ->
            FileOutputStream(destFile, appendMode).use { output ->
                val buffer = ByteArray(512 * 1024)  // 512 KB buffer
                var downloadedBytes = if (appendMode) partialSize else 0L
                var bytesRead: Int

                while (input.read(buffer).also { bytesRead = it } != -1) {
                    if (!checkActive()) {
                        // Cancelled — flush so the partial file is valid for future resume
                        output.flush()
                        Log.d(TAG, "${model.name}: cancelled at $downloadedBytes/$totalBytes bytes")
                        return
                    }
                    output.write(buffer, 0, bytesRead)
                    downloadedBytes += bytesRead
                    val pct = if (totalBytes > 0) (downloadedBytes * 100 / totalBytes).toInt() else 0
                    update(model.name, State.InProgress(pct.coerceIn(0, 99)))
                }
            }
        }

        removeFromInProgress(context, model.name)
        removeFromKnownPartial(context, model.name)
        update(model.name, State.Success)
        Log.d(TAG, "${model.name}: download complete — ${destFile.length()} bytes")
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun destFileFor(context: Context, model: Model): File? {
        val name = Uri.parse(model.url).lastPathSegment ?: return null
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, name)
    }

    private fun addToInProgress(context: Context, modelName: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = (prefs.getStringSet(KEY_IN_PROGRESS, emptySet()) ?: emptySet()).toMutableSet()
        set.add(modelName)
        prefs.edit().putStringSet(KEY_IN_PROGRESS, set).apply()
    }

    private fun removeFromInProgress(context: Context, modelName: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = (prefs.getStringSet(KEY_IN_PROGRESS, emptySet()) ?: emptySet()).toMutableSet()
        set.remove(modelName)
        prefs.edit().putStringSet(KEY_IN_PROGRESS, set).apply()
    }

    private fun addToKnownPartial(context: Context, modelName: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = (prefs.getStringSet(KEY_KNOWN_PARTIAL, emptySet()) ?: emptySet()).toMutableSet()
        set.add(modelName)
        prefs.edit().putStringSet(KEY_KNOWN_PARTIAL, set).apply()
    }

    private fun removeFromKnownPartial(context: Context, modelName: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = (prefs.getStringSet(KEY_KNOWN_PARTIAL, emptySet()) ?: emptySet()).toMutableSet()
        set.remove(modelName)
        prefs.edit().putStringSet(KEY_KNOWN_PARTIAL, set).apply()
    }

    private fun update(modelName: String, state: State) {
        _states.update { it + (modelName to state) }
    }
}
