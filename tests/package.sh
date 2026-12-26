#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
bt="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
apk=dist/R.Hit.apk
mkdir -p build
sha256sum --check dist/SHA256SUMS
"$bt/apksigner" verify --verbose "$apk"
"$bt/zipalign" -c -P 16 4 "$apk"
"$bt/aapt" dump badging "$apk" >build/badging.txt
grep -Fq "launchable-activity: name='p.rhit.Studio'" build/badging.txt
test "$(grep '^uses-permission:' build/badging.txt)" = "uses-permission: name='android.permission.RECORD_AUDIO'"
python3 - <<'PY'
from pathlib import Path
from zipfile import ZipFile
import hashlib, struct
with ZipFile('dist/R.Hit.apk') as apk:
    assert apk.testzip() is None
    names=apk.namelist()
    assert len(names)==len(set(names))
    assert not any(path.endswith(('.jks','.keystore','.pem','.pcm','.db')) for path in names)
    for path in Path('app/src/main/assets').rglob('*'):
        if path.is_file():
            assert apk.read(path.relative_to('app/src/main').as_posix())==path.read_bytes(),path
    assert hashlib.sha256(apk.read('assets/nmp.tflite')).hexdigest()=='3db297d54af8e01c6e5618245c956b1d71b6a2b978cb2dedb527173186552676'
    for abi,machine in [('arm64-v8a',183),('armeabi-v7a',40),('x86_64',62),('x86',3)]:
        for name in ['rhithost','rhiteq','rhitforce','rhitverb','rhitara','tensorflowlite_jni']:
            elf=apk.read('lib/'+abi+'/lib'+name+'.so')
            assert elf[:4]==b'\x7fELF' and struct.unpack_from('<H',elf,18)[0]==machine
            if abi in ('arm64-v8a','x86_64'):
                phoff,=struct.unpack_from('<Q',elf,32)
                size,count=struct.unpack_from('<HH',elf,54)
                segments=[struct.unpack_from('<IIQQQQQQ',elf,phoff+i*size) for i in range(count)]
                loads=[segment for segment in segments if segment[0]==1]
                assert loads and all(x[7]>=16384 and (x[2]-x[3])%16384==0 for x in loads),name
        print(abi,'6 native libraries present, architecture verified')
print('All assets match source. Microphone only. No key or recording files packaged.')
PY
