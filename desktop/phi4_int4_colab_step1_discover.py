# =============================================================================
# Phi-4-mini -> int4  |  STEP 1: DISCOVERY  (run this whole cell in Google Colab)
# =============================================================================
# NOTE: 'ai-edge-torch' is DEPRECATED and renamed to 'litert-torch'. This cell
# uses litert-torch. It does NOT convert anything yet -- it only prints the EXACT
# API names (int4 recipe, phi converter module + flags, and the export_hf CLI)
# of the installed version, so Step 2 can be written to run first time.
# Paste the FULL output back.
# Colab runtime: CPU is fine; pick "High-RAM" if offered. No GPU needed here.
# =============================================================================

import subprocess, sys, pkgutil

print(">>> installing litert-torch (a few minutes)...")
subprocess.run([sys.executable, "-m", "pip", "install", "-q",
                "litert-torch", "huggingface_hub"], check=False)

import importlib
lt = importlib.import_module("litert_torch")
print("\n==================== litert_torch version ====================")
print(getattr(lt, "__version__", "unknown"))

# 1) Quantization recipes (WE NEED THE int4 ONE)
print("\n==================== quant_recipes (LOOK FOR int4) ====================")
for modname in [
    "litert_torch.generative.quantize.quant_recipes",
    "litert_torch.generative.quantize.quant_attrs",
]:
    try:
        m = importlib.import_module(modname)
        print(modname, "->", [r for r in dir(m) if not r.startswith("_")])
    except Exception as e:
        print(modname, "FAILED:", e)

# 2) phi example modules (expecting phi2 / phi3 / phi4 + a converter)
print("\n==================== phi example modules ====================")
try:
    phi = importlib.import_module("litert_torch.generative.examples.phi")
    print("path:", list(phi.__path__))
    print("modules:", [m.name for m in pkgutil.iter_modules(phi.__path__)])
except Exception as e:
    print("phi package import failed:", e)

# 3) Actual CLI flags of whatever phi converter shipped (--quantize values etc.)
print("\n==================== phi converter --help ====================")
for mod in [
    "litert_torch.generative.examples.phi.convert_to_tflite",
    "litert_torch.generative.examples.phi.convert_phi4_to_tflite",
    "litert_torch.generative.examples.phi.convert_phi3_to_tflite",
]:
    print("\n----- python -m", mod, "--help -----")
    subprocess.run([sys.executable, "-m", mod, "--help"], check=False)

# 4) export_hf CLI -> produces a .litertlm directly (our app already runs .litertlm)
print("\n==================== litert-torch CLI / export_hf --help ====================")
for cmd in [["litert-torch", "--help"], ["litert-torch", "export_hf", "--help"]]:
    print("\n----- ", " ".join(cmd), "-----")
    subprocess.run(cmd, check=False)

# 5) generic converter members (the --quantize enum often lives here)
print("\n==================== generic converter members ====================")
try:
    gconv = importlib.import_module("litert_torch.generative.utilities.converter")
    print([r for r in dir(gconv) if not r.startswith("_")])
except Exception as e:
    print("converter import failed:", e)

print("\n\n>>> DONE. Copy EVERYTHING above and paste it back.")
