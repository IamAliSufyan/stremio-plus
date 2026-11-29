// Local helper: serves the official Stremio web UI (web.stremio.com) with the
// IMDb mod injected. Stremio is started with --webui-url pointing here.
// It also runs Stremio's own streaming server (Stremio is started with
// --server-url), so downloads keep going after Stremio is closed.
// Uses only Node's built-in modules so it runs on the Node.js bundled with
// Stremio (v16), with no separate Node install needed.
const http = require('http');
const https = require('https');
const fs = require('fs');
const path = require('path');
const net = require('net');
const os = require('os');
const { execFile, spawn } = require('child_process');

const PORT = Number(process.env.PORT) || 11480;
const UPSTREAM_HOST = 'web.stremio.com';
const MOD_JS = path.join(__dirname, 'mod.js');
const DOWNLOADS_JS = path.join(__dirname, 'downloads.js');
const FEATURES_JS = path.join(__dirname, 'features.js');
const WORKER_HOOK = fs.readFileSync(path.join(__dirname, 'worker-hook.js'), 'utf8');
const WATCH_STREMIO = process.argv.includes('--exit-with-stremio');

// Streaming server (Stremio's own server.js, run with Stremio's Node.js).
const STREAM_PORT = Number(process.env.STREMIO_PLUS_STREAM_PORT) || 11470;   // env only for tests
const SERVER_KEY = process.env.STREMIO_IMDB_SERVER_KEY || '';      // secret path prefix for its download manager
const STREMIO_BIN = process.env.STREMIO_IMDB_STREMIO_DIR || '';    // .../Stremio.app/Contents/MacOS
const LOG_DIR = path.join(os.homedir(), 'Library/Logs');
// The streaming server saves downloads in its own folder; we point that at the
// folder the user chooses (asked on their first download, no default).
const SERVER_DOWNLOADS = path.join(os.homedir(), 'Library/Application Support/stremio-server/downloads');
const CONFIG_FILE = path.join(os.homedir(), 'Library/Application Support/StremioPlus/config.json');

function readConfig() {
  try { return JSON.parse(fs.readFileSync(CONFIG_FILE, 'utf8')); } catch (e) { return {}; }
}
function writeConfig(config) {
  fs.mkdirSync(path.dirname(CONFIG_FILE), { recursive: true });
  fs.writeFileSync(CONFIG_FILE, JSON.stringify(config, null, 2));
}

function fetchUpstream(pathAndQuery, userAgent) {
  return new Promise((resolve, reject) => {
    const req = https.get(
      { host: UPSTREAM_HOST, path: pathAndQuery, headers: { 'user-agent': userAgent || 'Mozilla/5.0' } },
      resolve
    );
    req.on('error', reject);
    req.setTimeout(20000, () => req.destroy(new Error('timeout')));
  });
}

function readBody(stream) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    stream.on('data', (c) => chunks.push(c));
    stream.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    stream.on('error', reject);
  });
}

const server = http.createServer(async (req, res) => {
  try {
    const url = new URL(req.url, 'https://' + UPSTREAM_HOST);

    if (url.pathname === '/__imdb/mod.js') {
      console.log(new Date().toISOString(), 'mod.js loaded');
      res.writeHead(200, { 'content-type': 'application/javascript', 'cache-control': 'no-store' });
      return res.end(fs.readFileSync(MOD_JS) + '\n' + fs.readFileSync(DOWNLOADS_JS) + '\n' + fs.readFileSync(FEATURES_JS));
    }
    if (url.pathname === '/__imdb/carry-login') return handleCarryLogin(req, res);
    if (url.pathname.startsWith('/__imdb/downloads/')) return handleDownloads(req, res, url);
    if (url.pathname.startsWith('/__imdb/local/')) return handleLocal(req, res, url);
    if (url.pathname === '/__imdb/settings') return handleSettings(req, res, url);
    // No service worker: it would cache the UI and keep stale copies around.
    if (/service-worker\.js$|\/sw\.js$/.test(url.pathname)) {
      res.writeHead(404);
      return res.end();
    }

    const upstream = await fetchUpstream(url.pathname + url.search, req.headers['user-agent']);
    const headers = { 'content-type': upstream.headers['content-type'] || '' };

    if (url.pathname === '/' || url.pathname === '/index.html') {
      const html = (await readBody(upstream)).replace('<head>', '<head><script src="/__imdb/mod.js"></script>');
      res.writeHead(upstream.statusCode, { ...headers, 'cache-control': 'no-store' });
      return res.end(html);
    }
    if (/\/scripts\/worker\.js$/.test(url.pathname)) {
      const js = await readBody(upstream);
      res.writeHead(upstream.statusCode, headers);
      return res.end(WORKER_HOOK + '\n' + js);
    }

    if (upstream.headers['cache-control']) headers['cache-control'] = upstream.headers['cache-control'];
    if (upstream.headers.location) headers.location = upstream.headers.location;
    res.writeHead(upstream.statusCode, headers);
    upstream.pipe(res);
  } catch (err) {
    console.error(req.url, err.message);
    res.writeHead(502, { 'content-type': 'text/plain' });
    res.end('Stremio Plus helper: could not reach web.stremio.com');
  }
});

