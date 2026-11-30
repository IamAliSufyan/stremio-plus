# Project rules

## Content rules (wording, screenshots, video)

These apply to everything we publish or show: the README, release notes, the web page, text inside the app (buttons, toasts, panels), screenshots, GIFs and demo videos.

1. **Wording: never present the mod as a way to get free movies or shows.** Describe features as what they do in Stremio ("download a video", "sort sources by seeders"), never as getting content for free, saving pirated copies, or avoiding paying.
2. **Visuals: no torrent or source lists for well-known copyrighted titles.** When a screenshot, GIF or video shows a sources list, the player, or the Downloads panel, use public-domain titles (for example *Carmencita* (1894), *Night of the Living Dead* (1968), *Nosferatu* (1922)) or made-up test data. Discover, Board and Library posters are fine: they show Stremio's own catalog, not a source.
3. **Never add anything that finds content for people.** No bundled or recommended torrent addons, no links to torrent or piracy sites, no "best addons for free movies" text. The mod only works with what the user already set up in Stremio.

Keep the legal note in the README's Disclaimer section ("Download only content you have the right to download...") whenever the README is rewritten.

## Privacy rule: the repo is public

The GitHub repo is public, so nothing personal may be committed: not in code, comments, docs, commit messages, screenshots, logs or test data.

1. **No personal or device details:** no home network addresses (IPs, hostnames), TV or phone model and serial numbers, adb addresses or keys, Wi-Fi names, account emails, local usernames or home-folder paths, Stremio auth keys, or anything that identifies the owner's devices or accounts. Use placeholders in docs and examples (`<tv-ip>`, `http://<computer>:11470`).
2. **No secrets:** no API keys, tokens, passwords, signing keys or keystores, `local.properties`, `.env` files or adb keys. Keep them out with `.gitignore`.
3. **Screenshots and videos:** no notifications, account names, avatars with personal photos, or device names visible.
4. **Before every commit and push**, scan the staged diff (and new commit messages) for addresses, paths, emails and keys. If something slipped into history, tell the owner before rewriting history.

## Design rule: always use Stremio's own design system

Everything the mod adds inside Stremio (panels, popups, dialogs, rows, buttons, menus, badges) must look like Stremio's own UI. No colours, font sizes, spacing or components of our own.

1. **Reuse Stremio's real component first.** If Stremio already has the thing (a Board row, a poster tile, a modal, a dropdown, a toggle), use its own classes. Its CSS is loaded on every page but class names carry a build hash (`meta-item-container-Tj0Ib`), so read them from `document.styleSheets` at runtime (see `findStremioClasses` in web/features.js), never hard-code the hash.
2. **Otherwise copy the component's exact values** from the live app (measure with `getComputedStyle`), not from memory or a guess: font size and weight, heights, padding, radius, hover and selected states.
3. **Colours only from Stremio's live CSS variables** (`--foreground-color-primary`, `--accent-color`, `--modal-background-color`, `--surface-background-color`, `--outer-glow`, `--border-radius`, ...). The live app's names differ from Stremio's public GitHub source, so check the live page, and add the older source name only as a fallback.
4. **Check it next to the real thing** in the browser copy (Board, Discover, title page, player) before shipping.

## Code layout rule: shared code once, platform code in its folder

The mod is meant to run on several platforms (Mac now, Android TV next). See `docs/ARCHITECTURE.md`.

1. **Page scripts are shared** (`web/`): one copy for every platform. If something only works on one platform, check for it at runtime instead of copying the file.
2. **Helper code is shared** (`helper/server.js`); anything tied to one system (paths, Finder, Trash, folder picker, process lookups, sign-in storage) goes in `helper/platform/<name>.js` with the same exports for every platform.
3. **Build, install and native code** go in `platforms/<name>/`. The repo's `./install.sh` only picks the platform.
4. **Keep `docs/PLATFORMS.md` current.** When a feature is built, tested, changed or removed on any platform, update its row in the same commit. Mark ✅ only for what was actually tested on that platform.
