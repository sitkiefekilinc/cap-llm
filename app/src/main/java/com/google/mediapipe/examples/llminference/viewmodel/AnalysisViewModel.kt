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
import com.google.mediapipe.examples.llminference.network.ClaudeApiService
import com.google.mediapipe.examples.llminference.network.CodeJudgeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

sealed class AnalysisState {
    object Idle : AnalysisState()
    /** Initial gate: user picks between running prompts fresh or reusing the
     *  last persisted run for this model. */
    data class Choice(val hasCached: Boolean) : AnalysisState()
    data class RunningPrompts(val current: Int, val total: Int) : AnalysisState()
    data class JudgingCode(val current: Int, val total: Int) : AnalysisState()
    data class SendingToApi(val stage: String = "") : AnalysisState()
    data class Done(val result: ClaudeAnalysisResult) : AnalysisState()
    data class Error(val message: String) : AnalysisState()
}

class AnalysisViewModel(private val context: Context) : ViewModel() {

    private val _state = MutableStateFlow<AnalysisState>(AnalysisState.Idle)
    val state = _state.asStateFlow()

    private val apiService = ClaudeApiService()
    private val codeJudge = CodeJudgeService()
    private var currentModel: Model? = null

    /** Called once by the screen on entry. Switches to the Choice state for the
     *  given model so the user can pick fresh vs cached. */
    fun prepare(model: Model) {
        currentModel = model
        if (_state.value is AnalysisState.Idle) {
            _state.value = AnalysisState.Choice(AnalysisHistoryStore.has(context, model.name))
        }
    }

    fun runFresh() {
        val model = currentModel ?: return
        viewModelScope.launch {
            val prompts = Prompts.items(context)
            if (prompts.isEmpty()) {
                _state.value = AnalysisState.Error("Prompt datasets could not be loaded")
                return@launch
            }
            _state.value = AnalysisState.RunningPrompts(0, prompts.size)
            val promptResults = mutableListOf<PromptResult>()

            try {
                InferenceModel.model = model
                val inferenceModel = InferenceModel.getInstance(context)

                prompts.forEachIndexed { index, promptItem ->
                    _state.value = AnalysisState.RunningPrompts(index + 1, prompts.size)
                    try {
                        val needsReset = promptItem.type == "standalone" || promptItem.chainPos == 1
                        if (needsReset) {
                            withContext(Dispatchers.IO) { inferenceModel.resetSession() }
                        }
                        val (output, benchmark) = withTimeout(120_000L) {
                            inferenceModel.generateResponseWithAnswerSuspend(promptItem.prompt, context)
                        }
                        promptResults.add(PromptResult(promptItem, output, benchmark))
                        if (model.runtime == Runtime.LITERT_LM) delay(500)
                    } catch (_: Throwable) { /* skip failed prompt, continue */ }
                }
            } catch (e: Throwable) {
                _state.value = AnalysisState.Error("Model could not be loaded: ${e.localizedMessage ?: e::class.simpleName}")
                return@launch
            }

            if (promptResults.isEmpty()) {
                _state.value = AnalysisState.Error("No prompts could be executed")
                return@launch
            }

            val apiKey = ApiKeyManager.getApiKey(context)
            val judged = if (apiKey.isBlank()) promptResults
                         else judgeHumanEval(promptResults, apiKey)

            PromptResultStore.results[model.name] = judged
            withContext(Dispatchers.IO) {
                AnalysisHistoryStore.save(context, model.name, judged)
            }

            sendToJudge(model.name, judged)
        }
    }

    /**
     * Runs [CodeJudgeService] on every `human_eval` answer and attaches the
     * boolean verdict to a new PromptResult list. Other entries pass through
     * untouched.
     */
    private suspend fun judgeHumanEval(
        results: List<PromptResult>,
        apiKey: String
    ): List<PromptResult> {
        val codeResults = results.withIndex().filter { it.value.promptItem.dataset == "human_eval" }
        if (codeResults.isEmpty()) return results
        val verdicts = mutableMapOf<Int, Boolean>()
        codeResults.forEachIndexed { i, indexed ->
            _state.value = AnalysisState.JudgingCode(i + 1, codeResults.size)
            val correct = withContext(Dispatchers.IO) {
                codeJudge.judgeCode(apiKey, indexed.value.promptItem.prompt, indexed.value.output)
            }
            verdicts[indexed.index] = correct
        }
        return results.mapIndexed { idx, r ->
            if (verdicts.containsKey(idx)) r.copy(codeCorrect = verdicts[idx]) else r
        }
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
            sendToJudge(model.name, cached)
        }
    }

    private suspend fun sendToJudge(modelName: String, results: List<PromptResult>) {
        _state.value = AnalysisState.SendingToApi("Preparing…")

        val apiKey = ApiKeyManager.getApiKey(context)
        if (apiKey.isBlank()) {
            _state.value = AnalysisState.Error("Gemini API key missing. Add it from Settings.")
            return
        }

        try {
            val result = apiService.analyzeBenchmark(
                apiKey = apiKey,
                modelResults = mapOf(modelName to results),
                progress = { stage -> _state.value = AnalysisState.SendingToApi(stage) }
            )
            AnalysisResultStore.result = result
            _state.value = AnalysisState.Done(result)
        } catch (e: Exception) {
            _state.value = AnalysisState.Error("API error: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun reset() { _state.value = AnalysisState.Idle }

    companion object {
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return AnalysisViewModel(context.applicationContext) as T
            }
        }
    }
}
