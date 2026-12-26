#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build
g++ -O2 -std=c++17 -pthread bridge/jack.cpp -ljack -o build/rhit-jack
adb reverse --no-rebind localabstract:rhit.audio tcp:39841
trap 'adb reverse --remove localabstract:rhit.audio' EXIT
if [ "${1:-}" = pipewire ]; then pw-jack ./build/rhit-jack; else ./build/rhit-jack; fi