// ---- Sign-in carried over from plain Stremio ---------------------------------
// Stremio keeps the account, addons and Library in its page's local storage, kept
// separately for each address. Plain Stremio's page runs at 127.0.0.1:11470, the mod's at
// 127.0.0.1:PORT, so the mod would start signed out. On its first open the page asks for
// plain Stremio's copy (read-only, straight from WebKit's files) and starts with it.

const WEBKIT_STORE = process.env.STREMIO_PLUS_WEBKIT_STORE ||   // env only for tests
  path.join(os.homedir(), 'Library/WebKit/com.westbridge.stremio5-mac/WebsiteData/Default');

// WebKit's "origin" file: protocol, host and optional port, each string as
// [u32 length][u8 latin1 flag][bytes], the port as [u8 has-port][u16 little-endian].
function readOrigin(file) {
  const b = fs.readFileSync(file);
  let at = 0;
  function str() {
    const len = b.readUInt32LE(at); const latin1 = b[at + 4] === 1; at += 5;
    const bytes = b.subarray(at, at + (latin1 ? len : len * 2)); at += bytes.length;
    return latin1 ? bytes.toString('latin1') : bytes.toString('utf16le');
  }
  const protocol = str(); const host = str();
  const port = b[at] === 1 ? b.readUInt16LE(at + 1) : 0;
  return { protocol, host, port };
}

function readLocalStorage(db) {
  return new Promise((resolve) => {
    execFile('/usr/bin/sqlite3', ['-readonly', '-noheader', '-separator', '\t', 'file:' + db + '?mode=ro',
      'select hex(key), hex(value) from ItemTable'], { maxBuffer: 256 * 1024 * 1024 }, (err, out) => {
      if (err) return resolve(null);
      const items = {};
      out.split('\n').forEach((line) => {
        const [k, v] = line.split('\t');
        if (!k || v === undefined) return;
        items[Buffer.from(k, 'hex').toString('utf8')] = Buffer.from(v, 'hex').toString('utf16le');   // values are UTF-16
      });
      resolve(items);
    });
  });
}

function signedIn(items) {
  try {
    let p = JSON.parse(items.profile);
    if (typeof p === 'string') p = JSON.parse(p);
    return !!(p && p.auth && p.auth.key);
  } catch (e) { return false; }
}

// Plain Stremio's signed-in copy: 127.0.0.1:11470 first, then localhost:11470, then any other.
async function plainStremioStorage() {
  let dirs = [];
  try { dirs = fs.readdirSync(WEBKIT_STORE); } catch (e) { return null; }
  const found = [];
  for (const d of dirs) {
    const base = path.join(WEBKIT_STORE, d, d);
    let origin;
    try { origin = readOrigin(path.join(base, 'origin')); } catch (e) { continue; }
    if (origin.port === PORT) continue;                       // the mod's own copy
    const db = path.join(base, 'LocalStorage/localstorage.sqlite3');
    if (!fs.existsSync(db)) continue;
    const rank = origin.host === '127.0.0.1' && origin.port === 11470 ? 0 : origin.port === 11470 ? 1 : 2;
    found.push({ rank, db });
  }
  found.sort((a, b) => a.rank - b.rank);
  for (const f of found) {
    const items = await readLocalStorage(f.db);
    if (items && signedIn(items)) {
      Object.keys(items).forEach((k) => { if (k.startsWith('imdbmod.')) delete items[k]; });
      return items;
    }
  }
  return null;
}

async function handleCarryLogin(req, res) {
  // Only the mod's own page: the custom header can't be sent by other sites without CORS,
  // and the Host check stops a site that points its own name at 127.0.0.1.
  const host = req.headers.host || '';
  if (req.headers['x-imdbmod'] !== '1' || (host !== '127.0.0.1:' + PORT && host !== 'localhost:' + PORT)) {
    return sendJson(res, 403, { error: 'forbidden' });
  }
  const items = await plainStremioStorage();
  console.log(new Date().toISOString(), 'carry-login:', items ? 'found a signed-in copy' : 'none');
  sendJson(res, 200, { items: items || null });
}

// ---- Downloads -------------------------------------------------------------

// What the player is doing and the download titles, sent by the page every
// second; read by the menu bar icon.
let playerState = { state: 'none', title: '', at: 0 };
let downloadTitles = {};

function sendJson(res, status, body) {
  res.writeHead(status, { 'content-type': 'application/json', 'cache-control': 'no-store' });
  res.end(JSON.stringify(body));
}

// Calls the streaming server's built-in download manager.
function downloader(op, query) {
  return new Promise((resolve, reject) => {
    const qs = new URLSearchParams(query || {}).toString();
    const req = http.get({ host: '127.0.0.1', port: STREAM_PORT,
      path: `/${encodeURIComponent(SERVER_KEY)}/downloader/${op}${qs ? '?' + qs : ''}` }, (r) => {
      readBody(r).then((text) => {
        let body;
        try { body = JSON.parse(text); } catch (e) { return reject(new Error('streaming server not ready')); }
        if (r.statusCode !== 200) return reject(new Error((body.error && body.error.message) || 'download error'));
        resolve(body);
      }, reject);
    });
    req.on('error', () => reject(new Error('streaming server not ready')));
    req.setTimeout(10000, () => req.destroy(new Error('streaming server timeout')));
  });
}

function downloadsDir() {
  try { return fs.realpathSync(SERVER_DOWNLOADS); } catch (e) { return SERVER_DOWNLOADS; }
}

