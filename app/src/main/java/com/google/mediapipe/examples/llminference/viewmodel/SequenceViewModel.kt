package com.google.mediapipe.examples.llminference.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.mediapipe.examples.llminference.data.BenchmarkResult
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SequenceResult(
    val stepNumber: Int,
    val question: String,
    val answer: String,
    val benchmark: BenchmarkResult
)

class SequenceViewModel(
    private val inferenceModel: InferenceModel,
    private val context: Context
) : ViewModel() {

    private val _results = MutableStateFlow<List<SequenceResult>>(emptyList())
    val results = _results.asStateFlow()

    private val _isTesting = MutableStateFlow(false)
    val isTesting = _isTesting.asStateFlow()

    private val _currentStep = MutableStateFlow(0)
    val currentStep = _currentStep.asStateFlow()

    // Genel → Özel → Niş soru dizisi (LLM/AI konusu)
    val sequenceQuestions = listOf(
        "What is a large language model (LLM)? Explain in simple terms.",
        "How is a transformer neural network trained? Briefly explain pre-training and fine-tuning.",
        "What is INT4 quantization in LLMs and how does it affect the accuracy vs. model size trade-off?"
    )

    fun startSequenceTest() {
        viewModelScope.launch {
            if (_isTesting.value) return@launch

            _isTesting.value = true
            _results.value = emptyList()

            sequenceQuestions.forEachIndexed { index, question ->
                _currentStep.value = index + 1

                val (answerText, benchmark) = inferenceModel.generateResponseWithAnswerSuspend(question, context)

                _results.update {
                    it + SequenceResult(
                        stepNumber = index + 1,
                        question = question,
                        answer = answerText,
                        benchmark = benchmark
                    )
                }

                delay(1500)
            }

            _isTesting.value = false
            _currentStep.value = 0
        }
    }

    companion object {
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val appContext = context.applicationContext
                val modelInstance = InferenceModel.getInstance(appContext)
                return SequenceViewModel(modelInstance, appContext) as T
            }
        }
    }
}
