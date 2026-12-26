#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:?Set ANDROID_HOME}"
bt="$sdk/build-tools/35.0.0"
android="$sdk/platforms/android-35/android.jar"
src=app/src/main
dest="${RHIT_OUT:-dist}"
mkdir -p build .cache "$dest"
fetch() {
  local dest=".cache/$1"
  if ! echo "$2  $dest" | sha256sum --check --status 2>/dev/null; then
    curl --fail --retry 3 -LsS "$3" -o "$dest.tmp"
    echo "$2  $dest.tmp" | sha256sum --check
    mv "$dest.tmp" "$dest"
  fi
}
aar() {
  fetch "$1.aar" "$2" "https://repo.maven.apache.org/maven2/org/tensorflow/$1/2.16.1/$1-2.16.1.aar"
  unzip -p ".cache/$1.aar" classes.jar > "build/$1.jar"
}
aar tensorflow-lite 34b065817e294e7dd3569504e8b9454938ceae453b6a459da54d5f6e45d3c94e
aar tensorflow-lite-api 885b95bc9e47a4aa5cf8e71523aed9b05e397cfef1ea09773f13fea8b649fcee
fetch nmp.tflite 3db297d54af8e01c6e5618245c956b1d71b6a2b978cb2dedb527173186552676 https://raw.githubusercontent.com/spotify/basic-pitch/fa5997af0a8210982619003269994a1be25eddf3/basic_pitch/saved_models/icassp_2022/nmp.tflite
tmp=$(mktemp -d "$PWD/build/run.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/classes" "$tmp/dex"
cp -r "$src/assets" "$tmp/assets"
cp .cache/nmp.tflite "$tmp/assets"
unzip -qo .cache/tensorflow-lite.aar 'jni/*/*.so' -d "$tmp"
mv "$tmp/jni" "$tmp/lib"
tools/plugins.sh
tools/ara.sh
for dir in "$tmp"/lib/*; do cp build/native/"${dir##*/}"/librhit*.so "$dir/"; done
"$bt/aapt2" compile --dir "$src/res" -o "$tmp/res.zip"
"$bt/aapt2" link -I "$android" --manifest "$src/AndroidManifest.xml" -A "$tmp/assets" --java "$tmp/gen" -o "$tmp/base.apk" "$tmp/res.zip"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$android:$bt/core-lambda-stubs.jar" -cp 'build/*' -d "$tmp/classes" $(find "$src/java" "$tmp/gen" -name '*.java')
(cd "$tmp/classes" && zip -qr ../app.jar .)
"$bt/d8" --min-api 26 --lib "$android" --output "$tmp/dex" "$tmp/app.jar" build/tensorflow-lite*.jar
(cd "$tmp" && zip -qr base.apk lib && cd dex && zip -q ../base.apk *.dex)
"$bt/zipalign" -f 4 "$tmp/base.apk" "$tmp/aligned.apk"
key="${RHIT_KEYSTORE:-$HOME/.android/rhit-debug.jks}"
if [ -z "${RHIT_KEYSTORE:-}" ]; then
  mkdir -p "$HOME/.android"
  export RHIT_PASSWORD=android
  if [ ! -f "$key" ]; then
    keytool -genkeypair -keystore "$key" -storepass:env RHIT_PASSWORD -alias androiddebugkey -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Android Debug,O=R.Hit,C=MA"
  fi
fi
"$bt/apksigner" sign --ks "$key" --ks-pass env:RHIT_PASSWORD --out "$dest/R.Hit.apk" "$tmp/aligned.apk"
"$bt/apksigner" verify --verbose "$dest/R.Hit.apk"
sha256sum "$dest/R.Hit.apk" > "$dest/SHA256SUMS"
