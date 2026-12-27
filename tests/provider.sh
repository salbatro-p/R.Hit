#!/usr/bin/env bash
# Minimal control APK for WebView failures on an offline disposable emulator.
set -euo pipefail
cd "$(dirname "$0")/.."
bt="${ANDROID_HOME:?}/build-tools/35.0.0"
android="$ANDROID_HOME/platforms/android-35/android.jar"
pkg=p.rhit.viewcheck
mkdir -p build
tmp=$(mktemp -d "$PWD/build/viewcheck.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/classes" "$tmp/dex"
"$bt/aapt2" link -I "$android" --manifest tests/provider/AndroidManifest.xml -o "$tmp/check.apk"
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$android:$bt/core-lambda-stubs.jar" -d "$tmp/classes" tests/provider/*.java
"$bt/d8" --min-api 26 --lib "$android" --output "$tmp/dex" "$tmp"/classes/p/rhit/viewcheck/*.class
(cd "$tmp/dex" && zip -q ../check.apk classes.dex)
"$bt/apksigner" sign --ks "$HOME/.android/rhit-debug.jks" --ks-pass pass:android "$tmp/check.apk"
"$bt/apksigner" verify "$tmp/check.apk"
[[ "${ANDROID_SERIAL:-}" == emulator-* && "$(adb shell getprop ro.kernel.qemu)" == 1 ]]
verify_offline() {
    local report
    report=$(adb shell 'settings get global airplane_mode_on; settings get global wifi_on; settings get global mobile_data; dumpsys connectivity | grep -i "Active default network"')
    printf 'Airplane / Wi-Fi / mobile data / default route\n%s\n' "$report"
    [[ "$report" == $'1\n0\n0\nActive default network: none' && -z "$(adb reverse --list | tr -d '[:space:]')" ]]
}
adb shell 'getprop ro.build.version.release;getprop ro.product.cpu.abi;getconf PAGE_SIZE'
verify_offline
[[ -z "$(adb shell pm list packages "$pkg")" ]] || { echo "Use a clean test emulator"; exit 1; }
adb install --no-incremental "$tmp/check.apk"
trap 'adb uninstall "$pkg"; rm -rf "$tmp"' EXIT
adb shell am instrument -w "$pkg/.Check" | tee "$tmp/log"
verify_offline
grep -qx 'PAGE VISIBLE' "$tmp/log"
