// Download manager for the Stremio web UI (served together with mod.js).
// - A download button in the player's bottom bar starts the download at once.
// - Stremio's own "Download video" menu item does the same instead of opening a browser.
// - A Downloads panel (button in the top bar) lists downloads with progress,
//   speed and pause / resume / cancel / Show in Finder.
// Downloads run in Stremio's streaming server, which the Stremio IMDb helper
// keeps running after Stremio is closed. Files go to ~/Movies/Stremio Downloads.
(function () {
  if (window.__imdbDownloads) return;
  window.__imdbDownloads = true;

  var META_KEY = 'imdbmod.downloads';              // id -> { title, poster, hidden }
  var meta = {};
  try { meta = JSON.parse(localStorage.getItem(META_KEY)) || {}; } catch (e) {}
  function saveMeta() { try { localStorage.setItem(META_KEY, JSON.stringify(meta)); } catch (e) {} }

  var current = null;                               // { url, title, poster } of the stream playing now
  new BroadcastChannel('imdb-mod-player').onmessage = function (event) { current = event.data; schedule(); };

  var items = [];
  var downloadsDir = '';
  var panel = null;

  var ICON_DOWNLOAD = '<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M11 3h2v9.17l3.59-3.58L18 10l-6 6-6-6 1.41-1.41L11 12.17V3zM5 18h14v2H5z"/></svg>';

  // ---- API (the helper relays these to the streaming server) ----------------

  function api(op, params, method) {
    var qs = params ? '?' + new URLSearchParams(params).toString() : '';
    return fetch('/__imdb/downloads/' + op + qs, { method: method || 'POST', headers: { 'x-imdbmod': '1' } })
      .then(function (r) {
        return r.json().catch(function () { return {}; }).then(function (body) {
          if (!r.ok) throw new Error(body.error || 'Something went wrong');
          return body;
        });
      });
  }

  function refresh() {
    return api('list', null, 'GET').then(function (body) {
      items = (body.items || []).filter(function (d) { return d && d.id; });
      downloadsDir = body.dir || '';
      render();
    }, function (err) {
      items = [];
      render(err.message);
    });
  }

  function startDownload(url, info) {
    if (!url) return toast("This stream can't be downloaded.");
    var already = items.filter(function (d) { return d.url === url && d.status !== 'error'; })[0];
    if (already) { meta[already.id] = Object.assign(meta[already.id] || {}, { hidden: false }); saveMeta(); openPanel(); return; }
    api('add', { url: url }).then(function (d) {
      meta[d.id] = { title: (info && info.title) || '', poster: (info && info.poster) || '' };
      saveMeta();
      toast('Download started: ' + (meta[d.id].title || 'video'), 'Show downloads', openPanel);
      refresh();
    }, function (err) { toast("Couldn't start the download. " + err.message); });
  }

  // ---- Stremio's own "Download video" menu item → our downloader ------------

  function unwrap(url) {
    var s = String(url || '');
    var warn = 'https://www.stremio.com/warning#';
    return s.indexOf(warn) === 0 ? decodeURIComponent(s.slice(warn.length)) : s;
  }
  function isStreamDownload(url) {
    return (current && current.url && url === current.url) ||
      /^https?:\/\/(127\.0\.0\.1|localhost):11470\/.*[?&]download=1/.test(url);
  }
  var originalOpen = window.open;
  window.open = function (url) {
    var target = unwrap(url);
    if (isPlayer() && isStreamDownload(target)) {
      startDownload(target, current);
      return null;
    }
    return originalOpen.apply(this, arguments);
  };

  // ---- Buttons ---------------------------------------------------------------

  function isPlayer() { return /^#\/player\//.test(location.hash); }

  function addPlayerButton() {
    var bar = document.querySelector('[class*="control-bar-buttons-container"]');
    if (!bar) return;
    var button = bar.querySelector('.imdbmod-dl-player');
    if (!button) {
      var sample = bar.querySelector('[class*="control-bar-button"]');
      button = document.createElement('div');
      button.className = (sample ? sample.className.split(' ')[0] + ' ' : '') + 'imdbmod-dl-player';
      button.tabIndex = 0;
      button.innerHTML = ICON_DOWNLOAD;
      button.addEventListener('click', function (event) {
        event.stopPropagation();
        startDownload(current && current.url, current);
      });
      var menuButton = bar.querySelector('[class*="control-bar-buttons-menu-button"]');
      bar.insertBefore(button, menuButton || null);
    }
    var ok = !!(current && current.url);
    button.classList.toggle('imdbmod-disabled', !ok);
    button.title = ok ? 'Download this video' : "This stream can't be downloaded";
  }

  function addNavButton() {
    var box = document.querySelector('[class*="horizontal-nav-bar"] [class*="buttons-container"]');
    if (!box || box.querySelector('.imdbmod-dl-nav')) return;
    var sample = box.querySelector('[class*="button-container"]');
    var button = document.createElement('div');
    button.className = (sample ? sample.className.split(' ')[0] + ' ' : '') + 'imdbmod-dl-nav';
    button.tabIndex = 0;
    button.title = 'Downloads';
    button.innerHTML = ICON_DOWNLOAD + '<span class="imdbmod-dl-count"></span>';
    button.addEventListener('click', function () { panel ? closePanel() : openPanel(); });
    box.insertBefore(button, box.firstChild);
    updateCount();
  }

  function updateCount() {
    var active = items.filter(function (d) { return d.status === 'running'; }).length;
    document.querySelectorAll('.imdbmod-dl-count').forEach(function (el) {
      el.textContent = active ? String(active) : '';
      el.style.display = active ? '' : 'none';
    });
  }

  // ---- Panel -----------------------------------------------------------------

  function openPanel() {
    if (!panel) {
      panel = document.createElement('div');
      panel.className = 'imdbmod-dl-panel';
      panel.setAttribute('role', 'dialog');
      panel.setAttribute('aria-label', 'Downloads');
      panel.addEventListener('click', onPanelClick);
      document.body.appendChild(panel);
    }
    render();
    refresh();
  }
  function closePanel() { if (panel) { panel.remove(); panel = null; } }
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && panel) closePanel(); }, true);

  function size(bytes) {
    if (!(bytes > 0)) return '0 MB';
    var gb = bytes / 1073741824;
    return gb >= 1 ? gb.toFixed(2) + ' GB' : (bytes / 1048576).toFixed(0) + ' MB';
  }
  function eta(d) {
    if (!(d.speed > 0) || !(d.total > 0)) return '';
    var s = Math.round((d.total - d.downloaded) / d.speed);
    return s >= 3600 ? Math.floor(s / 3600) + ' h ' + Math.round((s % 3600) / 60) + ' min left'
      : s >= 60 ? Math.round(s / 60) + ' min left' : s + ' s left';
  }
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }

  function statusLine(d) {
    var progress = Math.max(0, Math.min(100, Number(d.progress) || 0));
    if (d.status === 'finished') return 'Done · ' + size(d.total || d.downloaded);
    if (d.status === 'error') return 'Failed' + (d.error ? ': ' + d.error : '');
    var amounts = size(d.downloaded) + (d.total ? ' of ' + size(d.total) : '') + ' · ' + progress.toFixed(0) + '%';
    if (d.status === 'paused') return 'Paused · ' + amounts;
    return amounts + (d.speed > 0 ? ' · ' + size(d.speed) + '/s · ' + eta(d) : ' · starting…');
  }

  function actions(d) {
    var b = function (action, label, cls) { return '<button type="button" data-action="' + action + '" data-id="' + esc(d.id) + '"' + (cls ? ' class="' + cls + '"' : '') + '>' + label + '</button>'; };
    if (d.status === 'running') return b('pause', 'Pause') + b('cancel', 'Cancel');
    if (d.status === 'paused') return b('resume', 'Resume') + b('cancel', 'Cancel');
    if (d.status === 'error') return b('resume', 'Retry') + b('cancel', 'Remove');
    return b('open', 'Play', 'primary') + b('reveal', 'Show in Finder') + b('hide', 'Clear') + b('delete', 'Delete file', 'danger');
  }

  function render(error) {
    updateCount();
    if (!panel) return;
    var visible = items.filter(function (d) { return !(meta[d.id] && meta[d.id].hidden); }).reverse();
    var html = '<div class="imdbmod-dl-head"><h2>Downloads</h2>' +
      '<button type="button" data-action="folder">Open folder</button>' +
      '<button type="button" class="imdbmod-dl-close" data-action="close" aria-label="Close">✕</button></div>';
    if (error) html += '<p class="imdbmod-dl-empty">Downloads aren\'t available right now: ' + esc(error) +
      '<br>Quit Stremio and open it again to turn them on.</p>';
    else if (!visible.length) html += '<p class="imdbmod-dl-empty">No downloads yet. Play something and click the ' +
      '<span class="imdbmod-dl-inline">' + ICON_DOWNLOAD + '</span> button in the player to download it.</p>';
    html += '<ul>' + visible.map(function (d) {
      var m = meta[d.id] || {};
      var progress = d.status === 'finished' ? 100 : Math.max(0, Math.min(100, Number(d.progress) || 0));
      return '<li class="imdbmod-dl-' + esc(d.status) + '">' +
        (m.poster ? '<img src="' + esc(m.poster) + '" alt="">' : '<div class="imdbmod-dl-noposter">' + ICON_DOWNLOAD + '</div>') +
        '<div class="imdbmod-dl-info"><div class="imdbmod-dl-title">' + esc(m.title || d.fileName || d.name || 'Video') + '</div>' +
        (m.title && d.fileName ? '<div class="imdbmod-dl-file">' + esc(d.fileName) + '</div>' : '') +
        '<div class="imdbmod-dl-bar"><span style="width:' + progress + '%"></span></div>' +
        '<div class="imdbmod-dl-status">' + esc(statusLine(d)) + '</div>' +
        '<div class="imdbmod-dl-actions">' + actions(d) + '</div></div></li>';
    }).join('') + '</ul>';
    if (downloadsDir && !error) html += '<p class="imdbmod-dl-foot">Saved in ' + esc(downloadsDir.replace(/^\/Users\/[^/]+/, '~')) +
      '. Downloads keep going after you close Stremio.</p>';
    panel.innerHTML = html;
  }

  function onPanelClick(event) {
    var el = event.target.closest('[data-action]');
    if (!el) return;
    var action = el.getAttribute('data-action');
    var id = el.getAttribute('data-id');
    if (action === 'close') return closePanel();
    if (action === 'hide') { meta[id] = Object.assign(meta[id] || {}, { hidden: true }); saveMeta(); return render(); }
    if (action === 'delete' && !confirm('Delete this downloaded file? This can\'t be undone.')) return;
    if (action === 'cancel' && !confirm('Cancel this download and delete the partly downloaded file?')) return;
    var op = { pause: 'pause', resume: 'resume', cancel: 'remove', delete: 'remove', reveal: 'reveal', open: 'open', folder: 'folder' }[action];
    if (!op) return;
    api(op, id ? { id: id } : null).then(function () {
      if (op === 'remove') { delete meta[id]; saveMeta(); }
      refresh();
    }, function (err) { toast(err.message); });
  }

  // ---- Toast -----------------------------------------------------------------

  function toast(message, actionLabel, onAction) {
    var old = document.querySelector('.imdbmod-toast');
    if (old) old.remove();
    var el = document.createElement('div');
    el.className = 'imdbmod-toast';
    el.setAttribute('role', 'status');
    el.textContent = message;
    if (actionLabel) {
      var b = document.createElement('button');
      b.type = 'button';
      b.textContent = actionLabel;
      b.addEventListener('click', function () { el.remove(); onAction(); });
      el.appendChild(b);
    }
    document.body.appendChild(el);
    setTimeout(function () { el.remove(); }, 6000);
  }

  // ---- Styles ----------------------------------------------------------------

  var style = document.createElement('style');
  style.textContent = [
    '.imdbmod-dl-player svg, .imdbmod-dl-nav svg { width: 1.6rem; height: 1.6rem; color: inherit; }',
    '.imdbmod-dl-player { display: flex; align-items: center; justify-content: center; cursor: pointer; }',
    '.imdbmod-dl-player.imdbmod-disabled { opacity: .35; cursor: default; }',
    '.imdbmod-dl-nav { position: relative; display: flex; align-items: center; justify-content: center; cursor: pointer; color: rgba(255,255,255,.9); }',
    '.imdbmod-dl-count { position: absolute; top: .3rem; right: .3rem; min-width: 1.1rem; height: 1.1rem; padding: 0 .25rem;',
    '  border-radius: 1rem; background: #f5c518; color: #000; font-size: .7rem; font-weight: 800; line-height: 1.1rem; text-align: center; }',
    '.imdbmod-dl-panel { position: fixed; top: 5rem; right: 1rem; bottom: 1rem; z-index: 99999; width: min(30rem, calc(100vw - 2rem));',
    '  display: flex; flex-direction: column; overflow: auto; padding: 1.25rem; border-radius: 1rem; background: #1e1d33;',
    '  color: #fff; box-shadow: 0 1rem 3rem rgba(0,0,0,.6); font-size: .95rem; }',
    '.imdbmod-dl-head { display: flex; align-items: center; gap: .5rem; margin-bottom: .75rem; }',
    '.imdbmod-dl-head h2 { flex: 1; margin: 0; font-size: 1.3rem; }',
    '.imdbmod-dl-panel button { height: 2.2rem; padding: 0 .9rem; border: 0; border-radius: 2.2rem; cursor: pointer;',
    '  font: inherit; font-size: .85rem; font-weight: 600; background: rgba(255,255,255,.1); color: #fff; }',
    '.imdbmod-dl-panel button:hover, .imdbmod-dl-panel button:focus-visible { background: rgba(255,255,255,.2); outline: none; }',
    '.imdbmod-dl-panel button.primary { background: #7b5bf5; }',
    '.imdbmod-dl-panel button.danger { color: #ff8a80; }',
    '.imdbmod-dl-close { width: 2.2rem; padding: 0 !important; }',
    '.imdbmod-dl-panel ul { list-style: none; margin: 0; padding: 0; }',
    '.imdbmod-dl-panel li { display: flex; gap: .9rem; padding: .9rem 0; border-top: 1px solid rgba(255,255,255,.08); }',
    '.imdbmod-dl-panel li img, .imdbmod-dl-noposter { width: 4rem; height: 6rem; flex: none; border-radius: .4rem; object-fit: cover; background: rgba(255,255,255,.06); }',
    '.imdbmod-dl-noposter { display: flex; align-items: center; justify-content: center; color: rgba(255,255,255,.4); }',
    '.imdbmod-dl-noposter svg { width: 1.6rem; height: 1.6rem; }',
    '.imdbmod-dl-info { flex: 1; min-width: 0; }',
    '.imdbmod-dl-title { font-weight: 700; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-dl-file { margin-top: .15rem; font-size: .75rem; color: rgba(255,255,255,.5); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-dl-bar { height: .35rem; margin: .55rem 0 .4rem; border-radius: 1rem; background: rgba(255,255,255,.12); overflow: hidden; }',
    '.imdbmod-dl-bar span { display: block; height: 100%; background: #7b5bf5; transition: width .5s; }',
    '.imdbmod-dl-finished .imdbmod-dl-bar span { background: #4caf50; }',
    '.imdbmod-dl-error .imdbmod-dl-bar span { background: #e53935; }',
    '.imdbmod-dl-paused .imdbmod-dl-bar span { background: rgba(255,255,255,.4); }',
    '.imdbmod-dl-status { font-size: .8rem; color: rgba(255,255,255,.7); }',
    '.imdbmod-dl-actions { display: flex; flex-wrap: wrap; gap: .4rem; margin-top: .6rem; }',
    '.imdbmod-dl-empty, .imdbmod-dl-foot { color: rgba(255,255,255,.6); line-height: 1.5; }',
    '.imdbmod-dl-foot { margin: .75rem 0 0; font-size: .8rem; }',
    '.imdbmod-dl-inline svg { width: 1.1em; height: 1.1em; vertical-align: -.2em; }',
    '.imdbmod-toast { position: fixed; left: 50%; bottom: 2rem; z-index: 100000; transform: translateX(-50%); display: flex;',
    '  align-items: center; gap: 1rem; max-width: 90vw; padding: .8rem 1rem .8rem 1.25rem; border-radius: .8rem;',
    '  background: #2a2945; color: #fff; box-shadow: 0 .5rem 2rem rgba(0,0,0,.5); font-size: .95rem; }',
    '.imdbmod-toast button { height: 2rem; padding: 0 .9rem; border: 0; border-radius: 2rem; background: #7b5bf5;',
    '  color: #fff; font: inherit; font-weight: 600; cursor: pointer; }'
  ].join('\n');
  document.documentElement.appendChild(style);

  // ---- Keep buttons in place and progress fresh ------------------------------

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(function () {
      scheduled = false;
      addNavButton();
      if (isPlayer()) addPlayerButton();
    });
  }
  function start() {
    new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    schedule();
    refresh();
    // Fast refresh while the panel is open, slow otherwise (for the active-downloads count).
    var tick = 0;
    setInterval(function () { tick++; if (panel || tick % 5 === 0) refresh(); }, 1000);
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
