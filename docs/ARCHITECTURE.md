# How the code is organised

Stremio Plus is built so it can run on more than one platform. Code that every platform can use lives in one place; code that only works on one platform lives in that platform's folder.

```
web/                     Shared: the scripts added to Stremio's web page, on every platform
  mod.js                 IMDb badges, Sort by IMDb, Hide watched, Library filters, feature switches
  downloads.js           Downloads panel, player and source download buttons, source sort and filters
  features.js            Home rows, More like this, Local files, Settings pages, settings sync, audio panel
  tv.js                  TV remote: side menu, title page and player navigation (only with a remote)
  worker-hook.js         Added to Stremio's worker.js: passes ratings and the download link to the page
helper/                  Shared: the local helper the page talks to (Node.js, built-in modules only)
  server.js              Serves Stremio's web UI with web/ added, runs the streaming server,
                         downloads, the season queue, local files and settings
  platform/
    index.js             Picks the file for the system the helper runs on
    mac.js               macOS only: file locations, Finder, the Trash, the folder picker,
                         plain Stremio's sign-in in WebKit storage, finding Stremio's processes
icons/
  make-icons.swift       Shared: the app icon design; draws every platform's icons and banners
platforms/
  mac/                   The Mac app: build.sh, install.sh and its native parts (scripts/)
  android-tv/            The Android TV app: WebView + libmpv, with Downloads.java answering /__imdb/...
  ios/                   The iPhone app: WKWebView + mpv (MPVKit), Stremio's server in nodejs-mobile,
                         Downloads.swift answering /__imdb/...; scripts/make-ipa.sh builds the release
install.sh               Runs the Mac installer (the TV and iPhone apps are installed from their release files)
docs/                    This file, and images and media for the README
demo/                    Scripts that make the README demo video
build/                   Build output (not in git)
```

## How the pieces talk

1. A platform starts Stremio with its web UI pointed at the helper (`--webui-url=http://127.0.0.1:11480/` on the Mac).
2. The helper fetches the official page from `web.stremio.com` and adds the `web/` scripts to it. Stremio's own code isn't changed.
3. The scripts call the helper at `/__imdb/...` (downloads, local files, settings, sign-in carry-over). Every call that changes something needs the `x-imdbmod: 1` header and the helper's own host.
4. Settings that should follow the user (switches, sorts, filters) are synced through the Stremio account as one hidden Library entry (`features.js`), so they work the same on every platform with no account of our own.

## Adding a platform

1. Make `platforms/<name>/` with its build, install and native code (launcher, player bridge). Add its icon sizes as a new section in `icons/make-icons.swift`, so every platform keeps the same icon.
2. If it can run the Node helper, add `helper/platform/<name>.js` with the same exports as `mac.js` and list it in `helper/platform/index.js`. If it can't (Android, iPhone), it needs its own small helper with the same `/__imdb/...` endpoints, or the features that need the helper are switched off there.
3. Load the `web/` scripts into Stremio's page the platform's way (helper proxy, WebView script injection).
4. Code that only one platform needs in the page scripts is checked at runtime, so `web/` stays one shared copy. Each app sets `window.imdbmodHost` with its `platform` name and an `unsupported` list (for example the iPhone has no night mode or folder picker), and the scripts hide what isn't there.
5. Add the platform to `install.sh` and to the README's install section.

## Rules that apply everywhere

- The mod never helps find content: no bundled or recommended addons, no links to content sites. It only works with what the user already set up in Stremio.
- Everything it adds uses Stremio's own components and theme colours, read from the live page.
- The helper uses only Node's built-in modules, so it runs on the Node.js that comes with Stremio.
