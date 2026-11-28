# =============================================================================
# Phi-4-mini -> int4  |  STEP 2e: shrink the MLIR peak (prefill 1024 -> 128)
# =============================================================================
# On Kaggle (31.4 GB) the convert reached "Lower to MLIR: prefill_1024 > Create
# MLIR Module" then OOM-killed (-9). That phase scales with the prefill seq len,
# so we drop it to 128. MediaPipe prefills longer prompts in 128-token chunks, so
# correctness is unaffected (only long prompts prefill a bit slower).
# Same Kaggle CPU notebook, Internet ON. Checkpoint is cached -> no re-download.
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

OUT = "/kaggle/working" if os.path.isdir("/kaggle/working") else "/content/out"
os.makedirs(OUT, exist_ok=True)

from huggingface_hub import snapshot_download
ckpt = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint dir:", ckpt)

# int4, single SMALL prefill (128) to keep the MLIR lowering peak under ~31 GB
r = run([sys.executable, "-m",
         "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
         "--checkpoint_path", ckpt,
         "--output_path", OUT,
         "--output_name_prefix", "phi4_int4_ekv1280",
         "--quantize", "dynamic_int4_block32",
         "--kv_cache_max_len", "1280",
         "--prefill_seq_lens", "128"])

run(["ls", "-la", OUT])
if r.returncode == 0 and any(f.endswith(".tflite") for f in os.listdir(OUT)):
    print("\n>>> SUCCESS. A .tflite is in", OUT,
          "- paste the output (with its size) back for STEP 3.")
else:
    print(f"\n!!! returncode {r.returncode}. If it still died at 'Create MLIR "
          "Module', next options: dynamic_int4_block128 (fewer scale tensors), "
          "or Colab A100 High-RAM (~83 GB). Tell me where it stopped.")
