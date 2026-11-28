# =============================================================================
# Phi-4-mini -> int4  |  STEP 2f: brute-RAM via Kaggle TPU VM (~330 GB host)
# =============================================================================
# "Create MLIR Module" OOM-killed (-9) on the 31 GB CPU host even with prefill
# 128 -> the peak is embedding the 3.84B weights into MLIR, not activations.
# Fix: give it a big host. Kaggle's TPU VM node has a ~330 GB-RAM host; the
# conversion still runs on CPU (TPU is just along for the big RAM).
#
# KAGGLE SETUP (right "Settings" panel):
#   * Accelerator: TPU VM v3-8   <-- THE change that matters (huge host RAM)
#   * Internet: ON
# Switching accelerator gives a fresh VM, so the 7.69 GB checkpoint re-downloads
# (~1 min on Kaggle). Keep prefill 128 (smaller output, plenty for our prompts).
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
print(f">>> Total RAM: {ram_gb:.1f} GB   (want >>31 GB; TPU VM host should be ~330)")
if ram_gb < 60:
    print("!! RAM still small -- did you set Accelerator = TPU VM v3-8? "
          "If TPU isn't available, we'll try the torch>=2.11 cpp-extension fix.")

OUT = "/kaggle/working" if os.path.isdir("/kaggle/working") else "/content/out"
os.makedirs(OUT, exist_ok=True)

run([sys.executable, "-m", "pip", "install", "-q",
     "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"])

from huggingface_hub import snapshot_download
ckpt = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint dir:", ckpt)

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
    print(f"\n>>> SUCCESS: {tfl[0]} ({sz:.2f} GB) in {OUT}. "
          "Paste output back -> STEP 3 (bundle + push to phone).")
else:
    print(f"\n!!! returncode {r.returncode}. If RAM was still ~31 GB, TPU VM "
          "wasn't applied; otherwise tell me where it stopped.")
