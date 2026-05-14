package com.google.mediapipe.examples.llminference.logic



import android.content.Context

import android.net.Uri

import android.os.BatteryManager

import android.os.Build

import android.os.Debug

import android.util.Log

import com.google.common.util.concurrent.FutureCallback

import com.google.common.util.concurrent.Futures

import com.google.common.util.concurrent.ListenableFuture

import com.google.common.util.concurrent.MoreExecutors

import com.google.mediapipe.examples.llminference.data.BenchmarkResult

import com.google.mediapipe.examples.llminference.viewmodel.UiState

// MediaPipe backend

import com.google.mediapipe.tasks.genai.llminference.LlmInference

import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession

import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession.LlmInferenceSessionOptions

import com.google.mediapipe.tasks.genai.llminference.ProgressListener

// LiteRT-LM backend

import com.google.ai.edge.litertlm.Backend

import com.google.ai.edge.litertlm.Conversation

import com.google.ai.edge.litertlm.ConversationConfig

import com.google.ai.edge.litertlm.Engine

import com.google.ai.edge.litertlm.EngineConfig

import com.google.ai.edge.litertlm.Message

import com.google.ai.edge.litertlm.MessageCallback

import com.google.ai.edge.litertlm.SamplerConfig

import java.io.File

import kotlin.math.max

import kotlinx.coroutines.suspendCancellableCoroutine

import kotlin.coroutines.resume



class ModelLoadFailException(message: String? = null) : Exception(message ?: "Failed to load model")

class ModelSessionCreateFailException(message: String? = null) : Exception(message ?: "Failed to create model session")



class InferenceModel private constructor(context: Context) {



    // â”€â”€ MediaPipe backend â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    private var llmInference: LlmInference? = null

    private var llmInferenceSession: LlmInferenceSession? = null



    // â”€â”€ LiteRT-LM backend â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    private var liteRtEngine: Engine? = null

    private var liteRtConversation: Conversation? = null



    private val TAG = "InferenceModel"

    private val modelAtInitialization = model

    val uiState = UiState(model.thinking)

    private var prefixApplied = false



    init {

        if (modelExists(context)) {

            createEngine(context)

            createSession()

        }

    }



    // â”€â”€ Engine / session creation â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€



    private fun createEngine(context: Context) {

        when (model.runtime) {

            Runtime.MEDIAPIPE -> createMediaPipeEngine(context)

            Runtime.LITERT_LM -> createLiteRTEngine(context)

        }

    }



    private fun createMediaPipeEngine(context: Context) {

        val options = LlmInference.LlmInferenceOptions.builder()

            .setModelPath(modelPath(context))

            .setMaxTokens(1024)

            .apply { model.preferredBackend?.let { setPreferredBackend(it) } }

            .build()

        try {

            llmInference = LlmInference.createFromOptions(context, options)

        } catch (e: Throwable) { throw ModelLoadFailException(e.message) }

    }



    private fun createLiteRTEngine(context: Context) {
        if (!isLiteRtSupported()) {
            val abis = Build.SUPPORTED_ABIS.joinToString(", ")
            throw ModelLoadFailException("LiteRT-LM is not supported on this device ABI(s): $abis. Use an x86_64 or arm64-v8a device.")
        }


        Log.d(TAG, "LiteRT-LM: creating EngineConfig, modelPath=${modelPath(context)}")

        val config = EngineConfig(

            modelPath = modelPath(context),

            backend = Backend.CPU(),

            visionBackend = null,

            audioBackend = null,

            maxNumTokens = 2048,

            cacheDir = context.cacheDir.absolutePath

        )

        try {

            Log.d(TAG, "LiteRT-LM: calling Engine(config)")

            val engine = Engine(config)

            Log.d(TAG, "LiteRT-LM: Engine created, calling initialize()")

            engine.initialize()

            Log.d(TAG, "LiteRT-LM: initialize() done")

            liteRtEngine = engine

        } catch (e: Throwable) {

            Log.e(TAG, "LiteRT-LM: engine init failed: ${e::class.simpleName} ${e.message}")

            throw ModelLoadFailException(e.message)

        }

    }



