#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tests/engine.sh
javac -cp .cache/json.jar:build/tests -d build/tests tests/LoadTest.java
java -ea -Xmx64m -cp .cache/json.jar:build/tests p.rhit.LoadTest
