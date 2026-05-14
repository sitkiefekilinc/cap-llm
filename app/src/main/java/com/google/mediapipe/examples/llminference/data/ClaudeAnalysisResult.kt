package com.google.mediapipe.examples.llminference.data

data class ClaudeAnalysisResult(
    val summary: AnalysisSummary,
    val models: List<ModelAnalysis>,
    val charts: List<ChartData>,
    val insights: List<String>,
    /**
     * Per-model commentary describing how well the model preserved context
     * across multi-turn conversation chains (populated by the summary call).
     */
    val contextRetention: Map<String, String> = emptyMap()
)

data class AnalysisSummary(
    val bestOverall: String,
    val recommendation: String
)

data class ModelAnalysis(
    val name: String,
    val avgTps: Double,
    val avgTtftMs: Long,
    val avgRamMb: Long,
    val totalTokens: Int,
    val qualityScore: Double,
    val chainCoherenceScore: Double,   // 0-10: context retention across conversation chains
    val accuracyScore: Double,         // 0-10: accuracy on MC/math questions with expected answers
    val strengths: List<String>,
    val weaknesses: List<String>,
    val datasetScores: List<DatasetScore>
)

data class DatasetScore(
    val dataset: String,
    val score: Double
)

data class ChartData(
    val title: String,
    val unit: String,
    val higherIsBetter: Boolean,
    val data: List<ChartEntry>
)

data class ChartEntry(
    val label: String,
    val value: Float
)

object AnalysisResultStore {
    var result: ClaudeAnalysisResult? = null
}