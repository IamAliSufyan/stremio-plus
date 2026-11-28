// More Stremio Plus features (served together with mod.js and downloads.js):
// - Board: hide and reorder the home rows ("Edit home rows" at the end of the Board).
// - Title page: "More like this", titles that share its genres, best rated first.
// - Player (Stremio's Mac app, which plays with mpv): audio delay and night mode.
(function () {
  if (window.__imdbFeatures) return;
  window.__imdbFeatures = true;

  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  function svg(paths) {
    return '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' + paths + '</svg>';
  }
  var ICON = {
    up: svg('<path d="m18 15-6-6-6 6"/>'),
    down: svg('<path d="m6 9 6 6 6-6"/>'),
    rows: svg('<path d="M3 6h18M3 12h18M3 18h18"/>'),
    similar: svg('<rect x="3" y="3" width="7" height="9" rx="1.5"/><rect x="14" y="3" width="7" height="9" rx="1.5"/><path d="M3 17h7M14 17h7M3 21h5M14 21h5"/>'),
    audio: svg('<path d="M2 10v4M6 6v12M10 3v18M14 8v8M18 5v14M22 10v4"/>'),
  };

  function dialog(className, html, onClick) {
    var overlay = document.createElement('div');
    overlay.className = 'imdbmod-modal ' + className;
    overlay.setAttribute('role', 'dialog');
    overlay.setAttribute('aria-modal', 'true');
    overlay.innerHTML = '<div class="imdbmod-modal-box">' + html + '</div>';
    overlay.addEventListener('click', function (e) {
      if (e.target === overlay || e.target.closest('[data-close]')) return close();
      onClick(e);
    });
    function close() { overlay.remove(); document.removeEventListener('keydown', onKey, true); }
    function onKey(e) { if (e.key === 'Escape') { e.stopPropagation(); close(); } }
    document.addEventListener('keydown', onKey, true);
    document.body.appendChild(overlay);
    overlay.close = close;
    return overlay;
  }

  // ---- Board: hide and reorder rows ------------------------------------------------
  // Rows are matched by their title ("Popular - Movie"). Order uses CSS `order` on the
  // Board's list, so Stremio's own list is left alone.

  var ROWS_KEY = 'imdbmod.boardRows';
  var rowPrefs = { order: [], hidden: [] };
  try { Object.assign(rowPrefs, JSON.parse(localStorage.getItem(ROWS_KEY)) || {}); } catch (e) {}
  function saveRows() { localStorage.setItem(ROWS_KEY, JSON.stringify(rowPrefs)); }

  function isBoard() { return /^#\/?(\?.*)?$/.test(location.hash || '#/'); }
  function boardList() { return document.querySelector('[class*="board-content-"]:not([class*="container"])'); }
  function boardRows(list) {
    return Array.prototype.filter.call(list.children, function (el) { return /\bboard-row-/.test(el.className); });
  }
  function rowTitle(row) {
    var t = row.querySelector('[class*="title-container"]');
    return t ? t.textContent.trim() : '';
  }

  function applyRows() {
    var list = boardList();
    if (!list) return;
    var custom = rowPrefs.order.length > 0;
    list.classList.toggle('imdbmod-rows-ordered', custom);
    boardRows(list).forEach(function (row, i) {
      var title = rowTitle(row);
      var hide = !!title && rowPrefs.hidden.indexOf(title) >= 0;
      if (hide !== row.hasAttribute('data-imdbmod-rowhidden')) {
        if (hide) row.setAttribute('data-imdbmod-rowhidden', ''); else row.removeAttribute('data-imdbmod-rowhidden');
      }
      var at = rowPrefs.order.indexOf(title);
      var order = custom ? String(at >= 0 ? at + 1 : 1000 + i) : '';
      if (row.style.order !== order) row.style.order = order;
    });
    if (!list.querySelector(':scope > .imdbmod-rows-edit')) {
      var button = document.createElement('button');
      button.type = 'button';
      button.className = 'imdbmod-rows-edit';
      button.innerHTML = ICON.rows + '<span>Edit home rows</span>';
      button.addEventListener('click', openRowsEditor);
      list.appendChild(button);
    }
  }

  // Every row in the order shown, hidden ones included.
  function rowsInOrder() {
    var list = boardList();
    var titles = list ? boardRows(list).map(rowTitle).filter(Boolean) : [];
    titles = titles.filter(function (t, i) { return titles.indexOf(t) === i; });
    var ordered = rowPrefs.order.filter(function (t) { return titles.indexOf(t) >= 0; });
    return ordered.concat(titles.filter(function (t) { return ordered.indexOf(t) < 0; }));
  }

  function openRowsEditor() {
    var titles = rowsInOrder();
    function render() {
      return '<h2>Home rows</h2><p class="imdbmod-modal-sub">Untick a row to hide it. Use the arrows to move it.</p><ul class="imdbmod-rows-list">' +
        titles.map(function (t, i) {
          var shown = rowPrefs.hidden.indexOf(t) < 0;
          return '<li><label><input type="checkbox" data-row="' + i + '"' + (shown ? ' checked' : '') + '><span>' + esc(t) + '</span></label>' +
            '<button type="button" class="imdbmod-icon-btn" data-move="-1" data-row="' + i + '" aria-label="Move up"' + (i === 0 ? ' disabled' : '') + '>' + ICON.up + '</button>' +
            '<button type="button" class="imdbmod-icon-btn" data-move="1" data-row="' + i + '" aria-label="Move down"' + (i === titles.length - 1 ? ' disabled' : '') + '>' + ICON.down + '</button></li>';
        }).join('') + '</ul><div class="imdbmod-modal-buttons"><button type="button" class="imdbmod-pill imdbmod-pill-muted" data-reset>Reset</button>' +
        '<button type="button" class="imdbmod-pill imdbmod-pill-accent" data-close>Done</button></div>';
    }
    var box = dialog('imdbmod-rows-dialog', render(), function (e) {
      var move = e.target.closest('[data-move]');
      if (move) {
        var i = +move.getAttribute('data-row'), j = i + +move.getAttribute('data-move');
        var t = titles[i]; titles[i] = titles[j]; titles[j] = t;
        rowPrefs.order = titles.slice();
      } else if (e.target.closest('[data-reset]')) {
        rowPrefs = { order: [], hidden: [] };
        titles = rowsInOrder();
      } else {
        return;
      }
      saveRows();
      applyRows();
      box.querySelector('.imdbmod-modal-box').innerHTML = render();
      if (move) {
        var again = box.querySelector('[data-move="' + move.getAttribute('data-move') + '"][data-row="' + j + '"]');
        if (again && !again.disabled) again.focus();
      }
    });
    box.addEventListener('change', function (e) {
      var t = titles[+e.target.getAttribute('data-row')];
      rowPrefs.hidden = rowPrefs.hidden.filter(function (x) { return x !== t; });
      if (!e.target.checked) rowPrefs.hidden.push(t);
      saveRows();
      applyRows();
    });
  }

  // ---- Title page: More like this ---------------------------------------------------
  // Titles from Cinemeta's Popular and Featured lists for this title's genres,
  // ranked by shared genres, IMDb rating and how close the year is.

  var CINEMETA = 'https://v3-cinemeta.strem.io';
  function detailRoute() {
    var m = location.hash.match(/^#\/detail\/(movie|series)\/(tt\d+)/);
    return m ? { type: m[1], id: m[2] } : null;
  }
  function genresOf(m) { return Array.isArray(m.genres) ? m.genres : Array.isArray(m.genre) ? m.genre : []; }

  function addSimilarButton() {
    var route = detailRoute();
    var old = document.querySelector('.imdbmod-similar');
    var box = route && Array.prototype.filter.call(document.querySelectorAll('[class*="secondary-"]'), function (el) {
      return el.querySelector(':scope > [role="group"]');
    })[0];
    if (!box) { if (old) old.remove(); return; }
    if (box.querySelector(':scope > .imdbmod-similar')) return;
    if (old) old.remove();
    var sample = box.querySelector(':scope > a[title], :scope > [class*="button-"]');
    var labelClass = (box.querySelector('[class*="label-"]') || {}).className || '';
    var button = document.createElement('div');
    button.className = (sample ? sample.className.split(' ').slice(0, 2).join(' ') + ' ' : '') + 'imdbmod-similar';
    button.setAttribute('role', 'button');
    button.tabIndex = 0;
    button.title = 'More like this';
    button.innerHTML = ICON.similar + '<div class="' + esc(labelClass) + '">More like this</div>';
    button.addEventListener('click', openSimilar);
    button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openSimilar(); } });
    box.insertBefore(button, box.querySelector(':scope > [role="group"]'));
  }

  function getJson(url) { return fetch(url).then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); }); }

  function openSimilar() {
    var route = detailRoute();
    if (!route) return;
    var box = dialog('imdbmod-similar-dialog', '<h2>More like this</h2><p class="imdbmod-modal-sub"><span class="imdbmod-spin"></span>Finding titles…</p>', function (e) {
      var item = e.target.closest('[data-go]');
      if (item) { box.close(); location.hash = item.getAttribute('data-go'); }
    });
    var inner = box.querySelector('.imdbmod-modal-box');
    getJson(CINEMETA + '/meta/' + route.type + '/' + route.id + '.json').then(function (body) {
      var me = body.meta || {};
      var genres = genresOf(me).slice(0, 2);
      if (!genres.length) throw new Error('no genres');
      var year = parseInt(me.year || me.releaseInfo, 10) || 0;
      var urls = [];
      genres.forEach(function (g) {
        ['top', 'imdbRating'].forEach(function (list) {
          urls.push(CINEMETA + '/catalog/' + route.type + '/' + list + '/genre=' + encodeURIComponent(g) + '.json');
        });
      });
      return Promise.all(urls.map(function (u) { return getJson(u).then(function (b) { return b.metas || []; }, function () { return []; }); }))
        .then(function (lists) {
          var mine = genresOf(me);
          var seen = {};
          var picks = [];
          lists.forEach(function (list) {
            list.forEach(function (m) {
              if (!m || !m.id || m.id === route.id || seen[m.id]) return;
              seen[m.id] = true;
              var shared = genresOf(m).filter(function (g) { return mine.indexOf(g) >= 0; }).length;
              var rating = parseFloat(m.imdbRating) || 0;
              var y = parseInt(m.year || m.releaseInfo, 10) || 0;
              var score = shared * 3 + rating - (year && y ? Math.abs(year - y) / 15 : 1);
              picks.push({ m: m, score: score, rating: rating, year: y });
            });
          });
          picks.sort(function (a, b) { return b.score - a.score; });
          picks = picks.slice(0, 18);
          inner.innerHTML = '<div class="imdbmod-modal-head"><h2>More like this</h2><button type="button" class="imdbmod-icon-btn" data-close aria-label="Close">' +
            svg('<path d="M18 6 6 18M6 6l12 12"/>') + '</button></div><p class="imdbmod-modal-sub">' + esc(genres.join(' and ')) + ' titles, best matches first.</p>' +
            (picks.length ? '<div class="imdbmod-similar-grid">' + picks.map(function (p) {
              return '<button type="button" class="imdbmod-similar-item" data-go="#/detail/' + route.type + '/' + esc(p.m.id) + '" title="' + esc(p.m.name) + '">' +
                '<span class="imdbmod-similar-poster">' + (p.m.poster ? '<img src="' + esc(p.m.poster) + '" alt="" loading="lazy">' : '') +
                (p.rating ? '<span class="imdbmod-badge">★ ' + p.rating.toFixed(1) + '</span>' : '') + '</span>' +
                '<span class="imdbmod-similar-name">' + esc(p.m.name) + '</span><span class="imdbmod-similar-year">' + (p.year || '') + '</span></button>';
            }).join('') + '</div>' : '<p class="imdbmod-modal-sub">Nothing found.</p>');
        });
    }).catch(function () {
      inner.innerHTML = '<h2>More like this</h2><p class="imdbmod-modal-sub">Couldn\'t load suggestions for this title.</p>' +
        '<div class="imdbmod-modal-buttons"><button type="button" class="imdbmod-pill" data-close>Close</button></div>';
    });
  }

  // ---- Player: audio delay and night mode ---------------------------------------------
  // Stremio's Mac app plays with mpv and lets its page send mpv commands through
  // chrome.webview (the same way Stremio's own player does). A change only shows as
  // done once mpv reports the new value back.

  var NIGHT_KEY = 'imdbmod.nightMode';
  var NIGHT_FILTER = '@plusnight:lavfi=[dynaudnorm=f=200:g=21:m=8]';   // evens out loud and quiet sounds
  var audio = { delay: 0, night: localStorage.getItem(NIGHT_KEY) === '1', observing: false };
  var popover = null;
  var lastPlayer = '';
  var waiting = {};                                // mpv property -> time we asked it to change
  var unconfirmed = false;

  function ipc() { return window.chrome && window.chrome.webview; }
  function isPlayer() { return /^#\/player\//.test(location.hash); }
  function mpv(method, arg) {
    var channel = ipc();
    if (channel) channel.postMessage(JSON.stringify({ id: 0, type: 6, args: [method, arg] }));
  }

  function onShellMessage(event) {
    var msg;
    try { msg = typeof event.data === 'string' ? JSON.parse(event.data) : event.data; } catch (e) { return; }
    var args = msg && msg.args;
    if (!Array.isArray(args) || args[0] !== 'mpv-prop-change' || !args[1]) return;
    var name = args[1].name;
    if (name !== 'audio-delay' && name !== 'af') return;
    delete waiting[name];
    unconfirmed = false;
    renderAudio();
  }
  function observe() {
    var channel = ipc();
    if (!channel || audio.observing) return;
    audio.observing = true;
    channel.addEventListener('message', onShellMessage);
    mpv('mpv-observe-prop', 'audio-delay');
    mpv('mpv-observe-prop', 'af');
  }
  function expectReply(name) {
    var at = waiting[name] = Date.now();
    setTimeout(function () {
      if (waiting[name] === at) { unconfirmed = true; renderAudio(); }
    }, 2000);
  }
  function setDelay(seconds) {
    audio.delay = Math.max(-5, Math.min(5, Math.round(seconds * 20) / 20));
    mpv('mpv-set-prop', ['audio-delay', audio.delay]);
    expectReply('audio-delay');
    renderAudio();
  }
  function setNight(on) {
    audio.night = on;
    localStorage.setItem(NIGHT_KEY, on ? '1' : '0');
    mpv('mpv-command', on ? ['af', 'add', NIGHT_FILTER] : ['af', 'remove', '@plusnight']);
    expectReply('af');
    renderAudio();
  }

  function addAudioButton() {
    if (!ipc()) return;                             // only in Stremio's app, not in a browser
    observe();
    // A new video: audio delay starts at 0 again; night mode carries over.
    if (location.hash !== lastPlayer) {
      lastPlayer = location.hash;
      if (audio.delay) setDelay(0);
      if (audio.night) setTimeout(function () { mpv('mpv-command', ['af', 'add', NIGHT_FILTER]); }, 1500);
    }
    var bar = document.querySelector('[class*="control-bar-buttons-container"]');
    if (!bar || bar.querySelector('.imdbmod-audio-btn')) return;
    var sample = bar.querySelector('[class*="control-bar-button"]:not(.imdbmod-dl-player)');
    var button = document.createElement('div');
    button.className = (sample ? sample.className.split(' ')[0] + ' ' : '') + 'imdbmod-audio-btn';
    button.setAttribute('role', 'button');
    button.tabIndex = 0;
    button.title = 'Audio delay and night mode';
    button.innerHTML = ICON.audio;
    var size = sample && sample.querySelector('svg') ? sample.querySelector('svg').getBoundingClientRect().width : 0;
    if (size > 0) button.style.setProperty('--imdbmod-icon', size.toFixed(2) + 'px');
    button.addEventListener('click', function (e) { e.stopPropagation(); popover ? closeAudio() : openAudio(); });
    button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); button.click(); } });
    var before = bar.querySelector('.imdbmod-dl-player') || bar.querySelector('[class*="control-bar-buttons-menu-button"]');
    bar.insertBefore(button, before || null);
  }

  function openAudio() {
    popover = document.createElement('div');
    popover.className = 'imdbmod-audio';
    popover.setAttribute('role', 'dialog');
    popover.setAttribute('aria-label', 'Audio');
    popover.addEventListener('click', function (e) {
      e.stopPropagation();
      var b = e.target.closest('[data-audio]');
      if (!b) return;
      var what = b.getAttribute('data-audio');
      if (what === 'minus') setDelay(audio.delay - 0.05);
      if (what === 'plus') setDelay(audio.delay + 0.05);
      if (what === 'reset') setDelay(0);
      if (what === 'night') setNight(!audio.night);
    });
    document.body.appendChild(popover);
    document.addEventListener('mousedown', outsideAudio, true);
    renderAudio();
  }
  function closeAudio() {
    if (popover) popover.remove();
    popover = null;
    document.removeEventListener('mousedown', outsideAudio, true);
  }
  function outsideAudio(e) { if (popover && !popover.contains(e.target) && !e.target.closest('.imdbmod-audio-btn')) closeAudio(); }

  function renderAudio() {
    if (!popover) return;
    var ms = Math.round(audio.delay * 1000);
    var label = ms === 0 ? 'In sync' : (ms > 0 ? 'Audio ' + ms + ' ms later' : 'Audio ' + -ms + ' ms earlier');
    popover.innerHTML = '<div class="imdbmod-audio-row"><div><div class="imdbmod-audio-title">Audio delay</div><div class="imdbmod-audio-sub">' + esc(label) + '</div></div>' +
      '<div class="imdbmod-audio-steps"><button type="button" class="imdbmod-icon-btn" data-audio="minus" aria-label="Audio 50 ms earlier">−</button>' +
      '<span>' + (ms > 0 ? '+' : '') + ms + ' ms</span><button type="button" class="imdbmod-icon-btn" data-audio="plus" aria-label="Audio 50 ms later">+</button></div></div>' +
      (ms ? '<button type="button" class="imdbmod-audio-link" data-audio="reset">Reset to 0</button>' : '') +
      '<div class="imdbmod-audio-row"><div><div class="imdbmod-audio-title">Night mode</div><div class="imdbmod-audio-sub">Quiet dialogue louder, loud scenes softer</div></div>' +
      '<button type="button" class="imdbmod-switch" role="switch" aria-checked="' + audio.night + '" data-audio="night" aria-label="Night mode"><span></span></button></div>' +
      (unconfirmed ? '<p class="imdbmod-audio-warn">Stremio\'s player didn\'t confirm this change, so it may not work in this version of Stremio.</p>' : '');
  }

  // ---- Styles -----------------------------------------------------------------------

  var style = document.createElement('style');
  style.textContent = [
    '.imdbmod-modal { position: fixed; inset: 0; z-index: 99999; display: flex; align-items: center; justify-content: center; background: rgba(0,0,0,.55); animation: imdbmod-in .16s ease-out; }',
    '.imdbmod-modal-box { width: min(30rem, calc(100vw - 3rem)); max-height: calc(100vh - 4rem); display: flex; flex-direction: column; padding: 1.5rem; overflow: hidden;',
    '  border-radius: var(--border-radius, .75rem); background: var(--modal-background-color, #0f0d20); color: var(--foreground-color-primary, #fff); box-shadow: 0 1.25rem 3rem rgba(0,0,0,.55); }',
    '.imdbmod-modal h2 { margin: 0; font-size: 1.2rem; font-weight: 600; }',
    '.imdbmod-modal-head { display: flex; align-items: center; justify-content: space-between; }',
    '.imdbmod-modal-sub { display: flex; align-items: center; gap: .6rem; margin: .5rem 0 0; font-size: .85rem; color: var(--foreground-color-secondary, #cac4d0); }',
    '.imdbmod-modal-buttons { display: flex; justify-content: flex-end; gap: .5rem; margin-top: 1.25rem; }',
    '.imdbmod-spin { flex: none; width: 1rem; height: 1rem; border-radius: 50%; border: 2px solid rgba(255,255,255,.2); border-top-color: var(--accent-color, #7b5bf5); animation: imdbmod-spin .8s linear infinite; }',
    '@keyframes imdbmod-spin { to { transform: rotate(360deg); } }',
    '@keyframes imdbmod-in { from { opacity: 0; transform: translateY(-.4rem); } to { opacity: 1; transform: none; } }',
    '.imdbmod-pill { padding: .55rem 1.1rem; border: 0; border-radius: 2rem; cursor: pointer; font: inherit; font-size: .9rem; font-weight: 600;',
    '  background: var(--surface-background-color, rgba(255,255,255,.05)); color: var(--foreground-color-primary, #fff); }',
    '.imdbmod-pill:hover, .imdbmod-pill:focus-visible { background: rgba(255,255,255,.12); outline: none; }',
    '.imdbmod-pill-muted { background: transparent; color: var(--foreground-color-secondary, #cac4d0); }',
    '.imdbmod-pill-accent, .imdbmod-pill-accent:hover { background: var(--accent-color, #7b5bf5); color: #fff; }',
    '.imdbmod-icon-btn { display: flex; align-items: center; justify-content: center; flex: none; width: 2rem; height: 2rem; padding: 0; border: 0; border-radius: 50%;',
    '  background: transparent; color: var(--foreground-color-secondary, #cac4d0); cursor: pointer; font: inherit; font-size: 1.2rem; }',
    '.imdbmod-icon-btn svg { width: 1.1rem; height: 1.1rem; }',
    '.imdbmod-icon-btn:hover:not(:disabled), .imdbmod-icon-btn:focus-visible { background: var(--surface-background-color, rgba(255,255,255,.08)); color: var(--foreground-color-primary, #fff); outline: none; }',
    '.imdbmod-icon-btn:disabled { opacity: .25; cursor: default; }',
    // Board rows
    '.imdbmod-rows-ordered { display: flex !important; flex-direction: column; }',
    '.imdbmod-rows-ordered > [class*="board-spotlight"] { order: -1; }',
    '.imdbmod-rows-ordered > [class*="board-row"] + [class*="board-row"] { margin-top: 0 !important; }',
    '[data-imdbmod-rowhidden] { display: none !important; }',
    '.imdbmod-rows-edit { order: 99999; display: flex; align-items: center; gap: .5rem; margin: .5rem auto 2rem; padding: .7rem 1.3rem; border: 0; border-radius: 3rem; cursor: pointer;',
    '  background: var(--surface-background-color, rgba(255,255,255,.05)); color: var(--foreground-color-secondary, #cac4d0); font: inherit; font-size: .9rem; font-weight: 600; }',
    '.imdbmod-rows-edit svg { width: 1.1rem; height: 1.1rem; }',
    '.imdbmod-rows-edit:hover, .imdbmod-rows-edit:focus-visible { background: rgba(255,255,255,.12); color: var(--foreground-color-primary, #fff); outline: none; }',
    '.imdbmod-rows-list { list-style: none; margin: 1rem 0 0; padding: 0; overflow-y: auto; border-top: 1px solid rgba(255,255,255,.06); }',
    '.imdbmod-rows-list li { display: flex; align-items: center; gap: .25rem; padding: .35rem 0; border-bottom: 1px solid rgba(255,255,255,.06); }',
    '.imdbmod-rows-list label { flex: 1; min-width: 0; display: flex; align-items: center; gap: .75rem; cursor: pointer; font-size: .9rem; }',
    '.imdbmod-rows-list label span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    // Stremio turns off the native checkbox look, so draw one (same as the source Sort by list).
    '.imdbmod-rows-list input { -webkit-appearance: none; appearance: none; flex: none; width: 1.25rem; height: 1.25rem; margin: 0; border-radius: .3rem; cursor: pointer;',
    '  border: 2px solid color-mix(in srgb, var(--foreground-color-primary, #fff) 40%, transparent); background: transparent no-repeat center / .85rem; }',
    '.imdbmod-rows-list input:checked { border-color: var(--action-background-color, #22b365); background-color: var(--action-background-color, #22b365);',
    '  background-image: url("data:image/svg+xml,%3Csvg xmlns=%27http://www.w3.org/2000/svg%27 viewBox=%270 0 24 24%27 fill=%27none%27 stroke=%27%23fff%27 stroke-width=%273.5%27 stroke-linecap=%27round%27 stroke-linejoin=%27round%27%3E%3Cpath d=%27M20 6 9 17l-5-5%27/%3E%3C/svg%3E"); }',
    '.imdbmod-rows-list input:focus-visible { outline: 2px solid var(--accent-color, #7b5bf5); outline-offset: 2px; }',
    '.imdbmod-rows-list input:not(:checked) + span { opacity: .5; }',
    // More like this
    '.imdbmod-similar { cursor: pointer; }',
    '.imdbmod-similar > svg { width: 1.5rem; height: 1.5rem; flex: none; }',
    '.imdbmod-similar-dialog .imdbmod-modal-box { width: min(46rem, calc(100vw - 3rem)); }',
    '.imdbmod-similar-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(7rem, 1fr)); gap: 1rem .75rem; margin-top: 1rem; overflow-y: auto; padding: .25rem; }',
    '.imdbmod-similar-item { display: flex; flex-direction: column; gap: .3rem; padding: 0; border: 0; background: none; color: inherit; font: inherit; text-align: left; cursor: pointer; }',
    '.imdbmod-similar-poster { position: relative; display: block; aspect-ratio: 2 / 3; border-radius: .5rem; overflow: hidden; background: var(--surface-background-color, rgba(255,255,255,.05)); }',
    '.imdbmod-similar-poster img { width: 100%; height: 100%; object-fit: cover; display: block; }',
    '.imdbmod-similar-item:hover .imdbmod-similar-poster, .imdbmod-similar-item:focus-visible .imdbmod-similar-poster { box-shadow: 0 0 0 2px var(--accent-color, #7b5bf5); }',
    '.imdbmod-similar-item:focus-visible { outline: none; }',
    '.imdbmod-similar-name { font-size: .8rem; font-weight: 500; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-similar-year { font-size: .75rem; color: var(--foreground-color-secondary, #cac4d0); margin-top: -.2rem; }',
    // Player audio
    '.imdbmod-audio-btn { display: flex; align-items: center; justify-content: center; cursor: pointer; color: var(--player-foreground-color, #fff); }',
    '.imdbmod-audio-btn svg { width: var(--imdbmod-icon, 1.5rem); height: var(--imdbmod-icon, 1.5rem); }',
    '.imdbmod-audio { position: fixed; right: 1.5rem; bottom: 6.5rem; z-index: 99999; width: min(21rem, calc(100vw - 3rem)); padding: .5rem 1.25rem 1rem;',
    '  border-radius: var(--border-radius, .75rem); background: var(--modal-background-color, #0f0d20); color: var(--foreground-color-primary, #fff); box-shadow: 0 1.25rem 3rem rgba(0,0,0,.55); animation: imdbmod-in .16s ease-out; }',
    '.imdbmod-audio-row { display: flex; align-items: center; justify-content: space-between; gap: 1rem; padding-top: .75rem; }',
    '.imdbmod-audio-title { font-size: .95rem; font-weight: 600; }',
    '.imdbmod-audio-sub { margin-top: .15rem; font-size: .78rem; color: var(--foreground-color-secondary, #cac4d0); }',
    '.imdbmod-audio-steps { display: flex; align-items: center; gap: .25rem; font-size: .85rem; font-variant-numeric: tabular-nums; }',
    '.imdbmod-audio-steps span { min-width: 4.2rem; text-align: center; }',
    '.imdbmod-audio-link { margin-top: .35rem; padding: 0; border: 0; background: none; cursor: pointer; font: inherit; font-size: .78rem; font-weight: 600; color: var(--accent-color, #7b5bf5); }',
    '.imdbmod-switch { position: relative; flex: none; width: 2.6rem; height: 1.5rem; padding: 0; border: 0; border-radius: 1rem; cursor: pointer; background: rgba(255,255,255,.2); transition: background .15s; }',
    '.imdbmod-switch span { position: absolute; top: .2rem; left: .2rem; width: 1.1rem; height: 1.1rem; border-radius: 50%; background: #fff; transition: transform .15s; }',
    '.imdbmod-switch[aria-checked="true"] { background: var(--accent-color, #7b5bf5); }',
    '.imdbmod-switch[aria-checked="true"] span { transform: translateX(1.1rem); }',
    '.imdbmod-switch:focus-visible { outline: 2px solid #fff; outline-offset: 2px; }',
    '.imdbmod-audio-warn { margin: .85rem 0 0; font-size: .78rem; line-height: 1.45; color: var(--foreground-color-secondary, #cac4d0); }'
  ].join('\n');
  document.documentElement.appendChild(style);

  // ---- Keep everything in place ------------------------------------------------------

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(function () {
      scheduled = false;
      if (isBoard()) applyRows();
      addSimilarButton();
      if (isPlayer()) addAudioButton(); else if (popover) closeAudio();
    });
  }
  function start() {
    new MutationObserver(function (mutations) {
      for (var i = 0; i < mutations.length; i++) {
        var t = mutations[i].target;
        if (!(t.closest && t.closest('.imdbmod-modal, .imdbmod-audio, .imdbmod-rows-edit, .imdbmod-similar, .imdbmod-audio-btn'))) return schedule();
      }
    }).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    schedule();
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
