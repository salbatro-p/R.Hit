#!/usr/bin/env bash
# Stand-alone Android runtime check for disposable emulators. Does not install
# the APK. All app code, native libraries and the model come from dist.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ "${ANDROID_SERIAL:-}" == emulator-* && "$(adb shell getprop ro.kernel.qemu)" == 1 ]]
bt="$ANDROID_HOME/build-tools/35.0.0"
android="$ANDROID_HOME/platforms/android-35/android.jar"
abi=$(adb shell getprop ro.product.cpu.abi)
case "$abi" in arm64-v8a|x86_64|x86|armeabi-v7a) ;; *) exit 1;; esac
sha256sum -c dist/SHA256SUMS
cat dist/SHA256SUMS
adb shell 'getprop ro.build.version.release; getprop ro.product.cpu.abi; getconf PAGE_SIZE'
tmp=$(mktemp -d "$PWD/build/rt.XXXXXX")
dir=$(adb shell mktemp -d /data/local/tmp/rhit.XXXXXX)
[[ "$dir" =~ ^/data/local/tmp/rhit\.[0-9a-zA-Z]{6}$ ]]
trap 'adb shell rm -rf "$dir"; rm -rf "$tmp"' EXIT
mkdir "$tmp/classes" "$tmp/dex" "$tmp/files"
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$android:$bt/core-lambda-stubs.jar" -cp 'build/litert.jar:build/litert-api.jar' -d "$tmp/classes" app/src/main/java/p/rhit/*.java tests/{AudioRuntime,Smoke,NativeTest}.java
"$bt/d8" --min-api 26 --lib "$android" --output "$tmp/dex" "$tmp"/classes/p/rhit/{AudioRuntime,Smoke,NativeTest}*.class
(cd "$tmp/dex"; zip -q ../files/check.jar classes.dex)
unzip -jq dist/R.Hit.apk "lib/$abi/*.so" -d "$tmp/files"
cp dist/R.Hit.apk "$tmp/files/"
adb push -q "$tmp/files/." "$dir/"
adb shell "chmod 444 $dir/* && export CLASSPATH=$dir/R.Hit.apk:$dir/check.jar LD_LIBRARY_PATH=$dir && app_process -Djava.library.path=$dir /system/bin p.rhit.AudioRuntime $dir" |tee "$tmp/output"
grep -q 'RHIT ANDROID RUNTIME PASS' "$tmp/output"
