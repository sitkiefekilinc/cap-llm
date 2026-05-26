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

sealed class ComparisonState {
    object Idle : ComparisonState()
    data class Choice(val cachedModelNames: List<String>) : ComparisonState()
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
                val emptyBench = BenchmarkResult(modelName = model.name)
                try {
                    InferenceModel.model = model
                    val exists = withContext(Dispatchers.IO) { InferenceModel.modelExists(context) }
                    if (!exists) return@forEachIndexed

                    val inferenceModel = withContext(Dispatchers.IO) {
                        InferenceModel.resetInstance(context)
                    }
                    val brokenChains = mutableSetOf<String>()
                    var sessionBroken = false

                    prompts.forEachIndexed { promptIndex, promptItem ->
                        _state.value = ComparisonState.RunningModel(
                            modelName = model.name,
                            modelIndex = modelIndex,
                            totalModels = models.size,
                            promptsDone = promptIndex + 1,
                            totalPrompts = prompts.size
                        )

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
                            android.util.Log.w("ComparisonViewModel", "Prompt ${promptIndex+1} failed for ${model.name}: ${e.message}")
                            if (chainId != null) brokenChains.add(chainId)
                            promptResults.add(PromptResult(promptItem, "[ERROR]", emptyBench))
                            if (model.runtime == Runtime.LITERT_LM) {
                                if (e is kotlinx.coroutines.TimeoutCancellationException ||
                                    inferenceModel.isConversationCloseInProgress()) {
                                    sessionBroken = true
                                    android.util.Log.w("ComparisonViewModel", "LiteRT session unrecoverable for ${model.name}")
                                } else {
                                    withContext(Dispatchers.IO) { runCatching { inferenceModel.resetSession() } }
                                }
                            } else {
                                withContext(Dispatchers.IO) { runCatching { inferenceModel.resetSession() } }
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
                    }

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
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return ComparisonViewModel(context.applicationContext) as T
            }
        }
    }
}
