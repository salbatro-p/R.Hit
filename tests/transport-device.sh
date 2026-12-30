#!/usr/bin/env bash
# Test only a disposable offline emulator. Creates a demo take and saves screen captures locally.
set -euo pipefail
cd "$(dirname "$0")/.."
bt="${ANDROID_HOME:?}/build-tools/35.0.0"
android="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p build
temp=$(mktemp -d "$PWD/build/touch.XXXXXX")
trap 'rm -rf "$temp"' EXIT
mkdir "$temp/classes" "$temp/dex"
cat >"$temp/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="p.rhit.preview.touch">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
    <application/>
    <instrumentation android:name="p.rhit.TransportDevice" android:targetPackage="p.rhit.preview"/>
</manifest>
XML
"$bt/aapt2" link -I "$android" --manifest "$temp/AndroidManifest.xml" -o "$temp/test.apk"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$android:$bt/core-lambda-stubs.jar" \
    -cp 'build/litert.jar:build/litert-api.jar' -d "$temp/classes" app/src/main/java/p/rhit/*.java \
    tests/{NativeTest,Smoke,TransportDevice}.java
"$bt/d8" --min-api 26 --lib "$android" --output "$temp/dex" "$temp"/classes/p/rhit/{Smoke,NativeTest,TransportDevice}*.class
(cd "$temp/dex" && zip -q ../test.apk classes.dex)
"$bt/apksigner" sign --ks "$HOME/.android/rhit-debug.jks" --ks-pass pass:android "$temp/test.apk"
if [[ "${1:-}" == --compile-only ]];then "$bt/apksigner" verify "$temp/test.apk";exit 0;fi
[[ "${ANDROID_SERIAL:-}" == emulator-* && "$(adb shell getprop ro.kernel.qemu)" == 1 ]]
verify_offline(){
    local state
    state=$(adb shell 'settings get global airplane_mode_on;settings get global wifi_on;settings get global mobile_data;dumpsys connectivity|grep -i "Active default network"')
    printf 'Airplane / Wi-Fi / mobile data / default route\n%s\n' "$state"
    [[ "$state" == $'1\n0\n0\nActive default network: none' && -z "$(adb reverse --list | tr -d '[:space:]')" ]]
}
sha256sum -c dist/SHA256SUMS
cat dist/SHA256SUMS
tests/device.sh
verify_offline
path=$(adb shell pm path p.rhit.preview |tr -d '\r' | sed -n 's/^package://p')
[[ -n "$path" && "$path" != *$'\n'* ]]
adb pull -q "$path" "$temp/installed.apk"
cmp dist/R.Hit.apk "$temp/installed.apk"
echo 'Installed application matches dist/R.Hit.apk'
adb install --no-incremental --no-streaming -r "$temp/test.apk"
native=no
target=TOUCH
if [[ "${1:-}" == --native-meter ]];then
    native=yes
    target=SPECTRUM
else
    adb shell pm grant p.rhit.preview android.permission.RECORD_AUDIO
fi
adb shell am instrument -w -e offline yes -e nativeMeter "$native" p.rhit.preview.touch/p.rhit.TransportDevice > "$temp/result"
grep -v '^RHIT_PNG ' "$temp/result" | cut -c1-256
python3 - "$temp/result" "$target" <<'PY'
from pathlib import Path
import base64, hashlib, re, sys
log=Path(sys.argv[1]).read_text()
for lang in (('spectrum',) if sys.argv[2]=='SPECTRUM' else ('en','ar')):
    chunks=re.findall(r'^RHIT_PNG '+lang+r' ([A-Za-z0-9+/=]+)$',log,flags=re.MULTILINE)
    if chunks:
        png=base64.b64decode(''.join(chunks),validate=True)
        assert png.startswith(b'\x89PNG\r\n\x1a\n') and png.endswith(b'IEND\xaeB`\x82')
        path=Path(f'build/device-{lang}.png')
        path.write_bytes(png)
        print(f'Screen capture {path.name} SHA256={hashlib.sha256(png).hexdigest()}')
    elif f'RHIT {sys.argv[2]} PASS' in log:
        raise SystemExit('Missing screen capture '+lang)
PY
verify_offline
grep -qx "RHIT $target PASS" "$temp/result"
