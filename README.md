# Stremio IMDb Ratings: rating badges and sort by IMDb in Stremio Discover (macOS)

> [!WARNING]
> **You will need to sign in to Stremio again.** Stremio IMDb opens Stremio from a local address, so it can't use the login saved by the normal Stremio app. The first time you open it, you'll appear logged out. Stremio IMDb shows a notice with a **Sign in** button. Sign in once, and your library, addons and watch progress sync back from your Stremio account. Your normal Stremio app stays signed in.

A small, free mod for the **Stremio 5 desktop app on macOS**. It adds **IMDb rating badges** to every poster in the **Discover** tab and a **"Sort by IMDb"** button, so you can find the best-rated movies and series in any catalog or genre.

It extends Stremio's own Discover screen. It isn't a separate catalog addon, and it doesn't change the Stremio app file.

![platform](https://img.shields.io/badge/platform-macOS-lightgrey) ![stremio](https://img.shields.io/badge/Stremio-5.x-7b5bf5) ![license](https://img.shields.io/badge/license-MIT-green)

## Demo

![Stremio IMDb Ratings demo: IMDb badges appear on every poster in Stremio Discover, then one click sorts by IMDb rating](docs/images/demo.gif)

▶️ [Watch the full-quality video (MP4, 13 s)](docs/media/stremio-imdb-demo.mp4)

## Before and after

All screenshots are of the real Stremio Discover screen (Movies → Popular).

### Before: Stremio without the mod

No IMDb ratings anywhere in Discover. You have to open each title to see its rating.

![Before: Stremio Discover with no IMDb ratings on the posters](docs/images/before.png)

### After: IMDb rating on every poster

Each poster shows its IMDb rating in the top-right corner, and a **★ Sort by IMDb** button appears next to the filters. Titles with no rating yet (unreleased ones) show no badge.

![After: Stremio Discover with a yellow IMDb rating badge on each poster](docs/images/after.png)

### After: sorted by IMDb rating

One click on **★ Sort by IMDb** puts the highest-rated titles first: The Shawshank Redemption (9.3), The Lord of the Rings (8.9), Inception (8.8), and so on.

![After: Stremio Discover sorted by IMDb rating, highest first](docs/images/after-sorted.png)

---

## Features

- **IMDb rating badge on posters.** A yellow ★ 8.4 badge on each poster in Discover: Popular, New, Featured, every genre, movies and series.
- **Sort by IMDb rating.** A ★ Sort by IMDb button next to Discover's Type / Catalog / Genre filters reorders titles from highest to lowest rating. Click again to return to Stremio's normal order. Your choice is remembered.
- **Uses Stremio's own data.** Ratings come from the catalog responses Stremio already loads (Cinemeta's `imdbRating`). No IMDb scraping, no API keys, no extra downloads.
- **Doesn't touch the Stremio app.** The app's code signature stays intact, and Stremio updates don't remove the mod.
- **Works from the normal Stremio icon too.** Open Stremio any way you like (Dock, Launchpad, Spotlight), and it's automatically reopened with the mod.
- **Easy to undo.** Uninstall with one command, or drag the app to the Trash.

## Who this is for

- **Stremio users on Mac** who want to see IMDb ratings while browsing Discover, without opening each title.
- **Anyone hunting for top-rated movies or shows** in a genre ("best thrillers", "highest rated sci-fi series") inside Stremio.
- **Tinkerers** who want a simple, readable example of extending the Stremio 5 web UI with a user script.

## Requirements

- macOS with **Stremio 5** installed in `/Applications` (tested with 5.1.25)
- No Node.js install needed: the app uses the Node.js that ships inside Stremio.
- To build from source: Xcode Command Line Tools (`xcode-select --install`)

## Install

```bash
git clone https://github.com/IamAliSufyan/stremio-imdb-ratings.git
cd stremio-imdb-ratings
./install.sh
```

