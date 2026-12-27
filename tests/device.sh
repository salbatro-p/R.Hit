#!/usr/bin/env bash
# Report the Android release, ABI and measured kernel page size.
# Android 8 images can lack getconf. Read the shell's own mapping in that case.
set -euo pipefail
adb shell '
getprop ro.build.version.release
getprop ro.product.cpu.abi
if command -v getconf >/dev/null; then
    getconf PAGE_SIZE
else
    set -- $(grep -m 1 "^KernelPageSize:" /proc/self/smaps)
    [ "$#" -eq 3 ] && [ "$3" = kB ] && [ "$2" -gt 0 ] || exit 1
    echo "$(($2 * 1024))"
fi'
