package com.google.mediapipe.examples.llminference.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.mediapipe.examples.llminference.data.EvaluationResult
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.logic.JudgeModel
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

    fun startEvaluation() {
        if (items.isEmpty() || _isEvaluating.value) return

        viewModelScope.launch {
            _isEvaluating.value = true
            _error.value = null
            _results.value = emptyList()

            if (!JudgeModel.modelExists(context)) {
                _error.value = "Yargıç model bulunamadı.\nLütfen model seçim ekranından Gemma3-1B-IT modelini indirin."
                _isEvaluating.value = false
                return@launch
            }

            // Free RAM: close the currently loaded inference model (test is already done).
            try { InferenceModel.getInstance(context).close() } catch (_: Exception) {}

            try {
                val judgeModel = JudgeModel.getInstance(context)

                items.forEachIndexed { index, (prompt, answer) ->
                    _currentProgress.value = index.toFloat() / items.size
                    val result = judgeModel.evaluate(prompt, answer, index)
                    _results.update { it + result }
                    // Reset session context between evaluations to avoid token overflow.
                    judgeModel.resetSession()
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
                return EvaluationViewModel(
                    context.applicationContext,
                    EvaluationQueue.sourceModelName,
                    EvaluationQueue.items
                ) as T
            }
        }
    }
}
