# =============================================================================
# Phi-4-mini int4 | STEP 4: copy the .litertlm to Google Drive to download it
# =============================================================================
# 2.17 GB is too big for a reliable browser download, so push it to your Drive,
# then download from drive.google.com onto your PC. (Alternative: Colab left
# panel > Files > /content/out > right-click the .litertlm > Download.)
# =============================================================================
from google.colab import drive
drive.mount('/content/drive')

import glob, shutil, os
src = glob.glob('/content/out/*.litertlm')[0]
dst = '/content/drive/MyDrive/' + os.path.basename(src)
shutil.copy(src, dst)
print(f">>> Copied to Drive: {dst}  ({os.path.getsize(dst)/1e9:.2f} GB)")
print("Now open drive.google.com on your PC and download this file.")
