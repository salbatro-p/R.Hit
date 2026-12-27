#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/probe
javac -d build/probe app/src/main/java/p/rhit/{Dsp,Spectrum,DelayProbe,Tonus,Gate}.java tests/ProbeStress.java
java -ea -Xmx24m -cp build/probe p.rhit.ProbeStress
