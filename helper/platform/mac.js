// macOS parts of the helper: where files live, Finder and the Trash, the folder picker,
// the sign-in copy in plain Stremio's WebKit storage, and finding Stremio's processes.
// Another platform gets its own file with the same exports (see index.js).
const fs = require('fs');
const os = require('os');
const path = require('path');
const { execFile } = require('child_process');

const home = os.homedir();

const paths = {
  logDir: path.join(home, 'Library/Logs'),
  configFile: path.join(home, 'Library/Application Support/StremioPlus/config.json'),
  // The streaming server saves downloads here; the helper points it at the folder the user chooses.
  serverDownloads: path.join(home, 'Library/Application Support/stremio-server/downloads'),
  moviesDir: path.join(home, 'Movies'),
};

const folderDeniedMessage = 'macOS didn\'t allow saving in that folder. Choose another folder, or allow access in System Settings → Privacy & Security → Files and Folders.';

// Native folder picker, shown in front of Stremio. Resolves '' when cancelled.
function chooseFolder(start, prompt) {
  return new Promise((resolve, reject) => {
    const script = [
      'on run argv',
      '  tell me to activate',
      '  set startDir to POSIX file (item 1 of argv)',
      '  POSIX path of (choose folder with prompt (item 2 of argv) default location startDir)',
      'end run',
    ].join('\n');
    const from = start && fs.existsSync(start) ? start : home;
    execFile('/usr/bin/osascript', ['-e', script, from, prompt], { timeout: 10 * 60 * 1000 }, (err, out) => {
      if (err) return /-128|cancel/i.test(String(err.message)) ? resolve('') : reject(new Error('Couldn\'t open the folder picker.'));
      resolve(String(out).trim().replace(/\/$/, ''));
    });
  });
}

function reveal(file) { execFile('/usr/bin/open', ['-R', file]); }
function openPath(target) { execFile('/usr/bin/open', [target]); }
function hideFile(file) { execFile('/usr/bin/chflags', ['-h', 'hidden', file], () => {}); }   // out of sight in Finder

// Moves a file to the Trash, so it can be put back.
function trash(file) {
  return new Promise((resolve, reject) => {
    execFile('/usr/bin/trash', [file], (err) => (err ? reject(new Error("Couldn't move it to the Trash.")) : resolve()));
  });
}

// The app's version: from the app's Info.plist, or, run from the source folder, from build.sh.
function appVersion(helperDir) {
  try {
    const plist = fs.readFileSync(path.join(helperDir, '../../Info.plist'), 'utf8');
    return (/<key>CFBundleShortVersionString<\/key>\s*<string>([^<]+)</.exec(plist) || [])[1] || '';
  } catch (e) {
    try {
      const build = fs.readFileSync(path.join(helperDir, '../platforms/mac/build.sh'), 'utf8');
      return (/^VERSION="([^"]+)"/m.exec(build) || [])[1] || '';
    } catch (err) { return ''; }
  }
}

// The menu bar icon program (built from platforms/mac/scripts/status-icon.swift into the helper folder).
function statusIconPath(helperDir) { return path.join(helperDir, 'status-icon'); }

// Whether Stremio's window app is still running.
function isStremioRunning() {
  return new Promise((resolve) => execFile('/usr/bin/pgrep', ['-x', 'Stremio'], (err) => resolve(!err)));
}

// The process listening on the streaming port, if it's a Stremio streaming server left
// over from an earlier helper (its parent is gone, so it isn't Stremio's own).
function orphanServerPid(port) {
  return new Promise((resolve) => {
    execFile('/usr/sbin/lsof', ['-t', `-iTCP:${port}`, '-sTCP:LISTEN'], (err, out) => {
      const pid = Number(String(out).trim().split('\n')[0]);
      if (!pid) return resolve(0);
      execFile('/bin/ps', ['-o', 'ppid=,command=', '-p', String(pid)], (e, info) => {
        resolve(/^\s*1\s.*Stremio\.app\/Contents\/MacOS\/server\.js/.test(String(info)) ? pid : 0);
      });
    });
  });
}

// ---- Sign-in carried over from plain Stremio ---------------------------------
// Stremio keeps the account, addons and Library in its page's local storage, kept
// separately for each address. Plain Stremio's page runs at 127.0.0.1:11470, the mod's at
// 127.0.0.1:PORT, so the mod would start signed out. On its first open the page asks for
// plain Stremio's copy (read-only, straight from WebKit's files) and starts with it.

const WEBKIT_STORE = process.env.STREMIO_PLUS_WEBKIT_STORE ||   // env only for tests
  path.join(home, 'Library/WebKit/com.westbridge.stremio5-mac/WebsiteData/Default');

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

// Every local storage copy of plain Stremio's page (not the mod's own, on modPort), best first:
// 127.0.0.1:11470, then localhost:11470, then any other. Resolves a list of key/value objects.
async function plainStremioStorages(modPort) {
  let dirs = [];
  try { dirs = fs.readdirSync(WEBKIT_STORE); } catch (e) { return []; }
  const found = [];
  for (const d of dirs) {
    const base = path.join(WEBKIT_STORE, d, d);
    let origin;
    try { origin = readOrigin(path.join(base, 'origin')); } catch (e) { continue; }
    if (origin.port === modPort) continue;
    const db = path.join(base, 'LocalStorage/localstorage.sqlite3');
    if (!fs.existsSync(db)) continue;
    const rank = origin.host === '127.0.0.1' && origin.port === 11470 ? 0 : origin.port === 11470 ? 1 : 2;
    found.push({ rank, db });
  }
  found.sort((a, b) => a.rank - b.rank);
  const out = [];
  for (const f of found) {
    const items = await readLocalStorage(f.db);
    if (items) out.push(items);
  }
  return out;
}

module.exports = {
  name: 'mac', paths, folderDeniedMessage, chooseFolder, reveal, openPath, hideFile, trash,
  appVersion, statusIconPath, isStremioRunning, orphanServerPid, plainStremioStorages,
};
