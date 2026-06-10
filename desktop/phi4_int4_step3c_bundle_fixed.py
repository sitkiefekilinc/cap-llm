# =============================================================================
# Phi-4-mini int4 | STEP 3c: build .litertlm (FIXED: output_path = a directory)
# =============================================================================
# Source shows: file_name = <tflite stem>.litertlm, written to
# os.path.join(output_path, file_name) -> output_path MUST be a DIRECTORY.
# Using explicit prompt_templates (prefix/suffix) only -- the stable path the
# app's LiteRT-LM runtime uses for Gemma-4 / Qwen3 -- no jinja ambiguity.
# Same Colab session as STEP 2h.
# =============================================================================

import os, glob

TFLITE = glob.glob("/content/out/*.tflite")[0]
print("tflite:", TFLITE, f"({os.path.getsize(TFLITE)/1e9:.2f} GB)")

from huggingface_hub import snapshot_download
CKPT = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")

OUTDIR = "/content/out"            # DIRECTORY (the fix)
os.makedirs("/content/lmwork", exist_ok=True)

from litert_torch.generative.utilities.converter import litertlm_builder
assert litertlm_builder.is_litertlm_builder_available()

litertlm_builder.build_litertlm(
    tflite_model_path=TFLITE,
    workdir="/content/lmwork",
    output_path=OUTDIR,                       # <-- directory, not a file
    context_length=1280,
    hf_tokenizer_model_path=CKPT,             # Phi-4's tokenizer.json
    user_prompt_prefix="<|user|>",
    user_prompt_suffix="<|end|>",
    model_prompt_prefix="<|assistant|>",
    model_prompt_suffix="<|end|>",
    stop_tokens=["<|end|>", "<|endoftext|>"],
    llm_model_type="generic",
)

lm = glob.glob("/content/out/*.litertlm")
if lm:
    print(f"\n>>> OK: {lm[0]} ({os.path.getsize(lm[0])/1e9:.2f} GB)")
os.system("ls -la /content/out")
