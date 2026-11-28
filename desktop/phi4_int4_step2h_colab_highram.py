# =============================================================================
# Phi-4-mini -> int4  |  STEP 2h: convert on Colab Pro HIGH-RAM (A100 ~83 GB)
# =============================================================================
# Proven: 31 GB OOMs at "Create MLIR Module" no matter what (fewer prefill, swap,
# torch 2.11 cpp path all hit the same wall). It's a RAM floor. This runs on a
# big-RAM Colab so it actually finishes.
#
# COLAB SETUP: Runtime > Change runtime type >
#   * A100 GPU   (Colab Pro -> comes with ~83 GB system RAM; surest one-shot)
#     or any "High-RAM" runtime (~51 GB; usually enough, A100 is certain).
# The conversion runs on CPU; the GPU is only there for the big host RAM.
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
print(f">>> Total RAM: {ram_gb:.1f} GB  (need >>31; A100 host ~83, High-RAM ~51)")
if ram_gb < 45:
    print("!! RAM looks low for a one-shot. If it OOMs (-9), switch to A100 "
          "(Runtime > Change runtime type > A100 GPU) and re-run.")

OUT = "/content/out"
os.makedirs(OUT, exist_ok=True)

# deps
run([sys.executable, "-m", "pip", "install", "-q",
     "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"])
# torch 2.11+ -> loads litert_torch cpp extensions (faster + lighter lowering)
run([sys.executable, "-m", "pip", "install", "-q", "--upgrade",
     "torch>=2.11", "--index-url", "https://download.pytorch.org/whl/cpu"])

from huggingface_hub import snapshot_download
ckpt = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint dir:", ckpt)

# int4 (block32), KV 1280 to match the app, 2 prefill buckets for decent on-device
# prefill efficiency. Big RAM means we don't have to shrink these.
r = run([sys.executable, "-m",
         "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
         "--checkpoint_path", ckpt,
         "--output_path", OUT,
         "--output_name_prefix", "phi4_int4_ekv1280",
         "--quantize", "dynamic_int4_block32",
         "--kv_cache_max_len", "1280",
         "--prefill_seq_lens", "128",
         "--prefill_seq_lens", "1024"])

run(["ls", "-la", OUT])
tfl = [f for f in os.listdir(OUT) if f.endswith(".tflite")]
if r.returncode == 0 and tfl:
    sz = os.path.getsize(os.path.join(OUT, tfl[0])) / 1e9
    print(f"\n>>> SUCCESS: {tfl[0]} ({sz:.2f} GB) in {OUT}. "
          "DON'T close the runtime. Paste output back -> STEP 3 bundles this "
          "into a .task/.litertlm in the SAME notebook, then you download it.")
else:
    print(f"\n!!! returncode {r.returncode}. If -9 again, the runtime RAM was "
          "still too small -> switch to A100 GPU (~83 GB) and re-run.")
