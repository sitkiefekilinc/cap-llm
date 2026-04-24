package com.google.mediapipe.examples.llminference.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.mediapipe.examples.llminference.data.BatchResult
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BatchViewModel(
    private val inferenceModel: InferenceModel,
    private val context: Context
) : ViewModel() {

    private val _testResults = MutableStateFlow<List<BatchResult>>(emptyList())
    val testResults = _testResults.asStateFlow()

    private val _isTesting = MutableStateFlow(false)
    val isTesting = _isTesting.asStateFlow()

    private val _currentProgress = MutableStateFlow(0f)
    val currentProgress = _currentProgress.asStateFlow()

    private val testPrompts = listOf(
        "Explain quantum physics in 2 sentences.",
        "Write a simple Python hello world code.",
        "What are the 3 largest cities in the world?",
        "Tell me a short joke about robots.",
        "Explain what an LLM is briefly."
    )

    fun startBatchTest() {
        viewModelScope.launch {
            if (_isTesting.value) return@launch

            _isTesting.value = true
            _testResults.value = emptyList()

            testPrompts.forEachIndexed { index, prompt ->
                _currentProgress.value = (index + 1).toFloat() / testPrompts.size

                val (answer, benchmark) = inferenceModel.generateResponseWithAnswerSuspend(prompt, context)

                _testResults.update { it + BatchResult(prompt, answer, benchmark) }

                delay(1500)
            }
            _isTesting.value = false
        }
    }

    companion object {
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val appContext = context.applicationContext
                val modelInstance = InferenceModel.getInstance(appContext)
                return BatchViewModel(modelInstance, appContext) as T
            }
        }
    }
}
