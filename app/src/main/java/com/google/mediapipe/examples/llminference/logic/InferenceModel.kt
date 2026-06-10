package com.google.mediapipe.examples.llminference.logic



import android.content.Context

import android.net.Uri

import android.os.BatteryManager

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



class ModelLoadFailException(message: String = "Failed to load model") : Exception(message)

class ModelSessionCreateFailException(message: String = "Failed to create model session") : Exception(message)



class InferenceModel private constructor(context: Context) {



    // ── MediaPipe backend ────────────────────────────────────────────────────

    private var llmInference: LlmInference? = null

    private var llmInferenceSession: LlmInferenceSession? = null



    // ── LiteRT-LM backend ────────────────────────────────────────────────────

    private var liteRtEngine: Engine? = null

    private var liteRtConversation: Conversation? = null



    private val TAG = "InferenceModel"

    private val modelAtInitialization = model

    val uiState = UiState(model.thinking)

    private var prefixApplied = false

    // Daemon thread that closes a conversation after timeout cancellation.
    // Because conversation.close() blocks until native inference completes,
    // callers can check isConversationCloseInProgress() to detect a broken session.
    @Volatile private var conversationCloseThread: Thread? = null

    fun isConversationCloseInProgress(): Boolean = conversationCloseThread?.isAlive == true



    init {

        val modelPath = modelPath(context)
        val exists = modelExists(context)
        Log.d(TAG, "Model '${model.name}' initialization: exists=$exists, path=$modelPath")

        if (!exists) {
            Log.w(TAG, "Model file not found at: $modelPath. Expected at: ${model.path}")
        } else {
            try {
                createEngine(context)
                createSession()
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to create engine/session: ${e.message}", e)
                throw e
            }
        }

    }



    // ── Engine / session creation ────────────────────────────────────────────



    private fun createEngine(context: Context) {

        when (model.runtime) {

            Runtime.MEDIAPIPE -> createMediaPipeEngine(context)

            Runtime.LITERT_LM -> createLiteRTEngine(context)

        }

    }



    private fun createMediaPipeEngine(context: Context) {

        val modelPath = modelPath(context)
        Log.d(TAG, "Creating MediaPipe engine with path: $modelPath")
        // maxTokens is the *total* session budget (input + accumulated output).
        // Multi-turn chain prompts reuse one session across turns, so a small
        // budget (was 200) overflows the KV cache on the 2nd turn and the native
        // generate call hangs deterministically. 1280 leaves room for several
        // turns of Turkish history/grammar chains plus their answers.
        val options = LlmInference.LlmInferenceOptions.builder()

            .setModelPath(modelPath)

            .setMaxTokens(model.maxTokens)

            .apply { model.preferredBackend?.let { setPreferredBackend(it) } }

            .build()

        try {

            llmInference = LlmInference.createFromOptions(context, options)
            Log.d(TAG, "MediaPipe engine created successfully")

        } catch (e: Throwable) { 
            Log.e(TAG, "MediaPipe engine creation failed: ${e.message}", e)
            throw ModelLoadFailException("MediaPipe engine creation failed: ${e.message}")
        }

    }

    private fun createLiteRTEngine(context: Context) {

        val modelPath = modelPath(context)
        Log.d(TAG, "LiteRT-LM: creating EngineConfig, modelPath=$modelPath, model=${model.name}")

        // Total context budget; also bounds the KV cache the runtime grows during
        // generation. Per-model now: Gemma-4-E2B and Qwen3-0.6B are memory-safe at
        // 2048, but the self-quantized int4 Phi-4 .litertlm was built with
        // kv_cache_max_len=1280, so it must request 1280 here or the runtime
        // over-allocates past the model's KV graph and the generate call fails.
        val maxTokensForModel = model.maxTokens

        val config = EngineConfig(

            modelPath = modelPath,

            backend = Backend.CPU(),

            visionBackend = null,

            audioBackend = null,

            maxNumTokens = maxTokensForModel,

            cacheDir = context.cacheDir.absolutePath

        )

        try {

            Log.d(TAG, "LiteRT-LM: calling Engine(config) with maxTokens=$maxTokensForModel")

            val engine = Engine(config)

            Log.d(TAG, "LiteRT-LM: Engine created, calling initialize()")

            engine.initialize()

            Log.d(TAG, "LiteRT-LM: initialize() done successfully")

            liteRtEngine = engine

        } catch (e: Throwable) {

            Log.e(TAG, "LiteRT-LM: engine init failed: ${e::class.simpleName} ${e.message}", e)
            val errorMsg = "LiteRT-LM Engine init failed for ${model.name}: ${e.javaClass.simpleName} - ${e.message}"
            throw ModelLoadFailException(errorMsg)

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
            Log.d(TAG, "MediaPipe session created successfully")

        } catch (e: Throwable) { 
            Log.e(TAG, "MediaPipe session creation failed: ${e.message}", e)
            throw ModelSessionCreateFailException("MediaPipe session creation failed: ${e.message}")
        }

    }



