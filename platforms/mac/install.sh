#!/bin/bash
# Builds "Stremio Plus.app" and installs it into /Applications.
# Run with --uninstall to remove it. (The repo's ./install.sh runs this on a Mac.)
set -euo pipefail
cd "$(dirname "$0")/../.."   # repo root
MAC="platforms/mac"

APP_NAME="Stremio Plus.app"
OLD_APP_NAME="Stremio IMDb.app"   # the app's name before 1.5.0

stop_helper() { pkill -f "helper/server.js --exit-with-stremio" 2>/dev/null || true; pkill -f "StremioIMDb/server.js" 2>/dev/null || true; }

# Remove files from older versions of this project.
cleanup_old() {
  rm -rf "$HOME/Applications/$APP_NAME" "$HOME/Applications/$OLD_APP_NAME" "/Applications/$OLD_APP_NAME"
  local old="$HOME/Library/Application Support/StremioIMDb"   # settings before 1.6.0: the launcher moves the rest to StremioPlus
  rm -f "$old/server.js" "$old/mod.js" "$old/worker-hook.js"
}

if [[ "${1:-}" == "--uninstall" ]]; then
  bash "$MAC/scripts/install-watcher.sh" --remove
  bash "$MAC/scripts/stremio-icon.sh" remove
  # Stremio gets its Dock place and stremio:// links back.
  for s in /Applications/Stremio.app "$HOME/Applications/Stremio.app"; do
    [[ -d "$s" ]] && { bash "$MAC/scripts/watcher.sh" --dock restore "/Applications/$APP_NAME" "$s" || true; }
  done
  /usr/bin/osascript -l JavaScript -e "ObjC.import('CoreServices'); \$.LSSetDefaultHandlerForURLScheme(\$('stremio'), \$('com.westbridge.stremio5-mac'))" >/dev/null 2>&1 || true
  stop_helper
  cleanup_old
  rm -rf "/Applications/$APP_NAME" "$HOME/Library/Logs/StremioPlus.log" "$HOME/Library/Logs/StremioPlus-server.log" \
    "$HOME/Library/Application Support/StremioPlus" \
    "$HOME/Library/Logs/StremioIMDb.log" "$HOME/Library/Logs/StremioIMDb-server.log" "$HOME/Library/Application Support/StremioIMDb"
  # Point Stremio's downloads folder back to its own location (downloaded files stay in the folder the user chose).
  DL="$HOME/Library/Application Support/stremio-server/downloads"
  if [[ -L "$DL" ]]; then rm "$DL"; mkdir -p "$DL"; fi
  echo "Downloaded videos were kept in the folder you chose for them."
  echo "Removed Stremio Plus."
  exit 0
fi

# No Stremio 5 on this Mac: install it first (from Stremio's own server, checked before
# installing), so the build can also use its icon.
if [[ ! -d /Applications/Stremio.app && ! -d "$HOME/Applications/Stremio.app" ]] \
   && ! mdfind "kMDItemCFBundleIdentifier == 'com.westbridge.stremio5-mac'" 2>/dev/null | grep -v '^/Volumes/' | grep -q .; then
  echo "Stremio isn't installed: downloading it from stremio.com..."
  bash "$MAC/scripts/install-stremio.sh" /Applications "$(id -un)" \
    || echo "Couldn't install Stremio. Get it from https://www.stremio.com/downloads, then run this again." >&2
fi

bash "$MAC/build.sh"
stop_helper
cleanup_old
rm -rf "/Applications/$APP_NAME"
cp -R "build/$APP_NAME" /Applications/
bash "$MAC/scripts/install-watcher.sh" "/Applications/$APP_NAME"   # opening plain Stremio also loads the mod
for s in /Applications/Stremio.app "$HOME/Applications/Stremio.app"; do   # our icon on Stremio
  [[ -d "$s" ]] && bash "$MAC/scripts/stremio-icon.sh" set "$s" "/Applications/$APP_NAME" && break
done
# Make Finder, Launchpad and Spotlight pick up the new app and its icon right away.
touch "/Applications/$APP_NAME"
/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister -f "/Applications/$APP_NAME" 2>/dev/null || true
# If the modded Stremio is open, start the new helper right away (it was stopped above).
if pgrep -f -- "--webui-url=http://127.0.0.1:11480" >/dev/null; then open -a "/Applications/$APP_NAME"; fi
echo "Installed to /Applications/$APP_NAME."
echo "Open Stremio as usual: the mod loads automatically, signed in with your Stremio account."
