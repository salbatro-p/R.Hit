#!/usr/bin/env bash
# Compare the published APKs on ART. Pass --transfer to check project migration.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ "${ANDROID_SERIAL:-}" == emulator-* && "$(adb shell getprop ro.kernel.qemu)" == 1 ]]
case "${1:-}" in
    "") harness=AndroidMixBench ;;
    --transfer) harness=AndroidTransfer ;;
    *) echo "Usage: $0 [--transfer]" >&2; exit 2 ;;
esac
bt="$ANDROID_HOME/build-tools/35.0.0"
android="$ANDROID_HOME/platforms/android-35/android.jar"
old="${RHIT_BASELINE_APK:?Use 0.11.0 for timing or 0.10.0 for --transfer}"
expected=dc35336ad383dd4603174f4b24d1d07ca95b22cfbd5de39b65d8855dce3ed302
if [[ $harness == AndroidTransfer ]];then
    expected=263c789ff71433e4959b7fe3a6eedfd13ecbffb4d69619d9fb19c800a763eb61
fi
new=dist/R.Hit.apk
[[ "$(sha256sum "$old" |cut -d ' ' -f1)" == "$expected" ]]
"$bt/apksigner" verify "$old"
"$bt/apksigner" verify "$new"
sha256sum -c dist/SHA256SUMS
cat dist/SHA256SUMS
tests/device.sh
abi=$(adb shell getprop ro.product.cpu.abi)
case "$abi" in arm64-v8a|armeabi-v7a|x86|x86_64) ;; *) exit 1;; esac
check_offline(){
    local status
    status=$(adb shell 'settings get global airplane_mode_on; settings get global wifi_on; settings get global mobile_data; dumpsys connectivity | grep -i "Active default network"')
    printf 'Airplane / Wi-Fi / mobile data / default route\n%s\n' "$status"
    [[ "$status" == $'1\n0\n0\nActive default network: none' && -z "$(adb reverse --list | tr -d '[:space:]')" ]]
}
check_offline
tmp=$(mktemp -d "$PWD/build/mix-compare.XXXXXX")
dir=$(adb shell mktemp -d /data/local/tmp/rhit.XXXXXX)
[[ "$dir" =~ ^/data/local/tmp/rhit\.[0-9a-zA-Z]{6}$ ]]
trap 'adb shell rm -rf "$dir"; rm -rf "$tmp"' EXIT
mkdir "$tmp/classes" "$tmp/dex" "$tmp/files" "$tmp/files/old" "$tmp/files/new"
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$android:$bt/core-lambda-stubs.jar" -cp 'build/litert.jar:build/litert-api.jar' -d "$tmp/classes" app/src/main/java/p/rhit/*.java "tests/$harness.java"
"$bt/d8" --min-api 26 --lib "$android" --output "$tmp/dex" "$tmp/classes/p/rhit/$harness.class"
(cd "$tmp/dex";zip -q ../files/check.jar classes.dex)
for version in old new;do
    path="${!version}"
    echo "$version APK SHA-256 $(sha256sum "$path" | cut -d ' ' -f1)"
    cp "$path" "$tmp/files/$version/base.apk"
    unzip -jq "$path" "lib/$abi/librhithost.so" -d "$tmp/files/$version"
    unzip -p "$path" assets/demo-en.json > "$tmp/$version.json"
done
cmp "$tmp/old.json" "$tmp/new.json"
adb push -q "$tmp/files/." "$dir/"
if [[ $harness == AndroidTransfer ]]; then
    for version in old new; do
        app="$dir/$version"
        adb shell "chmod 444 $dir/check.jar $app/base.apk $app/librhithost.so && export CLASSPATH=$app/base.apk:$dir/check.jar LD_LIBRARY_PATH=$app && app_process -Djava.library.path=$app /system/bin p.rhit.AndroidTransfer $dir $version" |tee "$tmp/output"
        if [[ $version == old ]]; then
            grep -q '^Original archive written' "$tmp/output"
        else
            grep -q '^Fresh identity, Arabic lyrics' "$tmp/output"
        fi
    done
    echo 'RHIT PROJECT TRANSFER PASS'
    check_offline
    exit 0
fi
echo 'Shared demo. One warm-up and three timed passes per process.'
for version in old new new old;do
    app="$dir/$version"
    echo "Renderer $version"
    adb shell "chmod 444 $dir/check.jar $app/* && export CLASSPATH=$app/base.apk:$dir/check.jar LD_LIBRARY_PATH=$app && app_process -Djava.library.path=$app /system/bin p.rhit.AndroidMixBench $app/base.apk" |tee "$tmp/output"
    grep -q '^98304 frames, 192 blocks, exact PCM, medianNs=' "$tmp/output"
done
echo 'RHIT MIX COMPARISON PASS'
check_offline
