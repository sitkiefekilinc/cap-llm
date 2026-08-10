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
import com.google.mediapipe.examples.llminference.service.BenchmarkKeepAliveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

sealed class ComparisonState {
    object Idle : ComparisonState()
    data class Choice(
        val cachedModelNames: List<String>,
        val canResume: Boolean
    ) : ComparisonState()
    data class RunningModel(
        val modelName: String,
        val modelIndex: Int,
        val totalModels: Int,
        val promptsDone: Int,
        val totalPrompts: Int
    ) : ComparisonState()
    data class Done(val exportedModels: List<String>, val totalPrompts: Int) : ComparisonState()
    data class Error(val message: String) : ComparisonState()
}

class ComparisonViewModel(private val context: Context) : ViewModel() {

    private val _state = MutableStateFlow<ComparisonState>(ComparisonState.Idle)
    val state = _state.asStateFlow()

    val models = Model.entries

    fun prepare() {
        if (_state.value is ComparisonState.Idle) {
            val cached = models.filter { AnalysisHistoryStore.has(context, it.name) }.map { it.name }
            _state.value = ComparisonState.Choice(cachedModelNames = cached, canResume = cached.isNotEmpty())
        }
    }

    /** Run every prompt of every model from scratch. */
    fun runFresh() = launchRun(resume = false)

    /**
     * Continue interrupted runs across all models: each model keeps the prompts
     * that already produced a usable answer and only re-runs the errored, skipped
     * or never-run ones. Models with no cache are run fully.
     */
    fun resume() = launchRun(resume = true)

    private fun launchRun(resume: Boolean) {
        viewModelScope.launch {
            val prompts = Prompts.items(context)
            if (prompts.isEmpty()) {
                _state.value = ComparisonState.Error("Prompt datasets could not be loaded")
                return@launch
            }

            val allResults = mutableMapOf<String, List<PromptResult>>()

            // A single prompt can take minutes on a heavy model. Without this, the
            // screen locking or the task being swiped from Recents lets Android
            // deprioritize this process; under memory pressure lmkd then kills it
            // outright mid-run (observed with MedGemma). The foreground service
            // exempts the process from that for the whole multi-model run.
            BenchmarkKeepAliveService.start(context)
            try {
                models.forEachIndexed { modelIndex, model ->
                    _state.value = ComparisonState.RunningModel(
                        modelName = model.name,
                        modelIndex = modelIndex,
                        totalModels = models.size,
                        promptsDone = 0,
                        totalPrompts = prompts.size
                    )

                    try {
                        InferenceModel.model = model
                        val exists = withContext(Dispatchers.IO) { InferenceModel.modelExists(context) }
                        if (!exists) return@forEachIndexed

                        // In resume mode, figure out which cached answers to keep before
                        // (re)creating the engine. A fully-complete model needs no work.
                        val existing = if (resume) {
                            val cached = withContext(Dispatchers.IO) {
                                AnalysisHistoryStore.load(context, model.name)
                            }
                            if (cached.isNullOrEmpty()) emptyMap() else buildExistingMap(prompts, cached)
                        } else emptyMap()

                        if (resume && existing.size == prompts.size) {
                            // Nothing left to run for this model — reuse cached as-is.
                            val cached = existing.entries.sortedBy { it.key }.map { it.value }
                            allResults[model.name] = cached
                            _state.value = ComparisonState.RunningModel(
                                modelName = model.name,
                                modelIndex = modelIndex,
                                totalModels = models.size,
                                promptsDone = prompts.size,
                                totalPrompts = prompts.size
                            )
                            return@forEachIndexed
                        }

                        // Native model load has no internal timeout; a heavy model (Qwen3-4B)
                        // can hang or exhaust memory at load. Bound it so one stuck model
                        // becomes a skipped model instead of freezing the whole comparison.
                        val loadJob = async(Dispatchers.IO) {
                            InferenceModel.resetInstance(context)
                        }
                        val inferenceModel = withTimeoutOrNull(MODEL_LOAD_TIMEOUT_MS) { loadJob.await() }
                            ?: run {
                                loadJob.cancel()
                                android.util.Log.w(
                                    "ComparisonViewModel",
                                    "Model ${model.name} load timed out after ${MODEL_LOAD_TIMEOUT_MS / 1000}s — skipping"
                                )
                                return@forEachIndexed
                            }

                        val promptResults = runPrompts(model, modelIndex, inferenceModel, prompts, existing)

                        if (promptResults.isNotEmpty()) {
                            allResults[model.name] = promptResults
                            withContext(Dispatchers.IO) {
                                AnalysisHistoryStore.save(context, model.name, promptResults)
                            }
                        }

                    } catch (_: Throwable) {
                        // skip model
                    } finally {
                        withContext(Dispatchers.IO) {
                            InferenceModel.closeIfExists()
                            System.gc()
                        }
                        delay(1500)
                    }
                }

                if (allResults.isEmpty()) {
                    _state.value = ComparisonState.Error("No model could be executed")
                    return@launch
                }

                allResults.forEach { (name, res) -> PromptResultStore.results[name] = res }
                exportAndFinish(allResults)
            } finally {
                BenchmarkKeepAliveService.stop(context)
            }
        }
    }

