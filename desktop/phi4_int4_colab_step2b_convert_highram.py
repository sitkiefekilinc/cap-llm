# =============================================================================
# Phi-4-mini -> int4  |  STEP 2b: conversion that survived the OOM (-9 SIGKILL)
# =============================================================================
# The previous run was OOM-killed (returncode -9) on a ~12.7 GB Colab runtime
# while loading the bf16 checkpoint. Two fixes:
#   1) RUN ON A HIGH-RAM RUNTIME. Runtime > Change runtime type > High-RAM
#      (Colab Pro ~51 GB). No Pro? Use Kaggle (~30 GB) -- same code works.
#   2) Fewer prefill signatures (128 + 1024) -> lower export peak + smaller file.
# The 7.69 GB checkpoint is already cached, so this won't re-download.
# This cell aborts early with a clear message if RAM is too small.
# =============================================================================

import os, sys, subprocess

def run(cmd, **kw):
    print("\n$ " + " ".join(str(c) for c in cmd))
    r = subprocess.run(cmd, capture_output=True, text=True, **kw)
    if r.stdout: print(r.stdout)
    if r.stderr: print("[stderr tail]\n" + r.stderr[-4000:])
    print("--- returncode:", r.returncode, "---")
    return r

# 0) RAM guard -- fail fast instead of waiting for another -9
ram_gb = os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES") / (1024**3)
print(f">>> Total RAM: {ram_gb:.1f} GB")
if ram_gb < 25:
    raise SystemExit(
        f"RAM too low ({ram_gb:.1f} GB). Converting Phi-4 (3.84B) needs ~25 GB+.\n"
        "Switch: Runtime > Change runtime type > High-RAM (Colab Pro), or use\n"
        "Kaggle (~30 GB free). Then re-run this cell."
    )

# 1) Make sure deps are present (cached/fast on re-run)
run([sys.executable, "-m", "pip", "install", "-q",
     "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"])

# 2) Locate cached checkpoint (already downloaded in step 2)
from huggingface_hub import snapshot_download
ckpt = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint dir:", ckpt)

# 3) Convert to int4 with only 2 prefill buckets to cut export memory.
os.makedirs("/content/out", exist_ok=True)
r = run([sys.executable, "-m",
         "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
         "--checkpoint_path", ckpt,
         "--output_path", "/content/out",
         "--output_name_prefix", "phi4_int4_ekv1280",
         "--quantize", "dynamic_int4_block32",
         "--kv_cache_max_len", "1280",
         "--prefill_seq_lens", "128",
         "--prefill_seq_lens", "1024"])

# 4) Report result
run(["ls", "-la", "/content/out"])
if r.returncode == -9:
    print("\n!!! Still OOM-killed (-9). RAM still not enough -- use a bigger "
          "High-RAM/Kaggle runtime, or tell me and we'll cut to a single prefill.")
else:
    print("\n>>> If a ~2 GB .tflite is listed above, conversion worked. "
          "Paste the output back and I'll send STEP 3 (bundle + push to phone).")
