# Stremio Plus for Android TV (prototype)

An Android TV app that shows Stremio's own web app (web.stremio.com) full screen with the shared page scripts from [`web/`](../../web) added, the same way the Mac app does. Video plays in mpv ([libmpv](https://github.com/jarnedemeulemeester/libmpv-android)) on a surface behind the page.

How it works:

- `PagePatcher.java` adds `assets/shell.js` and the `web/` scripts to Stremio's index.html, puts `web/worker-hook.js` in front of Stremio's worker, turns away Stremio's service worker, and answers the page's `/__imdb/...` calls (only settings and version for now).
- `assets/shell.js` gives the page the `window.chrome.webview` messaging that Stremio's desktop apps have, so Stremio's page uses its desktop player. It also tells `web/` what the TV can't do yet (`window.imdbmodHost.unsupported`), so those features are hidden.
- `ShellBridge.java` turns the page's player messages (`mpv-command`, `mpv-set-prop`, `mpv-observe-prop`) into libmpv calls and sends property changes back.
- `MainActivity.java` sets up the WebView (1280x720 CSS px, so Stremio uses its desktop layout), the video surface, Back, and the remote's OK and play/pause buttons in the player.

What works: Board, Discover, Library and title pages with IMDb ratings and the other page features, Settings → Stremio Plus, settings sync through the Stremio account, and playback with hardware decoding.
Not yet: downloads and local files (no helper on the TV), and a streaming server on the TV itself (torrents need a streaming server: set one on the home network in Stremio's Settings → Streaming).

## Build and install

Needs Android Studio's JDK and SDK and Gradle.

```bash
swift platforms/android-tv/scripts/make-icons.swift      # from the repo root: launcher icons and banner
cd platforms/android-tv
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" gradle :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For testing, a streaming server can be passed in: `adb shell am start -n io.github.iamalisufyan.stremioplus.tv/.MainActivity --es serverUrl http://<computer>:11470`. Debug builds can be inspected from Chrome's `chrome://inspect`.
