#!/usr/bin/env bash
# Capture full-size reference screenshots of another Android TV app (for design study).
#
# Usage: scripts/capture-reference.sh [-s <device>] [-w <seconds>] <package> [KEY ...]
#   KEY is a D-pad step: UP DOWN LEFT RIGHT CENTER BACK HOME, or any KEYCODE_* name.
#   A screenshot is saved after launch and after every step, into reference/<package>/NN.png.
# Example: scripts/capture-reference.sh com.netflix.ninja DOWN DOWN RIGHT CENTER BACK
#
# Output goes to reference/, which is git-ignored: screenshots of other apps are never committed.
set -euo pipefail

ADB="${ADB:-$(command -v adb || echo "$HOME/Library/Android/sdk/platform-tools/adb")}"
device=""
wait_s=1.5
while getopts "s:w:" opt; do
  case "$opt" in
    s) device="$OPTARG" ;;
    w) wait_s="$OPTARG" ;;
    *) sed -n '2,9p' "$0"; exit 2 ;;
  esac
done
shift $((OPTIND - 1))
[ $# -ge 1 ] || { sed -n '2,9p' "$0"; exit 2; }
pkg="$1"; shift

adb_() { if [ -n "$device" ]; then "$ADB" -s "$device" "$@"; else "$ADB" "$@"; fi; }

if ! adb_ get-state >/dev/null 2>&1; then
  echo "capture-reference: no device. Connect the TV (adb connect <tv-ip>:<port>) or start the emulator." >&2
  exit 1
fi

out="$(cd "$(dirname "$0")/.." && pwd)/reference/$pkg"
mkdir -p "$out"
n=0
shot() {
  local f; f="$(printf '%s/%02d.png' "$out" "$n")"
  adb_ exec-out screencap -p > "$f"
  echo "saved $f${1:+ ($1)}"
  n=$((n + 1))
}

adb_ shell monkey -p "$pkg" -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1 \
  || adb_ shell monkey -p "$pkg" 1 >/dev/null 2>&1 \
  || { echo "capture-reference: could not launch $pkg (is it installed?)" >&2; exit 1; }
sleep 4
shot launch

for key in "$@"; do
  case "$key" in
    UP|DOWN|LEFT|RIGHT|CENTER) code="KEYCODE_DPAD_$key" ;;
    KEYCODE_*) code="$key" ;;
    *) code="KEYCODE_$key" ;;
  esac
  adb_ shell input keyevent "$code"
  sleep "$wait_s"
  shot "$key"
done
