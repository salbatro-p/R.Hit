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
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$android:$bt/core-lambda-stubs.jar" -cp 'build/litert.jar:build/litert-api.jar' -d "$tmp/classes" app/src/main/java/p/rhit/*.java tests/Smoke.java tests/NativeTest.java
"$bt/d8" --min-api 26 --lib "$android" --output "$tmp/dex" "$tmp"/classes/p/rhit/{Smoke,NativeTest}*.class
(cd "$tmp/dex" && zip -q ../test.apk classes.dex)
"$bt/apksigner" sign --ks "$HOME/.android/rhit-debug.jks" --ks-pass pass:android "$tmp/test.apk"
adb install --no-incremental -r dist/R.Hit.apk
adb install --no-incremental -r "$tmp/test.apk"
adb shell am instrument -w -e link "${RHIT_LINK:-no}" p.rhit.test/p.rhit.Smoke | tee "$tmp/log"
grep -q 'RHIT PASS' "$tmp/log"
