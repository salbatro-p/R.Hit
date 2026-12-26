#!/usr/bin/env bash
# Disposable Android emulator only. Do not alter the device's connectivity.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ "${ANDROID_SERIAL:-}" == emulator-* && "$(adb shell getprop ro.kernel.qemu)" == 1 ]] || {
    echo "Set ANDROID_SERIAL to an isolated disposable Android emulator" >&2; exit 1;
}
verify_offline() {
    local state
    state=$(adb shell 'settings get global airplane_mode_on; settings get global wifi_on; settings get global mobile_data; dumpsys connectivity | grep -i "Active default network"')
    printf 'Airplane / Wi-Fi / mobile data / default route\n%s\n' "$state"
    [[ "$state" == $'1\n0\n0\nActive default network: none' ]]
    [[ -z "$(adb reverse --list | tr -d '[:space:]')" ]]
}
sha256sum -c dist/SHA256SUMS
cat dist/SHA256SUMS
adb shell 'getprop ro.build.version.release; getprop ro.product.cpu.abi; getconf PAGE_SIZE'
verify_offline
RHIT_OFFLINE=yes RHIT_LINK=no tests/android.sh
verify_offline
