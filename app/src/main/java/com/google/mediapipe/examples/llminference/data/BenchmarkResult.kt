package com.google.mediapipe.examples.llminference.data

data class BenchmarkResult(
    val modelName: String,
    val prompt: String = "",
    val ttftMs: Long = 0,           // İlk token süresi
    val totalTimeMs: Long = 0,      // Toplam süre
    val inputTokens: Int = 0,       // Giriş tokenları
    val outputTokens: Int = 0,      // Çıkış tokenları
    val tps: Double = 0.0,          // Saniyedeki token hızı
    val ramUsageDeltaMb: Long = 0,  // Native + JVM RAM farkı
    val batteryDrop: Float = 0f     // Pil düşüşü
)