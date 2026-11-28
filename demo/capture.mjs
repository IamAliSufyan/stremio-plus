// Captures README screenshots of the real Stremio web UI (before / after / sorted)
// with headless Chrome over the DevTools protocol, plus poster positions for the demo video.
// Needs: Google Chrome, Node 22+, and the Stremio Plus helper running on 127.0.0.1:11480.
// Usage: node demo/capture.mjs
import { spawn } from 'node:child_process';
import { mkdtempSync, writeFileSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const OUT_IMG = join(ROOT, 'docs/images');
const W = 1600, H = 1000, PORT = 9333;
const CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${mkdtempSync(join(tmpdir(), 'stremio-cap-'))}`,
  `--window-size=${W},${H}`, '--hide-scrollbars', '--no-first-run', '--mute-audio', 'about:blank',
], { stdio: 'ignore' });

let ws, nextId = 0;
const pending = new Map();
function send(method, params = {}) {
  const id = ++nextId;
  ws.send(JSON.stringify({ id, method, params }));
  return new Promise((resolve, reject) => pending.set(id, { resolve, reject }));
}
async function evaluate(expression) {
  const r = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.text + ' ' + (r.exceptionDetails.exception?.description || ''));
  return r.result.value;
}
async function waitFor(expression, timeoutMs = 30000) {
  const end = Date.now() + timeoutMs;
  while (Date.now() < end) { if (await evaluate(expression).catch(() => false)) return; await sleep(300); }
  throw new Error('timeout waiting for ' + expression);
}
async function shot(name) {
  const r = await send('Page.captureScreenshot', { format: 'png' });
  writeFileSync(join(OUT_IMG, name), Buffer.from(r.data, 'base64'));
  console.log('saved', name);
}

const POSTERS = `[...document.querySelectorAll('[class*="meta-items-container"] a[href^="#/detail/"]')].map(a => {
  const p = a.querySelector('[class*="poster-container"]').getBoundingClientRect();
  const b = a.querySelector('.imdbmod-badge');
  return { id: a.getAttribute('href').split('/')[3], title: a.title, rating: b ? b.textContent.replace('★ ', '') : null,
           x: Math.round(p.x), y: Math.round(p.y), w: Math.round(p.width), h: Math.round(p.height) };
}).filter(p => p.y < ${H} && p.y + p.h > 0)`;
// Ready when at least n posters are on screen and every on-screen poster image has loaded.
const READY = (n) => `(() => { const imgs = [...document.querySelectorAll('[class*="meta-items-container"] img')]
  .filter(i => { const r = i.getBoundingClientRect(); return r.top < ${H} && r.bottom > 0; });
  return imgs.length >= ${n} && imgs.every(i => i.complete && i.naturalWidth > 0); })()`;

try {
  mkdirSync(OUT_IMG, { recursive: true });
  let target;
  for (let i = 0; i < 50 && !target; i++) {
    await sleep(200);
    try { target = (await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json()).find((t) => t.type === 'page'); } catch {}
  }
  ws = new WebSocket(target.webSocketDebuggerUrl);
  ws.onmessage = (e) => {
    const m = JSON.parse(e.data);
    if (m.id && pending.has(m.id)) { const p = pending.get(m.id); pending.delete(m.id); m.error ? p.reject(new Error(m.error.message)) : p.resolve(m.result); }
  };
  await new Promise((r) => (ws.onopen = r));
  await send('Page.enable');
  await send('Runtime.enable');
  await send('Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: 1, mobile: false });

  // Before: the official web UI, no mod.
  await send('Page.navigate', { url: 'https://web.stremio.com/#/discover' });
  await waitFor(READY(12)); await sleep(2500);
  const before = await evaluate(POSTERS);
  await shot('before.png');

  // After: same UI through the helper, mod active, login notice dismissed, sort off.
  await send('Page.navigate', { url: 'http://127.0.0.1:11480/#/discover' });
  await waitFor('!!window.__imdbMod');
  await evaluate(`localStorage.setItem('imdbmod.loginNoticeShown','1'); localStorage.setItem('imdbmod.sort','0'); true`);
  await send('Page.reload');
  await waitFor(READY(12)); await waitFor(`document.querySelectorAll('.imdbmod-badge').length >= 12`); await sleep(2500);
  const after = await evaluate(POSTERS);
  const button = await evaluate(`(() => { const r = document.querySelector('.imdbmod-sort').getBoundingClientRect(); return { x: Math.round(r.x), y: Math.round(r.y), w: Math.round(r.width), h: Math.round(r.height) }; })()`);
  await shot('after.png');

  // Sorted by IMDb rating.
  await evaluate(`document.querySelector('.imdbmod-sort').click(); true`);
  await sleep(2500);
  const sorted = await evaluate(POSTERS);
  await shot('after-sorted.png');

  writeFileSync(join(ROOT, 'demo/posters.json'), JSON.stringify({ width: W, height: H, button, before, after, sorted }, null, 2));
  console.log('posters:', before.length, after.length, sorted.length, 'button:', JSON.stringify(button));
} catch (err) {
  console.error(err.message.split('\n')[0]);
  console.error('debug:', await evaluate(`({ url: location.href, posters: document.querySelectorAll('[class*="meta-items-container"] img').length,
    text: document.body.innerText.slice(0, 200) })`).then(JSON.stringify).catch((e) => e.message));
  await shot('debug.png').catch(() => {});
  process.exitCode = 1;
} finally {
  ws?.close();
  chrome.kill();
}
