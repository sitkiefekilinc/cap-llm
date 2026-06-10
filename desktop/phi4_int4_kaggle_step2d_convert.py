# =============================================================================
# Phi-4-mini -> int4  |  STEP 2d: CONVERT ON KAGGLE (~30 GB RAM, free)
# =============================================================================
# Free Colab is a hard 12.7 GB and blocks swapon, so the 3.84B conversion keeps
# getting OOM-killed (-9). Kaggle CPU notebooks give ~30 GB RAM, which is enough.
#
# KAGGLE SETUP (right-hand "Settings" panel):
#   * Internet: ON  (verify your Kaggle account once if asked)
#   * Accelerator: None  (CPU gives the full ~30 GB; GPU not needed)
# Output goes to /kaggle/working (persists + downloadable from the Output tab).
# =============================================================================

import os, sys, subprocess

def run(cmd):
    print("\n$ " + " ".join(str(c) for c in cmd))
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.stdout: print(r.stdout)
    if r.stderr: print("[stderr tail]\n" + r.stderr[-3000:])
    print("--- returncode:", r.returncode, "---")
    return r

ram_gb = os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES") / (1024**3)
print(f">>> Total RAM: {ram_gb:.1f} GB")
if ram_gb < 25:
    raise SystemExit(f"Only {ram_gb:.1f} GB RAM. On Kaggle set Accelerator=None "
                     "(CPU) for the full ~30 GB, and make sure this is a Kaggle "
                     "notebook, not Colab.")

OUT = "/kaggle/working" if os.path.isdir("/kaggle/working") else "/content/out"
os.makedirs(OUT, exist_ok=True)

# 1) deps
run([sys.executable, "-m", "pip", "install", "-q",
     "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"])

# 2) download checkpoint (public)
from huggingface_hub import snapshot_download
ckpt = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint dir:", ckpt)

# 3) convert to int4 (single prefill 1024 = lowest peak; bump later if needed)
r = run([sys.executable, "-m",
         "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
         "--checkpoint_path", ckpt,
         "--output_path", OUT,
         "--output_name_prefix", "phi4_int4_ekv1280",
         "--quantize", "dynamic_int4_block32",
         "--kv_cache_max_len", "1280",
         "--prefill_seq_lens", "1024"])

run(["ls", "-la", OUT])
if r.returncode == 0:
    print(f"\n>>> SUCCESS if a ~2 GB .tflite is in {OUT}. Paste output back for "
          "STEP 3 (bundle to .task/.litertlm + push to phone).")
else:
    print(f"\n!!! returncode {r.returncode}. Paste the 'Total RAM' line + stderr "
          "tail and we'll adjust.")
