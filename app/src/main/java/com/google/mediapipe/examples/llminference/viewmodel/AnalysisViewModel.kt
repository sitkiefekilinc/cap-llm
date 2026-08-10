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

/**
 * Which benchmark set the analysis screen should open on, set by the caller
 * before navigating (same pattern as [EvaluationQueue]).
 *
 * `null` means the whole 100-prompt suite. A set id (see [BenchmarkSet]) means
 * only that set's 20 prompts are run, and the answers already saved for the
 * other four sets are carried through untouched.
 */
object AnalysisTarget {
    var dataset: String? = null
}

/** How much of one benchmark set this model has usable answers for. */
data class SetProgress(
    val id: String,
    val label: String,
    val shortLabel: String,
    val done: Int,
    val total: Int
) {
    val isComplete: Boolean get() = total > 0 && done == total
}

sealed class AnalysisState {
    object Idle : AnalysisState()
    data class Choice(
        val hasCached: Boolean,
        val resumableCount: Int,
        /** Selected benchmark set, or null for the whole suite. */
        val target: String?,
        val sets: List<SetProgress>
    ) : AnalysisState()
    data class RunningPrompts(
        val current: Int,
        val total: Int,
        /** "All benchmark sets" or the name of the single set being run. */
        val scopeLabel: String
    ) : AnalysisState()
    data class Done(
        val modelName: String,
        val promptCount: Int,
        val answeredCount: Int,
        val scopeLabel: String,
        val exportPath: String
    ) : AnalysisState()
    data class Error(val message: String) : AnalysisState()
}

class AnalysisViewModel(private val context: Context) : ViewModel() {

    private val _state = MutableStateFlow<AnalysisState>(AnalysisState.Idle)
    val state = _state.asStateFlow()

    private var currentModel: Model? = null

    /** Benchmark set to run, or null for the whole suite. */
    private var target: String? = null

    fun prepare(model: Model) {
        currentModel = model
        if (_state.value is AnalysisState.Idle) {
            target = AnalysisTarget.dataset
            _state.value = computeChoice(model)
        }
    }

    /** Switches which benchmark set the run buttons apply to. */
    fun selectTarget(dataset: String?) {
        val model = currentModel ?: return
        target = dataset
        AnalysisTarget.dataset = dataset
        if (_state.value is AnalysisState.Choice) _state.value = computeChoice(model)
    }

    /**
     * Re-reads the cached file and recomputes what still needs a run, both for
     * the current target and per benchmark set (for the set picker).
     */
    private fun computeChoice(model: Model): AnalysisState.Choice {
        val prompts = Prompts.items(context)
        val cached = AnalysisHistoryStore.load(context, model.name)
        val slots = AnalysisHistoryStore.alignToPrompts(prompts, cached)

        val sets = BenchmarkSet.entries.map { set ->
            val idx = prompts.indices.filter { prompts[it].dataset == set.id }
            SetProgress(
                id = set.id,
                label = set.label,
                shortLabel = set.shortLabel,
                done = idx.count { hasUsableAnswer(slots[it]) },
                total = idx.size
            )
        }.filter { it.total > 0 }

        val inScope = prompts.indices.filter { target == null || prompts[it].dataset == target }
        return AnalysisState.Choice(
            hasCached = !cached.isNullOrEmpty(),
            resumableCount = inScope.count { !hasUsableAnswer(slots[it]) },
            target = target,
            sets = sets
        )
    }

    private fun hasUsableAnswer(r: PromptResult?): Boolean =
        r != null && !AnalysisHistoryStore.isIncompleteOutput(r.output)

    /** Run every prompt in scope from scratch, discarding its cached answer. */
    fun runFresh() = launchRun(reuseUsableAnswers = false, freshEngine = false)

    /**
     * Continue an interrupted run: keep prompts that already produced a usable
     * answer and re-run only the ones that errored, were skipped, or never ran.
     * The engine is recreated from scratch so a session broken by the previous
     * (hardware) failure does not carry over.
     */
    fun resume() = launchRun(reuseUsableAnswers = true, freshEngine = true)

