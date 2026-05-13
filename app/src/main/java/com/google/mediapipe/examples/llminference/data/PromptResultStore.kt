package com.google.mediapipe.examples.llminference.data

import androidx.compose.runtime.mutableStateMapOf

object PromptResultStore {
    val results = mutableStateMapOf<String, List<PromptResult>>()
}