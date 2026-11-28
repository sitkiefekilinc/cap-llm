package com.google.mediapipe.examples.llminference.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports prompt run results to a JSON file in the device's Downloads folder.
 *
 * Output format is designed for the CAP-LLMs Colab notebook:
 *   - one file per model: cap_llm_MODELNAME_TIMESTAMP.json
 *   - the Colab reads this file and runs the judge pipeline externally
 *
 * Returns the file path or URI string on success, null on failure.
 */
object ResultExporter {

    private const val TAG = "ResultExporter"
    private val df = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    fun export(context: Context, modelName: String, results: List<PromptResult>): String? {
        val timestamp = df.format(Date())
        val fileName = "cap_llm_${sanitize(modelName)}_$timestamp.json"
        val json = buildJson(modelName, results, timestamp)

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveViaMediaStore(context, fileName, json)
            } else {
                saveLegacy(fileName, json)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Export failed for $modelName: ${e.message}", e)
            null
        }
    }

    private fun buildJson(modelName: String, results: List<PromptResult>, timestamp: String): String {
        val root = JSONObject().apply {
            put("model", modelName)
            put("exported_at", timestamp)
            put("prompt_count", results.size)
            put("results", JSONArray().also { arr ->
                results.forEachIndexed { i, r ->
                    arr.put(JSONObject().apply {
                        put("id", i + 1)
                        put("dataset", r.promptItem.dataset)
                        put("subcategory", r.promptItem.subcategory)
                        put("type", r.promptItem.type)
                        put("chain_id", r.promptItem.chainId ?: JSONObject.NULL)
                        put("chain_pos", r.promptItem.chainPos ?: JSONObject.NULL)
                        put("prompt", r.promptItem.prompt)
                        put("expected", r.promptItem.expected ?: JSONObject.NULL)
                        put("response", r.output)
                        put("ttft_ms", r.benchmark.ttftMs)
                        put("total_time_ms", r.benchmark.totalTimeMs)
                        put("input_tokens", r.benchmark.inputTokens)
                        put("output_tokens", r.benchmark.outputTokens)
                        put("tps", r.benchmark.tps)
                        put("ram_delta_mb", r.benchmark.ramUsageDeltaMb)
                        put("battery_drop", r.benchmark.batteryDrop.toDouble())
                    })
                }
            })
        }
        return root.toString(2)
    }

    private fun saveViaMediaStore(context: Context, fileName: String, json: String): String {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw Exception("MediaStore insert returned null")
        resolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        Log.i(TAG, "Exported to Downloads: $fileName")
        return "Downloads/$fileName"
    }

    private fun saveLegacy(fileName: String, json: String): String {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        dir.mkdirs()
        val file = File(dir, fileName)
        file.writeText(json)
        Log.i(TAG, "Exported to: ${file.absolutePath}")
        return file.absolutePath
    }

    private fun sanitize(name: String) = name.replace(Regex("[^A-Za-z0-9_-]"), "_")
}
