// Download manager for the Stremio web UI (served together with mod.js).
// - A download button in the player's bottom bar starts the download at once and
//   shows its progress as a ring; clicking it again opens the Downloads panel on it.
// - Stremio's own "Download video" menu item does the same instead of opening a browser.
// - A Downloads button in the top bar (every tab) opens the Downloads panel:
//   progress, speed, pause / resume / cancel, Play, Show in Finder, and the
//   download folder (changeable).
// Downloads run in Stremio's streaming server, which the Stremio IMDb helper
// keeps running after Stremio is closed.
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
  var loadError = '';
  var panel = null;
  var focusId = null;
  var confirming = null;                            // { id, action } waiting for "Yes" in the panel

  // ---- Icons -----------------------------------------------------------------

  function svg(paths, cls) { return '<svg viewBox="0 0 24 24" aria-hidden="true"' + (cls ? ' class="' + cls + '"' : '') + '>' + paths + '</svg>'; }
  // Stremio's own "download" icon (same as in its player menu), so it matches the other icons.
  var STROKE = ' fill="none" stroke="currentColor" stroke-linecap="round" stroke-linejoin="round" stroke-width="32"';
  var TRAY = '<path' + STROKE + ' d="M336 173h40a40 40 0 0 1 40 40v208a40 40 0 0 1-40 40H136a40 40 0 0 1-40-40V213a40 40 0 0 1 40-40h40"/>';
  var ARROW = '<path class="imdbmod-arrow"' + STROKE + ' d="m176 269 80 80 80-80M256 45v288"/>';
  var ICON = {
    download: '<svg viewBox="0 0 512 512" aria-hidden="true" class="imdbmod-icon-download">' + TRAY + ARROW + '</svg>',
    arrow: '<svg viewBox="96 37 320 320" aria-hidden="true">' + ARROW + '</svg>',
    pause: svg('<path fill="currentColor" d="M6 5h4v14H6zm8 0h4v14h-4z"/>'),
    resume: svg('<path fill="currentColor" d="M8 5v14l11-7z"/>'),
    play: svg('<path fill="currentColor" d="M8 5v14l11-7z"/>'),
    close: svg('<path fill="currentColor" d="M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z"/>'),
    folder: svg('<path fill="currentColor" d="M10 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z"/>'),
    trash: svg('<path fill="currentColor" d="M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z"/>'),
    retry: svg('<path fill="currentColor" d="M17.65 6.35A7.96 7.96 0 0 0 12 4a8 8 0 1 0 7.73 10h-2.08A6 6 0 1 1 12 6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z"/>'),
    done: svg('<path fill="currentColor" d="M9 16.17 4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z"/>')
  };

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
      loadError = '';
      update();
    }, function (err) {
      items = [];
      loadError = err.message;
      update();
    });
  }

  function itemFor(url) {
    if (!url) return null;
    return items.filter(function (d) { return d.url === url && d.status !== 'error'; }).pop() || null;
  }

  function startDownload(url, info) {
    if (!url) return toast("This stream can't be downloaded.");
    var existing = itemFor(url);
    if (existing) {
      meta[existing.id] = Object.assign(meta[existing.id] || {}, { hidden: false });
      saveMeta();
      return openPanel(existing.id);
    }
    api('add', { url: url }).then(function (d) {
      meta[d.id] = { title: (info && info.title) || '', poster: (info && info.poster) || '' };
      saveMeta();
      items.push(d);
      update();
      toast('Downloading ' + (meta[d.id].title || 'video'));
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

  // ---- Player button (with progress ring) ------------------------------------

  function isPlayer() { return /^#\/player\//.test(location.hash); }

  var RING_R = 15, RING_C = 2 * Math.PI * RING_R;

  // Same icon size as the neighbouring Stremio button.
  function matchIconSize(button, sample) {
    var ref = sample && sample.querySelector('svg');
    var px = ref ? ref.getBoundingClientRect().width : 0;
    if (px > 0) button.style.setProperty('--imdbmod-icon', px.toFixed(2) + 'px');
  }

  function addPlayerButton() {
    var bar = document.querySelector('[class*="control-bar-buttons-container"]');
    if (!bar) return;
    var button = bar.querySelector('.imdbmod-dl-player');
    if (!button) {
      var sample = bar.querySelector('[class*="control-bar-button"]:not(.imdbmod-dl-player)');
      button = document.createElement('div');
      button.className = (sample ? sample.className.split(' ')[0] + ' ' : '') + 'imdbmod-dl-player';
      button.tabIndex = 0;
      button.setAttribute('role', 'button');
      button.innerHTML = '<span class="imdbmod-dl-glyph">' +
        '<svg class="imdbmod-ring" viewBox="0 0 36 36" aria-hidden="true"><circle class="imdbmod-ring-track" cx="18" cy="18" r="' + RING_R + '"/>' +
        '<circle class="imdbmod-ring-fill" cx="18" cy="18" r="' + RING_R + '" stroke-dasharray="' + RING_C + '" stroke-dashoffset="' + RING_C + '"/></svg>' +
        '<span class="imdbmod-dl-state"></span></span>';
      matchIconSize(button, sample);
      button.addEventListener('click', onPlayerButton);
      button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onPlayerButton(e); } });
      var menuButton = bar.querySelector('[class*="control-bar-buttons-menu-button"]');
      bar.insertBefore(button, menuButton || null);
    }
    updatePlayerButton(button);
  }

  function onPlayerButton(event) {
    event.stopPropagation();
    var d = current && itemFor(current.url);
    if (d) return openPanel(d.id);
    startDownload(current && current.url, current);
  }

  function updatePlayerButton(button) {
    button = button || document.querySelector('.imdbmod-dl-player');
    if (!button) return;
    var d = current && itemFor(current.url);
    var status = d ? d.status : (current && current.url ? 'idle' : 'unavailable');
    var progress = d ? (d.status === 'finished' ? 100 : Math.max(0, Math.min(100, Number(d.progress) || 0))) : 0;
    if (button.getAttribute('data-status') !== status) {
      button.setAttribute('data-status', status);
      button.querySelector('.imdbmod-dl-state').innerHTML = status === 'finished' ? ICON.done : status === 'paused' ? ICON.pause
        : status === 'running' ? ICON.arrow : ICON.download;
    }
    button.querySelector('.imdbmod-ring-fill').setAttribute('stroke-dashoffset', String(RING_C * (1 - progress / 100)));
    button.title = status === 'unavailable' ? "This stream can't be downloaded"
      : status === 'idle' ? 'Download this video'
      : status === 'finished' ? 'Downloaded. Click to see it in Downloads'
      : status === 'paused' ? 'Download paused (' + progress.toFixed(0) + '%). Click to see it in Downloads'
      : 'Downloading ' + progress.toFixed(0) + '%. Click to see it in Downloads';
  }

  // ---- Top bar button (every tab) ---------------------------------------------

  function addNavButtons() {
    document.querySelectorAll('[class*="horizontal-nav-bar"] [class*="buttons-container"]').forEach(function (box) {
      if (box.querySelector('.imdbmod-dl-nav')) return;
      var sample = box.querySelector('[class*="button-container"]');
      var button = document.createElement('div');
      button.className = (sample ? sample.className.split(' ')[0] + ' ' : '') + 'imdbmod-dl-nav';
      button.tabIndex = 0;
      button.setAttribute('role', 'button');
      button.title = 'Downloads';
      button.innerHTML = ICON.download + '<span class="imdbmod-dl-count"></span>';
      matchIconSize(button, sample);
      button.addEventListener('click', function (e) { e.stopPropagation(); panel ? closePanel() : openPanel(); });
      button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); button.click(); } });
      box.insertBefore(button, box.firstChild);
    });
    updateNavButtons();
  }

  function updateNavButtons() {
    var active = items.filter(function (d) { return d.status === 'running'; }).length;
    document.querySelectorAll('.imdbmod-dl-nav').forEach(function (button) {
      button.classList.toggle('imdbmod-dl-active', active > 0);
      var count = button.querySelector('.imdbmod-dl-count');
      count.textContent = active ? String(active) : '';
      button.title = active ? 'Downloads (' + active + ' in progress)' : 'Downloads';
    });
  }

  // ---- Panel -------------------------------------------------------------------

  function openPanel(id) {
    focusId = id || null;
    if (!panel) {
      panel = document.createElement('div');
      panel.className = 'imdbmod-dl-panel';
      panel.setAttribute('role', 'dialog');
      panel.setAttribute('aria-label', 'Downloads');
      panel.addEventListener('click', onPanelClick);
      document.body.appendChild(panel);
      document.addEventListener('mousedown', onOutside, true);
    }
    panel.classList.toggle('imdbmod-dl-onplayer', isPlayer());
    renderPanel();
    refresh();
  }
  function closePanel() {
    if (!panel) return;
    panel.remove();
    panel = null;
    focusId = null;
    document.removeEventListener('mousedown', onOutside, true);
  }
  function onOutside(e) {
    if (panel && !panel.contains(e.target) && !e.target.closest('.imdbmod-dl-nav, .imdbmod-dl-player')) closePanel();
  }
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && panel) { e.stopPropagation(); closePanel(); } }, true);
  window.addEventListener('hashchange', function () { if (panel && !focusId) closePanel(); });

  function size(bytes) {
    if (!(bytes > 0)) return '0 MB';
    var gb = bytes / 1073741824;
    return gb >= 1 ? gb.toFixed(2) + ' GB' : Math.max(1, Math.round(bytes / 1048576)) + ' MB';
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
    if (d.status === 'finished') return size(d.total || d.downloaded);
    if (d.status === 'error') return 'Failed' + (d.error ? ' · ' + d.error : '');
    var amounts = size(d.downloaded) + (d.total ? ' of ' + size(d.total) : '');
    if (d.status === 'paused') return 'Paused · ' + amounts + ' · ' + progress.toFixed(0) + '%';
    return amounts + (d.speed > 0 ? ' · ' + size(d.speed) + '/s · ' + eta(d) : ' · Starting…');
  }

  function iconButton(action, id, icon, label, cls) {
    return '<button type="button" class="imdbmod-dl-ib' + (cls ? ' ' + cls : '') + '" data-action="' + action + '"' +
      (id ? ' data-id="' + esc(id) + '"' : '') + ' title="' + esc(label) + '" aria-label="' + esc(label) + '">' + icon + '</button>';
  }

  function actions(d) {
    if (confirming && confirming.id === d.id) return '';
    if (d.status === 'running') return iconButton('pause', d.id, ICON.pause, 'Pause') + iconButton('cancel', d.id, ICON.close, 'Cancel download');
    if (d.status === 'paused') return iconButton('resume', d.id, ICON.resume, 'Resume') + iconButton('cancel', d.id, ICON.close, 'Cancel download');
    if (d.status === 'error') return iconButton('resume', d.id, ICON.retry, 'Try again') + iconButton('cancel', d.id, ICON.close, 'Remove');
    return iconButton('open', d.id, ICON.play, 'Play', 'imdbmod-dl-accent') + iconButton('reveal', d.id, ICON.folder, 'Show in Finder') +
      iconButton('delete', d.id, ICON.trash, 'Delete file') + iconButton('hide', d.id, ICON.close, 'Remove from list');
  }

  function confirmHtml(d) {
    if (!confirming || confirming.id !== d.id) return '';
    var del = confirming.action === 'delete';
    return '<div class="imdbmod-dl-confirm"><span>' + (del ? 'Delete this file? This can\'t be undone.' : 'Cancel and delete the partial file?') + '</span>' +
      '<button type="button" class="imdbmod-dl-link imdbmod-dl-danger" data-action="confirm" data-id="' + esc(d.id) + '">' + (del ? 'Delete' : 'Yes, cancel') + '</button>' +
      '<button type="button" class="imdbmod-dl-link" data-action="keep" data-id="' + esc(d.id) + '">' + (del ? 'Keep' : 'No') + '</button></div>';
  }

  function rowHtml(d) {
    var m = meta[d.id] || {};
    var progress = d.status === 'finished' ? 100 : Math.max(0, Math.min(100, Number(d.progress) || 0));
    var title = m.title || d.fileName || d.name || 'Video';
    return '<li class="imdbmod-dl-row imdbmod-dl-' + esc(d.status) + (d.id === focusId ? ' imdbmod-dl-focus' : '') + '" data-row="' + esc(d.id) + '">' +
      (m.poster ? '<img class="imdbmod-dl-poster" src="' + esc(m.poster) + '" alt="">' : '<div class="imdbmod-dl-poster">' + ICON.download + '</div>') +
      '<div class="imdbmod-dl-info">' +
      '<div class="imdbmod-dl-title" title="' + esc(d.fileName || title) + '">' + esc(title) + '</div>' +
      '<div class="imdbmod-dl-status">' + esc(statusLine(d)) + '</div>' +
      (d.status === 'finished' ? '' : '<div class="imdbmod-dl-bar"><span style="width:' + progress + '%"></span></div>') +
      confirmHtml(d) +
      '</div><div class="imdbmod-dl-actions">' + actions(d) + '</div></li>';
  }

  function renderPanel() {
    if (!panel) return;
    var visible = items.filter(function (d) { return !(meta[d.id] && meta[d.id].hidden); }).reverse();
    var html = '<div class="imdbmod-dl-head"><div class="imdbmod-dl-heading">Downloads</div>' +
      iconButton('folder', '', ICON.folder, 'Open downloads folder') + iconButton('close', '', ICON.close, 'Close') + '</div>';
    if (loadError) {
      html += '<div class="imdbmod-dl-empty">' + ICON.download + '<p>Downloads aren\'t available right now.</p>' +
        '<p class="imdbmod-dl-sub">Quit Stremio and open it again to turn them on.<br>(' + esc(loadError) + ')</p></div>';
    } else if (!visible.length) {
      html += '<div class="imdbmod-dl-empty">' + ICON.download + '<p>No downloads yet</p>' +
        '<p class="imdbmod-dl-sub">Play a movie or episode and click the download button in the player.</p></div>';
    } else {
      html += '<ul class="imdbmod-dl-list">' + visible.map(rowHtml).join('') + '</ul>';
    }
    if (downloadsDir && !loadError) {
      html += '<div class="imdbmod-dl-foot"><span class="imdbmod-dl-path" title="' + esc(downloadsDir) + '">' + ICON.folder +
        esc(downloadsDir.replace(/^\/Users\/[^/]+/, '~')) + '</span>' +
        '<button type="button" class="imdbmod-dl-link" data-action="change-folder">Change</button></div>' +
        '<div class="imdbmod-dl-note">Downloads keep going after you close Stremio.</div>';
    }
    var scroll = panel.querySelector('.imdbmod-dl-list');
    var top = scroll ? scroll.scrollTop : 0;
    panel.innerHTML = html;
    var list = panel.querySelector('.imdbmod-dl-list');
    if (list) list.scrollTop = top;
    if (focusId) {
      var row = panel.querySelector('[data-row="' + focusId + '"]');
      if (row && !panel.__scrolled) { row.scrollIntoView({ block: 'nearest' }); panel.__scrolled = true; }
    }
  }

  function onPanelClick(event) {
    var el = event.target.closest('[data-action]');
    if (!el) return;
    var action = el.getAttribute('data-action');
    var id = el.getAttribute('data-id');
    if (action === 'close') return closePanel();
    if (action === 'hide') { meta[id] = Object.assign(meta[id] || {}, { hidden: true }); saveMeta(); return renderPanel(); }
    // Stremio's window doesn't show browser confirm() dialogs, so confirm inside the panel.
    if (action === 'delete' || action === 'cancel') { confirming = { id: id, action: action }; return renderPanel(); }
    if (action === 'keep') { confirming = null; return renderPanel(); }
    if (action === 'confirm') { action = confirming && confirming.id === id ? confirming.action : ''; confirming = null; }
    if (action === 'change-folder') {
      toast('Choose a folder in the window that just opened.');
      return api('change-folder').then(function (r) {
        if (!r.cancelled) toast('New downloads will be saved in ' + String(r.dir).replace(/^\/Users\/[^/]+/, '~'));
        refresh();
      }, function (err) { toast(err.message); });
    }
    var op = { pause: 'pause', resume: 'resume', cancel: 'remove', delete: 'remove', reveal: 'reveal', open: 'open', folder: 'folder' }[action];
    if (!op) return;
    if (op === 'remove') {   // hide it right away; the server may take a moment to stop it
      items = items.filter(function (d) { return d.id !== id; });
      update();
    }
    api(op, id ? { id: id } : null).then(function () {
      if (op === 'remove') { delete meta[id]; saveMeta(); }
      refresh();
    }, function (err) { toast(err.message); });
  }

  function update() {
    updateNavButtons();
    updatePlayerButton();
    renderPanel();
  }

  // ---- Toast -------------------------------------------------------------------

  function toast(message) {
    var old = document.querySelector('.imdbmod-toast');
    if (old) old.remove();
    var el = document.createElement('div');
    el.className = 'imdbmod-toast';
    el.setAttribute('role', 'status');
    el.textContent = message;
    document.body.appendChild(el);
    setTimeout(function () { el.classList.add('imdbmod-toast-out'); }, 3500);
    setTimeout(function () { el.remove(); }, 4000);
  }

  // ---- Styles (Stremio's own theme variables, so it matches the app) ----------

  var style = document.createElement('style');
  style.textContent = [
    // Top bar button
    '.imdbmod-dl-nav { position: relative; display: flex; align-items: center; justify-content: center; cursor: pointer; color: var(--foreground-color-primary, #fff); }',
    '.imdbmod-dl-nav > svg { width: var(--imdbmod-icon, 1.5rem); height: var(--imdbmod-icon, 1.5rem); overflow: hidden; }',
    '.imdbmod-dl-count { position: absolute; top: .55rem; right: .45rem; min-width: 1.05rem; height: 1.05rem; padding: 0 .25rem; display: none;',
    '  border-radius: 1rem; background: var(--accent-color, #7b5bf5); color: #fff; font-size: .65rem; font-weight: 700; line-height: 1.05rem; text-align: center; }',
    '.imdbmod-dl-active .imdbmod-dl-count { display: block; animation: imdbmod-pulse 1.6s ease-in-out infinite; }',
    '.imdbmod-dl-active .imdbmod-arrow, .imdbmod-dl-player[data-status="running"] .imdbmod-arrow { animation: imdbmod-drop 1.4s ease-in-out infinite; }',
    '.imdbmod-arrow { transform-box: fill-box; }',
    '@keyframes imdbmod-drop { 0% { transform: translateY(-35%); opacity: 0; } 30% { opacity: 1; } 70% { transform: translateY(0); opacity: 1; } 100% { transform: translateY(15%); opacity: 0; } }',
    '@keyframes imdbmod-pulse { 0%, 100% { box-shadow: 0 0 0 0 color-mix(in srgb, var(--accent-color, #7b5bf5) 60%, transparent); } 50% { box-shadow: 0 0 0 .3rem transparent; } }',
    // Player button
    '.imdbmod-dl-player { display: flex; align-items: center; justify-content: center; cursor: pointer; }',
    // The glyph box is exactly the size of Stremio's other player icons; while downloading,
    // the ring fills that box and a smaller arrow / pause / tick sits inside it.
    '.imdbmod-dl-glyph { position: relative; display: flex; align-items: center; justify-content: center; width: var(--imdbmod-icon, 2rem); height: var(--imdbmod-icon, 2rem); }',
    '.imdbmod-dl-state { display: flex; align-items: center; justify-content: center; width: 100%; height: 100%; color: var(--player-foreground-color, #fff); }',
    '.imdbmod-dl-state svg { width: 100%; height: 100%; overflow: visible; }',
    '.imdbmod-dl-player:not([data-status="idle"]):not([data-status="unavailable"]) .imdbmod-dl-state svg { width: 46%; height: 46%; }',
    '.imdbmod-dl-player[data-status="running"] .imdbmod-dl-state svg path { stroke-width: 44; }',
    '.imdbmod-dl-player[data-status="unavailable"] { opacity: .35; cursor: default; }',
    '.imdbmod-ring { position: absolute; inset: 0; width: 100%; height: 100%; transform: rotate(-90deg); display: none; }',
    '.imdbmod-dl-player:not([data-status="idle"]):not([data-status="unavailable"]) .imdbmod-ring { display: block; }',
    '.imdbmod-ring circle { fill: none; stroke-width: 2.1; }',
    '.imdbmod-ring-track { stroke: rgba(255,255,255,.2); }',
    '.imdbmod-ring-fill { stroke: var(--accent-color, #7b5bf5); stroke-linecap: round; transition: stroke-dashoffset .6s ease; }',
    '.imdbmod-dl-player[data-status="finished"] .imdbmod-ring-fill { stroke: var(--success-color, #22b365); }',
    '.imdbmod-dl-player[data-status="paused"] .imdbmod-ring-fill { stroke: rgba(255,255,255,.55); }',
    // Panel (dropdown under the top bar, like Stremio's own menus)
    '.imdbmod-dl-panel { position: fixed; top: calc(var(--horizontal-nav-bar-size, 5.5rem) - .5rem); right: 1.5rem; z-index: 99999;',
    '  width: min(27rem, calc(100vw - 3rem)); max-height: calc(100vh - var(--horizontal-nav-bar-size, 5.5rem) - 1.5rem); display: flex; flex-direction: column;',
    '  border-radius: var(--border-radius, .75rem); background: var(--modal-background-color, #0f0d20); color: var(--foreground-color-primary, #fff);',
    '  box-shadow: 0 1.25rem 3rem rgba(0,0,0,.55), 0 0 0 1px rgba(255,255,255,.04); overflow: hidden; animation: imdbmod-in .16s ease-out; }',
    '.imdbmod-dl-panel.imdbmod-dl-onplayer { top: 5rem; bottom: auto; max-height: calc(100vh - 13rem); }',
    '@keyframes imdbmod-in { from { opacity: 0; transform: translateY(-.4rem); } to { opacity: 1; transform: none; } }',
    '.imdbmod-dl-head { display: flex; align-items: center; gap: .25rem; padding: 1rem 1rem .5rem 1.25rem; }',
    '.imdbmod-dl-heading { flex: 1; font-size: 1.15rem; font-weight: 600; }',
    '.imdbmod-dl-ib { display: flex; align-items: center; justify-content: center; flex: none; width: 2.25rem; height: 2.25rem; padding: 0;',
    '  border: 0; border-radius: 50%; background: transparent; color: var(--foreground-color-secondary, #cac4d0); cursor: pointer; }',
    '.imdbmod-dl-ib svg { width: 1.2rem; height: 1.2rem; }',
    '.imdbmod-dl-ib:hover, .imdbmod-dl-ib:focus-visible { background: var(--surface-background-color, rgba(255,255,255,.05)); color: var(--foreground-color-primary, #fff); outline: none; }',
    '.imdbmod-dl-ib.imdbmod-dl-accent { background: var(--accent-color, #7b5bf5); color: #fff; }',
    '.imdbmod-dl-ib.imdbmod-dl-accent:hover { filter: brightness(1.15); }',
    '.imdbmod-dl-list { list-style: none; margin: 0; padding: .25rem .5rem; overflow-y: auto; flex: 1; }',
    '.imdbmod-dl-row { display: flex; align-items: center; gap: .85rem; padding: .6rem .75rem; border-radius: calc(var(--border-radius, .75rem) - .15rem); transition: background .2s; }',
    '.imdbmod-dl-row:hover { background: var(--surface-background-color, rgba(255,255,255,.05)); }',
    '.imdbmod-dl-row.imdbmod-dl-focus { background: color-mix(in srgb, var(--accent-color, #7b5bf5) 16%, transparent); }',
    '.imdbmod-dl-poster { width: 2.8rem; height: 4.1rem; flex: none; border-radius: .45rem; object-fit: cover; background: var(--surface-background-color, rgba(255,255,255,.05));',
    '  display: flex; align-items: center; justify-content: center; color: var(--foreground-color-secondary, #cac4d0); }',
    '.imdbmod-dl-poster svg { width: 1.3rem; height: 1.3rem; opacity: .6; }',
    '.imdbmod-dl-info { flex: 1; min-width: 0; }',
    '.imdbmod-dl-title { font-size: .95rem; font-weight: 500; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-dl-status { margin-top: .2rem; font-size: .78rem; color: var(--foreground-color-secondary, #cac4d0); opacity: .85; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-dl-error .imdbmod-dl-status { color: var(--danger-color, #dc2626); opacity: 1; }',
    '.imdbmod-dl-bar { height: .22rem; margin-top: .5rem; border-radius: 1rem; background: rgba(255,255,255,.1); overflow: hidden; }',
    '.imdbmod-dl-bar span { display: block; height: 100%; border-radius: 1rem; background: var(--accent-color, #7b5bf5); transition: width .6s ease; }',
    '.imdbmod-dl-paused .imdbmod-dl-bar span { background: rgba(255,255,255,.4); }',
    '.imdbmod-dl-error .imdbmod-dl-bar span { background: var(--danger-color, #dc2626); }',
    '.imdbmod-dl-actions { display: flex; gap: .15rem; flex: none; }',
    '.imdbmod-dl-empty { padding: 2rem 1.5rem 2.25rem; text-align: center; color: var(--foreground-color-secondary, #cac4d0); }',
    '.imdbmod-dl-empty > svg { width: 2.5rem; height: 2.5rem; opacity: .5; }',
    '.imdbmod-dl-empty p { margin: .6rem 0 0; color: var(--foreground-color-primary, #fff); font-weight: 500; }',
    '.imdbmod-dl-empty p.imdbmod-dl-sub { margin-top: .35rem; font-size: .85rem; font-weight: 400; color: var(--foreground-color-secondary, #cac4d0); line-height: 1.45; }',
    '.imdbmod-dl-foot { display: flex; align-items: center; gap: .75rem; margin-top: .25rem; padding: .8rem 1.25rem .2rem; border-top: 1px solid rgba(255,255,255,.06); font-size: .8rem; }',
    '.imdbmod-dl-path { flex: 1; min-width: 0; display: flex; align-items: center; gap: .45rem; color: var(--foreground-color-secondary, #cac4d0); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-dl-path svg { width: 1rem; height: 1rem; flex: none; opacity: .7; }',
    '.imdbmod-dl-link { flex: none; padding: .35rem .8rem; border: 0; border-radius: 2rem; background: var(--surface-background-color, rgba(255,255,255,.05));',
    '  color: var(--foreground-color-primary, #fff); font: inherit; font-weight: 600; cursor: pointer; }',
    '.imdbmod-dl-link:hover, .imdbmod-dl-link:focus-visible { background: rgba(255,255,255,.12); outline: none; }',
    '.imdbmod-dl-confirm { display: flex; align-items: center; flex-wrap: wrap; gap: .4rem; margin-top: .55rem; font-size: .8rem; }',
    '.imdbmod-dl-confirm span { flex: 1 1 100%; color: var(--foreground-color-primary, #fff); }',
    '.imdbmod-dl-confirm .imdbmod-dl-link { padding: .3rem .8rem; font-size: .78rem; }',
    '.imdbmod-dl-link.imdbmod-dl-danger { background: var(--danger-color, #dc2626); color: #fff; }',
    '.imdbmod-dl-note { padding: .35rem 1.25rem 1rem; font-size: .75rem; color: var(--foreground-color-secondary, #cac4d0); opacity: .7; }',
    // Toast
    '.imdbmod-toast { position: fixed; left: 50%; bottom: 2rem; z-index: 100000; transform: translateX(-50%); max-width: 90vw;',
    '  padding: .8rem 1.25rem; border-radius: var(--border-radius, .75rem); background: var(--modal-background-color, #0f0d20);',
    '  color: var(--foreground-color-primary, #fff); box-shadow: 0 .75rem 2rem rgba(0,0,0,.5); font-size: .95rem; transition: opacity .4s; animation: imdbmod-in .16s ease-out; }',
    '.imdbmod-toast-out { opacity: 0; }'
  ].join('\n');
  document.documentElement.appendChild(style);

  // ---- Keep buttons in place and progress fresh --------------------------------

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(function () {
      scheduled = false;
      addNavButtons();
      if (isPlayer()) addPlayerButton();
    });
  }
  function start() {
    new MutationObserver(function (mutations) {
      // Ignore changes inside our own panel / buttons.
      for (var i = 0; i < mutations.length; i++) {
        var t = mutations[i].target;
        if (!(t.closest && t.closest('.imdbmod-dl-panel, .imdbmod-dl-nav, .imdbmod-dl-player, .imdbmod-toast'))) return schedule();
      }
    }).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    schedule();
    refresh();
    // Every second while the panel is open or something is downloading, otherwise every 5 s.
    var tick = 0;
    setInterval(function () {
      tick++;
      var busy = panel || items.some(function (d) { return d.status === 'running'; });
      if (busy || tick % 5 === 0) refresh();
    }, 1000);
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
