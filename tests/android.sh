#!/usr/bin/env bash
# Run only on a test emulator. Creates an editable demo session.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ "${RHIT_LOSS:-no}" == yes ]];then
    [[ "${RHIT_OFFLINE:-no}" == yes && "${ANDROID_SERIAL:-}" == emulator-* &&
        "$(adb shell getprop ro.kernel.qemu)" == 1 && "$(adb shell getprop ro.build.version.sdk)" -ge 29 ]] ||
        { echo 'Renderer termination requires an isolated offline Android 10+ test emulator'; exit 1; }
fi
bt="$ANDROID_HOME/build-tools/35.0.0"
android="$ANDROID_HOME/platforms/android-35/android.jar"
tmp=$(mktemp -d "$PWD/build/test.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/classes" "$tmp/dex"
"$bt/aapt2" link -I "$android" --manifest tests/AndroidManifest.xml -o "$tmp/test.apk"
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$android:$bt/core-lambda-stubs.jar" -cp 'build/litert.jar:build/litert-api.jar' -d "$tmp/classes" app/src/main/java/p/rhit/*.java tests/Smoke.java tests/NativeTest.java tests/Interruption.java tests/DesktopInput.java tests/PacketInput.java
"$bt/d8" --min-api 26 --lib "$android" --output "$tmp/dex" "$tmp"/classes/p/rhit/{Smoke,NativeTest,Interruption,DesktopInput,PacketInput}*.class
(cd "$tmp/dex" && zip -q ../test.apk classes.dex)
"$bt/apksigner" sign --ks "$HOME/.android/rhit-debug.jks" --ks-pass pass:android "$tmp/test.apk"
# Reuse an existing test installation only after checking both packages. A
# test APK rebuild can change ZIP timestamps, so compare its DEX and manifest.
if [[ "${RHIT_REUSE:-no}" == yes ]]; then
    for pkg in p.rhit.preview p.rhit.preview.test; do
        path=$(adb shell pm path "$pkg" | tr -d '\r' | sed -n 's/^package://p')
        [[ -n "$path" && "$path" != *$'\n'* ]] || { echo "Missing single APK for $pkg"; exit 1; }
        adb pull -q "$path" "$tmp/$pkg.apk"
    done
    cmp dist/R.Hit.apk "$tmp/p.rhit.preview.apk"
    for entry in classes.dex AndroidManifest.xml; do
        unzip -p "$tmp/test.apk" "$entry" > "$tmp/reference"
        unzip -p "$tmp/p.rhit.preview.test.apk" "$entry" > "$tmp/installed"
        cmp "$tmp/reference" "$tmp/installed"
    done
    echo 'Reused installation. Application bytes, test DEX and test manifest match.'
else
    flags=(--no-incremental -r)
    if [[ "${RHIT_PUSH_INSTALL:-no}" == yes ]];then flags+=(--no-streaming);fi
    adb install "${flags[@]}" dist/R.Hit.apk
    adb install "${flags[@]}" "$tmp/test.apk"
fi
if [[ "${RHIT_OFFLINE:-no}" == yes ]]; then
    adb shell pm grant p.rhit.preview android.permission.RECORD_AUDIO
fi
if [[ "${RHIT_DESKTOP:-no}" == yes || "${RHIT_PACKETS:-no}" == yes ]]; then
    path=$(adb shell pm path p.rhit.preview | tr -d '\r' | sed -n 's/^package://p')
    adb pull -q "$path" "$tmp/installed.apk"
    cmp dist/R.Hit.apk "$tmp/installed.apk"
    echo "Installed application matches dist/R.Hit.apk"
    if [[ "${RHIT_PACKETS:-no}" == yes ]];then
        adb shell am instrument -w p.rhit.preview.test/p.rhit.PacketInput | tee "$tmp/log"
        grep -q 'RHIT PACKET INPUT PASS' "$tmp/log"
    else
        adb shell am instrument -w p.rhit.preview.test/p.rhit.DesktopInput | tee "$tmp/log"
        grep -q 'RHIT DESKTOP INPUT PASS' "$tmp/log"
    fi
    exit 0
fi
if [[ "${RHIT_INTERRUPTION:-no}" == yes ]]; then
    [[ "${RHIT_OFFLINE:-no}" == yes && "${ANDROID_SERIAL:-}" == emulator-* && "$(adb shell getprop ro.kernel.qemu)" == 1 ]] || {
        echo "Run RHIT_INTERRUPTION=yes tests/offline.sh on a disposable emulator"; exit 1;
    }
    # Only stop the app after the test has confirmed a live microphone and
    # checked the recorded prefix. The resulting instrumentation exit is expected.
    adb shell am instrument -w -e phase capture p.rhit.preview.test/p.rhit.Interruption >"$tmp/record" 2>&1 &
    rec=$!
    for ((i=0; i<240; i++)); do
        grep -q 'RHIT INPUT READY' "$tmp/record" && break
        kill -0 "$rec" 2>/dev/null || break
        sleep 1
    done
    cat "$tmp/record"
    grep -q 'RHIT INPUT READY' "$tmp/record"
    adb shell am force-stop p.rhit.preview
    wait "$rec" || true
    [[ -z "$(adb shell pidof p.rhit.preview || true)" ]]
    echo 'Android force-stop confirmed during microphone capture'
    for phase in restart again;do
        adb shell am instrument -w -e phase "$phase" p.rhit.preview.test/p.rhit.Interruption |tee "$tmp/log"
        grep -q "RHIT $phase PASS" "$tmp/log"
    done
    echo 'RHIT INTERRUPTION PASS'
    exit 0
fi
adb shell am instrument -w -e loss "${RHIT_LOSS:-no}" -e reopen "${RHIT_REOPEN:-no}" -e live "${RHIT_LIVE:-no}" -e overdub "${RHIT_OVERDUB:-no}" -e switch "${RHIT_SWITCH:-no}" -e native "${RHIT_NATIVE:-no}" -e offline "${RHIT_OFFLINE:-no}" -e recovery "${RHIT_RECOVERY:-no}" -e link "${RHIT_LINK:-no}" p.rhit.preview.test/p.rhit.Smoke | tee "$tmp/log"
if [[ "${RHIT_LOSS:-no}" == yes ]]; then
    grep -q 'RHIT LOSS PASS' "$tmp/log"
elif [[ "${RHIT_REOPEN:-no}" == yes ]]; then
    grep -q 'RHIT REOPEN PASS' "$tmp/log"
elif [[ "${RHIT_LIVE:-no}" == yes ]]; then
    grep -q 'RHIT LIVE PASS' "$tmp/log"
elif [[ "${RHIT_OVERDUB:-no}" == yes ]]; then
    grep -q 'RHIT OVERDUB PASS' "$tmp/log"
elif [[ "${RHIT_SWITCH:-no}" == yes ]]; then
    grep -q 'RHIT SWITCH PASS' "$tmp/log"
elif [[ "${RHIT_RECOVERY:-no}" == yes ]]; then
    grep -q 'RHIT RECOVERY PASS' "$tmp/log"
elif [[ "${RHIT_NATIVE:-no}" == yes ]]; then
    grep -q 'RHIT NATIVE PASS' "$tmp/log"
else
    grep -q 'RHIT PASS' "$tmp/log"
fi
