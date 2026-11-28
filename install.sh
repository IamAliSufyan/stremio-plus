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
  bash scripts/stremio-icon.sh remove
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
for s in /Applications/Stremio.app "$HOME/Applications/Stremio.app"; do   # our icon on Stremio
  [[ -d "$s" ]] && bash scripts/stremio-icon.sh set "$s" "/Applications/$APP_NAME" && break
done
# Make Finder, Launchpad and Spotlight pick up the new app and its icon right away.
touch "/Applications/$APP_NAME"
/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister -f "/Applications/$APP_NAME" 2>/dev/null || true
echo "Installed to /Applications/$APP_NAME."
echo "Open Stremio as usual: the mod loads automatically. Sign in once the first time."
