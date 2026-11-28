// Local helper: serves the official Stremio web UI (web.stremio.com) with the
// IMDb mod injected. Stremio is started with --webui-url pointing here.
// Uses only Node's built-in modules so it runs on the Node.js bundled with
// Stremio (v16), with no separate Node install needed.
const http = require('http');
const https = require('https');
const fs = require('fs');
const path = require('path');
const { execFile } = require('child_process');

const PORT = Number(process.env.PORT) || 11480;
const UPSTREAM_HOST = 'web.stremio.com';
const MOD_JS = path.join(__dirname, 'mod.js');
const WORKER_HOOK = fs.readFileSync(path.join(__dirname, 'worker-hook.js'), 'utf8');
const WATCH_STREMIO = process.argv.includes('--exit-with-stremio');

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
      return res.end(fs.readFileSync(MOD_JS));
    }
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
    res.end('Stremio IMDb helper: could not reach web.stremio.com');
  }
});

server.listen(PORT, '127.0.0.1', () => console.log(`Stremio IMDb helper on http://127.0.0.1:${PORT}/`));

// Quit once Stremio has been closed (checked every 10s, after a 60s grace period).
if (WATCH_STREMIO) {
  setTimeout(() => {
    setInterval(() => {
      execFile('/usr/bin/pgrep', ['-x', 'Stremio'], (err) => {
        if (err) process.exit(0);
      });
    }, 10000);
  }, 60000);
}
