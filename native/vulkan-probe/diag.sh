#!/bin/sh
# PLHome device diagnostic: collects what decides whether llama.cpp can use this phone's GPU
# through Vulkan, into one log file to share. Run it from a computer over adb:
#
#   adb push plhome-vulkan-probe-arm64-v8a /data/local/tmp/
#   adb push diag.sh /data/local/tmp/
#   adb shell sh /data/local/tmp/diag.sh /data/local/tmp /data/local/tmp/llama
#   adb pull /data/local/tmp/plhome-vulkan-diag.log .
#
# $1  directory holding plhome-vulkan-probe-arm64-v8a (default: this script's directory)
# $2  optional: directory with the extracted llama-runtime-arm64-v8a.tar.gz, to run
#     llama-server --list-devices the same way the app does (linker64 + LD_LIBRARY_PATH)
# LOG overrides the log path (default /data/local/tmp/plhome-vulkan-diag.log).
set -u

here=$(cd "$(dirname "$0")" && pwd)
probe_dir=${1:-$here}
runtime_dir=${2:-}
log=${LOG:-/data/local/tmp/plhome-vulkan-diag.log}

section() { printf '\n==== %s ====\n' "$1"; }
prop() { printf '%s=%s\n' "$1" "$(getprop "$1" 2>/dev/null)"; }

exec >"$log" 2>&1

echo "PLHome Vulkan diagnostic"
echo "time: $(date 2>/dev/null)"

section "Device and build"
for p in ro.product.model ro.product.device ro.product.brand ro.product.cpu.abi \
  ro.product.cpu.abilist ro.board.platform ro.hardware ro.hardware.vulkan ro.hardware.egl \
  ro.build.version.release ro.build.version.sdk ro.build.fingerprint ro.build.version.security_patch; do
  prop "$p"
done

section "Kernel and CPU"
uname -a
uname -m
grep -E '^(processor|CPU part|Features)' /proc/cpuinfo 2>/dev/null | sort | uniq -c | head -40

section "Vulkan and GPU driver files"
ls -l /system/lib64/libvulkan.so /vendor/lib64/libvulkan.so 2>&1
for f in /vendor/lib64/hw/*; do
  case "$f" in
    *vulkan* | *gralloc* | *mali* | *adreno* | *powervr* | *gpu*) ls -l "$f" ;;
  esac
done 2>&1
ls -l /vendor/lib64/egl/ 2>/dev/null
ls -l /system/lib64/egl/ 2>/dev/null
find /vendor/etc /system/etc -iname '*vulkan*' 2>/dev/null | head -20

section "Probe: what the loader and driver report"
probe="$probe_dir/plhome-vulkan-probe-arm64-v8a"
if [ -f "$probe" ]; then
  chmod 755 "$probe" 2>/dev/null
  "$probe"
  echo "probe exit code: $?"
else
  echo "probe not found at $probe"
fi

section "llama.cpp devices (as the app sees them)"
if [ -n "$runtime_dir" ] && [ -x "$runtime_dir/llama-server" ]; then
  /system/bin/env LD_LIBRARY_PATH="$runtime_dir:/vendor/lib64:/system/lib64" \
    /system/bin/linker64 "$runtime_dir/llama-server" --list-devices
  echo "llama-server exit code: $?"
else
  echo "skipped: no runtime directory with llama-server given as the second argument"
fi

section "Done"
echo "log written to $log"
