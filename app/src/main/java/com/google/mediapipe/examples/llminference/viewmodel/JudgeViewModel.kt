package com.google.mediapipe.examples.llminference.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.mediapipe.examples.llminference.data.*
import com.google.mediapipe.examples.llminference.logic.Model
import com.google.mediapipe.examples.llminference.network.ClaudeApiService
import com.google.mediapipe.examples.llminference.network.CodeJudgeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Which model's saved results the judge screen should score, set by the caller
 * before navigating. `null` means "every model that has saved results", which
 * additionally unlocks the cross-model comparison charts on the result screen.
 */
object JudgeTarget {
    var modelName: String? = null
}

sealed class JudgeState {
    object Loading : JudgeState()
    data class Ready(
        val title: String,
        val models: List<ModelSummary>,
        val hasApiKey: Boolean,
        /** human_eval answers still missing a code verdict; judged before scoring. */
        val pendingCodeJudgments: Int
    ) : JudgeState()
    data class Running(val stage: String) : JudgeState()
    object Done : JudgeState()
    data class Error(val message: String) : JudgeState()
}

data class ModelSummary(val name: String, val answered: Int, val total: Int)

/**
 * Scores results that were already generated on-device.
 *
 * This is the "don't run the prompts again" path: it reads the per-model history
 * written by [AnalysisHistoryStore] (the same data that gets exported to
 * Downloads), sends it to the Gemini judge via [ClaudeApiService], and hands the
 * verdict to `AnalysisResultScreen`. No on-device inference happens here, so a
 * re-score costs a handful of HTTP calls instead of hours of generation.
 */
class JudgeViewModel(private val context: Context) : ViewModel() {

    private val _state = MutableStateFlow<JudgeState>(JudgeState.Loading)
    val state = _state.asStateFlow()

    private var targetModel: String? = null
    private var loaded: Map<String, List<PromptResult>> = emptyMap()

    fun prepare(modelName: String?) {
        if (_state.value !is JudgeState.Loading) return
        targetModel = modelName
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) { loadResults(modelName) }
            if (results.isEmpty()) {
                _state.value = JudgeState.Error(
                    "No saved results found. Run the benchmark for this model first."
                )
                return@launch
            }
            loaded = results
            _state.value = readyState()
        }
    }

    private fun readyState(): JudgeState.Ready = JudgeState.Ready(
        title = targetModel?.replace("_", " ") ?: "All models with saved results",
        models = loaded.map { (name, res) ->
            ModelSummary(name, res.count { isUsable(it) }, res.size)
        },
        hasApiKey = ApiKeyManager.hasApiKey(context),
        pendingCodeJudgments = loaded.values.sumOf { res -> res.count { needsCodeJudgment(it) } }
    )

    /** Re-checks the API key after the user comes back from the key screen. */
    fun refreshApiKeyState() {
        val s = _state.value
        if (s is JudgeState.Ready) _state.value = s.copy(hasApiKey = ApiKeyManager.hasApiKey(context))
    }

    private fun loadResults(modelName: String?): Map<String, List<PromptResult>> {
        val names = if (modelName != null) listOf(modelName) else Model.entries.map { it.name }
        return names.mapNotNull { name ->
            val res = PromptResultStore.results[name]?.takeIf { it.isNotEmpty() }
                ?: AnalysisHistoryStore.load(context, name)?.takeIf { it.isNotEmpty() }
            // A model whose every answer is a placeholder has nothing to score.
            res?.takeIf { list -> list.any { isUsable(it) } }?.let { name to it }
        }.toMap()
    }

    private fun isUsable(r: PromptResult) = !AnalysisHistoryStore.isIncompleteOutput(r.output) &&
        r.output.trim() != "[CRASH]"

    private fun needsCodeJudgment(r: PromptResult) =
        r.promptItem.dataset == BenchmarkSet.HUMAN_EVAL.id && r.codeCorrect == null && isUsable(r)

    fun run() {
        if (loaded.isEmpty() || _state.value is JudgeState.Running) return
        val apiKey = ApiKeyManager.getApiKey(context)
        if (apiKey.isBlank()) {
            _state.value = JudgeState.Error("Gemini API key is missing. Add it from the API Key screen.")
            return
        }

        viewModelScope.launch {
            _state.value = JudgeState.Running("Preparing saved results…")
            try {
                // HumanEval answers need a per-prompt semantic verdict before the
                // dataset call, otherwise accuracy falls back to a literal string
                // match against one canonical solution. Verdicts are written back
                // to disk so a later re-score never pays for them twice.
                val judged = judgeOutstandingCode(apiKey)

                val result = ClaudeApiService().analyzeBenchmark(apiKey, judged) { stage ->
                    _state.value = JudgeState.Running(stage)
                }

                AnalysisResultStore.result = result
                judged.forEach { (name, res) -> PromptResultStore.results[name] = res }
                _state.value = JudgeState.Done
            } catch (e: Exception) {
                _state.value = JudgeState.Error(e.localizedMessage ?: "Analysis failed")
            }
        }
    }

    private suspend fun judgeOutstandingCode(apiKey: String): Map<String, List<PromptResult>> {
        val outstanding = loaded.values.sumOf { res -> res.count { needsCodeJudgment(it) } }
        if (outstanding == 0) return loaded

        val codeJudge = CodeJudgeService()
        var done = 0
        val updated = loaded.mapValues { (modelName, results) ->
            var changed = false
            val next = results.map { r ->
                if (!needsCodeJudgment(r)) return@map r
                _state.value = JudgeState.Running("Verifying code answers… ${++done}/$outstanding")
                val correct = codeJudge.judgeCode(apiKey, r.promptItem.prompt, r.output)
                changed = true
                r.copy(codeCorrect = correct)
            }
            if (changed) {
                withContext(Dispatchers.IO) {
                    AnalysisHistoryStore.save(context, modelName, next)
                }
            }
            next
        }
        loaded = updated
        return updated
    }

    fun reset() {
        _state.value = JudgeState.Loading
        loaded = emptyMap()
    }

    companion object {
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return JudgeViewModel(context.applicationContext) as T
            }
        }
    }
}
