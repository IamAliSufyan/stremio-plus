#!/bin/bash
# Builds "Stremio IMDb.app" and installs it into /Applications.
# Run with --uninstall to remove it.
set -euo pipefail
cd "$(dirname "$0")"

APP_NAME="Stremio IMDb.app"

stop_helper() { pkill -f "helper/server.js --exit-with-stremio" 2>/dev/null || true; pkill -f "StremioIMDb/server.js" 2>/dev/null || true; }

# Remove files from older versions of this project.
cleanup_old() { rm -rf "$HOME/Applications/$APP_NAME" "$HOME/Library/Application Support/StremioIMDb"; }

if [[ "${1:-}" == "--uninstall" ]]; then
  bash scripts/install-watcher.sh --remove
  stop_helper
  cleanup_old
  rm -rf "/Applications/$APP_NAME" "$HOME/Library/Logs/StremioIMDb.log"
  echo "Removed Stremio IMDb."
  exit 0
fi

./build.sh
stop_helper
cleanup_old
rm -rf "/Applications/$APP_NAME"
cp -R "build/$APP_NAME" /Applications/
bash scripts/install-watcher.sh "/Applications/$APP_NAME"   # opening plain Stremio also loads the mod
echo "Installed to /Applications/$APP_NAME. Open \"Stremio IMDb\" from Applications or Launchpad."
