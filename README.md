<p align="center"><img src="docs/images/icon.png" width="96" height="96" alt="Stremio Plus app icon: Stremio's purple diamond with a gold plus badge"></p>

# Stremio Plus: IMDb ratings, downloads and better source lists for Stremio on Mac, Android TV and iPhone

**See the IMDb rating on every poster in Stremio, sort any catalog by rating in one click, sort and filter the sources list, and download videos with a built-in download manager.** An open-source mod for Stremio on **macOS**, **Android TV** and **iPhone**.

![platform](https://img.shields.io/badge/platform-macOS%20%7C%20Android%20TV%20%7C%20iOS-lightgrey) ![stremio](https://img.shields.io/badge/Stremio-5.x-7b5bf5) ![release](https://img.shields.io/github/v/release/IamAliSufyan/stremio-plus) ![license](https://img.shields.io/badge/license-MIT-green)

![Stremio Plus demo: IMDb badges appear on every poster in Stremio Discover, one click sorts by rating, then the sources filters, the Downloads panel, the Settings page and the iPhone app](docs/images/demo.gif)

▶️ [Watch the full-quality video (MP4, 25 s)](docs/media/stremio-plus-demo.mp4)

**[Download the latest release](https://github.com/IamAliSufyan/stremio-plus/releases/latest)**: `Stremio-Plus.pkg` for Mac, `Stremio-Plus-AndroidTV.apk` for Android TV, `Stremio-Plus-iOS.ipa` for iPhone.

## Contents

- [Features](#features)
- [What works where](#what-works-where)
- [Install on Mac](#install-on-mac)
- [Install on Android TV](#install-on-android-tv)
- [Install on iPhone](#install-on-iphone)
- [How to use it](#how-to-use-it)
- [Screenshots](#screenshots)
- [FAQ](#faq)
- [Uninstall](#uninstall)
- [Troubleshooting](#troubleshooting)
- [How it works](#how-it-works)
- [Privacy and security](#privacy-and-security)
- [Disclaimer](#disclaimer)

## Features

- **★ IMDb rating on every poster:** Board (home), Discover, Library and Search, for movies and series.
- **★ Sort by IMDb** button next to Discover's filters, highest rated first. Click again for Stremio's normal order.
- **Sort the sources list.** A **Sort by** dropdown above a movie's or episode's sources: most seeders, best quality, largest or smallest first, or a mix (for example best quality, then smallest). Each source shows its seeders, size and origin as clean icons.
- **Filter the sources list.** A search box with a **Filters** dropdown (4K, 1080p, 720p, HDR, Dolby Vision, HEVC and the languages on offer). Active filters show as one small line you can remove them from, and they are remembered.
- **Download from the sources list.** Each source gets a download button next to its play button, so you don't have to start playing first.
- **Download a whole season.** On a series page, the download button in the season bar queues every episode of that season. It picks one source per episode with your sort and filters, shows the total size, skips episodes you already have, and downloads them one at a time.
- **Download button in the player,** and Stremio's own **Download video** menu item, start a download of what's playing.
- **Downloads manager inside Stremio** with progress, speed and time left, pause, resume, cancel and Play (in Stremio's player). **Downloads keep going in the background.**
- **Hide watched titles in Discover.** One button cycles between All titles, Hiding watched and Only watched.
- **Filter and sort your Library** by genre, decade and IMDb rating (6+, 7+, 8+), and sort it by IMDb rating.
- **Local files in your Library.** Your downloaded videos, plus folders you add, show as posters with their real names and play in Stremio's own player with the title's subtitles and watch progress.
- **Edit home rows.** Hide the Board rows you don't use and put the rest in your own order.
- **More like this** on every movie and series page: a row of titles that share its genres, closest in year and best rated.
- **Audio delay, night mode and dialogue boost in the player.** Move the sound in 50 ms steps when it's out of sync, make quiet dialogue louder and loud scenes softer, or make voices clearer in 5.1 and 7.1 sound (night mode and dialogue boost on Mac).
- **Your settings follow your Stremio account.** The mod's switches and choices are saved in your Stremio account, so they're the same on your Mac, TV and iPhone.
- **Its own place in Settings.** A **Stremio Plus** group in Stremio's Settings, in Stremio's own style, with a switch for every feature.
- **Looks like Stremio.** Everything the mod adds uses Stremio's own components and colours.

## What works where

| Feature | Mac | Android TV | iPhone |
|---|:---:|:---:|:---:|
| IMDb ratings on posters, Sort by IMDb | ✅ | ✅ | ✅ |
| Hide watched, Library filters | ✅ | ✅ | ✅ |
| Local files in the Library | ✅ | ✅ | ✅ |
| Edit home rows, More like this | ✅ | ✅ | ✅ |
| Sources list: sort, filters, search | ✅ | ✅ | ✅ |
| Download a source or a whole season | ✅ | ✅ | ✅ |
| Downloads keep going in the background | ✅ | ✅ | ✅ iOS 26 or later for torrents |
| Choose the download folder | ✅ | ✅ | Files app › Stremio Plus |
| Audio delay | ✅ | ✅ | ✅ |
| Night mode and dialogue boost | ✅ | ➖ | ➖ |
| Settings synced with your Stremio account | ✅ | ✅ | ✅ |
| Works with the remote | | ✅ | |
| Sign in with your phone (QR code) | | ✅ | |
| Menu bar icon, opens from Stremio's own icon | ✅ | | |
| Floating tab bar and phone player controls | | | ✅ |

## Install on Mac

Stremio Plus works with **Stremio 5** for macOS. Both methods below install Stremio too if it isn't on your Mac yet.

> [!NOTE]
> **Install it, then just open Stremio.** Once Stremio Plus is installed, Stremio always opens with the mod, however you open it: Dock, Launchpad, Spotlight, Finder or a `stremio://` link.

### Option 1: Download the installer (easiest)

1. Download **Stremio-Plus.pkg** from the [latest release](https://github.com/IamAliSufyan/stremio-plus/releases/latest).
2. Open it and click through the installer. macOS may block it because it isn't notarized by Apple. If it does, go to **System Settings → Privacy & Security** and click **Open Anyway**.

When the installer finishes, Stremio opens with the mod, signed in with your Stremio account.

If Stremio isn't on your Mac, the installer first downloads it from Stremio's official server and installs it, but only if the download is signed by Stremio's developer and approved by Apple. Otherwise you get a **Download Stremio** button that opens the official download page.

### Option 2: Install from the terminal

Needs Xcode Command Line Tools (`xcode-select --install`).

```bash
git clone https://github.com/IamAliSufyan/stremio-plus.git
cd stremio-plus
./install.sh
```

It builds **Stremio Plus.app**, puts it in Applications and sets everything up. It also creates the installer in `build/Stremio-Plus.pkg`.

### Mac extras

- **Menu bar icon:** while you watch or download, a small icon shows play, pause or buffering, with a progress ring for downloads. Click it for the download list.
- **Show in Finder and Move to Trash** for downloads and local files.
- **You can tell it's modded:** Stremio shows the Stremio Plus icon in the Dock and Finder while the mod is installed. Stremio's code and signature are never modified.

## Install on Android TV

<img src="docs/images/android-tv-banner.png" width="240" alt="Stremio Plus banner on the Android TV home screen">

Stremio Plus for Android TV is its own app on the TV's home screen. Needs **Android TV 8.0 or later** and **Stremio from the Google Play Store** on the same TV: Stremio Plus uses Stremio's streaming server and starts it by itself.

1. Install **Stremio** on the TV from the Play Store, if it isn't there yet.
2. Get **Stremio-Plus-AndroidTV.apk** from the [latest release](https://github.com/IamAliSufyan/stremio-plus/releases/latest) onto the TV, in one of these ways:
   - With a downloader app on the TV (for example *Downloader*), open the release page and download the APK.
   - From a computer with adb: `adb connect <tv-ip>` then `adb install Stremio-Plus-AndroidTV.apk` (turn on **Developer options → USB/network debugging** on the TV first).
3. When the TV asks, allow that app to **install unknown apps**, then install.
4. Open **Stremio Plus** from the TV's apps. Sign in with your phone: scan the QR code, approve on the phone, and the TV signs in by itself.

Everything works with the remote: arrows move between posters, OK opens, Back goes back, and every Stremio Plus button, menu and dialog can be reached. Moving onto a tab in the side menu opens its page, a title page starts on its sources list (one press per source, Right for its download button), and the player's buttons and menus are reachable with the arrows. Downloads go to the TV's storage (change it in **Settings → Stremio Plus**) and keep going with the TV's screen off.

## Install on iPhone

<img src="docs/images/iphone-discover.png" width="240" alt="Stremio Plus on iPhone: Discover sorted by IMDb rating, with a rating on every poster and a floating tab bar">

Stremio Plus for iPhone is a full Stremio app: Stremio's web app with the mod, the mpv player, and Stremio's own streaming server running on the phone. Needs **iOS 17 or later** (iOS 26 or later for torrent downloads in the background).

It isn't in the App Store, so you install it with a sideloading tool that signs it with **your own Apple ID**:

1. Download **Stremio-Plus-iOS.ipa** from the [latest release](https://github.com/IamAliSufyan/stremio-plus/releases/latest).
2. Install it with [AltStore](https://altstore.io) or [Sideloadly](https://sideloadly.io). With a free Apple ID, the app has to be re-signed every 7 days (AltStore does it for you).
3. On the iPhone, trust your Apple ID in **Settings → General → VPN & Device Management**, then open Stremio Plus and sign in.

The first time it opens, the app downloads Stremio's streaming server from Stremio (it checks the download's checksum), which takes a few seconds.

On iPhone, downloads are saved where the **Files** app shows them (**On My iPhone › Stremio Plus › Downloads**), and you can add more folders to the Library's Local files. Torrent downloads keep going after you leave the app (iOS 26 or later), with their progress in the Dynamic Island and on the Lock Screen. Swiping the app away stops them. Night mode and dialogue boost aren't available on iPhone (its player doesn't include the audio filters they need); audio delay is.

## How to use it

1. Open Stremio. Posters on the Board, Discover, Library and Search show their IMDb rating in the top-right corner.
2. In **Discover**, click **★ Sort by IMDb** to see the highest-rated titles first. Pick a genre to get, for example, the top-rated comedies. Click it again for Stremio's normal order.
3. On a movie or episode page, use **Sort by**, **Filters** and the search box above the sources, and the download button next to a source.
4. Click **⬇** in the top bar to see your downloads.
5. To turn features on or off, open **Settings → Stremio Plus → Features**.

Stremio loads Discover in pages, so sorting covers the titles loaded so far, and new ones are sorted in as you scroll. Titles without an IMDb rating (for example, unreleased ones) have no badge and go to the end.

## Screenshots

All screenshots are of the real Stremio app with the mod. The sources and downloads show *Night of the Living Dead* (1968), a public-domain film.

### Before: Stremio without the mod

No IMDb ratings in Discover. You have to open each title to see its rating.

![Before: Stremio Discover on Mac with no IMDb ratings on the posters](docs/images/before.png)

### After: IMDb rating on every poster, sorted by rating

![After: Stremio Discover on Mac sorted by IMDb rating, with a yellow rating badge on each poster](docs/images/after-sorted.png)

### Sources list: sort and filters

![Stremio Plus sources list on Mac: Sort by most seeders, a search box and the Filters panel with quality, HDR, HEVC and language](docs/images/mac-sources-filters.png)

### Settings: a switch for every feature

<img src="docs/images/mac-settings.png" width="600" alt="Stremio Plus page in Stremio's Settings with switches for IMDb ratings, Sort by IMDb, Hide watched, Library filters, Local files, Edit home rows, More like this and Spotlight">

### iPhone: Discover and Downloads

<img src="docs/images/iphone-discover.png" width="300" alt="Stremio Plus on iPhone: Discover sorted by IMDb rating"> <img src="docs/images/iphone-downloads.png" width="300" alt="Stremio Plus on iPhone: the Downloads sheet with a finished download and its folder in the Files app">

## FAQ

**Does Stremio Plus show IMDb ratings in Stremio?**
Yes. Every poster on the Board, Discover, Library and Search gets its IMDb rating, and Discover and the Library can be sorted by it.

**Can I download movies and episodes in Stremio with it?**
It adds a download button to each source, the player and the season bar, and a Downloads manager inside Stremio. It uses Stremio's own streaming server and only works with the addons you already set up in Stremio.

**Does it work on Windows or Android phones?**
Not yet. It works on Mac, Android TV and iPhone.

**Do I need an account or API key?**
No. Ratings come from data Stremio already loads, and the mod's settings are saved in your own Stremio account.

**Is Stremio's app modified?**
On the Mac, no: Stremio's code and signature are untouched, and the mod is added to Stremio's page when it loads. On Android TV and iPhone, Stremio Plus is a separate app.

## Uninstall

**Mac,** if you installed from the terminal:

```bash
./install.sh --uninstall
```

If you used the installer, drag **Stremio Plus** from Applications to the Trash. Within a few seconds the background helper puts Stremio's original icon, Dock place and `stremio://` links back, and stops itself. To also remove its small login item:

```bash
launchctl bootout gui/$(id -u)/io.github.iamalisufyan.stremio-plus.watcher; rm ~/Library/LaunchAgents/io.github.iamalisufyan.stremio-plus.watcher.plist
```

**Android TV:** uninstall **Stremio Plus** in the TV's **Settings → Apps**. Stremio itself stays.

**iPhone:** touch and hold the Stremio Plus icon and choose **Remove App**. This also deletes its downloads.

## Troubleshooting

- **No badges on Mac:** quit Stremio and open **Stremio Plus** from Applications once.
- **Signed out on Mac:** the mod copies your sign-in from Stremio only if Stremio was signed in on this Mac. Otherwise use the **Sign in** button.
- **Mac helper log:** `~/Library/Logs/StremioPlus.log` (streaming server: `~/Library/Logs/StremioPlus-server.log`)
- **"Downloads aren't available right now" on Mac:** quit Stremio and open it again, so it starts with the mod's streaming server.
- **Android TV: no sources play or download:** open Stremio itself once, so its streaming server is installed, then open Stremio Plus again.
- **iPhone: a torrent download paused in the background:** it needs iOS 26 or later, and it stops if you swipe the app away. Press Resume in Downloads.
- **After a Stremio redesign:** the selectors in `web/` may need updating. Issues and pull requests are welcome.

## Limitations

- **Mac: opening plain Stremio is caught and reopened.** Stremio can only load the mod when it starts, so if plain Stremio is opened (for example from Spotlight), the mod closes it within about a quarter of a second and opens it again with the mod.
- **iPhone:** installed by sideloading (not in the App Store), and torrent downloads only continue in the background on iOS 26 or later.
- Ratings show for catalogs that include `imdbRating` in their data. Most Cinemeta-based catalogs do.

## How it works

The page scripts in `web/` are shared by every platform: they add the badges, sorts, filters, Downloads panel and Settings pages to Stremio's own web app. Each platform loads them its own way. Layout in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

- **Mac:** Stremio 5 for macOS shows the official web UI and supports a `--webui-url` launch option. A tiny local helper (`helper/server.js`, on `127.0.0.1:11480`) serves the official web UI unchanged plus the `web/` scripts, runs Stremio's own streaming server so downloads keep going after Stremio closes, and handles local files and settings. The **Stremio Plus** app starts the helper with Stremio's own Node.js and opens Stremio pointed at it. A small native watcher reopens plain Stremio with the mod, and a menu bar app shows playback and downloads.
- **Android TV:** an app with a WebView showing Stremio's web app with `web/` added, libmpv for playback, and `Downloads.java` answering the page's download and local-file requests. It uses the streaming server of Stremio's TV app.
- **iPhone:** an app with a WKWebView showing Stremio's web app with `web/` added, mpv ([MPVKit](https://github.com/mpvkit/MPVKit)) for playback, Stremio's own `server.js` running in [nodejs-mobile](https://github.com/nodejs-mobile/nodejs-mobile), and `Downloads.swift` answering the page's requests.
- **Ratings** come from `imdbRating` in the catalog data Stremio already fetches (`web/worker-hook.js`).
- **Settings sync:** the mod's settings are one hidden Library entry in your Stremio account, so they're the same on every device.
- **The app icon** for every platform is drawn by one script, `icons/make-icons.swift`.

## Privacy and security

- The Mac helper listens only on `127.0.0.1`, so other devices on your network can't reach it. Its download manager is protected by a random key created on your Mac.
- No accounts, tokens or API keys of our own. The only things sent anywhere: Local files look up titles guessed from file names on Cinemeta (Stremio's own catalog), and the mod's settings are saved in your own Stremio account.
- The release files contain nothing from the build machine: the iPhone app is unsigned (your sideloading tool signs it with your Apple ID) and stripped of build paths.
- The code is short. Please read it before running it.

## Build from source

- **Mac:** `./install.sh`, or `platforms/mac/build.sh` for the app and installer.
- **Android TV:** in `platforms/android-tv`, `gradle :app:assembleRelease` with Android Studio's JDK and SDK (signing key outside the repo, see `app/build.gradle.kts`).
- **iPhone:** in `platforms/ios`, `scripts/fetch-deps.sh` and `xcodegen generate`, then open `StremioPlus.xcodeproj` in Xcode, or `scripts/make-ipa.sh` for the unsigned release file.
- **Screenshots and demo video:** `demo/capture.mjs` takes the Mac screenshots from the real Stremio web UI; the demo video is a [HyperFrames](https://hyperframes.heygen.com) project in `demo/video`.

## Third-party software

The Android TV and iPhone apps include [mpv](https://mpv.io) and [FFmpeg](https://ffmpeg.org) (LGPL builds: [libmpv for Android](https://github.com/jarnedemeulemeester/libmpv-android) and [MPVKit](https://github.com/mpvkit/MPVKit)), and the iPhone app [nodejs-mobile](https://github.com/nodejs-mobile/nodejs-mobile) (MIT). Their source code and licenses are at those links. Stremio's streaming server is downloaded from Stremio, not included.

## Related project

[Velocine](https://github.com/IamAliSufyan/velocine) is a separate, native Android TV app for your Stremio account, built to stay fast on TVs with little memory.

## Disclaimer

Stremio Plus is an unofficial, community-made mod. Not affiliated with, endorsed by, or connected to Stremio or IMDb. "Stremio" and "IMDb" are trademarks of their respective owners. This project doesn't provide, host, find or link to any media content. It only makes Stremio's own features easier to use, with the addons you set up yourself. Movie posters in the screenshots and demo video belong to their respective owners and appear only to show how the Stremio interface looks.

**Download only content you have the right to download.** You're responsible for following the copyright law where you live. Torrent sources also upload to other people while they stream or download.

## License

[MIT](LICENSE)

---

**Keywords:** Stremio Plus, Stremio IMDb ratings, Stremio sort by rating, Stremio download manager, Stremio downloads, Stremio sources filter, Stremio mod, Stremio macOS, Stremio Mac, Stremio Android TV, Stremio Google TV, Stremio iPhone, Stremio iOS, Stremio 5 plugin, IMDb rating overlay, top rated movies Stremio, Stremio poster ratings, Stremio offline downloads
