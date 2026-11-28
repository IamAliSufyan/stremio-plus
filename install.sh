#!/bin/bash
# Installs the Stremio IMDb mod:
#   ~/Library/Application Support/StremioIMDb  (helper files)
#   ~/Applications/Stremio IMDb.app            (launcher: open this instead of Stremio)
# Run with --uninstall to remove both.
set -euo pipefail

PORT=11480
DEST="$HOME/Library/Application Support/StremioIMDb"
APP="$HOME/Applications/Stremio IMDb.app"
SRC="$(cd "$(dirname "$0")" && pwd)"

if [[ "${1:-}" == "--uninstall" ]]; then
  pkill -f "StremioIMDb/server.js" 2>/dev/null || true
  rm -rf "$DEST" "$APP"
  echo "Removed Stremio IMDb mod."
  exit 0
fi

NODE="$(command -v node || true)"
[[ -x "$NODE" ]] || { echo "Node.js not found. Install it first (brew install node)."; exit 1; }

mkdir -p "$DEST" "$HOME/Applications"
cp "$SRC/server.js" "$SRC/mod.js" "$SRC/worker-hook.js" "$DEST/"
pkill -f "StremioIMDb/server.js" 2>/dev/null || true   # restart helper with new files

SCRIPT="$(mktemp -t stremio-imdb).applescript"
cat > "$SCRIPT" <<EOF
set helperDir to "$DEST"
set webui to "http://127.0.0.1:$PORT/"

-- Start the helper unless it is already running.
do shell script "/usr/sbin/lsof -iTCP:$PORT -sTCP:LISTEN >/dev/null 2>&1 || { '$NODE' " & quoted form of (helperDir & "/server.js") & " --exit-with-stremio > " & quoted form of (helperDir & "/helper.log") & " 2>&1 < /dev/null & }"
do shell script "for i in \$(seq 1 50); do /usr/bin/curl -s -o /dev/null " & webui & "__imdb/mod.js && exit 0; sleep 0.1; done; exit 0"

-- Already running with the mod: just bring it forward.
try
  do shell script "/usr/bin/pgrep -f -- '--webui-url=" & webui & "'"
  tell application "Stremio" to activate
  return
end try

-- Running without the mod: restart it so the mod can load.
if application "Stremio" is running then
  tell application "Stremio" to quit
  repeat 50 times
    if application "Stremio" is not running then exit repeat
    delay 0.2
  end repeat
end if

do shell script "open -a /Applications/Stremio.app --args --webui-url=" & webui
EOF

rm -rf "$APP"
osacompile -o "$APP" "$SCRIPT"
rm -f "$SCRIPT"
cp /Applications/Stremio.app/Contents/Resources/stremio-dock.icns "$APP/Contents/Resources/applet.icns" 2>/dev/null || true
touch "$APP"

echo "Installed. Open \"Stremio IMDb\" from ~/Applications (or drag it to your Dock)."
