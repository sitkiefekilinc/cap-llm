package com.google.mediapipe.examples.llminference.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Per-prompt code correctness judge for the `human_eval` dataset.
 *
 * The dataset's canonical solution is one of many valid implementations, so a
 * literal substring match against the expected string is too strict. This
 * service asks Gemini Flash Lite to read the original prompt (function signature
 * + docstring + examples) along with the candidate answer and decide whether
 * the candidate solves the stated problem, regardless of formatting.
 */
class CodeJudgeService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun judgeCode(
        apiKey: String,
        question: String,
        answer: String
    ): Boolean = withContext(Dispatchers.IO) {
        val systemPrompt = """You are a strict Python code reviewer.

Given a HumanEval-style problem (function signature + docstring + examples) and a candidate Python answer, decide whether the candidate's implementation correctly solves the stated problem.

- Formatting differences, extra comments, alternate algorithms, helper functions, or wrapping in markdown/code-fence are FINE — judge only the logic.
- If the candidate omits the implementation or only restates the signature, it is INCORRECT.
- If the candidate's logic clearly contradicts one or more docstring examples, it is INCORRECT.
- If the candidate would produce the same return values as the docstring examples for typical inputs, it is CORRECT.

Reply with ONLY one word: yes or no. No explanation."""

        val userContent = "PROBLEM:\n$question\n\nCANDIDATE:\n$answer"

        val payload = JSONObject()
            .put("systemInstruction", JSONObject()
                .put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", userContent)))
            ))
            .put("generationConfig", JSONObject()
                .put("maxOutputTokens", 8)
                .put("temperature", 0.0))
            .toString()

        val url =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent?key=$apiKey"

        val request = Request.Builder()
            .url(url)
            .addHeader("content-type", "application/json")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body?.string() ?: return@use false
                val text = JSONObject(body)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")?.optJSONObject(0)
                    ?.optString("text", "")
                    .orEmpty()
                val normalized = text.trim().lowercase()
                normalized.startsWith("yes") || normalized == "y" || normalized.contains("yes")
            }
        } catch (_: Exception) {
            false
        }
    }
}
