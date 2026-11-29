# Stremio Plus: IMDb ratings, downloads and better source lists for Stremio (macOS)

**See the IMDb rating on every poster in Stremio, sort any catalog or genre by rating in one click, and download videos with a built-in download manager.** A free mod for the Stremio 5 desktop app on macOS.

![platform](https://img.shields.io/badge/platform-macOS-lightgrey) ![stremio](https://img.shields.io/badge/Stremio-5.x-7b5bf5) ![license](https://img.shields.io/badge/license-MIT-green)

![Stremio Plus demo: IMDb badges appear on every poster in Stremio Discover, then one click sorts by IMDb rating](docs/images/demo.gif)

▶️ [Watch the full-quality video (MP4, 13 s)](docs/media/stremio-imdb-demo.mp4)

> [!NOTE]
> **Install it, then just open Stremio.** Once Stremio Plus is installed, Stremio always opens with the mod, however you open it: Dock, Launchpad, Spotlight, Finder or a `stremio://` link. You never need to open Stremio Plus yourself.

## What you get

- **★ IMDb rating on every poster:** Board (home), Discover, Library and Search, for movies and series.
- **★ Sort by IMDb** button next to Discover's filters, highest rated first. Click again for Stremio's normal order.
- **Download straight from the sources list.** Each source on a movie or episode page gets a download button next to its play button, so you don't have to start playing first. The list also shows seeders, size and source with clean icons, and a **Sort by** dropdown at the top: tick most seeders, best quality, largest or smallest first, or combine them (for example best quality, then smallest).
- **Filter the sources list.** A search box with a **Filters** dropdown (4K, 1080p, 720p, HDR, Dolby Vision, HEVC and the languages on offer) narrows the list down. Active filters show as one small line you can remove them from, and they are remembered.
- **Hide watched titles in Discover.** One button cycles between All titles, Hiding watched and Only watched.
- **Download a whole season.** On a series page, the download button in the season bar queues every episode of that season. It picks one source per episode with your source sort and filters (and stays with the first episode's release when it can), shows what it will download and the total size, and skips episodes you already have. Episodes download one at a time, also after Stremio is closed, and you can pause or cancel the rest of the season in Downloads.
- **Filter and sort your Library** by genre, decade and IMDb rating (6+, 7+, 8+), and sort it by IMDb rating.
- **Local files in your Library.** Turn on **Local files** in the Library to see the videos on your Mac: everything you downloaded, plus any folders you add. They show as posters with their real names (found from the file name), and play in Stremio's own player with the title's subtitles and watch progress, instead of in another app. Each poster's ⋮ menu has Play, Show in Finder and Move to Trash. A video you delete or move in Finder drops off the list as soon as you come back to Stremio.
- **Edit home rows.** Hide the Board rows you don't use and put the rest in your own order (**Edit home rows** at the end of the Board).
- **More like this** on every movie and series page: a row of posters under the title's details (scroll it sideways) with titles that share its genres, closest in year and best rated.
- **Audio delay, night mode and dialogue boost in the player.** Move the sound earlier or later in 50 ms steps when it's out of sync, turn on night mode to make quiet dialogue louder and loud scenes softer, and turn on dialogue boost to make voices clearer in 5.1 and 7.1 sound (it raises the centre channel, where speech is, and lowers the others a little). (Stremio's own player already has a zoom button for filling the screen.)
- **Your settings follow your Stremio account.** The mod's switches and choices (filters, sorts, home rows, night mode and so on) are saved in your Stremio account, so they come back when you sign in on another Mac or sign in again. Things that belong to one Mac, like the download folder, stay on that Mac.
- **Its own place in Settings.** Settings has a **Stremio Plus** group in Stremio's own style. **Features** has a switch for every feature above (turn off anything you don't use) plus your download folder; **About** has the version and links to the source code, what's new and reporting a problem.
- **Menu bar icon.** While you watch or download, a small icon in the menu bar shows play, pause or a buffering spinner, with a progress ring for downloads. Click it for the download list. It disappears when nothing is happening.
- **Download button in the player.** One click in the player's bottom bar starts the download, with no browser tab, and a progress ring shows how far it is. Click it again to jump to that download. Stremio's own **Download video** menu item does the same.
- **Downloads manager inside Stremio.** A ⬇ button in the top bar of every tab (animated while something downloads) opens your downloads with progress, speed and time left, plus pause, resume, cancel, Play (in Stremio's player) and Show in Finder. A download whose file you deleted or moved outside Stremio shows as "File not found", with a button to take it off the list. **Downloads keep going after you close Stremio.** The first time you download, you choose where files are saved; change it any time with **Change** (new downloads go to the new folder; ones in progress finish where they started).
- **Works from the normal Stremio icon.** Once installed, open Stremio as usual (Dock, Launchpad, Spotlight) and the mod loads by itself. `stremio://` links open with the mod too. If Stremio is in your Dock, Stremio Plus offers once to take its place there, so Stremio starts with the mod straight away.
- **You can tell it's modded.** While the mod is installed, Stremio shows the Stremio Plus icon (Stremio's icon with a plus badge) in the Dock and Finder.
- **Safe and easy to undo.** Stremio's code and signature are never modified (the icon is a standard Finder custom icon), and ratings come from data Stremio already loads. No API keys and no accounts of our own. The only things sent anywhere: Local files look up titles guessed from file names on Cinemeta (Stremio's own catalog), and the mod's settings are saved in your own Stremio account as one hidden Library entry.

