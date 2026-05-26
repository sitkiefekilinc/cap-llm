package com.google.mediapipe.examples.llminference.network

import android.content.Context
import android.net.wifi.WifiManager
import android.text.format.Formatter
import android.util.Log
import com.google.mediapipe.examples.llminference.data.AnalysisHistoryStore
import com.google.mediapipe.examples.llminference.data.AnalysisResultStore
import com.google.mediapipe.examples.llminference.data.PromptResultStore
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Lightweight HTTP server that exposes analysis results as JSON so the
 * desktop dashboard can connect via local Wi-Fi and display rich charts.
 *
 * Endpoints:
 *   GET /api/analysis          → ClaudeAnalysisResult (Gemini scores + charts)
 *   GET /api/models            → list of model names that have prompt data
 *   GET /api/prompts/{name}    → per-prompt results for that model
 */
object ResultHttpServer {

    const val PORT = 8765
    private const val TAG = "ResultHttpServer"

    private var server: Inner? = null

    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    fun start(context: Context) {
        if (server?.isAlive == true) return
        server = Inner(context.applicationContext, PORT).also {
            it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            _running.value = true
            Log.i(TAG, "Server started on port $PORT, IP=${localIp(context)}")
        }
    }

    fun stop() {
        server?.stop()
        server = null
        _running.value = false
        Log.i(TAG, "Server stopped")
    }

    fun localIp(context: Context): String {
        // Try Wi-Fi manager first (most reliable on Android)
        try {
            @Suppress("DEPRECATION")
            val wm = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ip = wm?.connectionInfo?.ipAddress
            if (ip != null && ip != 0) {
                return Formatter.formatIpAddress(ip)
            }
        } catch (_: Exception) {}

        // Fallback: iterate network interfaces
        try {
            for (iface in NetworkInterface.getNetworkInterfaces().toList()) {
                for (addr in iface.inetAddresses.toList()) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: continue
                    }
                }
            }
        } catch (_: Exception) {}

        return "?"
    }

    // ── Inner NanoHTTPD instance ──────────────────────────────────────────────

    private class Inner(private val context: Context, port: Int) : NanoHTTPD(port) {

        override fun serve(session: IHTTPSession): Response {
            val resp = when {
                session.uri == "/"              -> serveIndex()
                session.uri == "/api/analysis" -> serveAnalysis()
                session.uri == "/api/models"   -> serveModels()
                session.uri.startsWith("/api/prompts/") ->
                    servePrompts(session.uri.removePrefix("/api/prompts/"))
                else -> newFixedLengthResponse(
                    Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found"
                )
            }
            resp.addHeader("Access-Control-Allow-Origin", "*")
            return resp
        }

        private fun serveIndex(): Response {
            val html = """<!DOCTYPE html><html><head>
                <title>CAP-LLMs Server</title>
                <style>body{font-family:sans-serif;padding:24px;background:#0e1116;color:#fff}
                a{color:#4a8bf0}li{margin:6px 0}</style></head><body>
                <h2>CAP-LLMs Results Server</h2>
                <ul>
                  <li><a href="/api/analysis">/api/analysis</a> — Gemini analysis result</li>
                  <li><a href="/api/models">/api/models</a> — available model names</li>
                  <li>/api/prompts/{name} — per-model prompt results</li>
                </ul></body></html>"""
            return newFixedLengthResponse(Response.Status.OK, "text/html", html)
        }

        private fun serveAnalysis(): Response {
            val result = AnalysisResultStore.result
                ?: return json(
                    Response.Status.NOT_FOUND,
                    JSONObject().put("error", "No analysis results yet. Run an analysis first.")
                )

            val obj = JSONObject().apply {
                put("summary", JSONObject().apply {
                    put("bestOverall", result.summary.bestOverall)
                    put("recommendation", result.summary.recommendation)
                })
                put("models", JSONArray().also { arr ->
                    result.models.forEach { m ->
                        arr.put(JSONObject().apply {
                            put("name", m.name)
                            put("avgTps", m.avgTps)
                            put("avgTtftMs", m.avgTtftMs)
                            put("avgRamMb", m.avgRamMb)
                            put("totalTokens", m.totalTokens)
                            put("qualityScore", m.qualityScore)
                            put("chainCoherenceScore", m.chainCoherenceScore)
                            put("accuracyScore", m.accuracyScore)
                            put("strengths", JSONArray(m.strengths))
                            put("weaknesses", JSONArray(m.weaknesses))
                            put("datasetScores", JSONArray().also { ds ->
                                m.datasetScores.forEach { s ->
                                    ds.put(JSONObject().apply {
                                        put("dataset", s.dataset)
                                        put("score", s.score)
                                    })
                                }
                            })
                        })
                    }
                })
                put("charts", JSONArray().also { arr ->
                    result.charts.forEach { c ->
                        arr.put(JSONObject().apply {
                            put("title", c.title)
                            put("unit", c.unit)
                            put("higherIsBetter", c.higherIsBetter)
                            put("data", JSONArray().also { d ->
                                c.data.forEach { e ->
                                    d.put(JSONObject().apply {
                                        put("label", e.label)
                                        put("value", e.value)
                                    })
                                }
                            })
                        })
                    }
                })
                put("insights", JSONArray(result.insights))
                put("contextRetention", JSONObject(result.contextRetention as Map<*, *>))
            }
            return json(Response.Status.OK, obj)
        }

        private fun serveModels(): Response {
            val names = (PromptResultStore.results.keys +
                    com.google.mediapipe.examples.llminference.logic.Model.entries
                        .filter { AnalysisHistoryStore.has(context, it.name) }
                        .map { it.name }
            ).distinct()
            return json(Response.Status.OK, JSONArray(names))
        }

        private fun servePrompts(modelName: String): Response {
            val results = PromptResultStore.results[modelName]
                ?: AnalysisHistoryStore.load(context, modelName)
                ?: return json(
                    Response.Status.NOT_FOUND,
                    JSONObject().put("error", "No results for $modelName")
                )

            val arr = JSONArray().also { arr ->
                results.forEach { r ->
                    arr.put(JSONObject().apply {
                        put("dataset", r.promptItem.dataset)
                        put("subcategory", r.promptItem.subcategory)
                        put("type", r.promptItem.type)
                        put("chainId", r.promptItem.chainId ?: JSONObject.NULL)
                        put("chainPos", r.promptItem.chainPos ?: JSONObject.NULL)
                        put("prompt", r.promptItem.prompt)
                        put("expected", r.promptItem.expected ?: JSONObject.NULL)
                        put("output", r.output)
                        put("codeCorrect", r.codeCorrect ?: JSONObject.NULL)
                        put("benchmark", JSONObject().apply {
                            put("ttftMs", r.benchmark.ttftMs)
                            put("totalTimeMs", r.benchmark.totalTimeMs)
                            put("inputTokens", r.benchmark.inputTokens)
                            put("outputTokens", r.benchmark.outputTokens)
                            put("tps", r.benchmark.tps)
                            put("ramUsageDeltaMb", r.benchmark.ramUsageDeltaMb)
                            put("batteryDrop", r.benchmark.batteryDrop)
                        })
                    })
                }
            }
            return json(Response.Status.OK, arr)
        }

        private fun json(status: Response.Status, obj: JSONObject) =
            newFixedLengthResponse(status, "application/json", obj.toString(2))

        private fun json(status: Response.Status, arr: JSONArray) =
            newFixedLengthResponse(status, "application/json", arr.toString(2))
    }
}
