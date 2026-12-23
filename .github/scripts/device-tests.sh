#!/usr/bin/env bash
# Runs the tests on the connected device and writes any failure into the log, where it can be read without a download.
set -uo pipefail

./gradlew :app:connectedDebugAndroidTest
status=$?
mkdir -p app/build/outputs/device
adb pull /data/local/tmp/gyeol-screens app/build/outputs/device/ || true
# TEMPORARY: show the screens in the log
python3 -m pip install -q --break-system-packages pillow
python3 - <<'PY'
import base64,glob,io
from PIL import Image
for f in sorted(glob.glob('app/build/outputs/device/gyeol-screens/*.png')):
    im=Image.open(f).convert('RGB'); im=im.resize((300,im.height*300//im.width)); b=io.BytesIO(); im.save(b,'JPEG',quality=60)
    t=base64.b64encode(b.getvalue()).decode()
    for i in range(0,len(t),3000): print('SCREEN',f.split('/')[-1],i,t[i:i+3000])
PY
[ $status = 0 ] && exit 0
find app/build/outputs/androidTest-results -name '*.xml' -exec grep -A 12 -h -E '<(failure|error)' {} + | cut -c1-60000
exit $status
