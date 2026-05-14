package com.google.mediapipe.examples.llminference.data

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists the per-prompt results of an analysis run to internal storage so the
 * user can re-send the same payload to the judge API without re-running the
 * model. One JSON file per model lives under `filesDir/analysis_history/`.
 *
 * Each entry stores the prompt, model output, and full benchmark numbers
 * (ttft, total time, tokens, tps, RAM delta, battery drop) so a later run can
 * be reconstructed without losing information.
 */
object AnalysisHistoryStore {

    private const val TAG = "AnalysisHistoryStore"
    private const val DIR = "analysis_history"

    private fun fileFor(context: Context, modelName: String): File {
        val dir = File(context.filesDir, DIR).also { it.mkdirs() }
        return File(dir, "${sanitize(modelName)}.json")
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_")

    fun has(context: Context, modelName: String): Boolean =
        fileFor(context, modelName).exists()

    fun save(context: Context, modelName: String, results: List<PromptResult>) {
        try {
            val arr = JSONArray()
            results.forEach { r ->
                val obj = JSONObject().apply {
                    put("dataset", r.promptItem.dataset)
                    put("subcategory", r.promptItem.subcategory)
                    put("type", r.promptItem.type)
                    put("chainId", r.promptItem.chainId)
                    put("chainPos", r.promptItem.chainPos)
                    put("prompt", r.promptItem.prompt)
                    put("expected", r.promptItem.expected)
                    put("output", r.output)
                    put("ttftMs", r.benchmark.ttftMs)
                    put("totalTimeMs", r.benchmark.totalTimeMs)
                    put("inputTokens", r.benchmark.inputTokens)
                    put("outputTokens", r.benchmark.outputTokens)
                    put("tps", r.benchmark.tps)
                    put("ramUsageDeltaMb", r.benchmark.ramUsageDeltaMb)
                    put("batteryDrop", r.benchmark.batteryDrop.toDouble())
                    if (r.codeCorrect != null) put("codeCorrect", r.codeCorrect)
                }
                arr.put(obj)
            }
            fileFor(context, modelName).writeText(arr.toString())
        } catch (e: Exception) {
            Log.e(TAG, "save failed for $modelName: ${e.message}", e)
        }
    }

    fun load(context: Context, modelName: String): List<PromptResult>? {
        val file = fileFor(context, modelName)
        if (!file.exists()) return null
        return try {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val item = PromptItem(
                    id = i + 1,
                    dataset = o.optString("dataset"),
                    subcategory = o.optString("subcategory", ""),
                    type = o.optString("type", "standalone"),
                    chainId = if (o.isNull("chainId")) null else o.optString("chainId"),
                    chainPos = if (o.isNull("chainPos")) null else o.optInt("chainPos"),
                    prompt = o.optString("prompt"),
                    expected = if (o.isNull("expected")) null else o.optString("expected")
                )
                val bench = BenchmarkResult(
                    modelName = modelName,
                    prompt = item.prompt,
                    ttftMs = o.optLong("ttftMs"),
                    totalTimeMs = o.optLong("totalTimeMs"),
                    inputTokens = o.optInt("inputTokens"),
                    outputTokens = o.optInt("outputTokens"),
                    tps = o.optDouble("tps"),
                    ramUsageDeltaMb = o.optLong("ramUsageDeltaMb"),
                    batteryDrop = o.optDouble("batteryDrop", 0.0).toFloat()
                )
                val codeCorrect = if (o.has("codeCorrect") && !o.isNull("codeCorrect"))
                    o.optBoolean("codeCorrect") else null
                PromptResult(item, o.optString("output"), bench, codeCorrect)
            }
        } catch (e: Exception) {
            Log.e(TAG, "load failed for $modelName: ${e.message}", e)
            null
        }
    }
}
