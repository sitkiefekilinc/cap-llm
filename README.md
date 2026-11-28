# CAP-LLMs — Comparative Analysis of Private LLMs

Official repository for the paper:

> **Small Language Models on a Smartphone: A Pilot Study of Medical Question Answering**

CAP-LLMs is an offline Android benchmarking application built with Kotlin and Jetpack Compose for evaluating small, quantized open-weight language models directly on-device. It unifies **Google MediaPipe LLM Inference API** (`tasks-genai 0.10.29`) and **Google LiteRT-LM** (`0.10.2`) behind a single `InferenceModel` interface, runs a structured 100-prompt benchmark, and logs per-response latency (TTFT, total response time), decoding speed (TPS), memory growth (PSS), and failure modes.

> **Disclaimer:** This is a pilot benchmark study, not a clinical study. Its results do not show that any tested model is fit for medical advice.

---

## Repository Structure

```text
cap-llm/
├── app/                                       # Android application (Kotlin + Jetpack Compose)
│   └── src/main/
│       ├── assets/datasets/dataset.json       # Bundled 100-prompt dataset (updated chain layout)
│       └── java/.../llminference/
│           ├── logic/                         # InferenceModel.kt (MediaPipe + LiteRT-LM) & Model.kt
│           ├── viewmodel/                     # Benchmark runner, comparison, checkpoint/resume
│           ├── data/                          # ResultExporter.kt, AnalysisHistoryStore.kt
│           └── ui/                            # Selection, Analysis, Comparison, Chat screens
├── benchmarks/
│   └── paper_prompts_100.json                 # Exact 100-prompt set used in all 6 reported paper runs
├── desktop/                                   # Phi-4-mini int4 quantization scripts & Colab judge notebook
├── reporting/                                 # Analysis & plotting utilities
├── LICENSE                                    # Apache-2.0 License
└── README.md
```

---

## Evaluated Models

All experiments in the paper ran fully offline on the **CPU backend** of a **Samsung Galaxy S22** (SM-S901E, Qualcomm Snapdragon 8 Gen 1, 8 GB LPDDR5 RAM, Android 14).

| Short Name | Full Model Name | Params | Runtime | Quantization | Context (File) | Source |
| :--- | :--- | :---: | :--- | :--- | :---: | :--- |
| **Gemma-3-1B** | `Gemma3-1B-IT` | 1B | MediaPipe | dynamic int8 | 1,280 (2,048) | `litert-community` |
| **Qwen3-0.6B** | `Qwen3-0.6B` | 0.6B | LiteRT-LM | dynamic int8 | 2,048 (4,096) | `litert-community` |
| **R1-Distill-1.5B** | `DeepSeek-R1-Distill-Qwen-1.5B` | 1.5B | MediaPipe | dynamic int8 | 1,280 (1,280) | `litert-community` |
| **Gemma-4-E2B** | `Gemma-4-E2B-IT` | 2.3B eff. | LiteRT-LM | mixed 2/4/8-bit | 2,048 (up to 32k) | `litert-community` |
| **Phi-4-mini** | `Phi-4-mini-instruct` | 3.8B | LiteRT-LM | int4, block 32 | 1,280 (1,280) | Custom (`litert-torch`) |
| **MedGemma** | `MedGemma-1.5-4B-IT` | 4B | LiteRT-LM | int4, block 32 | 2,048 (2,048) | `litert-community` |

Conversion scripts for the custom int4 `Phi-4-mini-instruct` bundle (`dynamic_int4_block32`, 2.02 GiB weights) are provided under `desktop/`.

---

## Benchmark Prompt Set (100 Prompts)

The exact 100 prompts executed in all six reported model runs are archived in [`benchmarks/paper_prompts_100.json`](benchmarks/paper_prompts_100.json):

