#!/bin/bash
# Builds the unsigned iPhone app for a GitHub release: build/Stremio-Plus-iOS.ipa.
# People install it with a sideloading tool (AltStore, Sideloadly), which signs it with their
# own Apple ID. Unsigned on purpose: a signed build would carry the builder's device IDs and name.
#
# Usage (in platforms/ios): scripts/make-ipa.sh
set -euo pipefail
cd "$(dirname "$0")/.."

xcodegen generate -q
xcodebuild -project StremioPlus.xcodeproj -scheme StremioPlus -configuration Release \
  -destination "generic/platform=iOS" -derivedDataPath build/release \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" DEVELOPMENT_TEAM="" \
  -quiet build

APP="build/release/Build/Products/Release-iphoneos/Stremio Plus.app"
rm -rf build/ipa
mkdir -p build/ipa/Payload
cp -R "$APP" build/ipa/Payload/

# Debug symbols hold the build machine's folder paths: strip them from every binary.
find build/ipa/Payload -type f -perm -u+x | while read -r f; do
  if file "$f" | grep -q "Mach-O"; then xcrun strip -S -x "$f" 2>/dev/null || true; fi
done

# Nothing from the build machine may ship: stop if its home folder still shows up.
if grep -rla "$HOME/" build/ipa/Payload >/dev/null; then
  echo "error: the app still contains paths from $HOME:" >&2
  grep -rla "$HOME/" build/ipa/Payload >&2
  exit 1
fi

(cd build/ipa && rm -f ../Stremio-Plus-iOS.ipa && zip -qry ../Stremio-Plus-iOS.ipa Payload)
echo "build/Stremio-Plus-iOS.ipa"
