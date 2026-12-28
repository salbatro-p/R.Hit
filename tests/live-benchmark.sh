#!/usr/bin/env bash
# Use the same compiler and demo for both mixer revisions. Run tests/engine.sh first.
set -euo pipefail
cd "$(dirname "$0")/.."
jdk="${JAVA_HOME:-$ANDROID_HOME/usr/lib/jvm/java-21-openjdk-amd64}"
tmp=$(mktemp -d "$PWD/build/live-bench.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
sha256sum -c dist/SHA256SUMS
cat dist/SHA256SUMS
unzip -p dist/R.Hit.apk assets/demo-en.json > "$tmp/demo.json"
javac -cp .cache/json.jar -d "$tmp" app/src/main/java/p/rhit/{Dsp,Tonus,Gate,Engine,LiveMix,Rack}.java tests/LiveBenchmark.java
git show ff62da6d08ec2b1dcd822a077a2ac0f33973ee28:app/src/main/cpp/live.cpp >"$tmp/old.cpp"
cp app/src/main/cpp/live.cpp "$tmp/new.cpp"
for src in old new;do
    mkdir "$tmp/$src"
    echo "$src source SHA-256 $(sha256sum "$tmp/$src.cpp" |cut -d ' ' -f1)"
    g++ -fPIC -shared -O2 -std=c++17 -ffp-contract=off -Wall -Wextra -Werror \
        -I"$jdk/include" -I"$jdk/include/linux" "$tmp/$src.cpp" -o "$tmp/$src/librhithost.so"
done
echo 'Linux host. 3 warm-up and 15 timed passes per mix, including output copy.'
for src in old new new old;do
    echo "Renderer $src"
    java -ea -Xmx64m -Djava.library.path="$tmp/$src" -cp ".cache/json.jar:$tmp" p.rhit.LiveBenchmark "$tmp/demo.json"
done
