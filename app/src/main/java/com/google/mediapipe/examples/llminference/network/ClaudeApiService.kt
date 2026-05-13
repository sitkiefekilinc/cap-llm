package com.google.mediapipe.examples.llminference.network

import com.google.mediapipe.examples.llminference.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ClaudeApiService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun analyze(
        apiKey: String,
        modelResults: Map<String, List<PromptResult>>
    ): ClaudeAnalysisResult = withContext(Dispatchers.IO) {
        val payload = buildPayload(modelResults)

        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent?key=$apiKey"

        val request = Request.Builder()
            .url(url)
            .addHeader("content-type", "application/json")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            val errBody = response.body?.string()?.take(300) ?: ""
            throw Exception("API ${response.code}: $errBody")
        }

        val body = response.body?.string() ?: throw Exception("Boş yanıt")
        val outer = JSONObject(body)
        val text = outer
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")

        val clean = text.trim()
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

        parseResult(JSONObject(clean))
    }

    private fun buildPayload(modelResults: Map<String, List<PromptResult>>): String {
        val systemPrompt = """You are a technical AI model evaluator. Analyze the benchmark data and return ONLY valid JSON (no markdown, no explanation) with this exact schema:
{
  "summary": {"best_overall": "string", "recommendation": "string"},
  "models": [{
    "name": "string",
    "avg_tps": number,
    "avg_ttft_ms": number,
    "avg_ram_mb": number,
    "total_tokens": number,
    "quality_score": number,
    "chain_coherence_score": number,
    "accuracy_score": number,
    "strengths": ["string"],
    "weaknesses": ["string"],
    "dataset_scores": [{"dataset": "string", "score": number}]
  }],
  "charts": [{
    "title": "string",
    "unit": "string",
    "higher_is_better": boolean,
    "data": [{"label": "string", "value": number}]
  }],
  "insights": ["string"]
}

Scoring guide:
- quality_score (0-10): overall response quality, coherence, relevance, completeness
- chain_coherence_score (0-10): how well the model maintains and uses context across conversation chains (chain_pos >= 2 responses should explicitly reference earlier answers)
- accuracy_score (0-10): for prompts with expected answers, how often the model answers correctly; 10 if no expected answers provided"""

        val modelsArray = JSONArray()
        modelResults.forEach { (modelName, results) ->
            val obj = JSONObject()
            obj.put("model", modelName)
            obj.put("total_prompts", results.size)
            obj.put("avg_tps", results.map { it.benchmark.tps }.average())
            obj.put("avg_ttft_ms", results.map { it.benchmark.ttftMs }.average().toLong())
            obj.put("avg_ram_mb", results.map { it.benchmark.ramUsageDeltaMb }.average().toLong())
            obj.put("total_tokens", results.sumOf { it.benchmark.outputTokens })

            val byDataset = JSONArray()
            results.groupBy { it.promptItem.dataset }.forEach { (dataset, items) ->
                val ds = JSONObject()
                ds.put("dataset", dataset)
                ds.put("count", items.size)
                ds.put("avg_tps", items.map { it.benchmark.tps }.average())
                byDataset.put(ds)
            }
            obj.put("dataset_breakdown", byDataset)

            val standalones = results.filter { it.promptItem.type == "standalone" }
            val samplesArr = JSONArray()
            standalones.shuffled().take(8).forEach { r ->
                val s = JSONObject()
                s.put("dataset", r.promptItem.dataset)
                s.put("subcategory", r.promptItem.subcategory)
                s.put("prompt", r.promptItem.prompt.take(150))
                s.put("output", r.output.take(300))
                s.put("tps", r.benchmark.tps)
                s.put("ttft_ms", r.benchmark.ttftMs)
                if (r.promptItem.expected != null) {
                    s.put("expected_answer", r.promptItem.expected)
                    s.put("model_correct", r.output.contains(r.promptItem.expected, ignoreCase = true))
                }
                samplesArr.put(s)
            }
            obj.put("standalone_samples", samplesArr)

            val withExpected = results.filter { it.promptItem.expected != null }
            if (withExpected.isNotEmpty()) {
                val correct = withExpected.count { r ->
                    r.output.contains(r.promptItem.expected!!, ignoreCase = true)
                }
                val accObj = JSONObject()
                accObj.put("total_evaluated", withExpected.size)
                accObj.put("correct", correct)
                accObj.put("accuracy_pct", (correct * 100.0 / withExpected.size).toInt())
                obj.put("accuracy_summary", accObj)
            }

            val chainGroups = results
                .filter { it.promptItem.type == "chain" }
                .groupBy { it.promptItem.chainId ?: "" }
                .filter { it.key.isNotEmpty() }

            if (chainGroups.isNotEmpty()) {
                val chainsArr = JSONArray()
                chainGroups.forEach { (chainId, turns) ->
                    val chain = JSONObject()
                    chain.put("chain_id", chainId)
                    val turnsArr = JSONArray()
                    turns.sortedBy { it.promptItem.chainPos ?: 0 }.forEach { turn ->
                        val t = JSONObject()
                        t.put("pos", turn.promptItem.chainPos)
                        t.put("prompt", turn.promptItem.prompt.take(200))
                        t.put("output", turn.output.take(400))
                        turnsArr.put(t)
                    }
                    chain.put("turns", turnsArr)
                    chainsArr.put(chain)
                }
                obj.put("conversation_chains", chainsArr)
                obj.put("chain_count", chainGroups.size)
            }

            modelsArray.put(obj)
        }

        val isComparison = modelResults.size > 1
        val promptCount = modelResults.values.firstOrNull()?.size ?: 0
        val userContent = if (isComparison)
            "Compare these ${modelResults.size} models running on Android. Each tested with $promptCount prompts (standalones + conversation chains):\n$modelsArray"
        else
            "Analyze this model running on Android with $promptCount prompts (standalones + conversation chains):\n$modelsArray"

        val systemPart = JSONObject().put("text", systemPrompt)
        val systemInstruction = JSONObject()
            .put("parts", JSONArray().put(systemPart))

        val userPart = JSONObject().put("text", userContent)
        val userMessage = JSONObject()
            .put("role", "user")
            .put("parts", JSONArray().put(userPart))

        val genConfig = JSONObject()
            .put("maxOutputTokens", 8192)
            .put("temperature", 0.1)

        return JSONObject()
            .put("systemInstruction", systemInstruction)
            .put("contents", JSONArray().put(userMessage))
            .put("generationConfig", genConfig)
            .toString()
    }

    private fun parseResult(json: JSONObject): ClaudeAnalysisResult {
        val summaryJson = json.getJSONObject("summary")
        val summary = AnalysisSummary(
            bestOverall = summaryJson.optString("best_overall", "-"),
            recommendation = summaryJson.optString("recommendation", "-")
        )

        val modelsJson = json.optJSONArray("models") ?: JSONArray()
        val models = (0 until modelsJson.length()).map { i ->
            val m = modelsJson.getJSONObject(i)
            val strengthsArr = m.optJSONArray("strengths") ?: JSONArray()
            val weaknessesArr = m.optJSONArray("weaknesses") ?: JSONArray()
            val datasetArr = m.optJSONArray("dataset_scores") ?: JSONArray()
            ModelAnalysis(
                name = m.optString("name", ""),
                avgTps = m.optDouble("avg_tps", 0.0),
                avgTtftMs = m.optLong("avg_ttft_ms", 0),
                avgRamMb = m.optLong("avg_ram_mb", 0),
                totalTokens = m.optInt("total_tokens", 0),
                qualityScore = m.optDouble("quality_score", 0.0),
                chainCoherenceScore = m.optDouble("chain_coherence_score", 0.0),
                accuracyScore = m.optDouble("accuracy_score", 0.0),
                strengths = (0 until strengthsArr.length()).map { j -> strengthsArr.getString(j) },
                weaknesses = (0 until weaknessesArr.length()).map { j -> weaknessesArr.getString(j) },
                datasetScores = (0 until datasetArr.length()).map { j ->
                    val ds = datasetArr.getJSONObject(j)
                    DatasetScore(ds.optString("dataset", ""), ds.optDouble("score", 0.0))
                }
            )
        }

        val chartsJson = json.optJSONArray("charts") ?: JSONArray()
        val charts = (0 until chartsJson.length()).map { i ->
            val c = chartsJson.getJSONObject(i)
            val dataArr = c.optJSONArray("data") ?: JSONArray()
            ChartData(
                title = c.optString("title", ""),
                unit = c.optString("unit", ""),
                higherIsBetter = c.optBoolean("higher_is_better", true),
                data = (0 until dataArr.length()).map { j ->
                    val e = dataArr.getJSONObject(j)
                    ChartEntry(e.optString("label", ""), e.optDouble("value", 0.0).toFloat())
                }
            )
        }

        val insightsArr = json.optJSONArray("insights") ?: JSONArray()
        val insights = (0 until insightsArr.length()).map { i -> insightsArr.getString(i) }

        return ClaudeAnalysisResult(summary, models, charts, insights)
    }
}