#!/usr/bin/env bash
# Run after tests/engine.sh. Keep the fallback check in its own JVM.
set -euo pipefail
cd "$(dirname "$0")/.."
jdk="${JAVA_HOME:-$ANDROID_HOME/usr/lib/jvm/java-21-openjdk-amd64}"
tmp=$(mktemp -d "$PWD/build/live.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
javac -cp .cache/json.jar -d "$tmp" app/src/main/java/p/rhit/{Dsp,Tonus,Gate,Engine,LiveMix,Rack}.java tests/{LiveMixTest,LiveStress}.java
run_live_check() {
    java -ea -Xmx48m -Xcheck:jni -Djava.library.path="$tmp" -cp ".cache/json.jar:$tmp" p.rhit.LiveStress "$1"
}
run_live_check fallback
g++ -fPIC -shared -O2 -g -std=c++17 -ffp-contract=off -Wall -Wextra -Werror \
    -D_GLIBCXX_ASSERTIONS -fsanitize=undefined,float-cast-overflow -fno-sanitize-recover=all \
    -I"$jdk/include" -I"$jdk/include/linux" app/src/main/cpp/live.cpp -o "$tmp/librhithost.so"
run_live_check native
# The standalone harness can use AddressSanitizer without preloading it into ART or the JVM.
g++ -O1 -g -std=c++17 -ffp-contract=off -D_GLIBCXX_ASSERTIONS -fno-omit-frame-pointer \
    -fsanitize=address,undefined,float-cast-overflow -fno-sanitize-recover=all \
    -I"$jdk/include" -I"$jdk/include/linux" tests/LiveMemory.cpp -o "$tmp/check"
"$tmp/check"
