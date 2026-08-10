package com.google.mediapipe.examples.llminference.data

import android.content.Context
import android.util.Log
import org.json.JSONArray

/**
 * Loads benchmark prompts from a single bundled JSON file under assets/datasets/.
 *
 * Previously the prompts were split across per-dataset files and concatenated at
 * load time, with a global id re-assigned during the merge. They are now
 * maintained as one ordered file (`dataset.json`) that already carries a global
 * `id` plus the `dataset`/`subcategory`/chain metadata, so no re-indexing is
 * needed. The file holds 100 prompts: 20 from each of the five sets in
 * [BenchmarkSet], in that order.
 *
 * The list is parsed once and cached for the lifetime of the process.
 */
object Prompts {

    private const val TAG = "Prompts"

    private const val DATASET_FILE = "datasets/dataset.json"

    @Volatile private var cached: List<PromptItem>? = null

    fun items(context: Context): List<PromptItem> {
        cached?.let { return it }
        val merged = mutableListOf<PromptItem>()
        try {
            val text = context.applicationContext.assets.open(DATASET_FILE)
                .bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                merged += PromptItem(
                    id = if (o.has("id") && !o.isNull("id")) o.optInt("id") else i + 1,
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
            Log.e(TAG, "Dataset yüklenemedi: $DATASET_FILE (${e.message})")
        }
        cached = merged
        return merged
    }
}
