# Features by platform

Which Stremio Plus features work on which platform. Update this table whenever a feature is built, tested or changed on a platform (see CLAUDE.md).

| Mark | Meaning |
|---|---|
| ✅ | Works, tested on that platform |
| 🟡 | In the app (shared code) but not checked on that platform yet, or only partly done |
| ❌ | Not built yet |
| ➖ | Doesn't apply on that platform |

## The app

| | Mac | Android TV | Android phone | Windows | iPhone |
|---|---|---|---|---|---|
| Status | ✅ Released (1.8.0) | 🟡 Prototype | ❌ Not started | ❌ Not started | ❌ Not started |
| Stremio's own UI with the mod added | ✅ | ✅ | ❌ | ❌ | ❌ |
| Plays videos in Stremio's player | ✅ | ✅ mpv, hardware decoding | ❌ | ❌ | ❌ |
| Torrents (streaming server) | ✅ Stremio's server, run by the helper | ✅ Stremio TV app's server; the app starts it by itself when it opens | ❌ | ❌ | ❌ |
| Its own app icon | ✅ | ✅ Icon and home-screen banner | ❌ | ❌ | ❌ |
| Remote control | ➖ | ✅ Arrows move between posters, OK opens, Back goes back; OK and play/pause in the player. Every Stremio Plus button, menu and dialog works with the remote | ➖ | ➖ | ➖ |

## Features

| Feature | Mac | Android TV | Android phone | Windows | iPhone |
|---|---|---|---|---|---|
| **Ratings** | | | | | |
| IMDb rating on posters (Board, Discover, Library, Search) | ✅ | ✅ | ❌ | ❌ | ❌ |
| Sort by IMDb in Discover | ✅ | ✅ Icon only when the filter row is narrow | ❌ | ❌ | ❌ |
| **Discover and Library** | | | | | |
| Hide watched in Discover | ✅ | ✅ | ❌ | ❌ | ❌ |
| Library filters (genre, decade, IMDb) and Sort by IMDb | ✅ | 🟡 Stremio's Library needs sign-in; not tried signed in on the TV | ❌ | ❌ | ❌ |
| Local files in the Library (play, show in folder, move to Trash) | ✅ | ❌ Needs a helper on the TV | ❌ | ❌ | ❌ |
| **Board and title pages** | | | | | |
| Edit home rows | ✅ | ✅ | ❌ | ❌ | ❌ |
| More like this | ✅ | ✅ | ❌ | ❌ | ❌ |
| **Sources** | | | | | |
| Sort by, filters, search and icons on the sources list | ✅ | ✅ Search types with the TV's keyboard | ❌ | ❌ | ❌ |
| Download button on each source | ✅ | ❌ Needs downloads | ❌ | ❌ | ❌ |
| Download a whole season | ✅ | ❌ Needs downloads | ❌ | ❌ | ❌ |
| **Player** | | | | | |
| Download button in the player | ✅ | ❌ Needs downloads | ❌ | ❌ | ❌ |
| Audio delay, night mode and dialogue boost | ✅ | ✅ Delay and night mode; dialogue boost needs a 5.1 video, not tried | ❌ | ❌ | ❌ |
| **Downloads** | | | | | |
| Downloads panel (progress, pause, resume, play, show in folder) | ✅ | ❌ | ❌ | ❌ | ❌ |
| Downloads keep going after Stremio is closed | ✅ | ❌ | ❌ | ❌ | ❌ |
| Choose the download folder | ✅ | ❌ | ❌ | ❌ | ❌ |
| **Settings** | | | | | |
| Stremio Plus pages in Settings (Features, About) | ✅ | ✅ Shows only what the TV supports | ❌ | ❌ | ❌ |
| Settings synced through the Stremio account | ✅ | 🟡 Same code; not tried signed in on the TV | ❌ | ❌ | ❌ |
| Sign-in carried over from plain Stremio | ✅ | ➖ Stremio's TV app keeps its sign-in private; sign in with your phone instead | ❌ | ❌ | ❌ |
| Sign in with your phone (QR code or link from Stremio's link service) | 🟡 In the app, not checked on the Mac | 🟡 Code and QR code show; approving on a phone not tried yet | ❌ | ❌ | ❌ |
| **System** | | | | | |
| Menu bar icon (playing, downloads) | ✅ | ➖ | ➖ | ❌ Tray icon | ➖ |
| Opens from Stremio's normal icon (catches plain Stremio) | ✅ | ➖ Own app on the home screen | ❌ | ❌ | ❌ |

## Notes per platform

- **Android TV:** the page features come from the shared `web/` scripts, so they are all in the app; what's still 🟡 needs a signed-in Stremio account to check. What's missing (downloads, local files) needs a helper that runs on the TV, like `helper/` does on the Mac. See [platforms/android-tv/README.md](../platforms/android-tv/README.md).
- **Windows:** Stremio 5 for Windows can be pointed at another web UI (`--webui-url`), the same way the Mac app works, so most of the Mac design should carry over.
- **iPhone:** would need a sideloaded app that shows Stremio's web UI (an open-source WebView client is the most likely base).
- **Android phone:** the Android TV app is the starting point; it needs touch instead of a remote.
