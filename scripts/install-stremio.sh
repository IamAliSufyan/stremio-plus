#!/bin/bash
# Installs Stremio 5 when it's missing. Run by the installer's postinstall script.
# Downloads Stremio's own installer from Stremio's server (dl.strem.io), and installs the
# app only if it is signed by Stremio's developer (West Bridge Ltd) and notarized by Apple.
# Exits non-zero if anything fails; Stremio Plus then shows its "Download Stremio" button.
# Usage: install-stremio.sh <folder to install into> [user who should own the app]
set -uo pipefail

DEST="${1:-/Applications}"
OWNER="${2:-}"
TEAM="BH62GT22G7"                              # West Bridge Ltd, Stremio's developer
BUNDLE="com.westbridge.stremio5-mac"
case "$(uname -m)" in arm64) FILE="Stremio_arm64.dmg" ;; *) FILE="Stremio_x64.dmg" ;; esac
FALLBACK="https://dl.strem.io/stremio-shell-macos/v5.1.26/$FILE"   # used if the page can't be read

log() { echo "install-stremio: $*"; }

# The current link from Stremio's downloads page (the version is part of the link).
URL=$(curl -fsL --max-time 20 https://www.stremio.com/downloads 2>/dev/null \
  | grep -oE "https://dl\.strem\.io/stremio-shell-macos/v[0-9.]+/$FILE" | head -1)
[[ -n "$URL" ]] || URL="$FALLBACK"

WORK=$(mktemp -d)
cleanup() { [[ -d "$WORK/mnt" ]] && hdiutil detach -quiet -force "$WORK/mnt" 2>/dev/null; rm -rf "$WORK"; }
trap cleanup EXIT

log "downloading $URL"
# Slow or unsteady connections: resume where a dropped download stopped (up to 5 tries),
# and give up only if it stalls (under 10 KB/s for a minute).
DONE=""
for try in 1 2 3 4 5; do
  curl -fL -C - --speed-limit 10240 --speed-time 60 -o "$WORK/Stremio.dmg" "$URL" && { DONE=1; break; }
  log "download interrupted, resuming (try $try of 5)"
  sleep 3
done
[[ -n "$DONE" ]] || { log "download failed"; exit 1; }
mkdir "$WORK/mnt"
hdiutil attach -quiet -nobrowse -readonly -noautoopen -mountpoint "$WORK/mnt" "$WORK/Stremio.dmg" || { log "can't open the download"; exit 1; }
APP=$(find "$WORK/mnt" -maxdepth 1 -name "*.app" -type d | head -1)
[[ -n "$APP" ]] || { log "no app in the download"; exit 1; }

# Only Stremio itself: Stremio's app ID, signed by its developer, notarized by Apple.
[[ "$(defaults read "$APP/Contents/Info" CFBundleIdentifier 2>/dev/null)" == "$BUNDLE" ]] || { log "not Stremio 5"; exit 1; }
codesign --verify --deep --strict "$APP" 2>/dev/null || { log "signature check failed"; exit 1; }
[[ "$(codesign -dv "$APP" 2>&1 | sed -n 's/^TeamIdentifier=//p')" == "$TEAM" ]] || { log "not signed by Stremio's developer"; exit 1; }
spctl -a -t exec "$APP" 2>/dev/null || { log "not approved by Apple"; exit 1; }

mkdir -p "$DEST"
[[ -e "$DEST/Stremio.app" ]] && { log "$DEST/Stremio.app already exists"; exit 1; }
ditto "$APP" "$DEST/Stremio.app" || { log "copy failed"; exit 1; }
# Owned by the user, as if dragged in, so Stremio can update itself.
[[ -n "$OWNER" ]] && chown -R "$OWNER" "$DEST/Stremio.app"
log "installed $(defaults read "$DEST/Stremio.app/Contents/Info" CFBundleShortVersionString 2>/dev/null) to $DEST"
exit 0
