# =============================================================================
# Phi-4-mini int4 | STEP 3e: RECOVERY — re-bundle .litertlm from the saved .tflite
# =============================================================================
# Colab /content is wiped when the session ends, so the .litertlm was lost. But
# the expensive 28-min conversion output (the .tflite) is safe on your PC. This
# re-creates the .litertlm WITHOUT re-converting: it reads the .tflite from your
# Google Drive, downloads only the tiny tokenizer.json, bundles, and writes the
# .litertlm straight back to Drive (so it persists this time).
#
# BEFORE running: upload phi4_int4_ekv1280_q4_block32_ekv1280.tflite to your
# Drive's "My Drive" root. Any free Colab runtime works (bundling is light).
# =============================================================================

import os, glob, sys, subprocess

from google.colab import drive
drive.mount('/content/drive')

# locate the .tflite in My Drive
cands = glob.glob('/content/drive/MyDrive/**/*.tflite', recursive=True)
cands = [c for c in cands if 'phi4' in os.path.basename(c).lower()]
assert cands, ("No phi4 .tflite found in My Drive. Upload "
               "phi4_int4_ekv1280_q4_block32_ekv1280.tflite to Drive first.")
TFLITE = cands[0]
print("tflite on Drive:", TFLITE, f"({os.path.getsize(TFLITE)/1e9:.2f} GB)")

# deps for the bundler (light; no torch upgrade needed for bundling)
subprocess.run([sys.executable, "-m", "pip", "install", "-q",
                "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"],
               check=False)

# only the tokenizer.json (~few MB), NOT the 7.69 GB checkpoint
from huggingface_hub import hf_hub_download
TOKENIZER = hf_hub_download(repo_id="microsoft/Phi-4-mini-instruct",
                            filename="tokenizer.json")
print("tokenizer:", TOKENIZER)

OUTDIR = "/content/drive/MyDrive"     # write .litertlm straight to Drive
os.makedirs("/content/lmwork", exist_ok=True)

from litert_torch.generative.utilities.converter import litertlm_builder
assert litertlm_builder.is_litertlm_builder_available()

litertlm_builder.build_litertlm(
    tflite_model_path=TFLITE,
    workdir="/content/lmwork",
    output_path=OUTDIR,
    context_length=1280,
    hf_tokenizer_model_path=TOKENIZER,
    user_prompt_prefix="<|user|>",
    user_prompt_suffix="<|end|>",
    model_prompt_prefix="<|assistant|>",
    model_prompt_suffix="<|end|>",
    stop_tokens=["<|end|>", "<|endoftext|>"],
    llm_model_type="generic",
)

lm = glob.glob('/content/drive/MyDrive/*.litertlm')
print("\n>>> Done. .litertlm now in My Drive:")
for f in lm:
    print(f"   {f}  ({os.path.getsize(f)/1e9:.2f} GB)")
print("Download the .litertlm from drive.google.com to your PC's Downloads.")
