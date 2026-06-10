# Print the exact source of build_litertlm so we call it correctly.
import inspect
from litert_torch.generative.utilities import litertlm_builder
print(inspect.getsource(litertlm_builder.build_litertlm))
