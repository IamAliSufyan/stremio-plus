// Local helper: serves the official Stremio web UI (web.stremio.com) with the
// IMDb mod injected. Stremio is started with --webui-url pointing here.
const http = require('http');
const fs = require('fs');
const path = require('path');
const { execFile } = require('child_process');

const PORT = Number(process.env.PORT) || 11480;
const UPSTREAM = 'https://web.stremio.com';
const MOD_JS = path.join(__dirname, 'mod.js');
const WORKER_HOOK = fs.readFileSync(path.join(__dirname, 'worker-hook.js'), 'utf8');
const WATCH_STREMIO = process.argv.includes('--exit-with-stremio');

const server = http.createServer(async (req, res) => {
  try {
    const url = new URL(req.url, UPSTREAM);

    if (url.pathname === '/__imdb/mod.js') {
      console.log(new Date().toISOString(), 'mod.js loaded by', req.headers['user-agent']);
      res.writeHead(200, { 'content-type': 'application/javascript', 'cache-control': 'no-store' });
      return res.end(fs.readFileSync(MOD_JS));
    }
    // No service worker: it would cache the UI and keep stale copies around.
    if (/service-worker\.js$|\/sw\.js$/.test(url.pathname)) {
      res.writeHead(404);
      return res.end();
    }

    const upstream = await fetch(UPSTREAM + url.pathname + url.search, {
      method: req.method,
      headers: { 'user-agent': req.headers['user-agent'] || 'Mozilla/5.0' },
    });
    const type = upstream.headers.get('content-type') || '';
    const headers = { 'content-type': type };

    if (url.pathname === '/' || url.pathname === '/index.html') {
      let html = await upstream.text();
      html = html.replace('<head>', '<head><script src="/__imdb/mod.js"></script>');
      res.writeHead(upstream.status, { ...headers, 'cache-control': 'no-store' });
      return res.end(html);
    }
    if (/\/scripts\/worker\.js$/.test(url.pathname)) {
      const js = await upstream.text();
      res.writeHead(upstream.status, headers);
      return res.end(WORKER_HOOK + '\n' + js);
    }

    const cc = upstream.headers.get('cache-control');
    if (cc) headers['cache-control'] = cc;
    res.writeHead(upstream.status, headers);
    res.end(Buffer.from(await upstream.arrayBuffer()));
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
