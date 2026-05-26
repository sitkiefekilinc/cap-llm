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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

sealed class AnalysisState {
    object Idle : AnalysisState()
    data class Choice(val hasCached: Boolean) : AnalysisState()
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
            val emptyBench = BenchmarkResult(modelName = model.name)

            try {
                InferenceModel.model = model
                val inferenceModel = withContext(Dispatchers.IO) {
                    InferenceModel.getInstance(context)
                }
                val brokenChains = mutableSetOf<String>()
                // True after a timeout: session may be unrecoverable (LiteRT) or the
                // model is too slow for this hardware. Skip all remaining prompts.
                var sessionBroken = false

                prompts.forEachIndexed { index, promptItem ->
                    _state.value = AnalysisState.RunningPrompts(index + 1, prompts.size)

                    if (sessionBroken) {
                        promptResults.add(PromptResult(promptItem, "[SKIP]", emptyBench))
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
                                inferenceModel.resetSession()
                                Thread.sleep(300)
                            }
                        }
                        // LiteRT: use timeout (session unrecoverable after cancel).
                        // MediaPipe: no timeout — wait for onDone naturally (bounded by
                        // setMaxTokens). Cancelling a MediaPipe generation leaves the session
                        // in "previous invocation still processing" state for all later prompts.
                        val (output, benchmark) = if (model.runtime == Runtime.LITERT_LM) {
                            withTimeout(600_000L) {
                                withContext(Dispatchers.IO) {
                                    inferenceModel.generateResponseWithAnswerSuspend(promptItem.prompt, context)
                                }
                            }
                        } else {
                            withContext(Dispatchers.IO) {
                                inferenceModel.generateResponseWithAnswerSuspend(promptItem.prompt, context)
                            }
                        }
                        val trimmed = if (output.length > 1500) output.take(1500) + "…" else output
                        promptResults.add(PromptResult(promptItem, trimmed, benchmark))
                        if (model.runtime == Runtime.LITERT_LM) delay(500)
                    } catch (e: Throwable) {
                        android.util.Log.w("AnalysisViewModel", "Prompt ${index+1} failed: ${e.message}")
                        if (chainId != null) brokenChains.add(chainId)
                        promptResults.add(PromptResult(promptItem, "[ERROR]", emptyBench))
                        if (model.runtime == Runtime.LITERT_LM) {
                            // LiteRT: after timeout the conversation.close() blocks indefinitely,
                            // so session can never be recovered. Fail-fast and export what we have.
                            if (e is kotlinx.coroutines.TimeoutCancellationException ||
                                inferenceModel.isConversationCloseInProgress()) {
                                sessionBroken = true
                                android.util.Log.w("AnalysisViewModel", "LiteRT session unrecoverable — skipping remaining prompts")
                            } else {
                                withContext(Dispatchers.IO) { runCatching { inferenceModel.resetSession() } }
                            }
                        } else {
                            // MediaPipe: recoverable — reset session and continue next prompt
                            withContext(Dispatchers.IO) { runCatching { inferenceModel.resetSession() } }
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
                }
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
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return AnalysisViewModel(context.applicationContext) as T
            }
        }
    }
}
