package com.google.mediapipe.examples.llminference.data

/**
 * The benchmark prompt sets bundled in `assets/datasets/dataset.json`.
 *
 * The file holds 100 prompts split evenly across these five sets (20 each), in
 * the order declared here. Every place that needs to enumerate, label, or colour
 * a dataset goes through this enum instead of repeating the raw id strings, so
 * adding or renaming a set is a single edit.
 */
enum class BenchmarkSet(
    /** Value of the `dataset` field in dataset.json and every exported result. */
    val id: String,
    /** Compact label for chips and buttons. */
    val shortLabel: String,
    /** Full label for section headers. */
    val label: String,
    /**
     * True when the set carries `expected` answers, so accuracy can be measured
     * by matching the model output rather than only by the judge's quality score.
     * `medical` qualifies: its 12 multiple-choice items have an expected letter,
     * while its 8 safety scenarios deliberately have none.
     */
    val hasExpectedAnswers: Boolean
) {
    GSM8K("gsm8k", "GSM8K", "GSM8K – Math Reasoning", true),
    HUMAN_EVAL("human_eval", "HumanEval", "HumanEval – Python Code", true),
    MMLU_STEM("mmlu_stem", "MMLU", "MMLU-STEM – Science/Tech", true),
    TR_BENCHMARK("tr_benchmark", "Türkçe", "TR Benchmark – Turkish", false),
    MEDICAL("medical", "Medical", "Medical – Clinical & Safety", true);

    companion object {
        /** Dataset ids in file order. */
        val ids: List<String> get() = entries.map { it.id }

        /** Ids of the sets that can be scored against an `expected` answer. */
        val scorableIds: List<String> get() = entries.filter { it.hasExpectedAnswers }.map { it.id }

        fun of(id: String): BenchmarkSet? = entries.firstOrNull { it.id == id }

        /** Label for an id, falling back to the raw id for unknown datasets. */
        fun labelOf(id: String): String = of(id)?.label ?: id
    }
}
