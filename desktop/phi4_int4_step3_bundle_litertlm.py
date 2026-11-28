# =============================================================================
# Phi-4-mini int4  |  STEP 3: bundle the .tflite into a .litertlm (same notebook)
# =============================================================================
# Wraps the int4 .tflite + Phi-4's HF tokenizer + chat template into ONE
# .litertlm file that the app's LiteRT-LM runtime (already used for Gemma-4 /
# Qwen3) can run. Run in the SAME Colab session as STEP 2h.
# =============================================================================

import os, json, glob, traceback

TFLITE = glob.glob("/content/out/*.tflite")[0]
print("tflite:", TFLITE, f"({os.path.getsize(TFLITE)/1e9:.2f} GB)")

# checkpoint dir (cached -> instant) for the HF tokenizer + chat template
from huggingface_hub import snapshot_download
CKPT = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")

# Phi-4-mini chat tokens (from its tokenizer_config.json chat_template):
#   <|user|>...<|end|>  <|assistant|>...<|end|> ; stops: <|end|>, <|endoftext|>
chat_template = None
try:
    with open(os.path.join(CKPT, "tokenizer_config.json")) as f:
        chat_template = json.load(f).get("chat_template")
except Exception as e:
    print("could not read chat_template:", e)

OUTLM = "/content/out/phi4_int4_ekv1280.litertlm"
os.makedirs("/content/lmwork", exist_ok=True)

from litert_torch.generative.utilities.converter import litertlm_builder
print("litertlm builder available:", litertlm_builder.is_litertlm_builder_available())

try:
    litertlm_builder.build_litertlm(
        tflite_model_path=TFLITE,
        workdir="/content/lmwork",
        output_path=OUTLM,
        context_length=1280,
        hf_tokenizer_model_path=CKPT,          # uses Phi-4's tokenizer.json
        user_prompt_prefix="<|user|>",
        user_prompt_suffix="<|end|>",
        model_prompt_prefix="<|assistant|>",
        model_prompt_suffix="<|end|>",
        stop_tokens=["<|end|>", "<|endoftext|>"],
        jinja_prompt_template=chat_template,    # faithful Phi-4 template
        llm_model_type="generic",
    )
    print("\n>>> OK:", OUTLM, f"({os.path.getsize(OUTLM)/1e9:.2f} GB)")
except Exception:
    traceback.print_exc()
    print("\n!!! build_litertlm failed -- paste this traceback; we'll either "
          "adjust the args or switch to the MediaPipe .task path.")

os.system("ls -la /content/out")