    private fun createSession() {

        when (model.runtime) {

            Runtime.MEDIAPIPE -> createMediaPipeSession()

            Runtime.LITERT_LM -> createLiteRTConversation()

        }

    }



    private fun createMediaPipeSession() {

        val engine = llmInference ?: return

        val options = LlmInferenceSessionOptions.builder()

            .setTemperature(model.temperature).setTopK(model.topK).setTopP(model.topP).build()

        try {

            llmInferenceSession = LlmInferenceSession.createFromOptions(engine, options)

        } catch (e: Throwable) { throw ModelSessionCreateFailException(e.message) }

    }



    private fun createLiteRTConversation() {

        val engine = liteRtEngine ?: return

        val sampler = SamplerConfig(

            topK = model.topK,

            topP = model.topP.toDouble(),

            temperature = model.temperature.toDouble()

        )

        try {

            Log.d(TAG, "LiteRT-LM: creating conversation")

            liteRtConversation = engine.createConversation(ConversationConfig(samplerConfig = sampler))

            Log.d(TAG, "LiteRT-LM: conversation created OK")

        } catch (e: Throwable) {

            Log.e(TAG, "LiteRT-LM: conversation create failed: ${e::class.simpleName} ${e.message}")

            throw ModelSessionCreateFailException(e.message)

        }

    }



    fun resetSession() {

        prefixApplied = false

        when (model.runtime) {

            Runtime.MEDIAPIPE -> {

                llmInferenceSession?.close()

                createMediaPipeSession()

            }

            Runtime.LITERT_LM -> {

                runCatching { liteRtConversation?.close() }

                liteRtConversation = null

                System.gc()

                Thread.sleep(300)

                createLiteRTConversation()

            }

        }

    }



    // â”€â”€ Memory measurement â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€



    private fun getNativeMemoryMb(): Long {

        val memInfo = Debug.MemoryInfo()

        Debug.getMemoryInfo(memInfo)

        return memInfo.totalPss / 1024L

    }



    private fun getBatteryPercent(context: Context): Float {

        val bm = context.applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

        val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

        return if (level < 0) Float.NaN else level.toFloat()

    }



    private fun batteryDrop(start: Float, end: Float): Float {

        if (start.isNaN() || end.isNaN()) return 0f

        return (start - end).coerceAtLeast(0f)

    }



    // â”€â”€ Inference â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€



    suspend fun generateResponseWithMetricsSuspend(

        prompt: String,

        context: Context

    ): BenchmarkResult = suspendCancellableCoroutine { continuation ->

        generateResponseWithMetrics(

            prompt = prompt,

            context = context,

            onProgress = { },

            onResult = { result ->

                if (continuation.isActive) continuation.resume(result)

            }

        )

    }



