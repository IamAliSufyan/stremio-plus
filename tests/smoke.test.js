// Smoke tests: every script parses, and the helper starts and serves the mod.
// No dependencies; run with `node --test tests/*.test.js`. Uses a throwaway HOME so the
// real config, logs and downloads folder are never touched.
const { test, before, after } = require('node:test');
const assert = require('node:assert');
const { spawn, execFileSync } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const http = require('node:http');

const root = path.join(__dirname, '..');
const scripts = [
  ...fs.readdirSync(path.join(root, 'web')).filter((f) => f.endsWith('.js')).map((f) => path.join('web', f)),
  'helper/server.js',
  ...fs.readdirSync(path.join(root, 'helper/platform')).map((f) => path.join('helper/platform', f)),
];

for (const file of scripts) {
  test(`${file} parses`, () => {
    execFileSync(process.execPath, ['--check', path.join(root, file)], { stdio: 'pipe' });
  });
}

const PORT = 20000 + Math.floor(Math.random() * 20000);
let helper;
let home;

function get(pathname, headers = {}) {
  return new Promise((resolve, reject) => {
    const req = http.get({ host: '127.0.0.1', port: PORT, path: pathname, headers }, (res) => {
      let body = '';
      res.on('data', (c) => (body += c));
      res.on('end', () => resolve({ status: res.statusCode, type: res.headers['content-type'] || '', body }));
    });
    req.on('error', reject);
    req.setTimeout(5000, () => req.destroy(new Error('timeout')));
  });
}

before(async () => {
  home = fs.mkdtempSync(path.join(os.tmpdir(), 'stremio-plus-test-'));
  helper = spawn(process.execPath, [path.join(root, 'helper/server.js')], {
    env: { ...process.env, HOME: home, PORT: String(PORT), STREMIO_IMDB_SERVER_KEY: '', STREMIO_IMDB_STREMIO_DIR: '' },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('helper did not start in 10s')), 10000);
    helper.stdout.on('data', (d) => { if (String(d).includes('helper on')) { clearTimeout(timer); resolve(); } });
    helper.on('exit', (code) => { clearTimeout(timer); reject(new Error(`helper exited early (${code})`)); });
  });
});

after(() => {
  if (helper) helper.kill();
  if (home) fs.rmSync(home, { recursive: true, force: true });
});

test('helper serves mod.js with every page script', async () => {
  const res = await get('/__imdb/mod.js');
  assert.strictEqual(res.status, 200);
  assert.match(res.type, /javascript/);
  for (const f of ['mod.js', 'downloads.js', 'features.js', 'tv.js']) {
    const first = fs.readFileSync(path.join(root, 'web', f), 'utf8').split('\n').find((l) => l.trim());
    assert.ok(res.body.includes(first), `mod.js bundle is missing web/${f}`);
  }
});

test('service worker stays blocked', async () => {
  assert.strictEqual((await get('/service-worker.js')).status, 404);
});

test('private endpoints refuse requests without the mod header', async () => {
  for (const p of ['/__imdb/settings', '/__imdb/carry-login']) {
    assert.strictEqual((await get(p)).status, 403, `${p} should be forbidden`);
  }
});

test('private endpoints refuse a foreign Host even with the header', async () => {
  const res = await get('/__imdb/settings', { 'x-imdbmod': '1', host: 'evil.example:' + PORT });
  assert.strictEqual(res.status, 403);
});
