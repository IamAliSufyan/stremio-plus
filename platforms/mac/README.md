# Stremio Plus for Mac

- `build.sh` builds `build/Stremio Plus.app` and the installer `build/Stremio-Plus.pkg` (in the repo's `build/` folder). The version is set here.
- `install.sh` builds and installs the app into Applications (`--uninstall` removes it). The repo's `./install.sh` runs it on a Mac.
- `scripts/` holds the Mac-only parts: the launcher app (`launcher.applescript`), the watcher that catches Stremio opened without the mod (`stremio-watch.swift`, `watcher.sh`, `install-watcher.sh`), the menu bar icon (`status-icon.swift`), the script that puts the app icon on Stremio itself (`stremio-icon.sh`; the icon is drawn by the shared `icons/make-icons.swift`), and the installer's scripts (`postinstall`, `install-stremio.sh`).

Inside the app, `Contents/Resources/helper/` and `Contents/Resources/web/` have the same layout as the repo's `helper/` and `web/` folders.
