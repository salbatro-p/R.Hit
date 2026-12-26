#!/usr/bin/env bash
# Source this file on the Debian 13 x86_64 Cloud image with OpenJDK 21 JRE.
# Uses a user-owned SDK and does not change the system installation.
export ANDROID_HOME="${ANDROID_HOME:-/workspace/sdk}"
export PATH="$ANDROID_HOME/usr/lib/jvm/java-21-openjdk-amd64/bin:$ANDROID_HOME/platform-tools:$PATH"
rhit_prepare_tools() (
    set -euo pipefail
    mkdir -p "$ANDROID_HOME"
    cd "$ANDROID_HOME"
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    fetch_verified() {
        curl -fsSL --retry 3 "$1" -o "$tmp/package"
        echo "$2  $tmp/package" | sha256sum -c -
    }
    repo=https://dl.google.com/android/repository
    if ! command -v javac >/dev/null; then
        fetch_verified 'https://deb.debian.org/debian/pool/main/o/openjdk-21/openjdk-21-jdk-headless_21.0.13+9-1~deb13u2_amd64.deb' fc39e84c52e86abb9e335bdf7bcec37a5fafbcb2eb4aa4893bd5ceec7dc941d2
        dpkg-deb -x "$tmp/package" .
        lib=usr/lib/jvm/java-21-openjdk-amd64/lib/libjli.so
        if [ ! -e "$lib" ]; then ln -s "/$lib" "$lib"; fi
    fi
    if [ ! -f platforms/android-35/android.jar ]; then
        fetch_verified "$repo/platform-35_r02.zip" 0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0
        unzip -qo "$tmp/package" -d platforms
    fi
    if [ ! -x build-tools/35.0.0/aapt2 ]; then
        fetch_verified "$repo/build-tools_r35_linux.zip" bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88
        mkdir -p build-tools
        unzip -qo "$tmp/package" -d "$tmp"
        mv "$tmp/android-15" build-tools/35.0.0
    fi
    if [ ! -x platform-tools/adb ]; then
        fetch_verified "$repo/platform-tools_r37.0.4-linux.zip" dc3b78d8707b2163a510bc6a4715315e7735df71282d5112544fceeb96ad9ec8
        unzip -qo "$tmp/package"
    fi
    if [ ! -x ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/clang++ ]; then
        fetch_verified "$repo/android-ndk-r28c-linux.zip" dfb20d396df28ca02a8c708314b814a4d961dc9074f9a161932746f815aa552f
        mkdir -p ndk
        unzip -q "$tmp/package" -d "$tmp"
        mv "$tmp/android-ndk-r28c" ndk/28.2.13676358
    fi
    javac -version
    java -version
    build-tools/35.0.0/aapt2 version
    platform-tools/adb version
)
rhit_prepare_tools
