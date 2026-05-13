package com.google.mediapipe.examples.llminference.data

import android.content.Context
import android.util.Log
import org.json.JSONArray

/**
 * Loads benchmark prompts from JSON files bundled under assets/datasets/.
 *
 * Datasets are concatenated in a fixed order (gsm8k → human_eval → mmlu_stem →
 * tr_benchmark). Original per-dataset IDs in the JSON files overlap, so a
 * global sequential ID is assigned at load time.
 *
 * The list is parsed once and cached for the lifetime of the process.
 */
object Prompts {

    private const val TAG = "Prompts"

    private val DATASET_FILES = listOf(
        "datasets/gsm8k.json",
        "datasets/human_eval.json",
        "datasets/mmlu_stem.json",
        "datasets/tr_benchmark.json"
    )

    @Volatile private var cached: List<PromptItem>? = null

    fun items(context: Context): List<PromptItem> {
        cached?.let { return it }
        val merged = mutableListOf<PromptItem>()
        var nextId = 1
        for (file in DATASET_FILES) {
            try {
                val text = context.applicationContext.assets.open(file)
                    .bufferedReader().use { it.readText() }
                val arr = JSONArray(text)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    merged += PromptItem(
                        id = nextId++,
                        dataset = o.optString("dataset"),
                        subcategory = o.optString("subcategory", ""),
                        type = o.optString("type", "standalone"),
                        chainId = if (o.isNull("chain_id")) null else o.optString("chain_id"),
                        chainPos = if (o.isNull("chain_pos")) null else o.optInt("chain_pos"),
                        prompt = o.optString("prompt"),
                        expected = if (o.isNull("expected")) null else o.optString("expected")
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Dataset yüklenemedi: $file (${e.message})")
            }
        }
        cached = merged
        return merged
    }
}
