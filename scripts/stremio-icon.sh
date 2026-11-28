#!/bin/bash
# Shows the Stremio Plus icon on Stremio itself, so it's clear the modded
# Stremio is running. Uses a Finder custom icon (like pasting one in Get Info):
# Stremio's own files and signature are left untouched. Stremio updates remove
# the custom icon; the launcher sets it again on the next start.
# Usage: stremio-icon.sh set <Stremio.app> <Stremio Plus.app>
#        stremio-icon.sh remove [Stremio.app]
MARK="io.github.iamalisufyan.stremio-plus.icon"
OLD_MARK="io.github.iamalisufyan.stremio-imdb-ratings.icon"   # the mark before 1.6.0

set_icon() {   # $1 = Stremio.app, $2 = icns file or "" to remove
  /usr/bin/osascript -l JavaScript - "$1" "$2" >/dev/null 2>&1 <<'EOF'
ObjC.import('AppKit');
function run(argv) {
  var image = argv[1] ? $.NSImage.alloc.initWithContentsOfFile(argv[1]) : $();
  return $.NSWorkspace.sharedWorkspace.setIconForFileOptions(image, argv[0], 0);
}
EOF
}

case "${1:-}" in
  set)
    STREMIO="${2%/}"; APP="${3%/}"
    case "$APP" in /Volumes/*) exit 0 ;; esac            # running from the DMG: don't change anything
    ICNS="$APP/Contents/Resources/stremio-icon.icns"
    [[ -d "$STREMIO" && -f "$ICNS" ]] || exit 0
    # The mark holds a fingerprint of the icon we set, so a new icon (e.g. after a rename) replaces the old one.
    SUM=$(/usr/bin/shasum "$ICNS" | cut -c1-16)
    NEW_MARKED=$(xattr -p "$MARK" "$STREMIO" 2>/dev/null || true)
    MARKED=${NEW_MARKED:-$(xattr -p "$OLD_MARK" "$STREMIO" 2>/dev/null || true)}
    # Already this icon and still in place: only move a mark from before 1.6.0 to its new name.
    if [[ "$MARKED" == "$SUM" && -f "$STREMIO/Icon"$'\r' ]]; then
      [[ -z "$NEW_MARKED" ]] && xattr -w "$MARK" "$SUM" "$STREMIO" && { xattr -d "$OLD_MARK" "$STREMIO" 2>/dev/null || true; }
      exit 0
    fi
    # Respect a custom icon the user set themselves.
    if [[ -f "$STREMIO/Icon"$'\r' && -z "$MARKED" ]]; then exit 0; fi
    set_icon "$STREMIO" "$ICNS" && xattr -w "$MARK" "$SUM" "$STREMIO" && { xattr -d "$OLD_MARK" "$STREMIO" 2>/dev/null || true; }
    ;;
  remove)
    for STREMIO in ${2:+"${2%/}"} /Applications/Stremio.app "$HOME/Applications/Stremio.app"; do
      [[ -d "$STREMIO" ]] || continue
      if xattr -p "$MARK" "$STREMIO" >/dev/null 2>&1 || xattr -p "$OLD_MARK" "$STREMIO" >/dev/null 2>&1; then
        set_icon "$STREMIO" "" ; xattr -d "$MARK" "$STREMIO" 2>/dev/null; xattr -d "$OLD_MARK" "$STREMIO" 2>/dev/null
      fi
    done
    ;;
  *) echo "usage: stremio-icon.sh set <Stremio.app> <Stremio Plus.app> | remove [Stremio.app]" >&2; exit 1 ;;
esac
exit 0
