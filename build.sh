#!/bin/bash
# Builds build/Stremio IMDb.app and build/Stremio-IMDb.dmg.
# The app icon is made from the Stremio app installed on this Mac (Stremio's
# icon + an IMDb badge), so Stremio must be installed to build with the icon.
set -euo pipefail
cd "$(dirname "$0")"

NAME="Stremio IMDb"
VERSION="1.3.0"
BUNDLE_ID="io.github.iamalisufyan.stremio-imdb-ratings"

# Find Stremio's icon file (its name differs between Stremio versions).
find_stremio_icns() {
  local app res icon
  for app in /Applications/Stremio.app "$HOME/Applications/Stremio.app"; do
    res="$app/Contents/Resources"
    [[ -d "$res" ]] || continue
    icon=$(/usr/libexec/PlistBuddy -c "Print :CFBundleIconFile" "$app/Contents/Info.plist" 2>/dev/null || true)
    [[ -n "$icon" && "$icon" != *.icns ]] && icon="$icon.icns"
    for f in "$res/$icon" "$res/AppIcon.icns" "$res/stremio-dock.icns" "$res"/*.icns; do
      [[ -f "$f" ]] && { echo "$f"; return; }
    done
  done
}
STREMIO_ICNS="$(find_stremio_icns)"
APP="build/$NAME.app"

rm -rf build && mkdir -p build

# 1. Launcher app
osacompile -o "$APP" scripts/launcher.applescript

# 2. Helper files inside the app
mkdir -p "$APP/Contents/Resources/helper"
cp server.js mod.js downloads.js worker-hook.js "$APP/Contents/Resources/helper/"
cp scripts/watcher.sh scripts/install-watcher.sh scripts/stremio-icon.sh "$APP/Contents/Resources/"
chmod +x "$APP/Contents/Resources/"*.sh

# 3. Icon: Stremio icon + IMDb badge
if [[ -n "$STREMIO_ICNS" && -f "$STREMIO_ICNS" ]]; then
  swift scripts/make-icon.swift "$STREMIO_ICNS" build/AppIcon.iconset
  iconutil -c icns build/AppIcon.iconset -o "$APP/Contents/Resources/applet.icns"
  rm -rf build/AppIcon.iconset
  # Rounded version, shown on Stremio itself while the mod is installed.
  swift scripts/make-icon.swift "$STREMIO_ICNS" build/StremioIcon.iconset --rounded
  iconutil -c icns build/StremioIcon.iconset -o "$APP/Contents/Resources/stremio-icon.icns"
  rm -rf build/StremioIcon.iconset
  rm -f "$APP/Contents/Resources/Assets.car"   # otherwise the default script icon wins
  /usr/libexec/PlistBuddy -c "Delete :CFBundleIconName" "$APP/Contents/Info.plist" 2>/dev/null || true
else
  echo "WARNING: Stremio's icon wasn't found (is Stremio 5 installed in Applications?)." >&2
  echo "         Building with the default AppleScript icon." >&2
fi

# 4. Bundle info
PLIST="$APP/Contents/Info.plist"
/usr/libexec/PlistBuddy -c "Set :CFBundleIdentifier $BUNDLE_ID" "$PLIST" 2>/dev/null \
  || /usr/libexec/PlistBuddy -c "Add :CFBundleIdentifier string $BUNDLE_ID" "$PLIST"
/usr/libexec/PlistBuddy -c "Add :CFBundleShortVersionString string $VERSION" "$PLIST" 2>/dev/null \
  || /usr/libexec/PlistBuddy -c "Set :CFBundleShortVersionString $VERSION" "$PLIST"

# 5. Ad-hoc signature (needed after editing the bundle)
codesign --force --deep --sign - "$APP"

# 6. DMG with an Applications shortcut for drag-to-install
STAGE="build/dmg"
mkdir -p "$STAGE"
cp -R "$APP" "$STAGE/"
ln -s /Applications "$STAGE/Applications"
hdiutil create -quiet -volname "$NAME" -srcfolder "$STAGE" -ov -format UDZO "build/Stremio-IMDb.dmg"
rm -rf "$STAGE"

echo "Built: $APP"
echo "Built: build/Stremio-IMDb.dmg"
