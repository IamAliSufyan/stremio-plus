# Stremio Plus for Android TV (prototype)

An Android TV app that shows Stremio's own web app (web.stremio.com) full screen with the shared page scripts from [`web/`](../../web) added, the same way the Mac app does. Video plays in mpv ([libmpv](https://github.com/jarnedemeulemeester/libmpv-android)) on a surface behind the page.

How it works:

- `PagePatcher.java` adds `assets/shell.js` and the `web/` scripts to Stremio's index.html, puts `web/worker-hook.js` in front of Stremio's worker, turns away Stremio's service worker, and answers the page's `/__imdb/...` calls (only settings and version for now).
- `assets/shell.js` gives the page the `window.chrome.webview` messaging that Stremio's desktop apps have, so Stremio's page uses its desktop player. It also tells `web/` what the TV can't do yet (`window.imdbmodHost.unsupported`), so those features are hidden.
- `ShellBridge.java` turns the page's player messages (`mpv-command`, `mpv-set-prop`, `mpv-observe-prop`) into libmpv calls and sends property changes back.
- `MainActivity.java` sets up the WebView (1280x720 CSS px, so Stremio uses its desktop layout), the video surface, Back, and the remote's OK and play/pause buttons in the player.

What works: Board, Discover, Library and title pages with IMDb ratings and the other page features, Settings → Stremio Plus, settings sync through the Stremio account, and playback with hardware decoding.
Streaming server: Stremio's page uses the server at `http://127.0.0.1:11470` by default, and on a TV that is the one Stremio's own TV app runs in the background, so torrents work with no setup. The mod doesn't ship Stremio's server. That server starts only when Stremio's own screen opens, so if it isn't running (after the TV restarts, say) the app starts it by itself: it opens Stremio's screen inside this app's task for a few seconds and comes back on its own (Android 10+ only lets an app return to the front that way). It never does this during a video; then, or if starting it fails twice, a banner offers an **Open Stremio** button instead. Once the server answers, the app asks Stremio's page to recheck it, so no reload is needed. A server elsewhere on the network can still be chosen in Stremio's Settings → Streaming.

Not yet: downloads and local files (no helper on the TV). The full comparison with the Mac app is in [docs/PLATFORMS.md](../../docs/PLATFORMS.md).

## Build and install

Needs Android Studio's JDK and SDK and Gradle.

```bash
swift platforms/android-tv/scripts/make-icons.swift      # from the repo root: launcher icons and banner
cd platforms/android-tv
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" gradle :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Debug builds can be inspected from Chrome's `chrome://inspect`.

Signing in: Stremio's TV app keeps its sign-in to itself, so it can't be carried over the way the Mac does it. On the sign-in screen, **Sign in with your phone** shows a QR code and a link from Stremio's own link service (the one Stremio's TV apps use): sign in to Stremio on the phone, or create an account there, and the TV signs in by itself. The email form, Facebook and Apple stay available.

Home screen: Stremio Plus can't take over Stremio's own icon on Android. Keep both apps installed (Stremio Plus uses Stremio's streaming server) and put Stremio Plus where Stremio was in the home screen's favourites.
