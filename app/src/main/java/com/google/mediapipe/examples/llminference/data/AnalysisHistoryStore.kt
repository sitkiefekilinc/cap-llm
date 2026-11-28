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

    // ── Prompt identity ───────────────────────────────────────────────────────
    // A saved history file is a positional list, but the bundled dataset changes
    // over time (sets resized, the `medical` set added). Matching a cached answer
    // to a prompt by list index therefore pairs answers with the wrong questions
    // as soon as the dataset shifts. Everything that has to line the two up goes
    // through [keyOf], which identifies a prompt by its content instead.

    fun keyOf(item: PromptItem): String = "${item.dataset}|${item.prompt.trim()}"

    /**
     * Lines a saved history file up with the current prompt list by content.
     * Returns one slot per entry of [prompts]; a slot is null when the cache has
     * no answer for that prompt (never run, or the prompt is new).
     *
     * Duplicate prompt texts within a dataset are consumed in order, so repeated
     * turns of a chain still map one-to-one.
     */
    fun alignToPrompts(
        prompts: List<PromptItem>,
        cached: List<PromptResult>?
    ): List<PromptResult?> {
        if (cached.isNullOrEmpty()) return List(prompts.size) { null }
        val byKey = HashMap<String, ArrayDeque<PromptResult>>()
        cached.forEach { r ->
            byKey.getOrPut(keyOf(r.promptItem)) { ArrayDeque() }.addLast(r)
        }
        return prompts.map { byKey[keyOf(it)]?.removeFirstOrNull() }
    }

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
    // point forever. So before each inference we persist "attempting prompt K";
    // if the app comes back up with that marker still present, prompt K is the
    // culprit and is promoted to a permanent skip list.
    //
    // The marker is a [keyOf] prompt key rather than a list index: an index would
    // start pointing at an unrelated prompt the moment the dataset is edited, and
    // would silently skip a healthy prompt while re-crashing on the real culprit.

    private fun checkpointFile(context: Context, modelName: String): File {
        val dir = File(context.filesDir, DIR).also { it.mkdirs() }
        return File(dir, "${sanitize(modelName)}.ckpt")
    }

    private fun crashedFile(context: Context, modelName: String): File {
        val dir = File(context.filesDir, DIR).also { it.mkdirs() }
        return File(dir, "${sanitize(modelName)}.crashed2")
    }

    /** Records that inference for [key] is about to start (call right before). */
    fun writeCheckpoint(context: Context, modelName: String, key: String) {
        runCatching { checkpointFile(context, modelName).writeText(key) }
    }

    /** Clears the checkpoint after inference returns or throws a catchable error. */
    fun clearCheckpoint(context: Context, modelName: String) {
        runCatching { checkpointFile(context, modelName).delete() }
    }

    /**
     * If a checkpoint survived (i.e. the previous attempt crashed the process),
     * move that prompt into the permanent crashed set and clear the checkpoint.
     * Call once before starting/resuming a run.
     */
    fun promoteCheckpointToCrashed(context: Context, modelName: String) {
        val ckpt = checkpointFile(context, modelName)
        if (!ckpt.exists()) return
        val key = runCatching { ckpt.readText().trim() }.getOrNull()
        if (!key.isNullOrEmpty()) {
            val set = crashedKeys(context, modelName).toMutableSet()
            set.add(key)
            runCatching { crashedFile(context, modelName).writeText(JSONArray(set.toList()).toString()) }
            Log.w(TAG, "A prompt crashed $modelName natively — added to permanent skip list")
        }
        runCatching { ckpt.delete() }
    }

    /** Set of prompt keys that previously hard-crashed and must be skipped. */
    fun crashedKeys(context: Context, modelName: String): Set<String> {
        val f = crashedFile(context, modelName)
        if (!f.exists()) return emptySet()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { arr.getString(it) }.toSet()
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
