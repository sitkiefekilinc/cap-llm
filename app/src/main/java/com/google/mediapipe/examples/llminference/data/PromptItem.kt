package com.google.mediapipe.examples.llminference.data

data class PromptItem(
    val id: Int,
    val dataset: String,
    val subcategory: String = "",
    val type: String = "standalone",   // "standalone" | "chain"
    val chainId: String? = null,       // null for standalone
    val chainPos: Int? = null,         // null for standalone, 1-based for chain
    val prompt: String,
    val expected: String? = null       // correct answer for MC/math prompts
)

data class PromptResult(
    val promptItem: PromptItem,
    val output: String,
    val benchmark: BenchmarkResult,
    /**
     * Whether the model's output is semantically correct for this prompt, as
     * judged by an external Gemini call. Currently only populated for the
     * `human_eval` dataset (Python code), where literal string match against
     * the canonical solution is too strict. `null` means "not judged" — chart
     * code falls back to the legacy substring check.
     */
    val codeCorrect: Boolean? = null
)