#!/usr/bin/env bash
# Build trusted Android plugins from checksum-pinned sources, without desktop UIs.
set -euo pipefail
cd "$(dirname "$0")/.."
ndk="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}"
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$bin/clang++" || { echo "Android NDK r28c required"; exit 1; }
mkdir -p .cache build/native
archive=.cache/DPF-Plugins.tar.gz
if [ ! -f "$archive" ]; then
    curl --fail --retry 3 -LsS https://codeload.github.com/DISTRHO/DPF-Plugins/tar.gz/df5cb658a2d8dc6e944d8c26a53853a7c0c6c2b2 -o "$archive"
fi
echo "7824972b46ef9df03fbfdb7fa828183ae4c682fb0c4716cd5bedd1552b52ab73  $archive" | sha256sum -c -
src=build/native/distrho
if [ ! -f "$src/.prepared" ]; then
    mkdir -p "$src"
    tar xzf "$archive" -C "$src" --strip-components=1
    for plug in 3BandEQ SoulForce MVerb; do
        sed -i -E 's/(define DISTRHO_PLUGIN_HAS_UI +)1/\10/' "$src/plugins/$plug/DistrhoPluginInfo.h"
    done
    touch "$src/.prepared"
fi
dpf="$src/dpf/distrho"
compile() {
    local abi="$1" target="$2" dst="build/native/$1"
    mkdir -p "$dst"
    local flags=("--target=${target}26" -std=c++17 -O2 -DNDEBUG -fvisibility=hidden -fPIC -shared -static-libstdc++ -Wl,--no-undefined,-z,max-page-size=16384 -I"$dpf" -I"$dpf/src")
    build_library() {
        local name="$1"
        shift
        if [ ! -e "$dst/$name" ] || [ tools/plugins.sh -nt "$dst/$name" ] || { [ "$name" = librhithost.so ] && [[ app/src/main/cpp/host.cpp -nt "$dst/$name" || app/src/main/cpp/live.cpp -nt "$dst/$name" ]]; }; then
            "$bin/clang++" "${flags[@]}" "$@" -llog -ldl -lm -o "$dst/$name.tmp"
            "$bin/llvm-strip" --strip-unneeded "$dst/$name.tmp"
            mv "$dst/$name.tmp" "$dst/$name"
        fi
    }
    plugin() {
        build_library "lib$2.so" "-I$src/plugins/$1" "-DDISTRHO_PLUGIN_TARGET_$3" "$src/plugins/$1/DistrhoPlugin$1.cpp" "$dpf/DistrhoPluginMain.cpp"
    }
    plugin 3BandEQ rhiteq LV2
    plugin SoulForce rhitforce CLAP
    plugin MVerb rhitverb VST3
    build_library librhithost.so -ffp-contract=off app/src/main/cpp/host.cpp app/src/main/cpp/live.cpp
}
if [ "${1:-}" = test ]; then compile x86_64 x86_64-linux-android; exit; fi
compile x86_64 x86_64-linux-android & a=$!
compile arm64-v8a aarch64-linux-android & b=$!
compile x86 i686-linux-android & c=$!
compile armeabi-v7a armv7a-linux-androideabi
wait "$a"; wait "$b"; wait "$c"
