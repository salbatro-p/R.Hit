#!/usr/bin/env bash
# Run only on a test emulator. Creates an editable demo session.
set -euo pipefail
cd "$(dirname "$0")/.."
bt="$ANDROID_HOME/build-tools/35.0.0"
android="$ANDROID_HOME/platforms/android-35/android.jar"
tmp=$(mktemp -d "$PWD/build/test.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/classes" "$tmp/dex"
"$bt/aapt2" link -I "$android" --manifest tests/AndroidManifest.xml -o "$tmp/test.apk"
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$android:$bt/core-lambda-stubs.jar" -cp 'build/litert.jar:build/litert-api.jar' -d "$tmp/classes" app/src/main/java/p/rhit/*.java tests/Smoke.java tests/NativeTest.java tests/Interruption.java
"$bt/d8" --min-api 26 --lib "$android" --output "$tmp/dex" "$tmp"/classes/p/rhit/{Smoke,NativeTest,Interruption}*.class
(cd "$tmp/dex" && zip -q ../test.apk classes.dex)
"$bt/apksigner" sign --ks "$HOME/.android/rhit-debug.jks" --ks-pass pass:android "$tmp/test.apk"
adb install --no-incremental -r dist/R.Hit.apk
if [[ "${RHIT_OFFLINE:-no}" == yes ]]; then
    adb shell pm grant p.rhit android.permission.RECORD_AUDIO
fi
adb install --no-incremental -r "$tmp/test.apk"
if [[ "${RHIT_INTERRUPTION:-no}" == yes ]]; then
    [[ "${RHIT_OFFLINE:-no}" == yes && "${ANDROID_SERIAL:-}" == emulator-* && "$(adb shell getprop ro.kernel.qemu)" == 1 ]] || {
        echo "Run RHIT_INTERRUPTION=yes tests/offline.sh on a disposable emulator"; exit 1;
    }
    # Only stop the app after the test has confirmed a live microphone and
    # checked the recorded prefix. The resulting instrumentation exit is expected.
    adb shell am instrument -w -e phase capture p.rhit.test/p.rhit.Interruption >"$tmp/record" 2>&1 &
    rec=$!
    for ((i=0; i<240; i++)); do
        grep -q 'RHIT INPUT READY' "$tmp/record" && break
        kill -0 "$rec" 2>/dev/null || break
        sleep 1
    done
    cat "$tmp/record"
    grep -q 'RHIT INPUT READY' "$tmp/record"
    adb shell am force-stop p.rhit
    wait "$rec" || true
    [[ -z "$(adb shell pidof p.rhit || true)" ]]
    echo 'Android force-stop confirmed during microphone capture'
    for phase in restart again;do
        adb shell am instrument -w -e phase "$phase" p.rhit.test/p.rhit.Interruption |tee "$tmp/log"
        grep -q "RHIT $phase PASS" "$tmp/log"
    done
    echo 'RHIT INTERRUPTION PASS'
    exit 0
fi
adb shell am instrument -w -e switch "${RHIT_SWITCH:-no}" -e native "${RHIT_NATIVE:-no}" -e offline "${RHIT_OFFLINE:-no}" -e recovery "${RHIT_RECOVERY:-no}" -e link "${RHIT_LINK:-no}" p.rhit.test/p.rhit.Smoke | tee "$tmp/log"
if [[ "${RHIT_SWITCH:-no}" == yes ]]; then
    grep -q 'RHIT SWITCH PASS' "$tmp/log"
elif [[ "${RHIT_RECOVERY:-no}" == yes ]]; then
    grep -q 'RHIT RECOVERY PASS' "$tmp/log"
elif [[ "${RHIT_NATIVE:-no}" == yes ]]; then
    grep -q 'RHIT NATIVE PASS' "$tmp/log"
else
    grep -q 'RHIT PASS' "$tmp/log"
fi
