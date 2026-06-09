package com.google.mediapipe.examples.llminference.logic

import com.google.mediapipe.tasks.genai.llminference.LlmInference.Backend

enum class Runtime { MEDIAPIPE, LITERT_LM }

// NB: Make sure the filename is *unique* per model you use!
// Weight caching is currently based on filename alone.
data class Model(
    val name: String,
    val path: String,
    val url: String,
    val licenseUrl: String,
    val needsAuth: Boolean,
    val preferredBackend: Backend?,
    val thinking: Boolean,
    val temperature: Float,
    val topK: Int,
    val topP: Float,
    val runtime: Runtime = Runtime.MEDIAPIPE,
    val isDynamic: Boolean = false,
    val promptPrefix: String = ""
) {
    companion object {
        val GEMMA3_1B_IT_CPU = Model(
            name = "GEMMA3_1B_IT_CPU",
            path = "/data/local/tmp/Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task",
            url = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task",
            licenseUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT",
            needsAuth = true,
            preferredBackend = Backend.CPU,
            thinking = false,
            temperature = 1.0f,
            topK = 64,
            topP = 0.95f
        )
        val GEMMA_4_E2B_IT = Model(
            name = "GEMMA_4_E2B_IT",
            path = "/data/local/tmp/gemma-4-E2B-it.litertlm",
            url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            licenseUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm",
            needsAuth = true,
            preferredBackend = null,
            thinking = false,
            temperature = 1.0f,
            topK = 64,
            topP = 0.95f,
            runtime = Runtime.LITERT_LM
        )
        // Qwen3-0.6B — replaces the official Qwen3-4B build, whose 5.67 GB weights +
        // float32 KV cache exceeded this class of device (≈3 GB usable RAM) and was
        // OOM-killed during batch analysis. This keeps the same Qwen3 generation while
        // fitting comfortably in memory. The official litert-community Qwen3 line has no
        // mid-size (1.7B) build in a loadable format, and the community Qwen3.5-2B
        // bundle is rejected by the released litert-lm runtime, so 0.6B is the largest
        // app-loadable Qwen3 that runs reliably here.
        val QWEN3_0_6B = Model(
            name = "QWEN3_0_6B",
            path = "/data/local/tmp/Qwen3-0.6B.litertlm",
            url = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm",
            licenseUrl = "https://huggingface.co/litert-community/Qwen3-0.6B",
            needsAuth = false,
            preferredBackend = null,
            thinking = false,
            temperature = 0.7f,
            topK = 40,
            topP = 0.95f,
            runtime = Runtime.LITERT_LM,
            promptPrefix = "/no_think\n"
        )
        val DEEPSEEK_R1_DISTILL_QWEN_1_5_B = Model(
            name = "DEEPSEEK_R1_DISTILL_QWEN_1_5_B",
            path = "/data/local/tmp/DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv1280.task",
            url = "https://huggingface.co/litert-community/DeepSeek-R1-Distill-Qwen-1.5B/resolve/main/DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv1280.task",
            licenseUrl = "",
            needsAuth = false,
            preferredBackend = Backend.CPU,
            thinking = true,
            temperature = 0.6f,
            topK = 40,
            topP = 0.7f
        )
        val PHI_4_MINI_INSTRUCT = Model(
            name = "PHI_4_MINI_INSTRUCT",
            path = "/data/local/tmp/Phi-4-mini-instruct_multi-prefill-seq_q8_ekv1280.task",
            url = "https://huggingface.co/litert-community/Phi-4-mini-instruct/resolve/main/Phi-4-mini-instruct_multi-prefill-seq_q8_ekv1280.task",
            licenseUrl = "",
            needsAuth = false,
            // Phi-4-mini is the heaviest model here (3.8B, q8). On CPU its peak RSS is
            // ~5.3 GB (per the litert-community README's S24 Ultra benchmark), which
            // OOM-kills the process on this class of device. The GPU backend peaks at
            // ~4.1 GB (~1.2 GB lower), so it's used here to keep Phi-4 loadable. If the
            // device lacks a usable GPU/OpenCL delegate, engine creation throws a
            // catchable ModelLoadFailException (surfaced as a recoverable error, not a
            // native crash) — fall back to Backend.CPU in that case.
            preferredBackend = Backend.GPU,
            thinking = false,
            temperature = 0.6f,
            topK = 40,
            topP = 1.0f
        )

        val entries: List<Model> = listOf(
            GEMMA3_1B_IT_CPU,
            GEMMA_4_E2B_IT,
            QWEN3_0_6B,
            DEEPSEEK_R1_DISTILL_QWEN_1_5_B,
            PHI_4_MINI_INSTRUCT
        )
    }
}
