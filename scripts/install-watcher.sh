#!/bin/bash
# Installs (or updates) the LaunchAgent that runs watcher.sh at login, so that
# opening Stremio directly also loads the IMDb mod.
# Usage: install-watcher.sh "/Applications/Stremio Plus.app"
#        install-watcher.sh --remove
set -euo pipefail

LABEL="io.github.iamalisufyan.stremio-plus.watcher"
PLIST="$HOME/Library/LaunchAgents/$LABEL.plist"
DOMAIN="gui/$(id -u)"

# The label before 1.6.0: remove that LaunchAgent so only one watcher runs.
OLD_LABEL="io.github.iamalisufyan.stremio-imdb-ratings.watcher"
if [[ -f "$HOME/Library/LaunchAgents/$OLD_LABEL.plist" ]]; then
  launchctl bootout "$DOMAIN/$OLD_LABEL" 2>/dev/null || true
  rm -f "$HOME/Library/LaunchAgents/$OLD_LABEL.plist"
fi

if [[ "${1:-}" == "--remove" ]]; then
  launchctl bootout "$DOMAIN/$LABEL" 2>/dev/null || true
  rm -f "$PLIST"
  exit 0
fi

APP="${1%/}"
case "$APP" in /Volumes/*) exit 0 ;; esac          # running from the DMG: don't install
WATCHER="$APP/Contents/Resources/watcher.sh"
[[ -f "$WATCHER" ]] || exit 0

xml() { sed -e 's/&/\&amp;/g' -e 's/</\&lt;/g' -e 's/>/\&gt;/g' <<<"$1"; }

# Already installed for this app path and running: nothing to do.
if [[ -f "$PLIST" ]] && grep -qF "<string>$(xml "$WATCHER")</string>" "$PLIST" \
   && launchctl print "$DOMAIN/$LABEL" >/dev/null 2>&1; then
  exit 0
fi

mkdir -p "$HOME/Library/LaunchAgents"
cat > "$PLIST" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>$LABEL</string>
  <key>ProgramArguments</key>
  <array>
    <string>/bin/sh</string>
    <string>-c</string>
    <string>[ -f "\$0" ] &amp;&amp; exec /bin/bash "\$0" "\$1"; exit 0</string>
    <string>$(xml "$WATCHER")</string>
    <string>$(xml "$APP")</string>
  </array>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><dict><key>SuccessfulExit</key><false/></dict>
  <key>ProcessType</key><string>Background</string>
</dict>
</plist>
EOF
launchctl bootout "$DOMAIN/$LABEL" 2>/dev/null || true
launchctl bootstrap "$DOMAIN" "$PLIST"
