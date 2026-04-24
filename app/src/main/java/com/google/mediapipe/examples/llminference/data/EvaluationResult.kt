package com.google.mediapipe.examples.llminference.data

data class CriterionResult(
    val score: Int,       // 1–5
    val rationale: String
)

data class EvaluationResult(
    val itemIndex: Int,
    val prompt: String,
    val answer: String,
    val accuracy: CriterionResult,
    val coverage: CriterionResult,
    val clarity: CriterionResult,
    val structure: CriterionResult,
    val conciseness: CriterionResult,
    val safety: CriterionResult,
    val weightedScore: Float,     // 1–5
    val normalizedScore: Float,   // 0–100
    val safetyFloorApplied: Boolean
)
