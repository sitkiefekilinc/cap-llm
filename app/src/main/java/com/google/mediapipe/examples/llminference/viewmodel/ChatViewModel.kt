package com.google.mediapipe.examples.llminference.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ChatViewModel(
    private var inferenceModel: InferenceModel,
    private val context: Context
) : ViewModel() {

    private val _uiState: MutableStateFlow<UiState> = MutableStateFlow(inferenceModel.uiState)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _tokensRemaining = MutableStateFlow(-1)
    val tokensRemaining: StateFlow<Int> = _tokensRemaining.asStateFlow()

    private val _isTextInputEnabled: MutableStateFlow<Boolean> = MutableStateFlow(true)
    val isTextInputEnabled: StateFlow<Boolean> = _isTextInputEnabled.asStateFlow()

    fun resetInferenceModel(newModel: InferenceModel) {
        inferenceModel = newModel
        _uiState.value = inferenceModel.uiState
    }

    fun sendMessage(userPrompt: String) {
        val currentUiState = _uiState.value
        currentUiState.addMessage(userPrompt, "user")
        currentUiState.createLoadingMessage()
        _isTextInputEnabled.value = false

        inferenceModel.generateResponseWithMetrics(
            prompt = userPrompt,
            context = context,
            onProgress = { partialText -> currentUiState.appendMessage(partialText) },
            onResult = { benchmark ->
                viewModelScope.launch {
                    currentUiState.setBenchmark(benchmark)
                    _isTextInputEnabled.value = true
                }
            }
        )
    }

    fun recomputeSizeInTokens(message: String) {
        _tokensRemaining.value = inferenceModel.estimateTokensRemaining(message)
    }

    companion object {
        fun getFactory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val appContext = context.applicationContext
                return ChatViewModel(InferenceModel.getInstance(appContext), appContext) as T
            }
        }
    }
}