## Install

Stremio Plus works with **Stremio 5** for macOS. Both methods below install Stremio too if it isn't on your Mac yet. Choose one of the two methods below.

### Option 1: Download the installer (easiest)

1. Download **Stremio-Plus.pkg** from the [latest release](https://github.com/IamAliSufyan/stremio-plus/releases/latest).
2. Open it and click through the installer. macOS may block it because it isn't notarized by Apple. If it does, go to **System Settings → Privacy & Security** and click **Open Anyway**.

When the installer finishes, Stremio opens with the mod.

If Stremio isn't on your Mac, the installer first downloads it from Stremio's official server and installs it, but only if the download is signed by Stremio's developer and approved by Apple. If that can't be done (for example without internet), or if you have an older Stremio, you get a **Download Stremio** button that opens the official download page instead.

### Option 2: Install from the terminal

Needs Xcode Command Line Tools (`xcode-select --install`).

```bash
git clone https://github.com/IamAliSufyan/stremio-plus.git
cd stremio-plus
./install.sh
```

If Stremio isn't on your Mac, this first installs it the same way the installer does (from Stremio's official server, checked first). It then builds **Stremio Plus.app**, puts it in Applications and sets everything up. It also creates the installer in `build/Stremio-Plus.pkg`.

### After installing

**Open Stremio the way you always do and it opens with the mod automatically**, signed in with your Stremio account. This keeps working after restarting your Mac.

## How to use it

1. Open Stremio. Posters on the Board, Discover, Library and Search show their IMDb rating in the top-right corner.
2. In **Discover**, click **★ Sort by IMDb** to see the highest-rated titles first. Pick a genre to get, for example, the top-rated comedies.
3. Click it again to go back to Stremio's normal order. Your choice is remembered.
4. To turn features on or off, open **Settings → Stremio Plus → Features**.
5. To download a video, play it and click the **⬇** button in the player's bottom bar. Click **⬇** in the top bar to see your downloads. You can also click the download button next to any source on a movie's page. The first time, Stremio asks where to save downloads. You can close Stremio: the download carries on in the background.

Stremio loads Discover in pages, so sorting covers the titles loaded so far, and new ones are sorted in as you scroll. Titles without an IMDb rating (for example, unreleased ones) have no badge and go to the end.

## Before and after

All screenshots are of the real Stremio Discover screen (Movies → Popular).

### Before: Stremio without the mod

No IMDb ratings in Discover. You have to open each title to see its rating.

![Before: Stremio Discover with no IMDb ratings on the posters](docs/images/before.png)

### After: IMDb rating on every poster

![After: Stremio Discover with a yellow IMDb rating badge on each poster](docs/images/after.png)

### After: sorted by IMDb rating

