#!/bin/bash
# Runs in the background (LaunchAgent). Starts stremio-watch, which macOS notifies the
# moment Stremio opens: if it was opened without the mod, it closes it before its window
# shows and opens "Stremio Plus", which starts Stremio with the mod.
# When the Stremio Plus app is removed, undoes our changes and stops.
# Usage: watcher.sh "/Applications/Stremio Plus.app"
#        watcher.sh --dock swap|restore "/Applications/Stremio Plus.app" "/Applications/Stremio.app"
#   (the Dock code lives here so it still runs after the app is deleted)

PB=/usr/libexec/PlistBuddy

dock_url() { printf 'file://%s/' "$(printf %s "${1%/}" | sed 's/%/%25/g; s/ /%20/g')"; }

# Points the Dock icon for app $1 at app $2 (label $3, bundle id $4). Fails if $1 isn't in the Dock.
dock_replace() {
  local from to tmp i found=1
  from=$(dock_url "$1"); to=$(dock_url "$2")
  tmp="$(mktemp -d)/dock.plist"
  defaults export com.apple.dock "$tmp" || return 1
  for ((i = 0; i < 300; i++)); do
    $PB -c "Print :persistent-apps:$i" "$tmp" >/dev/null 2>&1 || break
    [ "$($PB -c "Print :persistent-apps:$i:tile-data:file-data:_CFURLString" "$tmp" 2>/dev/null)" = "$from" ] || continue
    $PB -c "Set :persistent-apps:$i:tile-data:file-data:_CFURLString $to" \
        -c "Set :persistent-apps:$i:tile-data:file-label \"$3\"" "$tmp"
    $PB -c "Set :persistent-apps:$i:tile-data:bundle-identifier $4" "$tmp" 2>/dev/null \
      || $PB -c "Add :persistent-apps:$i:tile-data:bundle-identifier string $4" "$tmp"
    $PB -c "Delete :persistent-apps:$i:tile-data:book" "$tmp" 2>/dev/null   # saved link to the old app
    found=0
  done
  if [ $found = 0 ]; then defaults import com.apple.dock "$tmp" && killall Dock; fi
  rm -rf "$(dirname "$tmp")"
  return $found
}

# Whether app $1 is in the Dock.
dock_has() {
  local url tmp i
  url=$(dock_url "$1"); tmp="$(mktemp -d)/dock.plist"
  defaults export com.apple.dock "$tmp" || return 1
  for ((i = 0; i < 300; i++)); do
    $PB -c "Print :persistent-apps:$i" "$tmp" >/dev/null 2>&1 || break
    if [ "$($PB -c "Print :persistent-apps:$i:tile-data:file-data:_CFURLString" "$tmp" 2>/dev/null)" = "$url" ]; then
      rm -rf "$(dirname "$tmp")"; return 0
    fi
  done
  rm -rf "$(dirname "$tmp")"
  return 1
}

if [ "$1" = "--dock" ]; then
  case "$2" in
    has) dock_has "$4" ;;
    swap) dock_replace "$4" "$3" "Stremio Plus" "$(defaults read "${3%/}/Contents/Info" CFBundleIdentifier 2>/dev/null)" ;;
    restore) dock_replace "$3" "$4" "Stremio" "com.westbridge.stremio5-mac" ;;
    *) exit 2 ;;
  esac
  exit $?
fi

APP="$1"
WATCH="$APP/Contents/Resources/stremio-watch"

if [ -x "$WATCH" ]; then
  "$WATCH" "$APP"            # returns only when the app was removed (or it crashed)
fi
[ -d "$APP" ] && exit 1      # still installed: let launchd start us again

# The app was removed: Stremio gets its own icon, Dock place and stremio:// links back.
for S in /Applications/Stremio.app "$HOME/Applications/Stremio.app"; do
  [ -d "$S" ] || continue
  for MARK in io.github.iamalisufyan.stremio-plus.icon io.github.iamalisufyan.stremio-imdb-ratings.icon; do
    xattr -p "$MARK" "$S" >/dev/null 2>&1 || continue
    /usr/bin/osascript -l JavaScript -e "ObjC.import('AppKit'); \$.NSWorkspace.sharedWorkspace.setIconForFileOptions(\$(), '$S', 0)" >/dev/null 2>&1
    xattr -d "$MARK" "$S" 2>/dev/null
  done
  dock_replace "$APP" "$S" "Stremio" "com.westbridge.stremio5-mac"
done
/usr/bin/osascript -l JavaScript -e "ObjC.import('CoreServices'); \$.LSSetDefaultHandlerForURLScheme(\$('stremio'), \$('com.westbridge.stremio5-mac'))" >/dev/null 2>&1
exit 0
