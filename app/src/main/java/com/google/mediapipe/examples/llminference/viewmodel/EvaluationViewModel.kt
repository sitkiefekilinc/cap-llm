package com.google.mediapipe.examples.llminference.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.mediapipe.examples.llminference.data.ApiKeyManager
import com.google.mediapipe.examples.llminference.data.EvaluationResult
import com.google.mediapipe.examples.llminference.network.JudgeApiService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Shared queue set by the caller screen before navigating to EvaluationScreen.
object EvaluationQueue {
    var items: List<Pair<String, String>> = emptyList()   // (question, answer)
    var sourceModelName: String = ""
}

class EvaluationViewModel(
    private val context: Context,
    val sourceModelName: String,
    val items: List<Pair<String, String>>
) : ViewModel() {

    private val _results = MutableStateFlow<List<EvaluationResult>>(emptyList())
    val results = _results.asStateFlow()

    private val _isEvaluating = MutableStateFlow(false)
    val isEvaluating = _isEvaluating.asStateFlow()

    private val _currentProgress = MutableStateFlow(0f)
    val currentProgress = _currentProgress.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val judgeApi = JudgeApiService()

    fun startEvaluation() {
        if (items.isEmpty() || _isEvaluating.value) return

        viewModelScope.launch {
            _isEvaluating.value = true
            _error.value = null
            _results.value = emptyList()

            val apiKey = ApiKeyManager.getApiKey(context)
            if (apiKey.isBlank()) {
                _error.value = "Gemini API anahtarı eksik. Ayarlardan ekleyin."
                _isEvaluating.value = false
                return@launch
            }

            try {
                items.forEachIndexed { index, (prompt, answer) ->
                    _currentProgress.value = index.toFloat() / items.size
                    val result = judgeApi.evaluate(apiKey, prompt, answer, index)
                    _results.update { it + result }
                }
                _currentProgress.value = 1f
            } catch (e: Exception) {
                _error.value = "Değerlendirme hatası: ${e.message}"
            } finally {
                _isEvaluating.value = false
            }
        }
    }

    companion object {
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return EvaluationViewModel(
                    context.applicationContext,
                    EvaluationQueue.sourceModelName,
                    EvaluationQueue.items
                ) as T
            }
        }
    }
}