One click puts the highest-rated titles first: The Shawshank Redemption (9.3), The Lord of the Rings (8.9), Inception (8.8), and so on.

![After: Stremio Discover sorted by IMDb rating, highest first](docs/images/after-sorted.png)

## Who this is for

- **Stremio users on Mac** who want IMDb ratings while browsing, without opening each title.
- **Anyone hunting for top-rated movies or shows** in a genre ("best thrillers", "highest rated sci-fi series").
- **Tinkerers** who want a simple, readable example of extending the Stremio 5 web UI.

## Uninstall

If you installed from the terminal:

```bash
./install.sh --uninstall
```

If you used the installer, drag **Stremio Plus** from Applications to the Trash (macOS asks for your password). Within a few seconds, the background helper puts Stremio's original icon back, gives Stremio its Dock place and `stremio://` links back, and stops itself. To also remove its small login item:

```bash
launchctl bootout gui/$(id -u)/io.github.iamalisufyan.stremio-plus.watcher; rm ~/Library/LaunchAgents/io.github.iamalisufyan.stremio-plus.watcher.plist
```

Uninstalling also puts Stremio's original icon, Dock place and `stremio://` links back. Stremio's code was never modified, so it works exactly as before.

## Troubleshooting

- **No badges:** quit Stremio and open **Stremio Plus** from Applications once. If Stremio was already open, it restarts it with the mod.
- **Logged out:** the mod copies your sign-in from Stremio only if Stremio was signed in on this Mac. Otherwise use the **Sign in** button.
- **Helper log:** `~/Library/Logs/StremioPlus.log` (streaming server: `~/Library/Logs/StremioPlus-server.log`)
- **"Downloads aren't available right now":** quit Stremio and open it again, so it starts with the mod's streaming server.
- **After a Stremio redesign:** the selectors in `web/mod.js` may need updating. Issues and pull requests are welcome.

## Limitations

- **Opening plain Stremio is caught and reopened.** Stremio can only load the mod when it starts, so if plain Stremio is opened (for example from Spotlight), the mod closes it within about a quarter of a second, before its window shows, and opens it again with the mod (about 2 seconds in all). Opening **Stremio Plus**, or Stremio from the Dock after letting Stremio Plus take its place, avoids this.
- **macOS only** for now. The page scripts in `web/` are shared and would work with any Stremio that shows its web UI and can be pointed at our helper (Stremio 5 for Windows has the same `--webui-url` option), but only the Mac app exists so far. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
- Ratings show for catalogs that include `imdbRating` in their data. Most Cinemeta-based catalogs do.

## How it works

Stremio 5 for macOS is a native shell that shows the official web UI from `web.stremio.com`, and it supports a `--webui-url` launch option. The code is split by platform (layout in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)): `web/` and `helper/` are shared, `platforms/mac/` is the Mac app.

- `helper/server.js` is a tiny local helper on `127.0.0.1:11480`. What only works on macOS (file locations, Finder, the Trash, the folder picker, reading plain Stremio's sign-in) is in `helper/platform/mac.js`. It serves the official web UI unchanged, plus these scripts:
  - `web/mod.js` is added to the page and draws the badges and the sort button. Sorting uses CSS `order`, so Stremio's own React DOM is not rearranged.
  - `web/features.js` adds Edit home rows, the More like this row and the player's audio panel, plus the shared look of the mod's dialogs, buttons, checkboxes and switches, which copy Stremio's own components and theme colours. Audio delay, night mode and dialogue boost are mpv commands (Stremio's Mac app plays video with mpv), sent the same way Stremio's own player sends them; a change only shows as working once mpv reports it back.
  - `web/worker-hook.js` is added to the start of Stremio's `worker.js`. It reads `imdbRating` from the catalog responses Stremio already fetches and passes it to the page with a `BroadcastChannel`.
