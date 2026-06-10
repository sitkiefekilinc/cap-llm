# =============================================================================
# Phi-4-mini int4 | STEP 3f: RECOVERY (no Drive) — re-bundle from an uploaded .tflite
# =============================================================================
# Re-creates the .litertlm WITHOUT re-converting and WITHOUT Google Drive.
#
# BEFORE running: in Colab's left sidebar > Files, drag your
# phi4_int4_ekv1280_q4_block32_ekv1280.tflite from your PC into /content and wait
# for the upload bar (bottom) to finish (~2 GB). Any free runtime works.
#
# AFTER it prints OK: download the .litertlm RIGHT AWAY (Files panel > right-click
# the .litertlm > Download), because /content is wiped when the session ends.
# =============================================================================

import os, glob, sys, subprocess

# find the uploaded .tflite anywhere under /content (not the Drive mount)
cands = [c for c in glob.glob('/content/**/*.tflite', recursive=True)
         if '/drive/' not in c and 'phi4' in os.path.basename(c).lower()]
assert cands, ("No phi4 .tflite under /content. Drag "
               "phi4_int4_ekv1280_q4_block32_ekv1280.tflite into the Files panel "
               "first and wait for the upload to finish.")
TFLITE = cands[0]
print("tflite:", TFLITE, f"({os.path.getsize(TFLITE)/1e9:.2f} GB)")

# bundler deps (light; no torch upgrade needed for bundling)
subprocess.run([sys.executable, "-m", "pip", "install", "-q",
                "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"],
               check=False)

# only the tokenizer.json (~few MB), NOT the 7.69 GB checkpoint
from huggingface_hub import hf_hub_download
TOKENIZER = hf_hub_download(repo_id="microsoft/Phi-4-mini-instruct",
                            filename="tokenizer.json")
print("tokenizer:", TOKENIZER)

OUTDIR = "/content/out"
os.makedirs(OUTDIR, exist_ok=True)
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

lm = glob.glob(f'{OUTDIR}/*.litertlm')
print("\n>>> Done:")
for f in lm:
    print(f"   {f}  ({os.path.getsize(f)/1e9:.2f} GB)")
print(">>> Download it NOW from the Files panel (right-click > Download) before "
      "the session ends.")
