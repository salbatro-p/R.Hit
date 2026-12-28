#!/usr/bin/env bash
# Compare live AudioTrack playback on one disposable emulator before and after
# a normal update. Never clear app data, uninstall, or force a downgrade.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ "${ANDROID_SERIAL:-}" == emulator-* && "$(adb shell getprop ro.kernel.qemu)" == 1 ]]
devices=$(adb devices | awk '$1 ~ /^emulator-/ {print $1}')
[[ "$devices" == "$ANDROID_SERIAL" ]] || { echo 'Run this comparison with only one emulator running.' >&2;exit 1; }
base=ff62da6d08ec2b1dcd822a077a2ac0f33973ee28
mkdir -p build
output=$(mktemp -d "$PWD/build/playback.XXXXXX")
echo "Playback records in $output"
work=$(mktemp -d "$PWD/build/previous.XXXXXX")
trap 'rm -rf "$work"' EXIT
git archive "$base" app/src/main/java tests dist |tar -xf - -C "$work"
mkdir "$work/build"
cp build/litert.jar build/litert-api.jar "$work/build/"
cmp <(unzip -p "$work/dist/R.Hit.apk" assets/demo-en.json) <(unzip -p dist/R.Hit.apk assets/demo-en.json)
expected=dc35336ad383dd4603174f4b24d1d07ca95b22cfbd5de39b65d8855dce3ed302
[[ "$(sha256sum "$work/dist/R.Hit.apk" | cut -d ' ' -f1)" == "$expected" ]]
RHIT_COMPARE_APK="$work/dist/R.Hit.apk" tests/package.sh > "$output/package.log"
unset RHIT_UPGRADE_APK RHIT_INTERRUPTION RHIT_OVERDUB RHIT_NATIVE RHIT_LOSS RHIT_SWITCH
unset RHIT_RECOVERY RHIT_REOPEN RHIT_DESKTOP RHIT_PACKETS
export RHIT_LIVE=yes RHIT_PUSH_INSTALL=yes
run_version(){
    local folder=$1 version=$2 pass
    for pass in first repeat;do
        if [[ "$pass" == first ]];then export RHIT_REUSE=no;else export RHIT_REUSE=yes;fi
        echo "Starting $version $pass"
        (cd "$folder";tests/offline.sh) |tee "$output/$version-$pass.log"
        grep -q '^RHIT LIVE PASS' "$output/$version-$pass.log"
    done
}
run_version "$work" previous
run_version "$PWD" current
