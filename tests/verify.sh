#!/usr/bin/env bash
# Test the exact release package. Does not install anything on a connected phone.
set -euo pipefail
cd "$(dirname "$0")/.."
for script in app/src/main/assets/*.js; do node --check "$script"; done
tests/package.sh
python3 tests/abi.py
RHIT_OUT=build/validation ./build.sh
python3 - <<'PY'
from zipfile import ZipFile
with ZipFile('dist/R.Hit.apk') as a, ZipFile('build/validation/R.Hit.apk') as b:
    assert set(a.namelist())==set(b.namelist()), "Rebuilt APK file list differs"
    different=[n for n in a.namelist() if a.read(n)!=b.read(n)]
    assert not different, different
    print('All',len(a.namelist()),'APK entries match the rebuild')
PY
tests/load.sh | tee build/host-engine.log
tests/native.sh | tee build/host-native.log
ffmpeg -nostdin -hide_banner -nostats -i build/tests/demo.wav -af ebur128=peak=true -f null - 2> build/ffmpeg-meter.log
python3 - <<'PY'
from pathlib import Path
import json,re
log=Path('build/host-engine.log').read_text()
out=json.loads(next(s.split(': ',1)[1] for s in log.splitlines() if s.startswith('Demo loudness')))
reference=Path('build/ffmpeg-meter.log').read_text().rsplit('Summary:',1)[1]
for key,pattern in [('lufs',r'I:\s+([-\d.]+) LUFS'),('peak',r'Peak:\s+([-\d.]+) dBFS')]:
    measured=float(re.search(pattern,reference).group(1))
    print(key,'R.Hit',round(out[key],3),'FFmpeg',measured)
    assert abs(measured-out[key])<.12
PY
python3 tests/ui.py
python3 tests/transport.py
echo 'Host validation passed. Android and desktop routing are separate integration tests.'
