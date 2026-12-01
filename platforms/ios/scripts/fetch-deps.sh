#!/usr/bin/env bash
# Downloads the iOS app's build dependencies that don't belong in git (run once after cloning):
#   Vendor/NodeMobile.xcframework  - nodejs-mobile (MIT), the Node.js runtime that runs
#                                    Stremio's streaming server on the phone.
# Stremio's own server.js is NOT downloaded here or shipped in the app: the app downloads it
# from Stremio on first run.
set -euo pipefail
cd "$(dirname "$0")/.."

NODEMOBILE_VERSION="v18.20.4"
NODEMOBILE_URL="https://github.com/nodejs-mobile/nodejs-mobile/releases/download/$NODEMOBILE_VERSION/nodejs-mobile-$NODEMOBILE_VERSION-ios.zip"
NODEMOBILE_SHA256="${NODEMOBILE_SHA256:-8c5ca3a0d1e38de7f182a5642593e82593b820efd375a14b3ecafc4bcfee620e}"

if [ -d Vendor/NodeMobile.xcframework ]; then
  echo "NodeMobile.xcframework already there."
  exit 0
fi
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
echo "Downloading nodejs-mobile $NODEMOBILE_VERSION for iOS..."
curl -fL --progress-bar "$NODEMOBILE_URL" -o "$tmp/nodemobile.zip"
actual="$(shasum -a 256 "$tmp/nodemobile.zip" | cut -d' ' -f1)"
if [ -n "$NODEMOBILE_SHA256" ] && [ "$actual" != "$NODEMOBILE_SHA256" ]; then
  echo "Checksum mismatch: expected $NODEMOBILE_SHA256, got $actual" >&2
  exit 1
fi
echo "sha256 $actual"
unzip -q "$tmp/nodemobile.zip" -d "$tmp/x"
mkdir -p Vendor
mv "$(find "$tmp/x" -name NodeMobile.xcframework -type d | head -1)" Vendor/
echo "Vendor/NodeMobile.xcframework ready."