This builds **Stremio IMDb.app** (Stremio's icon with a yellow IMDb badge) and puts it in `/Applications`. Open it from Applications or Launchpad, or drag it to your Dock, and use it instead of the normal Stremio icon.

### Install on other Macs with the DMG

`./install.sh` also creates `build/Stremio-IMDb.dmg` (or run `./build.sh` on its own). Copy the DMG to another Mac, open it, and drag **Stremio IMDb** into **Applications**.

When you open Stremio IMDb:
- **Stremio isn't installed (or is older than version 5):** it shows a message with a **Download Stremio** button that opens the official download page. Install Stremio, then open Stremio IMDb again.
- **Stremio is installed:** it opens Stremio with the IMDb ratings mod.

The app is ad-hoc signed, not notarized by Apple. The first time you open it on a new Mac, macOS may block it. Right-click the app and choose **Open**, or go to **System Settings → Privacy & Security → Open Anyway**.

The first time, sign in to your Stremio account inside the modded app. It runs from a local address, so its login is stored separately from the normal app. Your library and addons sync from your account as usual.

## Usage

1. Open **Stremio IMDb**, or just open Stremio as usual. After Stremio IMDb has been opened once, a small background watcher reopens plain Stremio with the mod automatically.
2. Go to **Discover**. Posters now show IMDb ratings.
3. Click **★ Sort by IMDb** to see the highest-rated titles first. Pick a genre to get, for example, the top-rated comedies.

Stremio loads Discover in pages. Sorting applies to the titles loaded so far, and newly loaded titles are sorted in as you scroll. Titles without an IMDb rating (for example, unreleased ones) have no badge and go to the end.

## How it works

Stremio 5 for macOS is a native shell that shows the official web UI from `web.stremio.com`, and it supports a `--webui-url` launch option.

- `server.js` is a tiny local helper on `127.0.0.1:11480`. It serves the official web UI unchanged, plus two scripts:
  - `mod.js` is added to the page and draws the badges and the sort button. Sorting uses CSS `order`, so Stremio's own React DOM is not rearranged.
  - `worker-hook.js` is added to the start of Stremio's `worker.js`. It reads `imdbRating` from the catalog responses Stremio already fetches and passes it to the page with a `BroadcastChannel`.
- The **Stremio IMDb** app (an AppleScript launcher built by `build.sh` from `scripts/launcher.applescript`) checks that Stremio 5 is installed, starts the bundled helper with Stremio's own Node.js, and opens Stremio with `--webui-url=http://127.0.0.1:11480/`.
- The app icon is generated at build time from your installed Stremio icon (`scripts/make-icon.swift`). No Stremio artwork is stored in this repo.
- The helper shuts itself down about a minute after Stremio is closed.
- A LaunchAgent (`scripts/watcher.sh`, installed by `scripts/install-watcher.sh` the first time the app runs) checks once a second whether Stremio is running without the mod. If it is, it opens Stremio IMDb, which restarts Stremio with the mod. It isn't installed when the app is run straight from the DMG.

## Privacy and security

- The helper listens only on `127.0.0.1`, so other devices on your network can't reach it.
- It sends no data anywhere. It only fetches the public Stremio web UI from `web.stremio.com`.
- No accounts, tokens or API keys are used or stored. Ratings are cached in the app's local storage.
- The code is short and dependency-free. Please read it before running it.

## Uninstall

```bash
./install.sh --uninstall
```

This removes the app from `/Applications`, the background watcher and the log. Stremio itself is never modified.

If you installed from the DMG, drag **Stremio IMDb** from Applications to the Trash. The watcher stops itself once the app is gone. To also remove its small leftover login item:

```bash
launchctl bootout gui/$(id -u)/io.github.iamalisufyan.stremio-imdb-ratings.watcher; rm ~/Library/LaunchAgents/io.github.iamalisufyan.stremio-imdb-ratings.watcher.plist
```

## Troubleshooting

- **No badges:** make sure you opened **Stremio IMDb**, not Stremio. If Stremio was already open, the launcher restarts it.
- **Helper log:** `~/Library/Logs/StremioIMDb.log`
- **After a Stremio web UI redesign:** the CSS selectors in `mod.js` may need updating. Issues and PRs are welcome.

## Limitations

- **Opening plain Stremio briefly restarts it.** The watcher notices Stremio was opened without the mod and reopens it with the mod, which takes about 3–5 seconds. A `stremio://` link that opened Stremio is lost in that restart, so click it again.
- **macOS only** for now. The scripts would work on Windows or Linux Stremio 5 if launched with `--webui-url`, but there's no launcher for those yet.
- Works with any catalog addon that includes `imdbRating` in its responses. Most Cinemeta-based catalogs do.

## Screenshots and demo video

- `demo/capture.mjs` takes the screenshots from the real Stremio web UI with headless Chrome (run `node demo/capture.mjs` while Stremio IMDb is open).
- `demo/make-video.mjs` builds the demo video's scene from those screenshots. The video itself is a [HyperFrames](https://hyperframes.heygen.com) project in `demo/video`.

## Disclaimer

Not affiliated with, endorsed by, or connected to Stremio or IMDb. "Stremio" and "IMDb" are trademarks of their respective owners. This project doesn't provide, host or link to any media content. Movie posters in the screenshots and demo video belong to their respective owners and appear only to show how the Stremio interface looks.

## License

[MIT](LICENSE)

---

**Keywords:** Stremio IMDb ratings, Stremio sort by rating, Stremio Discover mod, Stremio macOS, Stremio 5 plugin, Stremio userscript, IMDb rating overlay, top rated movies Stremio, Stremio poster ratings, Cinemeta imdbRating
