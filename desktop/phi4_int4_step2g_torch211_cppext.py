# =============================================================================
# Phi-4-mini -> int4 | STEP 2g (Plan B): enable litert_torch cpp extensions
# =============================================================================
# "Create MLIR Module" OOMs (-9) on every 31 GB host. litert_torch logs:
#   "Skipping import of cpp extensions ... upgrade to torch >= 2.11.0 (found 2.10.0)"
# Without those C++ extensions the MLIR lowering uses a memory-bloated Python
# path. Upgrading torch to >=2.11 should load the cpp path and cut peak RAM
# enough to finish on the existing ~31 GB runtime (no TPU/accelerator change).
#
# Works on the current Kaggle (or Colab) runtime. Internet ON.
# =============================================================================

import os, sys, subprocess

def run(cmd):
    print("\n$ " + " ".join(str(c) for c in cmd))
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.stdout: print(r.stdout)
    if r.stderr: print("[stderr tail]\n" + r.stderr[-2500:])
    print("--- returncode:", r.returncode, "---")
    return r

ram_gb = os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES") / (1024**3)
print(f">>> Total RAM: {ram_gb:.1f} GB")

OUT = "/kaggle/working" if os.path.isdir("/kaggle/working") else "/content/out"
os.makedirs(OUT, exist_ok=True)

# 1) base deps
run([sys.executable, "-m", "pip", "install", "-q",
     "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"])

# 2) THE fix: upgrade torch (CPU build) so litert_torch's cpp extensions load
run([sys.executable, "-m", "pip", "install", "-q", "--upgrade",
     "torch>=2.11", "--index-url", "https://download.pytorch.org/whl/cpu"])

# 3) confirm the new torch + that cpp extensions now import (fresh subprocess)
run([sys.executable, "-c",
     "import torch; print('torch', torch.__version__); "
     "import litert_torch; print('litert_torch imported OK')"])

# 4) checkpoint (cached if same VM; else ~2 min)
from huggingface_hub import snapshot_download
ckpt = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint dir:", ckpt)

# 5) convert int4 (watch the stderr: the 'Skipping import of cpp extensions'
#    warning should now be GONE if the upgrade worked)
r = run([sys.executable, "-m",
         "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
         "--checkpoint_path", ckpt,
         "--output_path", OUT,
         "--output_name_prefix", "phi4_int4_ekv1280",
         "--quantize", "dynamic_int4_block32",
         "--kv_cache_max_len", "1280",
         "--prefill_seq_lens", "128"])

run(["ls", "-la", OUT])
tfl = [f for f in os.listdir(OUT) if f.endswith(".tflite")]
if r.returncode == 0 and tfl:
    sz = os.path.getsize(os.path.join(OUT, tfl[0])) / 1e9
    print(f"\n>>> SUCCESS: {tfl[0]} ({sz:.2f} GB). Paste output -> STEP 3.")
else:
    print(f"\n!!! returncode {r.returncode}. Check whether step 3 still printed "
          "'Skipping import of cpp extensions' (then torch>=2.11 didn't take) — "
          "if so, fall back to Plan A: Kaggle Accelerator = TPU VM v3-8.")
