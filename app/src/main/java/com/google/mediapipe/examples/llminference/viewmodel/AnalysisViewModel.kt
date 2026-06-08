package com.google.mediapipe.examples.llminference.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.mediapipe.examples.llminference.data.*
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.logic.Model
import com.google.mediapipe.examples.llminference.logic.Runtime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

sealed class AnalysisState {
    object Idle : AnalysisState()
    data class Choice(val hasCached: Boolean, val resumableCount: Int) : AnalysisState()
    data class RunningPrompts(val current: Int, val total: Int) : AnalysisState()
    data class Done(val modelName: String, val promptCount: Int, val exportPath: String) : AnalysisState()
    data class Error(val message: String) : AnalysisState()
}

class AnalysisViewModel(private val context: Context) : ViewModel() {

    private val _state = MutableStateFlow<AnalysisState>(AnalysisState.Idle)
    val state = _state.asStateFlow()

    private var currentModel: Model? = null

    fun prepare(model: Model) {
        currentModel = model
        if (_state.value is AnalysisState.Idle) {
            _state.value = computeChoice(model)
        }
    }

    /** Re-reads the cached file and recomputes how many prompts still need a run. */
    private fun computeChoice(model: Model): AnalysisState.Choice {
        val cached = AnalysisHistoryStore.load(context, model.name)
        val total = Prompts.items(context).size
        val resumable = if (cached.isNullOrEmpty()) 0
        else (0 until total).count { i ->
            val out = cached.getOrNull(i)?.output
            out == null || AnalysisHistoryStore.isIncompleteOutput(out)
        }
        return AnalysisState.Choice(hasCached = !cached.isNullOrEmpty(), resumableCount = resumable)
    }

    /** Run every prompt from scratch. */
    fun runFresh() = launchRun(existing = emptyMap(), freshEngine = false)

    /**
     * Continue an interrupted run: keep prompts that already produced a usable
     * answer and re-run only the ones that errored, were skipped, or never ran.
     * The engine is recreated from scratch so a session broken by the previous
     * (hardware) failure does not carry over.
     */
    fun resume() {
        val model = currentModel ?: return
        val cached = AnalysisHistoryStore.load(context, model.name)
        if (cached.isNullOrEmpty()) { runFresh(); return }
        val prompts = Prompts.items(context)
        launchRun(existing = buildExistingMap(prompts, cached), freshEngine = true)
    }

    private fun launchRun(existing: Map<Int, PromptResult>, freshEngine: Boolean) {
        val model = currentModel ?: return
        viewModelScope.launch {
            val prompts = Prompts.items(context)
            if (prompts.isEmpty()) {
                _state.value = AnalysisState.Error("Prompt datasets could not be loaded")
                return@launch
            }
            _state.value = AnalysisState.RunningPrompts(0, prompts.size)

            val promptResults: List<PromptResult>
            try {
                InferenceModel.model = model
                // Model loading is a native call with no internal timeout. A heavy model
                // (e.g. Qwen3-4B) can take minutes to build its first-run cache, and if it
                // hangs — or the device lacks the memory to hold the weights — there is
                // otherwise nothing to break the freeze, so the run sits at 0/100 forever.
                // Run the load on a detachable job so a true hang surfaces as a recoverable
                // error instead of locking the UI indefinitely.
                val loadJob = async(Dispatchers.IO) {
                    if (freshEngine) InferenceModel.resetInstance(context)
                    else InferenceModel.getInstance(context)
                }
                val inferenceModel = withTimeoutOrNull(MODEL_LOAD_TIMEOUT_MS) { loadJob.await() }
                    ?: run {
                        loadJob.cancel()
                        throw IllegalStateException(
                            "model load timed out after ${MODEL_LOAD_TIMEOUT_MS / 1000}s — device may lack the memory to load this model"
                        )
                    }
                promptResults = runPrompts(model, inferenceModel, prompts, existing)
            } catch (e: Throwable) {
                _state.value = AnalysisState.Error("Model could not be loaded: ${e.localizedMessage ?: e::class.simpleName}")
                return@launch
            }

            if (promptResults.isEmpty()) {
                _state.value = AnalysisState.Error("No prompts could be executed")
                return@launch
            }

            PromptResultStore.results[model.name] = promptResults
            withContext(Dispatchers.IO) {
                AnalysisHistoryStore.save(context, model.name, promptResults)
            }
            exportAndFinish(model.name, promptResults)
        }
    }

