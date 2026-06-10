# =============================================================================
# Phi-4-mini int4 | FULL PIPELINE (no uploads): convert + bundle + save to Drive
# =============================================================================
# Slow home upload makes pushing the 2 GB .tflite into Colab impractical. So skip
# uploads entirely: Colab downloads the checkpoint on ITS fast link, converts to
# int4, bundles the .litertlm, and copies it to your Google Drive so it persists.
# Your only transfer is downloading the final .litertlm (download works for you).
#
# RUNTIME: Runtime > Change runtime type > A100 GPU (Colab Pro -> ~83 GB RAM).
# The convert step needs big RAM (31 GB is proven to OOM). ~30 min total.
# =============================================================================

import os, sys, glob, subprocess

def run(cmd):
    print("\n$ " + " ".join(str(c) for c in cmd))
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.stdout: print(r.stdout[-4000:])
    if r.stderr: print("[stderr tail]\n" + r.stderr[-2000:])
    print("--- rc:", r.returncode, "---")
    return r

ram = os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES") / (1024**3)
print(f">>> Total RAM: {ram:.1f} GB")
assert ram > 45, ("Need big RAM. Runtime > Change runtime type > A100 GPU "
                  "(Colab Pro), then re-run.")

OUT = "/content/out"; os.makedirs(OUT, exist_ok=True); os.makedirs("/content/lmwork", exist_ok=True)

# deps + torch 2.11 (loads litert_torch cpp extensions for the conversion)
run([sys.executable, "-m", "pip", "install", "-q",
     "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"])
run([sys.executable, "-m", "pip", "install", "-q", "--upgrade",
     "torch>=2.11", "--index-url", "https://download.pytorch.org/whl/cpu"])

from huggingface_hub import snapshot_download, hf_hub_download
CKPT = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint:", CKPT)

# 1) convert to int4 .tflite
r = run([sys.executable, "-m",
         "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
         "--checkpoint_path", CKPT, "--output_path", OUT,
         "--output_name_prefix", "phi4_int4_ekv1280",
         "--quantize", "dynamic_int4_block32",
         "--kv_cache_max_len", "1280",
         "--prefill_seq_lens", "128", "--prefill_seq_lens", "1024"])
TFLITE = glob.glob(f"{OUT}/*.tflite")
assert r.returncode == 0 and TFLITE, "conversion failed -- paste output"
TFLITE = TFLITE[0]
print("tflite:", TFLITE, f"({os.path.getsize(TFLITE)/1e9:.2f} GB)")

# 2) bundle to .litertlm (tokenizer.json only, not the 7.69 GB checkpoint again)
TOK = hf_hub_download(repo_id="microsoft/Phi-4-mini-instruct", filename="tokenizer.json")
from litert_torch.generative.utilities.converter import litertlm_builder
assert litertlm_builder.is_litertlm_builder_available()
litertlm_builder.build_litertlm(
    tflite_model_path=TFLITE, workdir="/content/lmwork", output_path=OUT,
    context_length=1280, hf_tokenizer_model_path=TOK,
    user_prompt_prefix="<|user|>", user_prompt_suffix="<|end|>",
    model_prompt_prefix="<|assistant|>", model_prompt_suffix="<|end|>",
    stop_tokens=["<|end|>", "<|endoftext|>"], llm_model_type="generic",
)
LM = glob.glob(f"{OUT}/*.litertlm")[0]
print("litertlm:", LM, f"({os.path.getsize(LM)/1e9:.2f} GB)")

# 3) copy BOTH to Drive so they survive the session
from google.colab import drive
drive.mount('/content/drive')
import shutil
for f in (TFLITE, LM):
    dst = "/content/drive/MyDrive/" + os.path.basename(f)
    shutil.copy(f, dst)
    print("saved to Drive:", dst)

print("\n>>> DONE. Download the .litertlm from drive.google.com (or the Files "
      "panel) to your PC's Downloads, then tell the assistant it's there.")
