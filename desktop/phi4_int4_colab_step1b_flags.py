# =============================================================================
# Phi-4-mini -> int4  |  STEP 1b (v2): capture subprocess output explicitly
# =============================================================================
# In this Colab, subprocess stdout was NOT surfacing (only Python print() shows).
# Fix: capture_output=True and print the captured text ourselves. Also upgrade
# protobuf (gencode 6.31.1 vs runtime 5.29.6 clash) and introspect in a FRESH
# subprocess so it picks up the new protobuf without a kernel restart.
# Run AFTER step 1. Paste the FULL output back.
# =============================================================================

import subprocess, sys

def run(cmd):
    print("\n$ " + " ".join(cmd))
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.stdout:
        print("--- stdout ---\n" + r.stdout)
    if r.stderr:
        print("--- stderr ---\n" + r.stderr)
    print("--- returncode:", r.returncode, "---")

print(">>> upgrading protobuf to satisfy litert_torch gencode (>=6.31.1)...")
run([sys.executable, "-m", "pip", "install", "-q", "protobuf>=6.31.1"])

# 1) EXACT flags of the Phi-4 converter (absl: try both --help and --helpfull)
run([sys.executable, "-m",
     "litert_torch.generative.examples.phi.convert_phi4_to_tflite", "--helpfull"])

# 2) Introspect quant enums / recipes / the --quantize enum, with tracebacks
introspect = r'''
import inspect, traceback
try:
    from litert_torch.generative.quantize import quant_attrs, quant_recipe_utils, quant_recipes
    print("Dtype       :", [d.name for d in quant_attrs.Dtype])
    print("Mode        :", [d.name for d in quant_attrs.Mode])
    print("Granularity :", [d.name for d in quant_attrs.Granularity])
    print("Algorithm   :", [d.name for d in quant_attrs.Algorithm])
    print("recipes     :", [x for x in dir(quant_recipes) if not x.startswith("_")])
    for fn in ["full_weight_only_recipe", "full_dynamic_recipe", "full_fp16_recipe"]:
        try:
            print("sig", fn, inspect.signature(getattr(quant_recipes, fn)))
        except Exception as e:
            print("sig", fn, "ERR", e)
    print("recipe_utils:", [x for x in dir(quant_recipe_utils) if not x.startswith("_")])
    for fn in [x for x in dir(quant_recipe_utils) if not x.startswith("_")]:
        obj = getattr(quant_recipe_utils, fn)
        if callable(obj):
            try:
                print("util", fn, inspect.signature(obj))
            except Exception:
                pass
except Exception:
    traceback.print_exc()

# the --quantize string enum usually lives in the converter utility
try:
    from litert_torch.generative.utilities import converter as c
    print("converter members:", [x for x in dir(c) if not x.startswith("_")])
    if hasattr(c, "QuantizationName"):
        print("QuantizationName:", [x.name for x in c.QuantizationName])
except Exception:
    traceback.print_exc()
'''
run([sys.executable, "-c", introspect])

print("\n\n>>> DONE. Copy EVERYTHING above and paste it back.")