    /**
     * Builds the set of cached results to keep (by prompt index). A result is kept
     * only if its output is usable. To preserve multi-turn context, if any member
     * of a chain needs a re-run the whole chain is dropped so it runs from pos 1.
     */
    private fun buildExistingMap(
        prompts: List<PromptItem>,
        cached: List<PromptResult>
    ): Map<Int, PromptResult> {
        val keep = HashMap<Int, PromptResult>()
        prompts.forEachIndexed { i, _ ->
            val c = cached.getOrNull(i)
            if (c != null && !AnalysisHistoryStore.isIncompleteOutput(c.output)) keep[i] = c
        }
        val chainsToRerun = prompts.filterIndexed { i, _ -> i !in keep }
            .mapNotNull { it.chainId }
            .toSet()
        if (chainsToRerun.isNotEmpty()) {
            prompts.forEachIndexed { i, p ->
                if (p.chainId != null && p.chainId in chainsToRerun) keep.remove(i)
            }
        }
        return keep
    }

    /**
     * Core per-prompt loop shared by [runFresh] and [resume]. Indices present in
     * [existing] are reused verbatim; everything else is generated on-device.
     */
    private suspend fun runPrompts(
        model: Model,
        inferenceModel: InferenceModel,
        prompts: List<PromptItem>,
        existing: Map<Int, PromptResult>
    ): List<PromptResult> {
        val promptResults = mutableListOf<PromptResult>()
        val emptyBench = BenchmarkResult(modelName = model.name)
        val brokenChains = mutableSetOf<String>()
        // True after a timeout: session may be unrecoverable (LiteRT) or the
        // model is too slow for this hardware. Skip all remaining prompts.
        var sessionBroken = false
        // Engine is recreated periodically and after MediaPipe failures to cap
        // native memory growth, which otherwise accumulates across prompts until
        // generation hangs mid-run. `active` always points at the current engine.
        var active = inferenceModel
        // Indices that previously HARD-crashed the process (native SIGSEGV/OOM).
        // Re-running them crashes at the same point, so they are skipped outright.
        val crashed = withContext(Dispatchers.IO) {
            AnalysisHistoryStore.promoteCheckpointToCrashed(context, model.name)
            AnalysisHistoryStore.crashedIndices(context, model.name)
        }

        suspend fun reloadEngine(): Boolean = withContext(Dispatchers.IO) {
            runCatching {
                active = InferenceModel.resetInstance(context)
                System.gc()
                Thread.sleep(500)
            }.isSuccess
        }

        prompts.forEachIndexed { index, promptItem ->
            _state.value = AnalysisState.RunningPrompts(index + 1, prompts.size)

            // Resume mode: reuse the cached answer, no inference needed.
            existing[index]?.let {
                promptResults.add(it)
                return@forEachIndexed
            }

            if (sessionBroken) {
                promptResults.add(PromptResult(promptItem, "[SKIP]", emptyBench))
                return@forEachIndexed
            }

            // Prompt known to hard-crash the native runtime — skip permanently so
            // resume can get past it instead of crashing at the same point again.
            if (index in crashed) {
                android.util.Log.w("AnalysisViewModel", "Skipping prompt ${index + 1} — previously crashed natively")
                promptResults.add(PromptResult(promptItem, "[CRASH]", emptyBench))
                return@forEachIndexed
            }

            val chainId = promptItem.chainId
            if (chainId != null && brokenChains.contains(chainId)) {
                promptResults.add(PromptResult(promptItem, "[SKIP]", emptyBench))
                return@forEachIndexed
            }

            try {
                val needsReset = promptItem.type == "standalone" || promptItem.chainPos == 1
                if (needsReset) {
                    withContext(Dispatchers.IO) {
                        active.resetSession()
                        Thread.sleep(300)
                    }
                }
                // Record the attempt before calling into native code. If the
                // process is killed mid-inference (uncatchable crash), this marker
                // survives and the next launch promotes the index to [CRASH].
                withContext(Dispatchers.IO) {
                    AnalysisHistoryStore.save(context, model.name, promptResults.toList())
                    AnalysisHistoryStore.writeCheckpoint(context, model.name, index)
                }
                // Both runtimes are bounded by a timeout so a hung native call
                // becomes a recoverable [ERROR] instead of freezing the whole run.
                val timeoutMs = if (model.runtime == Runtime.LITERT_LM) 600_000L else 300_000L
                val (output, benchmark) = withTimeout(timeoutMs) {
                    withContext(Dispatchers.IO) {
                        active.generateResponseWithAnswerSuspend(promptItem.prompt, context)
                    }
                }
                withContext(Dispatchers.IO) { AnalysisHistoryStore.clearCheckpoint(context, model.name) }
                val trimmed = if (output.length > 1500) output.take(1500) + "…" else output
                promptResults.add(PromptResult(promptItem, trimmed, benchmark))
                if (model.runtime == Runtime.LITERT_LM) delay(500)
            } catch (e: Throwable) {
                // Catchable failure (timeout/exception) — not a hard crash, so the
                // checkpoint must be cleared or it would be misread as a crash.
                withContext(Dispatchers.IO) { AnalysisHistoryStore.clearCheckpoint(context, model.name) }
                android.util.Log.w("AnalysisViewModel", "Prompt ${index + 1} failed: ${e.message}")
                if (chainId != null) brokenChains.add(chainId)
                promptResults.add(PromptResult(promptItem, "[ERROR]", emptyBench))
                if (model.runtime == Runtime.LITERT_LM) {
                    // LiteRT: after a timeout conversation.close() blocks indefinitely,
                    // so the session can never be recovered. Fail-fast.
                    if (e is kotlinx.coroutines.TimeoutCancellationException ||
                        active.isConversationCloseInProgress()) {
                        sessionBroken = true
                        android.util.Log.w("AnalysisViewModel", "LiteRT session unrecoverable — skipping remaining prompts")
                    } else {
                        withContext(Dispatchers.IO) { runCatching { active.resetSession() } }
                    }
                } else {
                    // MediaPipe: a cancelled/hung generation leaves the session in a
                    // "previous invocation still processing" state, so recreate the
                    // whole engine (also reclaims the native memory that caused it).
                    if (!reloadEngine()) {
                        sessionBroken = true
                        android.util.Log.w("AnalysisViewModel", "Engine reload failed — skipping remaining prompts")
                    }
                }
            }

            // Her 5 promptta bir diske kaydet — crash olursa veri kaybolmasın
            if ((index + 1) % 5 == 0) {
                withContext(Dispatchers.IO) {
                    AnalysisHistoryStore.save(context, model.name, promptResults.toList())
                }
            }
            // Her 10 promptta bir GC
            if ((index + 1) % 10 == 0) {
                System.gc()
                delay(800)
            }
            // Periodically recreate the engine to cap native memory growth. Skip
            // when a chain spans this boundary so multi-turn context is preserved.
            if (!sessionBroken && (index + 1) % RELOAD_EVERY == 0 && index + 1 < prompts.size) {
                val nextIsChainContinuation = prompts.getOrNull(index + 1)?.let {
                    it.type == "chain" && (it.chainPos ?: 1) > 1
                } ?: false
                if (!nextIsChainContinuation) {
                    android.util.Log.d("AnalysisViewModel", "Periodic engine reload after ${index + 1} prompts")
                    if (!reloadEngine()) {
                        sessionBroken = true
                        android.util.Log.w("AnalysisViewModel", "Periodic engine reload failed — skipping remaining prompts")
                    }
                }
            }
        }
        return promptResults
    }

    fun useCached() {
        val model = currentModel ?: return
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                AnalysisHistoryStore.load(context, model.name)
            }
            if (cached.isNullOrEmpty()) {
                _state.value = AnalysisState.Error("No previous analysis has been performed")
                return@launch
            }
            PromptResultStore.results[model.name] = cached
            exportAndFinish(model.name, cached)
        }
    }

    private suspend fun exportAndFinish(modelName: String, results: List<PromptResult>) {
        val exportPath = withContext(Dispatchers.IO) {
            ResultExporter.export(context, modelName, results)
        } ?: "internal storage"
        _state.value = AnalysisState.Done(modelName, results.size, exportPath)
    }

    fun reset() { _state.value = AnalysisState.Idle }

    companion object {
        // Recreate the on-device engine every N prompts to bound native memory.
        private const val RELOAD_EVERY = 20

        // Upper bound for the (untimed) native model-load call. Generous enough for a
        // heavy model's first-run cache build, but finite so a real hang becomes an
        // error instead of an infinite freeze at 0/100.
        private const val MODEL_LOAD_TIMEOUT_MS = 480_000L

        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return AnalysisViewModel(context.applicationContext) as T
            }
        }
    }
}
