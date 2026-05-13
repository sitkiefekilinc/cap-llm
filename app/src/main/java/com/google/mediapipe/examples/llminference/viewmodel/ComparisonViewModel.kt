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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

sealed class ComparisonState {
    object Idle : ComparisonState()
    data class RunningModel(
        val modelName: String,
        val modelIndex: Int,
        val totalModels: Int,
        val promptsDone: Int,
        val totalPrompts: Int
    ) : ComparisonState()
    object SendingToApi : ComparisonState()
    data class Done(val result: ClaudeAnalysisResult) : ComparisonState()
    data class Error(val message: String) : ComparisonState()
}

class ComparisonViewModel(private val context: Context) : ViewModel() {

    private val _state = MutableStateFlow<ComparisonState>(ComparisonState.Idle)
    val state = _state.asStateFlow()

    val models = Model.entries
    private val apiService = ClaudeApiService()

    fun startComparison() {
        viewModelScope.launch {
            if (_state.value !is ComparisonState.Idle) return@launch

            val allResults = mutableMapOf<String, List<PromptResult>>()

            models.forEachIndexed { modelIndex, model ->
                _state.value = ComparisonState.RunningModel(
                    modelName = model.name,
                    modelIndex = modelIndex,
                    totalModels = models.size,
                    promptsDone = 0,
                    totalPrompts = Prompts.items.size
                )

                val promptResults = mutableListOf<PromptResult>()
                try {
                    InferenceModel.model = model
                    val exists = withContext(Dispatchers.IO) { InferenceModel.modelExists(context) }
                    if (!exists) return@forEachIndexed

                    val inferenceModel = withContext(Dispatchers.IO) {
                        InferenceModel.resetInstance(context)
                    }

                    Prompts.items.forEachIndexed { promptIndex, promptItem ->
                        _state.value = ComparisonState.RunningModel(
                            modelName = model.name,
                            modelIndex = modelIndex,
                            totalModels = models.size,
                            promptsDone = promptIndex + 1,
                            totalPrompts = Prompts.items.size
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

                    if (promptResults.isNotEmpty()) allResults[model.name] = promptResults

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
                _state.value = ComparisonState.Error("Hiçbir model çalıştırılamadı")
                return@launch
            }

            _state.value = ComparisonState.SendingToApi

            val apiKey = ApiKeyManager.getApiKey(context)
            if (apiKey.isBlank()) {
                _state.value = ComparisonState.Error("API anahtarı eksik. Ayarlardan ekleyin.")
                return@launch
            }

            try {
                allResults.forEach { (name, res) -> PromptResultStore.results[name] = res }
                val result = apiService.analyze(apiKey, allResults)
                AnalysisResultStore.result = result
                _state.value = ComparisonState.Done(result)
            } catch (e: Exception) {
                _state.value = ComparisonState.Error("API hatası: ${e.localizedMessage ?: "Bilinmeyen hata"}")
            }
        }
    }

    fun reset() { _state.value = ComparisonState.Idle }

    companion object {
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                return ComparisonViewModel(context.applicationContext) as T
            }
        }
    }
}