    /**
     * Builds the set of cached results to keep (by prompt index). Cached answers
     * are matched to the current prompts by content rather than list position, so
     * they survive an edit to the bundled dataset. A result is kept only if its
     * output is usable. To preserve multi-turn context, if any member of a chain
     * needs a re-run the whole chain is dropped so it runs from pos 1.
     */
    private fun buildExistingMap(
        prompts: List<PromptItem>,
        cached: List<PromptResult>
    ): Map<Int, PromptResult> {
        val aligned = AnalysisHistoryStore.alignToPrompts(prompts, cached)
        val keep = HashMap<Int, PromptResult>()
        aligned.forEachIndexed { i, c ->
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
        modelIndex: Int,
        inferenceModel: InferenceModel,
        prompts: List<PromptItem>,
        existing: Map<Int, PromptResult>
    ): List<PromptResult> {
        val promptResults = mutableListOf<PromptResult>()
        val emptyBench = BenchmarkResult(modelName = model.name)
        val brokenChains = mutableSetOf<String>()
        var sessionBroken = false
        // Engine is recreated periodically and after MediaPipe failures to cap
        // native memory growth, which otherwise accumulates across prompts until
        // generation hangs mid-run. `active` always points at the current engine.
        var active = inferenceModel
        // Prompts that previously HARD-crashed the process (native SIGSEGV/OOM).
        // Re-running them crashes at the same point, so they are skipped outright.
        val crashed = withContext(Dispatchers.IO) {
            AnalysisHistoryStore.promoteCheckpointToCrashed(context, model.name)
            AnalysisHistoryStore.crashedKeys(context, model.name)
        }

        suspend fun reloadEngine(): Boolean = withContext(Dispatchers.IO) {
            runCatching {
                active = InferenceModel.resetInstance(context)
                System.gc()
                Thread.sleep(500)
            }.isSuccess
        }

        prompts.forEachIndexed { promptIndex, promptItem ->
            _state.value = ComparisonState.RunningModel(
                modelName = model.name,
                modelIndex = modelIndex,
                totalModels = models.size,
                promptsDone = promptIndex + 1,
                totalPrompts = prompts.size
            )

            // Resume mode: reuse the cached answer, no inference needed.
            existing[promptIndex]?.let {
                promptResults.add(it)
                return@forEachIndexed
            }

            if (sessionBroken) {
                promptResults.add(PromptResult(promptItem, "[SKIP]", emptyBench))
                return@forEachIndexed
            }

            // Prompt known to hard-crash the native runtime — skip permanently so
            // resume can get past it instead of crashing at the same point again.
            val promptKey = AnalysisHistoryStore.keyOf(promptItem)
            if (promptKey in crashed) {
                android.util.Log.w("ComparisonViewModel", "Skipping prompt ${promptIndex + 1} for ${model.name} — previously crashed natively")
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
                    AnalysisHistoryStore.writeCheckpoint(context, model.name, promptKey)
                }
                // Both runtimes are bounded by a timeout so a hung native call
                // becomes a recoverable [ERROR] instead of freezing the whole run.
                // Heavier models can override the default via Model.timeoutMs.
                val timeoutMs = model.timeoutMs
                    ?: if (model.runtime == Runtime.LITERT_LM) 600_000L else 300_000L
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
                android.util.Log.w("ComparisonViewModel", "Prompt ${promptIndex + 1} failed for ${model.name}: ${e.message}")
                if (chainId != null) brokenChains.add(chainId)
                promptResults.add(PromptResult(promptItem, "[ERROR]", emptyBench))
                if (model.runtime == Runtime.LITERT_LM) {
                    if (e is kotlinx.coroutines.TimeoutCancellationException ||
                        active.isConversationCloseInProgress()) {
                        sessionBroken = true
                        android.util.Log.w("ComparisonViewModel", "LiteRT session unrecoverable for ${model.name}")
                    } else {
                        withContext(Dispatchers.IO) { runCatching { active.resetSession() } }
                    }
                } else {
                    // MediaPipe: a cancelled/hung generation leaves the session in a
                    // "previous invocation still processing" state, so recreate the
                    // whole engine (also reclaims the native memory that caused it).
                    if (!reloadEngine()) {
                        sessionBroken = true
                        android.util.Log.w("ComparisonViewModel", "Engine reload failed for ${model.name} — skipping remaining prompts")
                    }
                }
            }

            // Her 5 promptta bir diske kaydet
            if ((promptIndex + 1) % 5 == 0 && promptResults.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    AnalysisHistoryStore.save(context, model.name, promptResults.toList())
                }
            }
            // Her 10 promptta bir GC
            if ((promptIndex + 1) % 10 == 0) {
                System.gc()
                delay(800)
            }
            // Periodically recreate the engine to cap native memory growth. Skip
            // when a chain spans this boundary so multi-turn context is preserved.
            if (!sessionBroken && (promptIndex + 1) % RELOAD_EVERY == 0 && promptIndex + 1 < prompts.size) {
                val nextIsChainContinuation = prompts.getOrNull(promptIndex + 1)?.let {
                    it.type == "chain" && (it.chainPos ?: 1) > 1
                } ?: false
                if (!nextIsChainContinuation) {
                    android.util.Log.d("ComparisonViewModel", "Periodic engine reload for ${model.name} after ${promptIndex + 1} prompts")
                    if (!reloadEngine()) {
                        sessionBroken = true
                        android.util.Log.w("ComparisonViewModel", "Periodic engine reload failed for ${model.name} — skipping remaining prompts")
                    }
                }
            }
        }
        return promptResults
    }

    fun useCached() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                models.mapNotNull { model ->
                    AnalysisHistoryStore.load(context, model.name)?.takeIf { it.isNotEmpty() }
                        ?.let { model.name to it }
                }.toMap()
            }
            if (loaded.isEmpty()) {
                _state.value = ComparisonState.Error("No previous analysis has been performed")
                return@launch
            }
            loaded.forEach { (name, res) -> PromptResultStore.results[name] = res }
            exportAndFinish(loaded)
        }
    }

    private suspend fun exportAndFinish(results: Map<String, List<PromptResult>>) {
        val exported = mutableListOf<String>()
        var totalPrompts = 0
        withContext(Dispatchers.IO) {
            results.forEach { (modelName, res) ->
                ResultExporter.export(context, modelName, res)
                exported.add(modelName)
                totalPrompts += res.size
            }
        }
        _state.value = ComparisonState.Done(exported, totalPrompts)
    }

    fun reset() { _state.value = ComparisonState.Idle }

    companion object {
        // Recreate the on-device engine every N prompts to bound native memory.
        private const val RELOAD_EVERY = 20

        // Upper bound for the (untimed) native model-load call so a stuck load becomes
        // a skipped model instead of an infinite freeze.
        private const val MODEL_LOAD_TIMEOUT_MS = 480_000L

        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return ComparisonViewModel(context.applicationContext) as T
            }
        }
    }
}
