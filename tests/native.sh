#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# Run tools/plugins.sh and tests/engine.sh first for pinned headers and org.json.
jdk="${JAVA_HOME:-$ANDROID_HOME/usr/lib/jvm/java-21-openjdk-amd64}"
dst=$PWD/build/native/host
mkdir -p "$dst"
if [ ! -f "$dst/librhitara.so" ] || [ app/src/main/cpp/ara.cpp -nt "$dst/librhitara.so" ]; then tools/ara.sh host; fi
src=build/native/distrho
dpf=$src/dpf/distrho
plugin() {
    if [ ! -e "$dst/lib$2.so" ]; then
        g++ -fPIC -shared -O2 -std=c++17 -fvisibility=hidden -I"$dpf" -I"$src/plugins/$1" "-DDISTRHO_PLUGIN_TARGET_$3" "$src/plugins/$1/DistrhoPlugin$1.cpp" "$dpf/DistrhoPluginMain.cpp" -o "$dst/lib$2.so"
    fi
}
plugin 3BandEQ rhiteq LV2
plugin SoulForce rhitforce CLAP
plugin MVerb rhitverb VST3
g++ -fPIC -shared -O2 -std=c++17 -I"$dpf/src" -I"$jdk/include" -I"$jdk/include/linux" -ffp-contract=off app/src/main/cpp/host.cpp app/src/main/cpp/live.cpp -o "$dst/librhithost.so" -ldl
javac -cp .cache/json.jar -d "$dst" app/src/main/java/p/rhit/{Dsp,Tonus,Gate,Engine,LiveMix,FilesOut,Rack,Slices}.java tests/NativeTest.java tests/MixTest.java tests/LiveMixTest.java
LD_LIBRARY_PATH="$dst:${LD_LIBRARY_PATH:-}" java -cp ".cache/json.jar:$dst" p.rhit.NativeTest
LD_LIBRARY_PATH="$dst:${LD_LIBRARY_PATH:-}" java -ea -Xmx64m -cp ".cache/json.jar:$dst" p.rhit.MixTest
LD_LIBRARY_PATH="$dst:${LD_LIBRARY_PATH:-}" java -ea -Xmx64m -cp ".cache/json.jar:$dst" p.rhit.LiveMixTest
