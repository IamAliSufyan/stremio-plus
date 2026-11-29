#!/bin/bash
# Installs Stremio Plus for the system you run it on (--uninstall removes it).
# Each platform's build and install live in platforms/<name>/.
set -euo pipefail
cd "$(dirname "$0")"
case "$(uname -s)" in
  Darwin) exec bash platforms/mac/install.sh "$@" ;;
  *) echo "Stremio Plus for $(uname -s) isn't available yet. See platforms/ for what's supported." >&2; exit 1 ;;
esac
