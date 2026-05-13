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

sealed class AnalysisState {
    object Idle : AnalysisState()
    /** Initial gate: user picks between running prompts fresh or reusing the
     *  last persisted run for this model. */
    data class Choice(val hasCached: Boolean) : AnalysisState()
    data class RunningPrompts(val current: Int, val total: Int) : AnalysisState()
    object SendingToApi : AnalysisState()
    data class Done(val result: ClaudeAnalysisResult) : AnalysisState()
    data class Error(val message: String) : AnalysisState()
}

class AnalysisViewModel(private val context: Context) : ViewModel() {

    private val _state = MutableStateFlow<AnalysisState>(AnalysisState.Idle)
    val state = _state.asStateFlow()

    private val apiService = ClaudeApiService()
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
                _state.value = AnalysisState.Error("Prompt dataset'leri yüklenemedi")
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
                _state.value = AnalysisState.Error("Model yüklenemedi: ${e.localizedMessage ?: e::class.simpleName}")
                return@launch
            }

            if (promptResults.isEmpty()) {
                _state.value = AnalysisState.Error("Hiçbir prompt çalıştırılamadı")
                return@launch
            }

            PromptResultStore.results[model.name] = promptResults
            withContext(Dispatchers.IO) {
                AnalysisHistoryStore.save(context, model.name, promptResults)
            }

            sendToJudge(model.name, promptResults)
        }
    }

    fun useCached() {
        val model = currentModel ?: return
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                AnalysisHistoryStore.load(context, model.name)
            }
            if (cached.isNullOrEmpty()) {
                _state.value = AnalysisState.Error("Daha önce analiz işlemi gerçekleştirilmedi")
                return@launch
            }
            PromptResultStore.results[model.name] = cached
            sendToJudge(model.name, cached)
        }
    }

    private suspend fun sendToJudge(modelName: String, results: List<PromptResult>) {
        _state.value = AnalysisState.SendingToApi

        val apiKey = ApiKeyManager.getApiKey(context)
        if (apiKey.isBlank()) {
            _state.value = AnalysisState.Error("API anahtarı eksik. Ayarlardan ekleyin.")
            return
        }

        try {
            val result = apiService.analyze(apiKey, mapOf(modelName to results))
            AnalysisResultStore.result = result
            _state.value = AnalysisState.Done(result)
        } catch (e: Exception) {
            _state.value = AnalysisState.Error("API hatası: ${e.localizedMessage ?: "Bilinmeyen hata"}")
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
