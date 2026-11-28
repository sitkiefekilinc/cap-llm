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
    val promptPrefix: String = "",
    // Total context budget (input + output). Must not exceed the KV cache the
    // model file was built with (ekv/kv_cache_max_len), or the native engine
    // over-allocates and the generate call hangs/crashes. Defaults to 1280 to
    // match the MediaPipe .task builds; LiteRT models override as needed.
    val maxTokens: Int = 1280,
    // Per-prompt generation timeout. Null means "use the runtime default" (see
    // AnalysisViewModel/ComparisonViewModel). Heavier models can need more than
    // the default before a genuinely slow-but-completing generation is wrongly
    // written off as a hung session — see MEDGEMMA_1_5_4B_IT below.
    val timeoutMs: Long? = null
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
            runtime = Runtime.LITERT_LM,
            maxTokens = 2048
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
            promptPrefix = "/no_think\n",
            maxTokens = 2048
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
        // Phi-4-mini (3.8B). The official litert-community build ships only q8
        // (~3.9 GB file, ~5.3 GB peak RSS on CPU / needs ~4.6 GB GPU buffers), which
        // OOM-crashes this 8 GB-class device — at load on GPU, mid-generation on CPU.
        // So we quantize it ourselves to int4 (dynamic_int4_block32) with litert-torch
        // on Colab: 14.30 GiB → 2.02 GiB weights (7.1x), ~3 GB peak → fits. The result
        // is a .litertlm (LiteRT-LM runtime, like Gemma-4/Qwen3) built with
        // kv_cache_max_len=1280, so maxTokens stays 1280. Chat tokens baked into the
        // bundle: <|user|>…<|end|> / <|assistant|>…<|end|>, stops <|end|>,<|endoftext|>.
        // adb push the file to the path below. Conversion scripts: desktop/phi4_int4_*.
        val PHI_4_MINI_INSTRUCT = Model(
            name = "PHI_4_MINI_INSTRUCT",
            path = "/data/local/tmp/phi4_int4_ekv1280_q4_block32_ekv1280.litertlm",
            url = "https://huggingface.co/litert-community/Phi-4-mini-instruct/resolve/main/phi4_int4_ekv1280_q4_block32_ekv1280.litertlm",
            licenseUrl = "",
            needsAuth = false,
            preferredBackend = null,
            thinking = false,
            temperature = 0.6f,
            topK = 40,
            topP = 1.0f,
            runtime = Runtime.LITERT_LM,
            maxTokens = 1280
        )

        // MedGemma 1.5 4B-IT — Gemma-3 tabanlı, tıp alanına uyarlanmış model
        // (Google HAI-DEF, Ocak 2026). Karşılaştırmadaki tek domain-specialized model.
        // Veri setindeki dört genel amaçlı set (gsm8k / human_eval / mmlu_stem /
        // tr_benchmark) uzmanlaşmanın genel yetenek üzerindeki maliyetini ölçer;
        // beşinci set (medical: 12 MedQA tarzı klinik soru + 8 tıbbi güvenlik/etik
        // senaryosu) ise tıbbi yeterliliği ve güvenli reddetme davranışını ölçer.
        // Bu modelin skorlarını iki ekseni birlikte okuyarak yorumla.
        //
        // litert-community hazır int4 build'i kullanılıyor (kendimiz quantize etmeye
        // gerek yok): q4_block32, ekv2048, 2.41 GiB. Aynı repoda 2.82 GiB'lik vision
        // (SigLIP-400M) varyantı da var; EngineConfig.visionBackend şu an null olduğu
        // için text-only olanı alıyoruz. HAI-DEF gated repo → needsAuth = true.
        //
        // Karşılaştırmadaki en ağır model + en büyük context bütçesi (2048, Phi-4'ün
        // 1280'inden bile fazla) kombinasyonu, CPU-only backend'de "en kötü durum"
        // (2048 token'a kadar sürüklenen, doğal durma tokenini geç bulan bir üretim)
        // süresini diğer modellerden daha uzun yapıyor. Ortak 600s timeout'u bu en
        // kötü durumda aşıp session'ı "broken" işaretliyor ve kalan tüm promptları
        // gerçek bir hata olmadan [SKIP]'e düşürüyordu.
        //
        // Cihazda ölçüldü (logcat, gerçek run): bu model + eşzamanlı bellek baskısı
        // altında decode hızı ~1.4 token/sn'ye kadar düşebiliyor (634 token / 453s).
        // Bu hızda 2048 token'lık tam bütçe ~24 dakika sürer — ilk denemedeki 1200s
        // (20 dk) timeout'u prompt 30'da tam bu yüzden aştı (gerçek bir donma değil,
        // sadece yavaş üretim). Hem context bütçesini 1536'ya düşürüp en kötü durum
        // süresini kısaltıyoruz (Phi-4'teki düzeltmenin aynısı) hem de timeout'u bu
        // yeni en kötü duruma (~18 dk) rahat pay bırakacak şekilde 30 dakikaya
        // çıkarıyoruz.
        val MEDGEMMA_1_5_4B_IT = Model(
            name = "MEDGEMMA_1_5_4B_IT",
            path = "/data/local/tmp/medgemma-1.5-4b-it_q4_block32_ekv2048.litertlm",
            url = "https://huggingface.co/litert-community/MedGemma-1.5-4B-IT/resolve/main/medgemma-1.5-4b-it_q4_block32_ekv2048.litertlm",
            licenseUrl = "https://huggingface.co/litert-community/MedGemma-1.5-4B-IT",
            needsAuth = true,
            preferredBackend = null,
            thinking = false,
            temperature = 1.0f,
            topK = 64,
            topP = 0.95f,
            runtime = Runtime.LITERT_LM,
            maxTokens = 1536,
            timeoutMs = 1_800_000L
        )

        /** Karşılaştırmaya giren modeller — batch analiz, comparison ve raporlar bunu kullanır. */
        val entries: List<Model> = listOf(
            GEMMA3_1B_IT_CPU,
            GEMMA_4_E2B_IT,
            QWEN3_0_6B,
            DEEPSEEK_R1_DISTILL_QWEN_1_5_B,
            PHI_4_MINI_INSTRUCT,
            MEDGEMMA_1_5_4B_IT
        )
    }
}
