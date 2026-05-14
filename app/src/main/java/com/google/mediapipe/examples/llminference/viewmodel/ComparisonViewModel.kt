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

sealed class ComparisonState {
    object Idle : ComparisonState()
    /** Initial gate: user picks fresh full run vs reusing whatever per-model
     *  results are already cached. [cachedModelNames] lists which models have
     *  data persisted from a previous run. */
    data class Choice(val cachedModelNames: List<String>) : ComparisonState()
    data class RunningModel(
        val modelName: String,
        val modelIndex: Int,
        val totalModels: Int,
        val promptsDone: Int,
        val totalPrompts: Int
    ) : ComparisonState()
    data class JudgingCode(
        val modelName: String,
        val current: Int,
        val total: Int
    ) : ComparisonState()
    data class SendingToApi(val stage: String = "") : ComparisonState()
    data class Done(val result: ClaudeAnalysisResult) : ComparisonState()
    data class Error(val message: String) : ComparisonState()
}

class ComparisonViewModel(private val context: Context) : ViewModel() {

    private val _state = MutableStateFlow<ComparisonState>(ComparisonState.Idle)
    val state = _state.asStateFlow()

    val models = Model.entries
    private val apiService = ClaudeApiService()
    private val codeJudge = CodeJudgeService()

    /** Called once by the screen on entry. Switches to the Choice state. */
    fun prepare() {
        if (_state.value is ComparisonState.Idle) {
            val cached = models.filter { AnalysisHistoryStore.has(context, it.name) }
                .map { it.name }
            _state.value = ComparisonState.Choice(cached)
        }
    }

    fun runFresh() {
        viewModelScope.launch {
            val prompts = Prompts.items(context)
            if (prompts.isEmpty()) {
                _state.value = ComparisonState.Error("Prompt datasets could not be loaded")
                return@launch
            }

            val allResults = mutableMapOf<String, List<PromptResult>>()

            models.forEachIndexed { modelIndex, model ->
                _state.value = ComparisonState.RunningModel(
                    modelName = model.name,
                    modelIndex = modelIndex,
                    totalModels = models.size,
                    promptsDone = 0,
                    totalPrompts = prompts.size
                )

                val promptResults = mutableListOf<PromptResult>()
                try {
                    InferenceModel.model = model
                    val exists = withContext(Dispatchers.IO) { InferenceModel.modelExists(context) }
                    if (!exists) return@forEachIndexed

                    val inferenceModel = withContext(Dispatchers.IO) {
                        InferenceModel.resetInstance(context)
                    }

                    prompts.forEachIndexed { promptIndex, promptItem ->
                        _state.value = ComparisonState.RunningModel(
                            modelName = model.name,
                            modelIndex = modelIndex,
                            totalModels = models.size,
                            promptsDone = promptIndex + 1,
                            totalPrompts = prompts.size
                        )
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
                        } catch (_: Throwable) { /* skip failed prompt */ }
                    }

                    if (promptResults.isNotEmpty()) {
                        allResults[model.name] = promptResults
                        // human_eval answers are judged later, after all models
                        // finish, so we batch all judging calls together.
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

            val apiKey = ApiKeyManager.getApiKey(context)
            val judgedAll = if (apiKey.isBlank()) allResults
                            else judgeAllHumanEval(allResults, apiKey)

            judgedAll.forEach { (name, res) ->
                PromptResultStore.results[name] = res
                withContext(Dispatchers.IO) { AnalysisHistoryStore.save(context, name, res) }
            }
            sendToJudge(judgedAll)
        }
    }

    private suspend fun judgeAllHumanEval(
        allResults: Map<String, List<PromptResult>>,
        apiKey: String
    ): Map<String, List<PromptResult>> {
        return allResults.mapValues { (modelName, results) ->
            val codeIdxs = results.withIndex()
                .filter { it.value.promptItem.dataset == "human_eval" }
            if (codeIdxs.isEmpty()) return@mapValues results
            val verdicts = mutableMapOf<Int, Boolean>()
            codeIdxs.forEachIndexed { i, indexed ->
                _state.value = ComparisonState.JudgingCode(
                    modelName = modelName,
                    current = i + 1,
                    total = codeIdxs.size
                )
                val correct = withContext(Dispatchers.IO) {
                    codeJudge.judgeCode(
                        apiKey,
                        indexed.value.promptItem.prompt,
                        indexed.value.output
                    )
                }
                verdicts[indexed.index] = correct
            }
            results.mapIndexed { idx, r ->
                if (verdicts.containsKey(idx)) r.copy(codeCorrect = verdicts[idx]) else r
            }
        }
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
            sendToJudge(loaded)
        }
    }

    private suspend fun sendToJudge(results: Map<String, List<PromptResult>>) {
        _state.value = ComparisonState.SendingToApi("Preparing…")
        val apiKey = ApiKeyManager.getApiKey(context)
        if (apiKey.isBlank()) {
            _state.value = ComparisonState.Error("Gemini API key missing. Add it from Settings.")
            return
        }
        try {
            val result = apiService.analyzeBenchmark(
                apiKey = apiKey,
                modelResults = results,
                progress = { stage -> _state.value = ComparisonState.SendingToApi(stage) }
            )
            AnalysisResultStore.result = result
            _state.value = ComparisonState.Done(result)
        } catch (e: Exception) {
            _state.value = ComparisonState.Error("API error: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun reset() { _state.value = ComparisonState.Idle }

    companion object {
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return ComparisonViewModel(context.applicationContext) as T
            }
        }
    }
}
