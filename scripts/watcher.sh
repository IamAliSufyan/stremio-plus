#!/bin/bash
# Runs in the background (LaunchAgent). When Stremio is opened directly, without
# the IMDb mod, it opens "Stremio IMDb", which restarts Stremio with the mod.
# Usage: watcher.sh "/Applications/Stremio IMDb.app"
APP="$1"
MOD_FLAG="--webui-url=http://127.0.0.1:11480/"

while sleep 1; do
  [ -d "$APP" ] || exit 0                                     # app was removed: stop
  pgrep -xq Stremio || continue                               # Stremio not running
  pgrep -fq -- "$MOD_FLAG" && continue                        # already running with the mod
  pgrep -fq "Stremio IMDb.app/Contents/MacOS/applet" && continue   # launcher already busy
  sleep 2                                                     # let Stremio finish starting so it can be quit cleanly
  pgrep -fq -- "$MOD_FLAG" && continue
  open "$APP"
  sleep 10                                                    # give the launcher time to restart Stremio
done
