# =============================================================================
# Phi-4-mini -> int4  |  STEP 2c: beat the -9 OOM with a swapfile (free Colab OK)
# =============================================================================
# The convert step keeps getting SIGKILL'd (-9) because peak RAM (~15-20 GB to
# load+reauthor the 3.84B bf16 model) exceeds a standard ~12.7 GB Colab runtime.
# Fix without Colab Pro: add a 32 GB swapfile so the kernel spills to disk
# instead of OOM-killing. Conversion gets slow when it touches swap but COMPLETES.
# (If you already have a High-RAM runtime, this swap step is just harmless extra.)
#
# Checkpoint is cached -> no re-download. Run this whole cell.
# =============================================================================

import os, sys, subprocess

def run(cmd, shell=False):
    printable = cmd if isinstance(cmd, str) else " ".join(str(c) for c in cmd)
    print("\n$ " + printable)
    r = subprocess.run(cmd, capture_output=True, text=True, shell=shell)
    if r.stdout: print(r.stdout)
    if r.stderr: print("[stderr tail]\n" + r.stderr[-3000:])
    print("--- returncode:", r.returncode, "---")
    return r

# 0) Report RAM, then add 32 GB swap (root on Colab; no sudo needed)
ram_gb = os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES") / (1024**3)
print(f">>> Total RAM: {ram_gb:.1f} GB  (adding swap so conversion survives)")
run("if [ ! -f /swapfile ]; then fallocate -l 32G /swapfile && chmod 600 /swapfile "
    "&& mkswap /swapfile; fi; swapon /swapfile || true", shell=True)
run("free -h", shell=True)

# 1) Deps (cached/fast). protobuf 7.x satisfies litert_torch's >=6.31.1.
run([sys.executable, "-m", "pip", "install", "-q",
     "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"])

# 2) Cached checkpoint
from huggingface_hub import snapshot_download
ckpt = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint dir:", ckpt)

# 3) Convert to int4. Single prefill (1024) = lowest export peak for first success.
os.makedirs("/content/out", exist_ok=True)
r = run([sys.executable, "-m",
         "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
         "--checkpoint_path", ckpt,
         "--output_path", "/content/out",
         "--output_name_prefix", "phi4_int4_ekv1280",
         "--quantize", "dynamic_int4_block32",
         "--kv_cache_max_len", "1280",
         "--prefill_seq_lens", "1024"])

run(["ls", "-la", "/content/out"])
if r.returncode == -9:
    print("\n!!! Still -9 even with swap. Tell me the 'Total RAM' line above and "
          "we'll switch to a chunked/low-mem conversion path.")
else:
    print("\n>>> SUCCESS if a ~2 GB .tflite is listed. Paste output back for STEP 3 "
          "(bundle to .task/.litertlm + push to phone).")
