#!/bin/bash
# Runs in the background (LaunchAgent). When Stremio is opened directly, without
# the IMDb mod, it opens "Stremio IMDb", which restarts Stremio with the mod.
# Usage: watcher.sh "/Applications/Stremio IMDb.app"
APP="$1"
MOD_FLAG="--webui-url=http://127.0.0.1:11480/"

while sleep 1; do
  if [ ! -d "$APP" ]; then                                    # app was removed: undo our icon on Stremio, stop
    MARK=io.github.iamalisufyan.stremio-imdb-ratings.icon
    for S in /Applications/Stremio.app "$HOME/Applications/Stremio.app"; do
      xattr -p "$MARK" "$S" >/dev/null 2>&1 || continue
      /usr/bin/osascript -l JavaScript -e "ObjC.import('AppKit'); \$.NSWorkspace.sharedWorkspace.setIconForFileOptions(\$(), '$S', 0)" >/dev/null 2>&1
      xattr -d "$MARK" "$S" 2>/dev/null
    done
    exit 0
  fi
  pgrep -xq Stremio || continue                               # Stremio not running
  pgrep -fq -- "$MOD_FLAG" && continue                        # already running with the mod
  pgrep -fq "Stremio IMDb.app/Contents/MacOS/applet" && continue   # launcher already busy
  sleep 2                                                     # let Stremio finish starting so it can be quit cleanly
  pgrep -fq -- "$MOD_FLAG" && continue
  open "$APP"
  sleep 10                                                    # give the launcher time to restart Stremio
done
