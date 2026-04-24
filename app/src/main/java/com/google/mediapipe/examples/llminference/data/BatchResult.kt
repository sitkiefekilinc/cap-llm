package com.google.mediapipe.examples.llminference.data

data class BatchResult(
    val prompt: String,
    val answer: String,
    val benchmark: BenchmarkResult
)