    private fun scopeLabel(): String =
        target?.let { BenchmarkSet.labelOf(it) } ?: "All benchmark sets"

    private fun launchRun(reuseUsableAnswers: Boolean, freshEngine: Boolean) {
        val model = currentModel ?: return
        val scope = target
        viewModelScope.launch {
            val prompts = Prompts.items(context)
            if (prompts.isEmpty()) {
                _state.value = AnalysisState.Error("Prompt datasets could not be loaded")
                return@launch
            }

            // Start from whatever is on disk, matched to the current prompts by
            // content — so answers survive a dataset edit, and prompts outside
            // the selected set keep their existing answers.
            val cached = withContext(Dispatchers.IO) {
                AnalysisHistoryStore.load(context, model.name)
            }
            val slots = AnalysisHistoryStore.alignToPrompts(prompts, cached).toMutableList()
            val runIndices = resolveRunIndices(prompts, slots, scope, reuseUsableAnswers)

            if (runIndices.isEmpty()) {
                // Nothing left to generate — just persist and export what we have.
                finishRun(model, prompts, slots)
                return@launch
            }

            _state.value = AnalysisState.RunningPrompts(0, runIndices.size, scopeLabel())

            // A single prompt can take minutes on a heavy model. Without this, the
            // screen locking or the task being swiped from Recents lets Android
            // deprioritize this process; under memory pressure lmkd then kills it
            // outright mid-run (observed with MedGemma). The foreground service
            // exempts the process from that for the run's duration.
            BenchmarkKeepAliveService.start(context)
            try {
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
                    runPrompts(model, inferenceModel, prompts, slots, runIndices)
                } catch (e: Throwable) {
                    _state.value = AnalysisState.Error("Model could not be loaded: ${e.localizedMessage ?: e::class.simpleName}")
                    return@launch
                }

                finishRun(model, prompts, slots)
            } finally {
                BenchmarkKeepAliveService.stop(context)
            }
        }
    }

    /**
     * Picks the prompt indices that actually need inference.
     *
     * Only prompts of the selected set are eligible. Within that, [runFresh]
     * takes everything and [resume] takes only the ones without a usable answer.
     * To preserve multi-turn context, if any member of a chain is selected the
     * whole chain is selected too, so it runs again from pos 1.
     */
    private fun resolveRunIndices(
        prompts: List<PromptItem>,
        slots: List<PromptResult?>,
        scope: String?,
        reuseUsableAnswers: Boolean
    ): List<Int> {
        val selected = prompts.indices.filter { i ->
            val inScope = scope == null || prompts[i].dataset == scope
            inScope && (!reuseUsableAnswers || !hasUsableAnswer(slots[i]))
        }.toMutableSet()

        val chains = selected.mapNotNull { prompts[it].chainId }.toSet()
        if (chains.isNotEmpty()) {
            prompts.forEachIndexed { i, p ->
                if (p.chainId != null && p.chainId in chains) selected.add(i)
            }
        }
        return selected.sorted()
    }

    /**
     * Core per-prompt loop. Writes generated answers straight into [slots];
     * indices outside [runIndices] keep whatever they already held.
     */
    private suspend fun runPrompts(
        model: Model,
        inferenceModel: InferenceModel,
        prompts: List<PromptItem>,
        slots: MutableList<PromptResult?>,
        runIndices: List<Int>
    ) {
        val emptyBench = BenchmarkResult(modelName = model.name)
        val brokenChains = mutableSetOf<String>()
        // True after a timeout: session may be unrecoverable (LiteRT) or the
        // model is too slow for this hardware. Skip all remaining prompts.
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

        suspend fun persist() = withContext(Dispatchers.IO) {
            AnalysisHistoryStore.save(context, model.name, materialize(prompts, slots, emptyBench))
        }

        runIndices.forEachIndexed { step, index ->
            val promptItem = prompts[index]
            _state.value = AnalysisState.RunningPrompts(step + 1, runIndices.size, scopeLabel())

            if (sessionBroken) {
                slots[index] = PromptResult(promptItem, "[SKIP]", emptyBench)
                return@forEachIndexed
            }

            // Prompt known to hard-crash the native runtime — skip permanently so
            // resume can get past it instead of crashing at the same point again.
            val key = AnalysisHistoryStore.keyOf(promptItem)
            if (key in crashed) {
                android.util.Log.w("AnalysisViewModel", "Skipping prompt ${index + 1} — previously crashed natively")
                slots[index] = PromptResult(promptItem, "[CRASH]", emptyBench)
                return@forEachIndexed
            }

            val chainId = promptItem.chainId
            if (chainId != null && brokenChains.contains(chainId)) {
                slots[index] = PromptResult(promptItem, "[SKIP]", emptyBench)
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
                // survives and the next launch promotes the prompt to [CRASH].
                persist()
                withContext(Dispatchers.IO) {
                    AnalysisHistoryStore.writeCheckpoint(context, model.name, key)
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
                slots[index] = PromptResult(promptItem, trimmed, benchmark)
                if (model.runtime == Runtime.LITERT_LM) delay(500)
            } catch (e: Throwable) {
                // Catchable failure (timeout/exception) — not a hard crash, so the
                // checkpoint must be cleared or it would be misread as a crash.
                withContext(Dispatchers.IO) { AnalysisHistoryStore.clearCheckpoint(context, model.name) }
                android.util.Log.w("AnalysisViewModel", "Prompt ${index + 1} failed: ${e.message}")
                if (chainId != null) brokenChains.add(chainId)
                slots[index] = PromptResult(promptItem, "[ERROR]", emptyBench)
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
            if ((step + 1) % 5 == 0) persist()
            // Her 10 promptta bir GC
            if ((step + 1) % 10 == 0) {
                System.gc()
                delay(800)
            }
            // Periodically recreate the engine to cap native memory growth. Skip
            // when a chain spans this boundary so multi-turn context is preserved.
            if (!sessionBroken && (step + 1) % RELOAD_EVERY == 0 && step + 1 < runIndices.size) {
                val nextIsChainContinuation = runIndices.getOrNull(step + 1)
                    ?.let { prompts[it] }
                    ?.let { it.type == "chain" && (it.chainPos ?: 1) > 1 }
                    ?: false
                if (!nextIsChainContinuation) {
                    android.util.Log.d("AnalysisViewModel", "Periodic engine reload after ${step + 1} prompts")
                    if (!reloadEngine()) {
                        sessionBroken = true
                        android.util.Log.w("AnalysisViewModel", "Periodic engine reload failed — skipping remaining prompts")
                    }
                }
            }
        }
    }

    /**
     * Turns the sparse slot list into the full-length result list that gets
     * saved and exported. Prompts that have never been run become `[PENDING]`,
     * which [AnalysisHistoryStore.isIncompleteOutput] treats as resumable — so a
     * suite built up one set at a time stays consistent with the resume flow.
     */
    private fun materialize(
        prompts: List<PromptItem>,
        slots: List<PromptResult?>,
        emptyBench: BenchmarkResult
    ): List<PromptResult> = prompts.mapIndexed { i, p ->
        slots.getOrNull(i) ?: PromptResult(p, "[PENDING]", emptyBench)
    }

    private suspend fun finishRun(
        model: Model,
        prompts: List<PromptItem>,
        slots: List<PromptResult?>
    ) {
        val results = materialize(prompts, slots, BenchmarkResult(modelName = model.name))
        PromptResultStore.results[model.name] = results
        withContext(Dispatchers.IO) {
            AnalysisHistoryStore.save(context, model.name, results)
        }
        exportAndFinish(model.name, results)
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
        _state.value = AnalysisState.Done(
            modelName = modelName,
            promptCount = results.size,
            answeredCount = results.count { hasUsableAnswer(it) },
            scopeLabel = scopeLabel(),
            exportPath = exportPath
        )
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
