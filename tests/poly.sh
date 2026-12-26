#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes=build/tests:.cache/json.jar:build/litert.jar:build/litert-api.jar
javac -cp "$classes" -d build/tests app/src/main/java/p/rhit/Poly.java tests/PolyTest.java
java -ea -cp "$classes" p.rhit.PolyTest
