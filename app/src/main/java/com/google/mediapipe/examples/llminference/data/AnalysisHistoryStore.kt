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

    /**
     * True if an output represents a prompt that did not produce a usable answer
     * — blank, errored, or skipped — and therefore should be re-run when the user
     * resumes an interrupted analysis. Successful outputs are kept as-is.
     *
     * `[CRASH]` is deliberately NOT incomplete: it marks a prompt that hard-crashed
     * the native runtime (process killed, no catchable exception). Re-running it
     * would crash again at the exact same point, so we keep the marker and skip it.
     */
    fun isIncompleteOutput(output: String): Boolean {
        val o = output.trim()
        return o.isEmpty() || o == "[ERROR]" || o == "[SKIP]" || o == "[PENDING]"
    }

    // ── Crash checkpointing ───────────────────────────────────────────────────
    // A native crash (SIGSEGV/SIGABRT/OOM inside LiteRT or MediaPipe) kills the
    // whole process — it cannot be caught by try/catch or withTimeout. Without
    // protection, resuming re-runs the same prompt and crashes at the identical
    // point forever. So before each inference we persist "attempting index N";
    // if the app comes back up with that marker still present, prompt N is the
    // culprit and is promoted to a permanent skip list.

    private fun checkpointFile(context: Context, modelName: String): File {
        val dir = File(context.filesDir, DIR).also { it.mkdirs() }
        return File(dir, "${sanitize(modelName)}.ckpt")
    }

    private fun crashedFile(context: Context, modelName: String): File {
        val dir = File(context.filesDir, DIR).also { it.mkdirs() }
        return File(dir, "${sanitize(modelName)}.crashed")
    }

    /** Records that inference for [index] is about to start (call right before). */
    fun writeCheckpoint(context: Context, modelName: String, index: Int) {
        runCatching { checkpointFile(context, modelName).writeText(index.toString()) }
    }

    /** Clears the checkpoint after inference returns or throws a catchable error. */
    fun clearCheckpoint(context: Context, modelName: String) {
        runCatching { checkpointFile(context, modelName).delete() }
    }

    /**
     * If a checkpoint survived (i.e. the previous attempt crashed the process),
     * move that index into the permanent crashed set and clear the checkpoint.
     * Call once before starting/resuming a run.
     */
    fun promoteCheckpointToCrashed(context: Context, modelName: String) {
        val ckpt = checkpointFile(context, modelName)
        if (!ckpt.exists()) return
        val idx = ckpt.readText().trim().toIntOrNull()
        if (idx != null) {
            val set = crashedIndices(context, modelName).toMutableSet()
            set.add(idx)
            runCatching { crashedFile(context, modelName).writeText(JSONArray(set.toList()).toString()) }
            Log.w(TAG, "Prompt index $idx crashed $modelName natively — added to permanent skip list")
        }
        runCatching { ckpt.delete() }
    }

    /** Set of prompt indices that previously hard-crashed and must be skipped. */
    fun crashedIndices(context: Context, modelName: String): Set<Int> {
        val f = crashedFile(context, modelName)
        if (!f.exists()) return emptySet()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { arr.getInt(it) }.toSet()
        }.getOrDefault(emptySet())
    }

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
