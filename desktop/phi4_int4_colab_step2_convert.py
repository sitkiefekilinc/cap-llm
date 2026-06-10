# =============================================================================
# Phi-4-mini -> int4  |  STEP 2: convert to int4 .tflite (+ reveal bundling API)
# =============================================================================
# Produces an int4 (dynamic_int4_block32) multi-prefill tflite for Phi-4-mini and
# prints the bundling-API signatures so STEP 3 (.task / .litertlm packaging) can
# be written exactly. Reuses kv_cache_max_len=1280 to match the app's MediaPipe
# maxTokens. Subprocess output is captured+printed (this Colab hides raw stdout).
#
# RUNTIME: Runtime > Change runtime type > High-RAM (the bf16 checkpoint, ~8 GB,
#          is loaded into CPU RAM during conversion). GPU not required.
# This cell is slow: ~8 GB download + conversion. Let it run to completion.
# =============================================================================

import subprocess, sys, os

def run(cmd, **kw):
    print("\n$ " + " ".join(str(c) for c in cmd))
    r = subprocess.run(cmd, capture_output=True, text=True, **kw)
    if r.stdout:
        print(r.stdout)
    if r.stderr:
        print("[stderr tail]\n" + r.stderr[-4000:])
    print("--- returncode:", r.returncode, "---")
    return r

# 0) dependencies (idempotent)
run([sys.executable, "-m", "pip", "install", "-q",
     "litert-torch", "huggingface_hub", "protobuf>=6.31.1", "mediapipe"])

# 1) Reveal the packaging API (fast) so STEP 3 is exact
introspect = r'''
import inspect, traceback
from litert_torch.generative.utilities import converter as c
for name in ["convert_to_litert", "convert_to_tflite", "build_and_convert_to_tflite_from_flags"]:
    try: print("sig", name, inspect.signature(getattr(c, name)))
    except Exception as e: print("sig", name, "ERR", e)
try:
    lb = c.litertlm_builder
    print("litertlm_builder members:", [x for x in dir(lb) if not x.startswith("_")])
    for x in dir(lb):
        o = getattr(lb, x)
        if callable(o) and not x.startswith("_"):
            try: print("  ", x, inspect.signature(o))
            except Exception: pass
except Exception:
    traceback.print_exc()
try:
    from mediapipe.tasks.python.genai import bundler
    print("mediapipe bundler OK; BundleConfig fields:",
          inspect.signature(bundler.BundleConfig.__init__))
except Exception as e:
    print("mediapipe bundler NOT available:", e)
'''
run([sys.executable, "-c", introspect])

# 2) Download the (public, non-gated) checkpoint
from huggingface_hub import snapshot_download
ckpt = snapshot_download(repo_id="microsoft/Phi-4-mini-instruct")
print("checkpoint dir:", ckpt)

# 3) Convert to int4 (dynamic_int4_block32). Keep KV=1280 to match the app.
os.makedirs("/content/out", exist_ok=True)
run([sys.executable, "-m",
     "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
     "--checkpoint_path", ckpt,
     "--output_path", "/content/out",
     "--output_name_prefix", "phi4_int4_ekv1280",
     "--quantize", "dynamic_int4_block32",
     "--kv_cache_max_len", "1280"])

# 4) Show the produced file(s) + sizes
run(["ls", "-la", "/content/out"])
print("\n>>> If you see a .tflite above, STEP 2 worked. Paste the full output "
      "(especially the bundling-API section and the file size) back.")