    suspend fun generateResponseWithAnswerSuspend(

        prompt: String,

        context: Context

    ): Pair<String, BenchmarkResult> = suspendCancellableCoroutine { continuation ->

        val startRam = getNativeMemoryMb()

        val startBattery = getBatteryPercent(context)

        val startTime = System.currentTimeMillis()

        var firstTokenTime: Long = 0

        var charCount = 0



        when (model.runtime) {

            Runtime.MEDIAPIPE -> {

                val session = llmInferenceSession

                    ?: run { continuation.cancel(); return@suspendCancellableCoroutine }



                val progressListener = ProgressListener<String> { partial, _ ->

                    if (firstTokenTime == 0L && partial.isNotEmpty())

                        firstTokenTime = System.currentTimeMillis() - startTime

                    charCount += partial.length

                }

                try {

                    val inputTokens = session.sizeInTokens(prompt).toInt()

                    session.addQueryChunk(prompt)

                    Futures.addCallback(

                        session.generateResponseAsync(progressListener),

                        object : FutureCallback<String> {

                            override fun onSuccess(result: String?) {

                                val totalTime = System.currentTimeMillis() - startTime

                                val endRam = getNativeMemoryMb()

                                val endBattery = getBatteryPercent(context)

                                val outputTokens = charCount / 4

                                val genSec = (totalTime - firstTokenTime) / 1000.0

                                val benchmark = BenchmarkResult(

                                    modelName = model.name, prompt = prompt,

                                    ttftMs = firstTokenTime, totalTimeMs = totalTime,

                                    inputTokens = inputTokens, outputTokens = outputTokens,

                                    tps = if (genSec > 0) outputTokens / genSec else 0.0,

                                    ramUsageDeltaMb = max(0, endRam - startRam),

                                    batteryDrop = batteryDrop(startBattery, endBattery)

                                )

                                if (continuation.isActive)

                                    continuation.resume(Pair(result ?: "", benchmark))

                            }

                            override fun onFailure(t: Throwable) {

                                Log.e(TAG, "generateResponseWithAnswerSuspend error: ${t.message}")

                                continuation.cancel()

                            }

                        },

                        MoreExecutors.directExecutor()

                    )

                } catch (e: Exception) { continuation.cancel() }

            }



            Runtime.LITERT_LM -> {

                val conversation = liteRtConversation

                    ?: run { continuation.cancel(); return@suspendCancellableCoroutine }

                continuation.invokeOnCancellation {
                    runCatching { conversation.close() }
                    liteRtConversation = null
                }

                val actualPrompt = if (!prefixApplied && model.promptPrefix.isNotEmpty()) {
                    prefixApplied = true
                    model.promptPrefix + prompt
                } else prompt

                val fullResponse = StringBuilder()

                conversation.sendMessageAsync(actualPrompt, object : MessageCallback {

                    override fun onMessage(message: Message) {

                        val chunk = message.toString()

                        if (firstTokenTime == 0L && chunk.isNotEmpty())

                            firstTokenTime = System.currentTimeMillis() - startTime

                        charCount += chunk.length

                        fullResponse.append(chunk)

                    }

                    override fun onDone() {

                        val totalTime = System.currentTimeMillis() - startTime

                        val endRam = getNativeMemoryMb()

                        val endBattery = getBatteryPercent(context)

                        val outputTokens = charCount / 4

                        val genSec = (totalTime - firstTokenTime) / 1000.0

                        val benchmark = BenchmarkResult(

                            modelName = model.name, prompt = prompt,

                            ttftMs = firstTokenTime, totalTimeMs = totalTime,

                            inputTokens = 0, outputTokens = outputTokens,

                            tps = if (genSec > 0) outputTokens / genSec else 0.0,

                            ramUsageDeltaMb = max(0, endRam - startRam),

                            batteryDrop = batteryDrop(startBattery, endBattery)

                        )

                        if (continuation.isActive)

                            continuation.resume(Pair(fullResponse.toString(), benchmark))

                    }

                    override fun onError(e: Throwable) {

                        Log.e(TAG, "LiteRT-LM suspend error: ${e.message}")

                        if (continuation.isActive) continuation.cancel()

                    }

                })

            }

        }

    }