- The **Stremio Plus** app (an AppleScript launcher built by `platforms/mac/build.sh` from `platforms/mac/scripts/launcher.applescript`) checks that Stremio 5 is installed, starts the helper with Stremio's own Node.js, and opens Stremio with `--webui-url=http://127.0.0.1:11480/`.
- A LaunchAgent (`platforms/mac/scripts/watcher.sh`) runs a small native watcher (`platforms/mac/scripts/stremio-watch.swift`). macOS tells it whenever an app is started, and it then looks for Stremio for the next 0.8 seconds. If Stremio started without the mod, it closes it before its window appears and reopens it with the mod. It isn't installed when the app runs straight from the DMG.
- Stremio Plus is the default app for `stremio://` links and passes them to Stremio with the mod.
- **Sign-in carried over:** Stremio keeps the account in its page's local storage, which is kept separately for each address. On the mod's first open, the helper reads plain Stremio's copy (read-only, from WebKit's files on this Mac) and the page starts with it, before Stremio's own code runs. Only the mod's own page can ask for it, and it never leaves the Mac.
- **Downloads:** Stremio's streaming server (`server.js` inside Stremio, which has a built-in download manager) is started by the helper instead of by Stremio, and Stremio is opened with `--server-url` pointing at it. So the server, and your downloads, keep running after Stremio closes. `web/downloads.js` adds the player button and the Downloads panel. `web/worker-hook.js` passes it the download link Stremio computes for the stream playing now, so every stream type Stremio can download works.
- **Menu bar icon:** a tiny native app (`platforms/mac/scripts/status-icon.swift`, built into the helper folder) that the helper starts and stops. The page tells the helper what the player is doing once a second; the icon reads that and the download progress from the helper. macOS only lets an app change its own Dock icon, which is why it lives in the menu bar.
- **Season downloads:** the page asks your own addons for each episode's sources and sends the chosen list to the helper, which keeps it in its settings file and starts the next episode when one finishes.
- The helper shuts itself down about a minute after Stremio is closed, once no download is running and no season is waiting.
- **Download folder:** the streaming server saves into one folder, which the helper points at the folder you chose. If you change it, only new downloads go to the new folder: downloads in progress finish in the old one (the helper leaves a hidden link to each in the new folder, because the server only knows one folder, and removes it when the download finishes). Finished files stay where they are.
- `platforms/mac/scripts/stremio-icon.sh` sets the Stremio Plus icon on Stremio as a Finder custom icon (the same as pasting one in **Get Info**). It leaves a custom icon you set yourself alone, and it runs again after Stremio updates, since an update resets the icon.
- The app icon is generated at build time from your installed Stremio icon (`platforms/mac/scripts/make-icon.swift`). No Stremio artwork is stored in this repo.

## Privacy and security

- The helper listens only on `127.0.0.1`, so other devices on your network can't reach it.
- It sends no data anywhere. It only fetches the public Stremio web UI from `web.stremio.com`.
- No accounts, tokens or API keys are used or stored. Ratings are cached in the app's local storage.
- The streaming server's download manager is protected by a random key that's created on your Mac and readable only by your user (`~/Library/Application Support/StremioPlus/server-key`). The page reaches it only through the helper, which accepts requests only from the Stremio page.
- The code is short and has no dependencies. Please read it before running it.

## Screenshots and demo video

- `demo/capture.mjs` takes the screenshots from the real Stremio web UI with headless Chrome (run `node demo/capture.mjs` while Stremio Plus is open).
- `demo/make-video.mjs` builds the demo video's scene from those screenshots. The video is a [HyperFrames](https://hyperframes.heygen.com) project in `demo/video`.

## Disclaimer

Stremio Plus is an unofficial, community-made mod. Not affiliated with, endorsed by, or connected to Stremio or IMDb. "Stremio" and "IMDb" are trademarks of their respective owners. This project doesn't provide, host, find or link to any media content. It only makes Stremio's own download feature easier to use. Movie posters in the screenshots and demo video belong to their respective owners and appear only to show how the Stremio interface looks.

**Download only content you have the right to download.** You're responsible for following the copyright law where you live. Torrent sources also upload to other people while they stream or download.

## License

[MIT](LICENSE)

---

**Keywords:** Stremio Plus, Stremio IMDb ratings, Stremio sort by rating, Stremio Discover mod, Stremio macOS, Stremio 5 plugin, Stremio userscript, IMDb rating overlay, top rated movies Stremio, Stremio poster ratings, Cinemeta imdbRating