function folderChosen() { return !!readConfig().downloadsDir; }

// Finds a download's file: in the current folder, or a folder used before.
async function filePathFor(id) {
  const item = await downloader('get', { id });
  if (!item.fileName) throw new Error('file not created yet');
  const name = path.basename(item.fileName);
  const dirs = [downloadsDir()].concat(readConfig().previousDirs || []);
  const found = dirs.map((d) => path.join(d, name)).find((f) => fs.existsSync(f));
  if (!found) throw new Error('The file was moved or deleted.');
  return fs.realpathSync(found);
}

// Whether a download's file is still in the downloads folder (or an earlier one).
async function downloadFileExists(item) {
  if (!item.fileName) return false;
  const name = path.basename(item.fileName);
  return [downloadsDir()].concat(readConfig().previousDirs || []).some((d) => fs.existsSync(path.join(d, name)));
}

// Native folder picker (runs on this Mac, shown in front of Stremio).
function chooseFolder(current, prompt) {
  return new Promise((resolve, reject) => {
    const script = [
      'on run argv',
      '  tell me to activate',
      '  set startDir to POSIX file (item 1 of argv)',
      '  POSIX path of (choose folder with prompt (item 2 of argv) default location startDir)',
      'end run',
    ].join('\n');
    const start = current && fs.existsSync(current) ? current : os.homedir();
    prompt = prompt || (folderChosen() ? 'Choose a new folder for Stremio downloads' : 'Choose where Stremio saves your downloads');
    execFile('/usr/bin/osascript', ['-e', script, start, prompt], { timeout: 10 * 60 * 1000 }, (err, out) => {
      if (err) return /-128|cancel/i.test(String(err.message)) ? resolve('') : reject(new Error('Couldn\'t open the folder picker.'));
      resolve(String(out).trim().replace(/\/$/, ''));
    });
  });
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// Moves a file, also across disks.
async function moveFile(from, to) {
  try { await fs.promises.rename(from, to); } catch (err) {
    if (err.code !== 'EXDEV') throw err;
    await fs.promises.copyFile(from, to);
    await fs.promises.unlink(from);
  }
}

// Points the streaming server's downloads folder at `dir`. New downloads go
// there. Unfinished downloads stay in the folder they started in and finish
// there: the server only knows one folder, so each gets a hidden link in the
// new folder that points back at its file (removed once it finishes).
async function setDownloadsFolder(dir) {
  // Check this Mac lets us write there (macOS can block folders like Downloads).
  const probe = path.join(dir, '.stremio-imdb-write-test');
  try { fs.mkdirSync(dir, { recursive: true }); fs.writeFileSync(probe, ''); fs.unlinkSync(probe); } catch (e) {
    throw new Error('macOS didn\'t allow saving in that folder. Choose another folder, or allow access in System Settings → Privacy & Security → Files and Folders.');
  }
  const st = fs.lstatSync(SERVER_DOWNLOADS, { throwIfNoEntry: false });
  const old = downloadsDir();
  const config = readConfig();
  const same = st && st.isSymbolicLink() && old === fs.realpathSync(dir);
  let unfinishedCount = 0;
  if (!same) {
    const items = await downloader('getAll').catch(() => []);
    const unfinished = items.filter((d) => (d.status === 'running' || d.status === 'paused') && d.fileName);
    if (st && !st.isSymbolicLink()) {
      // Stremio's own hidden folder (used before a folder was chosen): it gets replaced
      // by the link, so its files have to move to the chosen folder.
      for (const name of fs.readdirSync(SERVER_DOWNLOADS).filter((f) => f !== '.DS_Store')) {
        const to = path.join(dir, name);
        if (fs.existsSync(to)) throw new Error(`"${name}" already exists in that folder.`);
      }
      const running = unfinished.filter((d) => d.status === 'running');
      for (const d of running) await downloader('pause', { id: d.id }).catch(() => {});
      if (running.length) await sleep(800);                     // let the files close
      try {
        for (const name of fs.readdirSync(SERVER_DOWNLOADS).filter((f) => f !== '.DS_Store')) {
          await moveFile(path.join(SERVER_DOWNLOADS, name), path.join(dir, name));
        }
        fs.rmSync(SERVER_DOWNLOADS, { recursive: true });
        fs.symlinkSync(dir, SERVER_DOWNLOADS);
      } finally {
        for (const d of running) await downloader('resume', { id: d.id }).catch(() => {});
      }
    } else {
      const links = [];
      for (const d of unfinished) {
        const name = path.basename(d.fileName);
        const from = path.join(old, name);
        if (!fs.existsSync(from)) continue;
        const target = fs.realpathSync(from);
        const to = path.join(dir, name);
        if (fs.existsSync(to) || fs.lstatSync(to, { throwIfNoEntry: false })) {
          if (fs.realpathSync(to) === target) continue;
          throw new Error(`"${name}" already exists in that folder. Choose another folder or rename that file.`);
        }
        links.push([target, to]);
      }
      for (const [target, to] of links) {
        fs.symlinkSync(target, to);
        execFile('/usr/bin/chflags', ['-h', 'hidden', to], () => {});   // keep it out of sight in Finder
      }
      unfinishedCount = links.length;
      // A running download keeps writing to its open file; after a pause or a
      // restart the server reopens it through the link.
      if (st) fs.unlinkSync(SERVER_DOWNLOADS);
      fs.mkdirSync(path.dirname(SERVER_DOWNLOADS), { recursive: true });
      fs.symlinkSync(dir, SERVER_DOWNLOADS);
      // Remember the old folder so finished files there can still be played and shown.
      if (st) config.previousDirs = [old].concat(config.previousDirs || []);
    }
  }
  config.downloadsDir = dir;
  config.previousDirs = (config.previousDirs || []).filter((d, i, a) => d !== dir && a.indexOf(d) === i).slice(0, 10);
  writeConfig(config);
  return unfinishedCount;
}

// Removes the hidden links left for downloads that have finished or are gone.
function cleanFolderLinks(items) {
  const current = downloadsDir();
  const previous = readConfig().previousDirs || [];
  const active = new Set(items.filter((d) => d.status !== 'finished' && d.fileName).map((d) => path.basename(d.fileName)));
  for (const dir of [current].concat(previous)) {
    let names = [];
    try { names = fs.readdirSync(dir); } catch (e) { continue; }
    for (const name of names) {
      const file = path.join(dir, name);
      const st = fs.lstatSync(file, { throwIfNoEntry: false });
      // Links in the current folder stay while their download is unfinished;
      // links in a folder we left are never needed again.
      if (!st || !st.isSymbolicLink() || (dir === current && active.has(name))) continue;
      let target = '';
      try { target = fs.readlinkSync(file); } catch (e) { continue; }
      // Only our own links: ones pointing at a file in a folder used before.
      if (previous.some((d) => target.startsWith(d + path.sep))) {
        try { fs.unlinkSync(file); } catch (e) {}
      }
    }
  }
}

// ---- Season queue ------------------------------------------------------------
// "Download season" sends every episode here. They download one at a time, in
// order, even after Stremio is closed. Kept in config.json so a restart resumes it.
//   config.queue = [{ id, name, poster, paused, episodes: [{ url, title, state, downloadId }] }]
//   state: 'queued' | 'started' | 'skipped'

function readQueue() { return readConfig().queue || []; }
function writeQueue(queue) {
  const config = readConfig();
  config.queue = queue.filter((g) => g.episodes.some((e) => e.state === 'queued' || e.state === 'started'));
  writeConfig(config);
}

// Titles of downloads the queue started (the page doesn't know their ids).
function queueTitles() {
  const titles = {};
  for (const g of readQueue()) for (const e of g.episodes) if (e.downloadId) titles[e.downloadId] = { title: e.title, poster: g.poster };
  return titles;
}

let queueBusy = false;
async function runQueue() {
  if (queueBusy || !SERVER_KEY) return;
  queueBusy = true;
  try {
    const queue = readQueue();
    if (!queue.length || !folderChosen()) return;
    const items = await downloader('getAll');
    const byId = new Map(items.map((d) => [d.id, d]));
    let changed = false;
    // An episode the queue started is done once it finished, failed or was cancelled.
    let active = false;
    for (const g of queue) {
      for (const e of g.episodes) {
        if (e.state !== 'started') continue;
        const d = byId.get(e.downloadId);
        if (d && (d.status === 'running' || d.status === 'paused')) active = true;
        else { e.state = 'done'; changed = true; }
      }
    }
    if (!active) {
      const g = queue.find((x) => !x.paused && x.episodes.some((e) => e.state === 'queued'));
      const e = g && g.episodes.find((x) => x.state === 'queued');
      if (e) {
        const existing = items.find((d) => d.url === e.url && d.status !== 'error');
        try {
          const d = existing || await downloader('add', { url: e.url });
          e.state = 'started'; e.downloadId = d.id;
          console.log(new Date().toISOString(), 'season queue started', e.title);
        } catch (err) {
          e.state = 'skipped'; e.error = err.message;
          console.error('season queue:', e.title, err.message);
        }
        changed = true;
      }
    }
    if (changed) writeQueue(queue);
  } catch (err) {
    // Streaming server not ready yet: try again on the next round.
  } finally {
    queueBusy = false;
  }
}

function queueSummary() {
  return readQueue().map((g) => ({
    id: g.id, name: g.name, poster: g.poster, paused: !!g.paused,
    total: g.episodes.length,
    done: g.episodes.filter((e) => e.state === 'done').length,
    queued: g.episodes.map((e, i) => ({ i, title: e.title, state: e.state })).filter((e) => e.state === 'queued'),
  }));
}

async function handleDownloads(req, res, url) {
  // Only the Stremio page may use this (a custom header can't be sent cross-site without CORS approval).
  if (req.headers['x-imdbmod'] !== '1') return sendJson(res, 403, { error: 'forbidden' });
  if (!SERVER_KEY) return sendJson(res, 503, { error: 'Downloads need Stremio to be opened with Stremio Plus.' });
  const op = url.pathname.slice('/__imdb/downloads/'.length);
  const id = url.searchParams.get('id') || '';
  try {
    if (op === 'list') {
      const chosen = folderChosen();
      const items = await downloader('getAll');
      if (chosen) cleanFolderLinks(items);
      // Finished downloads whose file was deleted or moved outside Stremio.
      for (const d of items) if (d.status === 'finished') d.missing = !(await downloadFileExists(d));
      return sendJson(res, 200, { chosen, dir: chosen ? downloadsDir() : '', items, queue: queueSummary(), started: queueTitles() });
    }
    if (op === 'status') {
      const items = await downloader('getAll').catch(() => []);
      const fresh = Date.now() - playerState.at < 4000;          // Stremio closed: no player
      const started = queueTitles();
      const queued = readQueue().reduce((n, g) => n + (g.paused ? 0 : g.episodes.filter((e) => e.state === 'queued').length), 0);
      return sendJson(res, 200, {
        player: fresh ? { state: playerState.state, title: playerState.title } : { state: 'none', title: '' },
        downloads: items.map((d) => ({
          title: downloadTitles[d.id] || (started[d.id] && started[d.id].title) || d.fileName || d.name || 'Video', status: d.status, progress: Number(d.progress) || 0,
          downloaded: Number(d.downloaded) || 0, total: Number(d.total) || 0, speed: Number(d.speed) || 0,
        })),
        queued,
      });
    }
    if (req.method !== 'POST') return sendJson(res, 405, { error: 'POST required' });
    if (op === 'player') {
      const body = JSON.parse(await readBody(req) || '{}');
      const state = ['playing', 'paused', 'buffering'].includes(body.state) ? body.state : 'none';
      playerState = { state, title: String(body.title || '').slice(0, 200), at: Date.now() };
      if (body.titles && typeof body.titles === 'object') downloadTitles = body.titles;
      return sendJson(res, 200, { success: true });
    }
    if (op === 'add') {
      const target = url.searchParams.get('url') || '';
      if (!/^https?:\/\//.test(target)) return sendJson(res, 400, { error: 'This stream can\'t be downloaded.' });
      if (!folderChosen()) return sendJson(res, 409, { error: 'Choose a folder for your downloads first.', needsFolder: true });
      return sendJson(res, 200, await downloader('add', { url: target }));
    }
    if (op === 'remove') {
      // Cancelling an unfinished download whose file is in an older folder: the server
      // only deletes the link, so delete the partial file it points at too.
      const item = await downloader('get', { id }).catch(() => null);
      let partial = '';
      if (item && item.status !== 'finished' && item.fileName) {
        const link = path.join(downloadsDir(), path.basename(item.fileName));
        const st = fs.lstatSync(link, { throwIfNoEntry: false });
        if (st && st.isSymbolicLink()) { try { partial = fs.realpathSync(link); } catch (e) {} }
      }
      const result = await downloader('remove', { id });
      if (partial) { await sleep(300); try { fs.unlinkSync(partial); } catch (e) {} }
      return sendJson(res, 200, result);
    }
    if (op === 'pause' || op === 'resume') return sendJson(res, 200, await downloader(op, { id }));
    if (op === 'season') {
      if (!folderChosen()) return sendJson(res, 409, { error: 'Choose a folder for your downloads first.', needsFolder: true });
      const body = JSON.parse(await readBody(req) || '{}');
      const episodes = (Array.isArray(body.episodes) ? body.episodes : [])
        .filter((e) => e && /^https?:\/\//.test(e.url))
        .map((e) => ({ url: String(e.url), title: String(e.title || 'Episode').slice(0, 200), state: 'queued' }));
      if (!episodes.length) return sendJson(res, 400, { error: 'No episodes to download.' });
      const queue = readQueue();
      queue.push({ id: Date.now().toString(36), name: String(body.name || 'Season').slice(0, 200),
        poster: /^https?:\/\//.test(body.poster || '') ? String(body.poster) : '', paused: false, episodes });
      writeQueue(queue);
      await runQueue();
      return sendJson(res, 200, { queued: episodes.length });
    }
    if (op === 'queue-pause' || op === 'queue-resume' || op === 'queue-cancel' || op === 'queue-remove') {
      const queue = readQueue();
      const g = queue.find((x) => x.id === url.searchParams.get('group'));
      if (!g) return sendJson(res, 404, { error: 'That season is no longer queued.' });
      if (op === 'queue-pause') g.paused = true;
      if (op === 'queue-resume') g.paused = false;
      // Cancel: drop the episodes still waiting; the one downloading now keeps its own row.
      if (op === 'queue-cancel') g.episodes.forEach((e) => { if (e.state === 'queued') e.state = 'skipped'; });
      if (op === 'queue-remove') { const e = g.episodes[Number(url.searchParams.get('index'))]; if (e && e.state === 'queued') e.state = 'skipped'; }
      writeQueue(queue);
      await runQueue();
      return sendJson(res, 200, { success: true });
    }
    if (op === 'reveal' || op === 'open') {
      const file = await filePathFor(id);
      execFile('/usr/bin/open', op === 'reveal' ? ['-R', file] : [file]);
      return sendJson(res, 200, { success: true });
    }
    if (op === 'folder') {
      if (!folderChosen()) return sendJson(res, 409, { error: 'Choose a folder for your downloads first.', needsFolder: true });
      execFile('/usr/bin/open', [downloadsDir()]);
      return sendJson(res, 200, { success: true });
    }
    if (op === 'change-folder') {
      const dir = await chooseFolder(folderChosen() ? downloadsDir() : path.join(os.homedir(), 'Movies'));
      if (!dir) return sendJson(res, 200, { cancelled: true });
      const unfinished = await setDownloadsFolder(dir);
      return sendJson(res, 200, { dir: downloadsDir(), unfinished });
    }
    sendJson(res, 404, { error: 'unknown action' });
  } catch (err) {
    sendJson(res, 502, { error: err.message });
  }
}

// ---- Settings → Stremio Plus ---------------------------------------------------
// What the page's settings section needs from this Mac: the app version, the downloads
// folder, and the menu bar icon switch (the icon is a separate program the helper starts).

function appVersion() {
  try {
    const plist = fs.readFileSync(path.join(__dirname, '../../Info.plist'), 'utf8');
    return (/<key>CFBundleShortVersionString<\/key>\s*<string>([^<]+)</.exec(plist) || [])[1] || '';
  } catch (e) {
    // Run from the source folder (not the app): the version build.sh gives the app.
    try { return (/^VERSION="([^"]+)"/m.exec(fs.readFileSync(path.join(__dirname, 'build.sh'), 'utf8')) || [])[1] || ''; } catch (err) { return ''; }
  }
}

async function handleSettings(req, res, url) {
  const host = req.headers.host || '';
  if (req.headers['x-imdbmod'] !== '1' || (host !== '127.0.0.1:' + PORT && host !== 'localhost:' + PORT)) {
    return sendJson(res, 403, { error: 'forbidden' });
  }
  if (req.method === 'POST') {
    const body = JSON.parse(await readBody(req) || '{}');
    if (typeof body.menuBarIcon === 'boolean') {
      const config = readConfig();
      config.menuBarIcon = body.menuBarIcon;
      writeConfig(config);
      if (!body.menuBarIcon && statusIcon) statusIcon.kill();
      if (body.menuBarIcon && SERVER_KEY) startStatusIcon();
    }
  }
  const config = readConfig();
  sendJson(res, 200, {
    version: appVersion(),
    downloadsDir: folderChosen() ? downloadsDir() : '',
    menuBarIcon: config.menuBarIcon !== false,
  });
}

// ---- Local files -------------------------------------------------------------
// Videos in the downloads folder and in folders the user adds, shown in the Library and
// played in Stremio's own player: the page gives the player a link to this helper, which
// sends the file (with seeking). The links carry a random key kept in the config, so other
// websites can't read the user's files through the helper.

const VIDEO_TYPES = { mp4: 'video/mp4', m4v: 'video/mp4', mkv: 'video/x-matroska', webm: 'video/webm',
  mov: 'video/quicktime', avi: 'video/x-msvideo', wmv: 'video/x-ms-wmv', flv: 'video/x-flv',
  ts: 'video/mp2t', m2ts: 'video/mp2t', mpg: 'video/mpeg', mpeg: 'video/mpeg', ogv: 'video/ogg', '3gp': 'video/3gpp' };
const MAX_LOCAL_FILES = 5000;
let localFiles = new Map();                       // id -> full path, from the last scan

function localKey() {
  const config = readConfig();
  if (!config.localKey) { config.localKey = require('crypto').randomBytes(16).toString('hex'); writeConfig(config); }
  return config.localKey;
}
function localId(file) { return require('crypto').createHash('sha1').update(file).digest('hex').slice(0, 16); }

// The folders shown: the downloads folder (once chosen), then the ones the user added.
function localFolders() {
  const out = [];
  if (folderChosen()) out.push({ path: downloadsDir(), downloads: true });
  (readConfig().localFolders || []).forEach((p) => { if (!out.some((f) => f.path === p)) out.push({ path: p, downloads: false }); });
  return out.map((f) => ({ ...f, name: path.basename(f.path) || f.path, missing: !fs.existsSync(f.path) }));
}

// Video files in a folder and its subfolders (4 levels), hidden files skipped.
function scanFolder(dir, depth, found) {
  let entries;
  try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch (e) { return; }
  for (const e of entries) {
    if (found.length >= MAX_LOCAL_FILES) return;
    if (e.name.startsWith('.')) continue;
    const full = path.join(dir, e.name);
    let st;
    try { st = fs.statSync(full); } catch (err) { continue; }   // follows links (the downloads folder is one)
    if (st.isDirectory()) { if (depth < 4) scanFolder(full, depth + 1, found); continue; }
    const ext = path.extname(e.name).slice(1).toLowerCase();
    if (VIDEO_TYPES[ext] && st.size > 0) found.push({ path: full, size: st.size, mtime: st.mtimeMs });
  }
}

async function scanLocal() {
  // Downloads that haven't finished yet aren't ready to watch.
  const unfinished = new Set();
  if (SERVER_KEY) {
    const items = await downloader('getAll').catch(() => []);
    items.filter((d) => d.status !== 'finished' && d.fileName).forEach((d) => unfinished.add(path.basename(d.fileName)));
  }
  const folders = localFolders();
  const files = [];
  const map = new Map();
  for (const folder of folders) {
    if (folder.missing) continue;
    const found = [];
    scanFolder(folder.path, 0, found);
    for (const f of found) {
      if (folder.downloads && unfinished.has(path.basename(f.path))) continue;
      const id = localId(f.path);
      if (map.has(id)) continue;                               // same file reached from two folders
      map.set(id, f.path);
      files.push({ id, name: path.basename(f.path), folder: folder.path,
        sub: path.relative(folder.path, path.dirname(f.path)), size: f.size, mtime: f.mtime });
    }
  }
  localFiles = map;
  return { folders, files };
}

function sendLocalFile(req, res, file) {
  const st = fs.statSync(file);
  const type = VIDEO_TYPES[path.extname(file).slice(1).toLowerCase()] || 'application/octet-stream';
  const range = /^bytes=(\d*)-(\d*)$/.exec(req.headers.range || '');
  let start = 0;
  let end = st.size - 1;
  if (range && (range[1] || range[2])) {
    if (range[1]) { start = Number(range[1]); if (range[2]) end = Math.min(Number(range[2]), end); }
    else start = Math.max(0, st.size - Number(range[2]));     // the last N bytes
    if (start > end) { res.writeHead(416, { 'content-range': `bytes */${st.size}` }); return res.end(); }
  }
  const headers = { 'content-type': type, 'accept-ranges': 'bytes', 'content-length': end - start + 1, 'cache-control': 'no-store' };
  if (range && (range[1] || range[2])) headers['content-range'] = `bytes ${start}-${end}/${st.size}`;
  res.writeHead(range && (range[1] || range[2]) ? 206 : 200, headers);
  if (req.method === 'HEAD') return res.end();
  fs.createReadStream(file, { start, end }).pipe(res);
}

async function handleLocal(req, res, url) {
  const op = url.pathname.slice('/__imdb/local/'.length);
  // The player's link: /__imdb/local/file/<key>/<id>/<file name>
  const m = /^file\/([0-9a-f]+)\/([0-9a-f]+)(\/|$)/.exec(op);
  if (m) {
    if (m[1] !== localKey()) { res.writeHead(403); return res.end(); }
    if (!localFiles.has(m[2])) await scanLocal();
    const file = localFiles.get(m[2]);
    if (!file || !fs.existsSync(file)) { res.writeHead(404); return res.end(); }
    return sendLocalFile(req, res, file);
  }
  // Everything else only for the mod's own page (as for the sign-in).
  const host = req.headers.host || '';
  if (req.headers['x-imdbmod'] !== '1' || (host !== '127.0.0.1:' + PORT && host !== 'localhost:' + PORT)) {
    return sendJson(res, 403, { error: 'forbidden' });
  }
  try {
    const key = localKey();
    const link = (id, name) => `http://127.0.0.1:${PORT}/__imdb/local/file/${key}/${id}/${encodeURIComponent(name)}`;
    if (op === 'list') {
      const { folders, files } = await scanLocal();
      files.forEach((f) => { f.url = link(f.id, f.name); });
      return sendJson(res, 200, { folders, files });
    }
    // A finished download, for the Downloads panel's Play button.
    if (op === 'for-download') {
      if (!SERVER_KEY) return sendJson(res, 503, { error: 'Downloads need Stremio to be opened with Stremio Plus.' });
      const file = await filePathFor(url.searchParams.get('id') || '');
      const id = localId(file);
      localFiles.set(id, file);
      return sendJson(res, 200, { id, name: path.basename(file), url: link(id, path.basename(file)) });
    }
    if (req.method !== 'POST') return sendJson(res, 405, { error: 'POST required' });
    if (op === 'add-folder') {
      const dir = await chooseFolder(path.join(os.homedir(), 'Movies'), 'Choose a folder with videos to show in your Library');
      if (!dir) return sendJson(res, 200, { cancelled: true });
      const config = readConfig();
      config.localFolders = (config.localFolders || []).filter((p) => p !== dir).concat(dir);
      writeConfig(config);
      return sendJson(res, 200, { success: true });
    }
    if (op === 'remove-folder') {
      const dir = url.searchParams.get('path') || '';
      const config = readConfig();
      config.localFolders = (config.localFolders || []).filter((p) => p !== dir);
      writeConfig(config);
      return sendJson(res, 200, { success: true });
    }
    if (op === 'reveal') {
      const file = localFiles.get(url.searchParams.get('id') || '');
      if (!file) return sendJson(res, 404, { error: 'The file was moved or deleted.' });
      execFile('/usr/bin/open', ['-R', file]);
      return sendJson(res, 200, { success: true });
    }
    // Delete a video from the Library's Local files: it goes to the Trash, so it can be put back.
    if (op === 'delete') {
      const id = url.searchParams.get('id') || '';
      if (!localFiles.has(id)) await scanLocal();
      const file = localFiles.get(id);
      if (!file || !fs.existsSync(file)) return sendJson(res, 404, { error: 'This video was already moved or deleted.' });
      await new Promise((resolve, reject) => execFile('/usr/bin/trash', [file], (err) => (err ? reject(new Error("Couldn't move it to the Trash.")) : resolve())));
      localFiles.delete(id);
      // A finished download: take it off the Downloads list too.
      if (SERVER_KEY) {
        const items = await downloader('getAll').catch(() => []);
        for (const d of items) {
          if (d.fileName && path.basename(d.fileName) === path.basename(file) && !(await downloadFileExists(d))) {
            await downloader('remove', { id: d.id }).catch(() => {});
          }
        }
      }
      return sendJson(res, 200, { success: true });
    }
    sendJson(res, 404, { error: 'unknown action' });
  } catch (err) {
    sendJson(res, 500, { error: err.message });
  }
}

// Keep the streaming server's downloads folder pointed at the folder the user
// chose. Nothing is set up until they choose one (on their first download).
function setUpDownloadsFolder() {
  try {
    const dir = readConfig().downloadsDir;
    if (!dir) return;
    fs.mkdirSync(dir, { recursive: true });
    const st = fs.lstatSync(SERVER_DOWNLOADS, { throwIfNoEntry: false });
    if (st && st.isSymbolicLink()) return;
    if (st && st.isDirectory()) {
      if (fs.readdirSync(SERVER_DOWNLOADS).some((f) => f !== '.DS_Store')) return;   // has files: leave it
      fs.rmSync(SERVER_DOWNLOADS, { recursive: true });
    }
    fs.mkdirSync(path.dirname(SERVER_DOWNLOADS), { recursive: true });
    fs.symlinkSync(dir, SERVER_DOWNLOADS);
  } catch (err) {
    console.error('downloads folder:', err.message);
  }
}

function isListening(port) {
  return new Promise((resolve) => {
    const socket = net.connect(port, '127.0.0.1');
    socket.once('connect', () => { socket.destroy(); resolve(true); });
    socket.once('error', () => resolve(false));
  });
}

// The process listening on the streaming port, if it's a Stremio streaming
// server left over from an earlier helper (its parent is gone, so it isn't Stremio's own).
function orphanServerPid() {
  return new Promise((resolve) => {
    execFile('/usr/sbin/lsof', ['-t', `-iTCP:${STREAM_PORT}`, '-sTCP:LISTEN'], (err, out) => {
      const pid = Number(String(out).trim().split('\n')[0]);
      if (!pid) return resolve(0);
      execFile('/bin/ps', ['-o', 'ppid=,command=', '-p', String(pid)], (e, info) => {
        resolve(/^\s*1\s.*Stremio\.app\/Contents\/MacOS\/server\.js/.test(String(info)) ? pid : 0);
      });
    });
  });
}

// Keep the streaming server running (started here, so it outlives Stremio).
let streamServer = null;
let stopping = false;
async function superviseStreamServer() {
  if (stopping || streamServer || !SERVER_KEY || !STREMIO_BIN) return;
  if (await isListening(STREAM_PORT)) {
    // A leftover server with a different key: replace it so downloads work.
    const works = await downloader('getAll').then(() => true, () => false);
    const orphan = works ? 0 : await orphanServerPid();
    if (orphan) process.kill(orphan, 'SIGTERM');
    return;
  }
  const log = fs.openSync(path.join(LOG_DIR, 'StremioPlus-server.log'), 'a');
  streamServer = spawn(path.join(STREMIO_BIN, 'node'), [path.join(STREMIO_BIN, 'server.js')], {
    cwd: '/', stdio: ['ignore', log, log],
    env: { ...process.env, NO_CORS: '1', SERVER_IPC_KEY: SERVER_KEY, STREMIO_IMDB_SERVER_KEY: '' },
  });
  fs.closeSync(log);
  console.log(new Date().toISOString(), 'streaming server started, pid', streamServer.pid);
  streamServer.on('exit', (code) => {
    console.log(new Date().toISOString(), 'streaming server exited', code);
    streamServer = null;
  });
}
// Menu bar icon (built from scripts/status-icon.swift); quits when the helper goes away.
const STATUS_ICON = path.join(__dirname, 'status-icon');
let statusIcon = null;
function startStatusIcon() {
  if (statusIcon || !fs.existsSync(STATUS_ICON) || readConfig().menuBarIcon === false) return;   // switched off in Settings
  statusIcon = spawn(STATUS_ICON, [], { stdio: 'ignore', env: { ...process.env, PORT: String(PORT) } });
  statusIcon.on('exit', () => { statusIcon = null; });
}
process.on('exit', () => { if (statusIcon) statusIcon.kill(); });
for (const sig of ['SIGTERM', 'SIGINT']) process.on(sig, () => process.exit(0));

if (SERVER_KEY && STREMIO_BIN) {
  startStatusIcon();
  setUpDownloadsFolder();
  superviseStreamServer();
  setInterval(superviseStreamServer, 3000);
  setInterval(runQueue, 3000);
}

// Stops the streaming server we run (or one left over from an earlier helper).
function stopStreamServer() {
  stopping = true;
  return new Promise((resolve) => {
    if (streamServer) { streamServer.once('exit', resolve); streamServer.kill('SIGTERM'); setTimeout(resolve, 5000); return; }
    orphanServerPid().then((pid) => { if (pid) process.kill(pid, 'SIGTERM'); resolve(); });
  });
}

function activeDownloads() {
  if (!SERVER_KEY) return Promise.resolve(false);
  const waiting = readQueue().some((g) => !g.paused && g.episodes.some((e) => e.state === 'queued'));
  if (waiting) return Promise.resolve(true);                       // a season is still queued
  return downloader('getAll').then((items) => items.some((d) => d.status === 'running'), () => false);
}

server.listen(PORT, '127.0.0.1', () => console.log(`Stremio Plus helper on http://127.0.0.1:${PORT}/`));

// Quit once Stremio has been closed and no download is running
// (checked every 10s, after a 60s grace period).
if (WATCH_STREMIO) {
  setTimeout(() => {
    setInterval(() => {
      execFile('/usr/bin/pgrep', ['-x', 'Stremio'], async (err) => {
        if (!err || await activeDownloads()) return;
        await stopStreamServer();
        process.exit(0);
      });
    }, 10000);
  }, 60000);
}