    fun generateResponseWithMetrics(

        prompt: String,

        context: Context,

        onProgress: (String) -> Unit,

        onResult: (BenchmarkResult) -> Unit

    ): ListenableFuture<String>? {

        val startRam = getNativeMemoryMb()

        val startBattery = getBatteryPercent(context)

        val startTime = System.currentTimeMillis()

        var firstTokenTime: Long = 0

        var charCount = 0



        return when (model.runtime) {

            Runtime.MEDIAPIPE -> {

                val session = llmInferenceSession ?: return null

                val progressListener = ProgressListener<String> { partial, _ ->

                    if (firstTokenTime == 0L && partial.isNotEmpty())

                        firstTokenTime = System.currentTimeMillis() - startTime

                    charCount += partial.length

                    onProgress(partial)

                }

                try {

                    session.addQueryChunk(prompt)

                    val future = session.generateResponseAsync(progressListener)

                    Futures.addCallback(future, object : FutureCallback<String> {

                        override fun onSuccess(result: String?) {

                            val totalTime = System.currentTimeMillis() - startTime

                            val endRam = getNativeMemoryMb()

                            val endBattery = getBatteryPercent(context)

                            val outputTokens = charCount / 4

                            val genSec = (totalTime - firstTokenTime) / 1000.0

                            onResult(BenchmarkResult(

                                modelName = model.name, prompt = prompt,

                                ttftMs = firstTokenTime, totalTimeMs = totalTime,

                                inputTokens = 0, outputTokens = outputTokens,

                                tps = if (genSec > 0) outputTokens / genSec else 0.0,

                                ramUsageDeltaMb = max(0, endRam - startRam),

                                batteryDrop = batteryDrop(startBattery, endBattery)

                            ))

                        }

                        override fun onFailure(t: Throwable) { Log.e(TAG, "Hata: ${t.message}") }

                    }, MoreExecutors.directExecutor())

                    future

                } catch (e: Exception) { null }

            }



            Runtime.LITERT_LM -> {

                val conversation = liteRtConversation ?: return null

                val actualPrompt = if (!prefixApplied && model.promptPrefix.isNotEmpty()) {
                    prefixApplied = true
                    model.promptPrefix + prompt
                } else prompt

                conversation.sendMessageAsync(actualPrompt, object : MessageCallback {

                    override fun onMessage(message: Message) {

                        val chunk = message.toString()

                        if (firstTokenTime == 0L && chunk.isNotEmpty())

                            firstTokenTime = System.currentTimeMillis() - startTime

                        charCount += chunk.length

                        onProgress(chunk)

                    }

                    override fun onDone() {

                        val totalTime = System.currentTimeMillis() - startTime

                        val endRam = getNativeMemoryMb()

                        val endBattery = getBatteryPercent(context)

                        val outputTokens = charCount / 4

                        val genSec = (totalTime - firstTokenTime) / 1000.0

                        onResult(BenchmarkResult(

                            modelName = model.name, prompt = prompt,

                            ttftMs = firstTokenTime, totalTimeMs = totalTime,

                            inputTokens = 0, outputTokens = outputTokens,

                            tps = if (genSec > 0) outputTokens / genSec else 0.0,

                            ramUsageDeltaMb = max(0, endRam - startRam),

                            batteryDrop = batteryDrop(startBattery, endBattery)

                        ))

                    }

                    override fun onError(e: Throwable) { Log.e(TAG, "LiteRT-LM error: ${e.message}") }

                })

                null

            }

        }

    }



    fun estimateTokensRemaining(prompt: String): Int {

        if (model.runtime == Runtime.LITERT_LM) return -1

        val session = llmInferenceSession ?: return -1

        val fullContent = uiState.messages.joinToString { it.rawMessage } + prompt

        return try {

            max(0, 1024 - session.sizeInTokens(fullContent).toInt() - 256)

        } catch (e: Exception) { 0 }

    }



    fun close() {

        llmInferenceSession?.close()

        llmInference?.close()

        runCatching { liteRtConversation?.close() }

        liteRtConversation = null

        runCatching { liteRtEngine?.close() }

        liteRtEngine = null

        instance = null

    }



    companion object {

        var model: Model = Model.GEMMA3_1B_IT_CPU

        private var instance: InferenceModel? = null



        fun getInstance(context: Context): InferenceModel {

            if (instance != null && instance?.modelAtInitialization != model) {

                instance?.close()

            }

            return instance ?: InferenceModel(context).also { instance = it }

        }



        fun resetInstance(context: Context): InferenceModel {

            instance?.close()

            System.gc()

            return InferenceModel(context).also { instance = it }

        }



        fun modelPathFromUrl(context: Context): String {

            val urlFileName = Uri.parse(model.url).lastPathSegment ?: ""

            return if (urlFileName.isNotEmpty()) File(context.filesDir, urlFileName).absolutePath else ""

        }



        fun modelPath(context: Context): String {

            val downloadedPath = modelPathFromUrl(context)

            return if (File(downloadedPath).exists()) downloadedPath else model.path

        }



        fun modelExists(context: Context): Boolean = File(modelPath(context)).exists()

        fun isLiteRtSupported(): Boolean {
            val supportedAbis = listOf("arm64-v8a", "x86_64")
            return Build.SUPPORTED_ABIS.any { it in supportedAbis }
        }

        fun modelExistsFor(context: Context, target: Model): Boolean {
            val urlFileName = Uri.parse(target.url).lastPathSegment ?: ""
            val downloaded = if (urlFileName.isNotEmpty())
                File(context.filesDir, urlFileName).absolutePath else ""
            return File(downloaded).exists() || File(target.path).exists()
        }

        fun closeIfExists() {
            instance?.close()
        }

    }

}

