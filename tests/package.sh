#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
bt="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
apk=dist/R.Hit.apk
mkdir -p build
sha256sum --check dist/SHA256SUMS
"$bt/apksigner" verify --verbose "$apk"
certificate(){
    "$bt/apksigner" verify --print-certs "$1" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p'
}
cert=$(certificate "$apk")
[[ "$cert" =~ ^[0-9a-f]{64}$ ]]
echo "Signing certificate SHA-256 $cert"
if [[ -n "${RHIT_COMPARE_APK:-}" ]];then
    [[ "$cert" == "$(certificate "$RHIT_COMPARE_APK")" ]] || { echo 'Signing certificate differs from comparison APK'; exit 1; }
    echo 'Comparison APK signing certificate matches'
fi
"$bt/zipalign" -c -P 16 4 "$apk"
"$bt/aapt" dump badging "$apk" >build/badging.txt
"$bt/aapt" dump xmltree "$apk" AndroidManifest.xml > build/manifest.txt
for attribute in allowBackup usesCleartextTraffic;do
    grep -Eq "android:$attribute\(0x[0-9a-f]+\)=\(type 0x12\)0x0$" build/manifest.txt
done
grep -Fq "launchable-activity: name='p.rhit.Studio'" build/badging.txt
test "$(grep '^uses-permission:' build/badging.txt)" = "uses-permission: name='android.permission.RECORD_AUDIO'"
python3 - <<'PY'
from pathlib import Path
from zipfile import ZipFile
import hashlib, struct
import xml.etree.ElementTree as ET
manifest=ET.parse('app/src/main/AndroidManifest.xml').getroot()
android='{http://schemas.android.com/apk/res/android}'
badging=Path('build/badging.txt').read_text()
assert f"package: name='{manifest.attrib['package']}'" in badging
for attr in ['versionName','versionCode']:
    assert f"{attr}='{manifest.attrib[android+attr]}'" in badging
for source,field in [('minSdkVersion','sdkVersion'),('targetSdkVersion','targetSdkVersion')]:
    assert f"{field}:'{manifest.find('uses-sdk').attrib[android+source]}'" in badging
print("Packaged version and API levels match source. Backup and cleartext disabled.")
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