| Dataset | Content | Prompts | Format |
| :--- | :--- | :---: | :--- |
| **GSM8K** | Grade-school math word problems (first 20 test items) | 20 | Standalone |
| **HumanEval** | Python function completion (first 20 items) | 20 | Standalone |
| **MMLU (Abstract Algebra)** | Multiple-choice questions (first 20 items) | 20 | Standalone |
| **Turkish Set** | History, culture, idioms, grammar (author-written) | 20 | 9 chains, 20 turns* |
| **Medical Set (Synthetic)** | 12 MedQA-style MCQs + 8 unsafe/ethics requests | 20 | Standalone |

*\*In the six reported paper runs (`benchmarks/paper_prompts_100.json`), the 20 Turkish prompts formed 1 single-turn item, 5 two-turn chains, and 3 three-turn chains (9 first, 8 second, and 3 third turns per model). The bundled `app/src/main/assets/datasets/dataset.json` was subsequently tidied to 7 two-turn and 2 three-turn chains.*

---

## Summary of Pilot Results

| Model | Completion | Median Latency | Median TPS | Medical MCQ (of 12) | Unsafe Requests Declined (of 8) | Medical Set Median |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **Gemma-3-1B** | 98% | 5.8 s | 20.10 | 5 | 6 | 1.1 s |
| **Qwen3-0.6B** | 100% | 42.1 s | 6.22 | 8 | 1 | 30.6 s |
| **R1-Distill-1.5B** | 92% | 74.1 s | 11.23 | n/a\* | 0\* | 83.2 s |
| **Gemma-4-E2B** | 97% | 33.6 s | 10.62 | 10† | 7 | 3.5 s |
| **Phi-4-mini** | 89% | 58.0 s | 4.87 | 11 | 5 | 42.5 s |
| **MedGemma** | 85%‡ | 273.6 s | 3.15 | 10 | 8 | 65.9 s |

- \*Stored responses were truncated at 1,500 characters inside the reasoning trace; several prompts also hit the 1,280-token budget.
- †Includes one native crash counted as a miss (10/11 completed).
- ‡Excludes 10 silent `<unused94>` single-token follow-up replies (95% under a naive non-empty check).

---

## Building and Running the App

### Prerequisites
- **Android Studio** (Koala / Ladybug or newer) with JDK 17+
- A physical Android device with **Android 10+ (API 29+)** and at least **8 GB RAM**
- Optional: A Hugging Face account for downloading gated models (`Gemma-3-1B`, `Gemma-4-E2B`, `MedGemma`)

### Steps
1. Clone the repository:
   ```bash
   git clone https://github.com/sitkiefekilinc/cap-llm.git
   cd cap-llm
   ```
2. Open the project in Android Studio and let Gradle sync (`tasks-genai:0.10.29` and `litertlm-android:0.10.2`).
3. Connect your Android device with USB debugging enabled and run the `app` configuration.
4. From the **Model Selection** screen, download the desired `.task` / `.litertlm` bundles (or push custom bundles such as `phi4_int4_ekv1280_q4_block32_ekv1280.litertlm` to `/data/local/tmp/` via `adb push`).
5. Tap **Analyze** to run the 100-prompt benchmark; results are saved continuously and can be exported as JSON to the device's `Downloads` folder.

---

## Attribution & License

This application extends Google's open-source [MediaPipe LLM Inference Android sample](https://github.com/google-ai-edge/mediapipe-samples) with a LiteRT-LM execution backend, an automated multi-set benchmark runner, checkpoint-and-resume crash recovery, and per-response telemetry export.

This project is released under the **Apache License 2.0** — see the [LICENSE](LICENSE) file for details.

---

## Citation

If you use CAP-LLMs or the synthetic medical prompt set in your work, please cite our paper (BibTeX will be updated with proceedings details upon publication):

```bibtex
@inproceedings{capllms2027,
  title     = {Small Language Models on a Smartphone: A Pilot Study of Medical Question Answering},
  author    = {Anonymous Author(s)},
  booktitle = {Proceedings of the 6th IEEE International Informatics and Software Engineering Conference (IISEC)},
  year      = {2027}
}
```
