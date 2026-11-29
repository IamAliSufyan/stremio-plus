#!/bin/bash
# Builds build/Stremio Plus.app and the installer build/Stremio-Plus.pkg (in the repo's build folder).
# The app icon is made from the Stremio app installed on this Mac (Stremio's
# icon + a plus badge), so Stremio must be installed to build with the icon.
set -euo pipefail
cd "$(dirname "$0")/../.."   # repo root: web/ and helper/ are shared, platforms/mac/ is this Mac app
MAC="platforms/mac"

NAME="Stremio Plus"
VERSION="1.8.0"
BUNDLE_ID="io.github.iamalisufyan.stremio-plus"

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
osacompile -o "$APP" "$MAC/scripts/launcher.applescript"

# 2. Helper and page scripts inside the app (same layout as the repo: helper/ next to web/)
mkdir -p "$APP/Contents/Resources/helper/platform" "$APP/Contents/Resources/web"
cp helper/server.js "$APP/Contents/Resources/helper/"
cp helper/platform/index.js helper/platform/mac.js "$APP/Contents/Resources/helper/platform/"
cp web/mod.js web/downloads.js web/features.js web/worker-hook.js "$APP/Contents/Resources/web/"
cp "$MAC/scripts/watcher.sh" "$MAC/scripts/install-watcher.sh" "$MAC/scripts/stremio-icon.sh" "$APP/Contents/Resources/"
chmod +x "$APP/Contents/Resources/"*.sh

# Menu bar icon (Apple Silicon + Intel)
for arch in arm64 x86_64; do
  swiftc -O -target "$arch-apple-macos11" "$MAC/scripts/status-icon.swift" -o "build/status-icon-$arch"
done
lipo -create build/status-icon-arm64 build/status-icon-x86_64 -output "$APP/Contents/Resources/helper/status-icon"
rm -f build/status-icon-arm64 build/status-icon-x86_64

# Watcher that catches Stremio opened without the mod (Apple Silicon + Intel)
for arch in arm64 x86_64; do
  swiftc -O -target "$arch-apple-macos11" "$MAC/scripts/stremio-watch.swift" -o "build/stremio-watch-$arch"
done
lipo -create build/stremio-watch-arm64 build/stremio-watch-x86_64 -output "$APP/Contents/Resources/stremio-watch"
rm -f build/stremio-watch-arm64 build/stremio-watch-x86_64

# 3. Icon: Stremio icon + IMDb badge
if [[ -n "$STREMIO_ICNS" && -f "$STREMIO_ICNS" ]]; then
  swift "$MAC/scripts/make-icon.swift" "$STREMIO_ICNS" build/AppIcon.iconset
  iconutil -c icns build/AppIcon.iconset -o "$APP/Contents/Resources/applet.icns"
  rm -rf build/AppIcon.iconset
  # Rounded version, shown on Stremio itself while the mod is installed.
  swift "$MAC/scripts/make-icon.swift" "$STREMIO_ICNS" build/StremioIcon.iconset --rounded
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

# stremio:// links open Stremio Plus, which passes them to Stremio with the mod.
/usr/libexec/PlistBuddy -c "Delete :CFBundleURLTypes" "$PLIST" 2>/dev/null || true
/usr/libexec/PlistBuddy -c "Add :CFBundleURLTypes array" \
  -c "Add :CFBundleURLTypes:0 dict" \
  -c "Add :CFBundleURLTypes:0:CFBundleURLName string Stremio" \
  -c "Add :CFBundleURLTypes:0:CFBundleURLSchemes array" \
  -c "Add :CFBundleURLTypes:0:CFBundleURLSchemes:0 string stremio" "$PLIST"

# 5. Ad-hoc signature (needed after editing the bundle)
codesign --force --deep --sign - "$APP"

# 6. Installer package: puts the app in Applications, then its postinstall script does the
#    first run (background watcher, then opens Stremio Plus), so nothing has to be opened by hand.
#    pkgbuild would store macOS's file labels (com.apple.provenance, which can't be removed)
#    as stray "._" files, so the payload and scripts are packed with cpio and put together
#    with xar, using the package info pkgbuild writes.
STAGE="build/pkg"
mkdir -p "$STAGE/root/Applications" "$STAGE/scripts" "$STAGE/flat"
cp -R "$APP" "$STAGE/root/Applications/"
cp "$MAC/scripts/postinstall" "$MAC/scripts/install-stremio.sh" "$STAGE/scripts/"
chmod +x "$STAGE/scripts/postinstall" "$STAGE/scripts/install-stremio.sh"
pkgbuild --analyze --root "$STAGE/root" "$STAGE/component.plist" >/dev/null
# Always install to /Applications, even if another copy of the app exists elsewhere.
/usr/libexec/PlistBuddy -c "Set :0:BundleIsRelocatable false" "$STAGE/component.plist"
pkgbuild --quiet --root "$STAGE/root" --component-plist "$STAGE/component.plist" --scripts "$STAGE/scripts" \
  --identifier "$BUNDLE_ID.pkg" --version "$VERSION" --install-location / "$STAGE/pkgbuild.pkg"
pkgutil --expand "$STAGE/pkgbuild.pkg" "$STAGE/expanded"
FILES=$(cd "$STAGE/root" && find . | wc -l | tr -d ' ')
# Also give the postinstall script 30 minutes instead of 10: it may download Stremio.
sed -E -e "s/numberOfFiles=\"[0-9]+\"/numberOfFiles=\"$FILES\"/" -e 's/(postinstall file="[^"]*" timeout=)"[0-9]+"/\1"1800"/' \
  "$STAGE/expanded/PackageInfo" > "$STAGE/flat/PackageInfo"
(cd "$STAGE/root" && find . | cpio -o --format odc --owner 0:0 2>/dev/null | gzip -9 -c) > "$STAGE/flat/Payload"
(cd "$STAGE/scripts" && find . | cpio -o --format odc --owner 0:0 2>/dev/null | gzip -9 -c) > "$STAGE/flat/Scripts"
lsbom "$STAGE/expanded/Bom" | grep -v '/\._' > "$STAGE/bom.txt"   # pkgbuild's file list, owners included, minus "._"
mkbom -i "$STAGE/bom.txt" "$STAGE/flat/Bom"
(cd "$STAGE/flat" && xar --compression none -cf ../app.pkg Bom PackageInfo Payload Scripts)
productbuild --quiet --package "$STAGE/app.pkg" "build/Stremio-Plus.pkg"
rm -rf "$STAGE"

echo "Built: $APP"
echo "Built: build/Stremio-Plus.pkg"