    private fun createLiteRTConversation() {

        val engine = liteRtEngine
        if (engine == null) {
            Log.w(TAG, "LiteRT-LM: Engine is null, cannot create conversation")
            return
        }

        val sampler = SamplerConfig(

            topK = model.topK,

            topP = model.topP.toDouble(),

            temperature = model.temperature.toDouble()

        )

        try {

            Log.d(TAG, "LiteRT-LM: creating conversation for model ${model.name}")

            liteRtConversation = engine.createConversation(ConversationConfig(samplerConfig = sampler))

            Log.d(TAG, "LiteRT-LM: conversation created OK")

        } catch (e: Throwable) {

            Log.e(TAG, "LiteRT-LM: conversation create failed: ${e::class.simpleName} ${e.message}", e)
            val errorMsg = "LiteRT-LM Conversation creation failed for ${model.name}: ${e.javaClass.simpleName} - ${e.message}"
            throw ModelSessionCreateFailException(errorMsg)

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

                Log.d(TAG, "LiteRT-LM: Resetting session for ${model.name}")
                // Must ensure the old conversation is fully closed before creating a new
                // one — LiteRT allows only one conversation at a time.
                // If a daemon thread is closing a previous conversation, wait briefly.
                // Callers should check isConversationCloseInProgress() first and avoid
                // calling resetSession() when the thread is still alive after a timeout.
                conversationCloseThread?.let { t ->
                    Log.d(TAG, "LiteRT-LM: Waiting for previous conversation close thread...")
                    t.join(30_000L)
                    conversationCloseThread = null
                    Log.d(TAG, "LiteRT-LM: Previous conversation close thread done/timed-out")
                }

                try {
                    liteRtConversation?.close()
                } catch (e: Throwable) {
                    Log.w(TAG, "Error closing conversation: ${e.message}")
                }
                liteRtConversation = null

                try {
                    System.gc()
                    Thread.sleep(500)
                } catch (e: InterruptedException) {
                    Log.w(TAG, "Interrupted during GC/sleep: ${e.message}")
                }

                try {
                    createLiteRTConversation()
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to recreate conversation: ${e.message}", e)
                    throw e
                }

            }

        }

    }



    // ── Memory measurement ────────────────────────────────────────────────────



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



    // ── Inference ────────────────────────────────────────────────────────────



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
                if (conversation == null) {
                    Log.w(TAG, "LiteRT-LM: Conversation is null, cannot generate response")
                    continuation.cancel()
                    return@suspendCancellableCoroutine
                }

                continuation.invokeOnCancellation {
                    // close() can block while native inference is running — use a daemon
                    // thread. Store the reference so resetSession() can join() it before
                    // creating a new conversation (LiteRT allows only one at a time).
                    val t = Thread { runCatching { conversation.close() } }
                        .also { it.isDaemon = true }
                    conversationCloseThread = t
                    t.start()
                    liteRtConversation = null
                }

                val actualPrompt = if (!prefixApplied && model.promptPrefix.isNotEmpty()) {
                    prefixApplied = true
                    model.promptPrefix + prompt
                } else prompt

                val fullResponse = StringBuilder()

                Log.d(TAG, "LiteRT-LM: Sending message for ${model.name}, prompt length=${actualPrompt.length}")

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

                        Log.d(TAG, "LiteRT-LM: Response complete for ${model.name}, time=${totalTime}ms, tokens=${outputTokens}")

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

                        Log.e(TAG, "LiteRT-LM suspend error for ${model.name}: ${e.message}", e)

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

                val conversation = liteRtConversation
                if (conversation == null) {
                    Log.w(TAG, "LiteRT-LM: Conversation is null in generateResponseWithMetrics")
                    return null
                }

                val actualPrompt = if (!prefixApplied && model.promptPrefix.isNotEmpty()) {
                    prefixApplied = true
                    model.promptPrefix + prompt
                } else prompt

                Log.d(TAG, "LiteRT-LM: Sending message in generateResponseWithMetrics for ${model.name}")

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

                        Log.d(TAG, "LiteRT-LM: Response done in generateResponseWithMetrics, time=${totalTime}ms")

                        onResult(BenchmarkResult(

                            modelName = model.name, prompt = prompt,

                            ttftMs = firstTokenTime, totalTimeMs = totalTime,

                            inputTokens = 0, outputTokens = outputTokens,

                            tps = if (genSec > 0) outputTokens / genSec else 0.0,

                            ramUsageDeltaMb = max(0, endRam - startRam),

                            batteryDrop = batteryDrop(startBattery, endBattery)

                        ))

                    }

                    override fun onError(e: Throwable) { 
                        Log.e(TAG, "LiteRT-LM error in generateResponseWithMetrics for ${model.name}: ${e.message}", e) 
                    }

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

        Log.d(TAG, "Closing InferenceModel for ${model.name}")

        try {
            llmInferenceSession?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing llmInferenceSession: ${e.message}")
        }

        try {
            llmInference?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing llmInference: ${e.message}")
        }

        try {
            liteRtConversation?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing liteRtConversation: ${e.message}")
        }

        liteRtConversation = null

        try {
            liteRtEngine?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing liteRtEngine: ${e.message}")
        }

        liteRtEngine = null

        instance = null
        Log.d(TAG, "InferenceModel closed successfully")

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



        private fun findModelFile(context: Context, urlFileName: String): File? {
            if (urlFileName.isEmpty()) return null
            // A valid model file must be at least 1 MB; zero-byte or truncated files are ignored.
            fun File.isValidModel() = exists() && length() > 1_048_576L

            val externalDir = context.getExternalFilesDir(null)
            if (externalDir != null) {
                val f = File(externalDir, urlFileName)
                if (f.isValidModel()) return f
            }
            val f = File(context.filesDir, urlFileName)
            if (f.isValidModel()) return f
            return null
        }

        fun modelPath(context: Context): String {
            val urlFileName = Uri.parse(model.url).lastPathSegment ?: ""
            return findModelFile(context, urlFileName)?.absolutePath ?: model.path
        }

        fun modelExists(context: Context): Boolean = File(modelPath(context)).exists()

        fun modelExistsFor(context: Context, target: Model): Boolean {
            val urlFileName = Uri.parse(target.url).lastPathSegment ?: ""
            return findModelFile(context, urlFileName) != null
        }

        fun closeIfExists() {
            instance?.close()
        }

    }

}