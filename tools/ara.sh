#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
root=build/native/ara
mkdir -p "$root" .cache
unpack() {
    local archive=.cache/$1.tar.gz
    if [ ! -f "$archive" ]; then
        curl -fsSL --retry 3 "https://codeload.github.com/$2/tar.gz/$3" -o "$archive"
    fi
    echo "$4  $archive" | sha256sum -c -
    if [ ! -f "$root/$1/.ready" ]; then
        mkdir -p "$root/$1"
        tar xzf "$archive" --strip-components=1 -C "$root/$1"
        touch "$root/$1/.ready"
    fi
}
unpack clap free-audio/clap e0657772aac32bb40ab383d9bc2e342ee77aab6a 7e054f79b865752e217165485aa00adfed2b075bb8ec99bac82596d19cf46a3b
unpack ARA_API Celemony/ARA_API 65ec5c43b943a48cb5446f448a0492db6af8534b cb4b2af9899095180186383bb1ca564e303bc51d5791b707c575282f263e796e
unpack ARA_Examples Celemony/ARA_Examples abd7c8aa5854591995e1fbf16f854c65b0998e8d ad968aa2ef9455dd9bb4e1be840a9b3152983774ee703c90fc300d15334b0ef4
unpack ARA_Library Celemony/ARA_Library d18a6a5e489816316be84a9de0eaf7307bc1abe4 691b673d02db79d749b1032125bce1d15200cf76ff180b0541bf1df4830c81cf
# Use the natural eight-byte ARM packing for both sides of our in-process
# Android ARMv7 port. Upstream only detects AArch64. Align C++ sized wrappers
# to at least the alignment of their base struct on 32-bit ARM.
if [ ! -f "$root/.arm32" ]; then
    sed -i 's/^#elif defined(__aarch64__)/#elif defined(__arm__) || defined(__aarch64__)/' "$root/ARA_API/ARAInterface.h"
    sed -i 's/alignas (alignof (void\*)) SizedStruct/alignas (8) SizedStruct/g' "$root/ARA_Library/Dispatch/ARADispatchBase.h"
    touch "$root/.arm32"
fi
cpp="$PWD/app/src/main/cpp/ara.cpp"
cd "$root"
flags=(-std=c++20 -O2 -fPIC -shared -Wl,--no-undefined -I. -IARA_Examples -IARA_Examples/TestPlugIn -Iclap/include -DARA_MAJOR_VERSION=2 -DARA_MINOR_VERSION=3 -DARA_PATCH_VERSION=0 -DARA_ENABLE_DEBUG_OUTPUT=1 -DARA_VALIDATE_API_CALLS=1 -DNDEBUG)
sources=(ARA_Examples/TestPlugIn/*.cpp ARA_Examples/TestPlugIn/CLAP/*.cpp ARA_Library/Dispatch/*.cpp ARA_Library/PlugIn/*.cpp ARA_Library/Utilities/*.cpp ARA_Library/Debug/ARADebug.c)
compile() {
    local abi="$1" target="$2" dst="../$1/librhitara.so"
    mkdir -p "../$abi"
    if [ ! -f "$dst" ] || [ "$cpp" -nt "$dst" ] || [ ../../../tools/ara.sh -nt "$dst" ]; then
        local bin="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}/toolchains/llvm/prebuilt/linux-x86_64/bin"
        "$bin/clang++" "--target=${target}26" "${flags[@]}" -Wno-deprecated -static-libstdc++ -Wl,-z,max-page-size=16384 "$cpp" "${sources[@]}" -o "$dst.tmp"
        "$bin/llvm-strip" --strip-unneeded "$dst.tmp"
        mv "$dst.tmp" "$dst"
    fi
}
if [ "${1:-}" = host ]; then
    jdk="${JAVA_HOME:-$ANDROID_HOME/usr/lib/jvm/java-21-openjdk-amd64}"
    mkdir -p ../host
    g++ "${flags[@]}" -I"$jdk/include" -I"$jdk/include/linux" "$cpp" "${sources[@]}" -o ../host/librhitara.so
    exit
fi
compile x86_64 x86_64-linux-android & a=$!
compile arm64-v8a aarch64-linux-android & b=$!
compile x86 i686-linux-android & c=$!
compile armeabi-v7a armv7a-linux-androideabi
wait "$a"; wait "$b"; wait "$c"
