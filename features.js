// More Stremio Plus features (served together with mod.js and downloads.js):
// - Board: hide and reorder the home rows ("Edit home rows" at the end of the Board).
// - Title page: a "More like this" row under the title's details.
// - Player (Stremio's Mac app, which plays with mpv): audio delay and night mode.
// Also the shared look for our dialogs, buttons, checkboxes and switches, copied
// from Stremio's own components (ModalDialog, Checkbox, Toggle) and its theme variables.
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
    left: svg('<path d="m15 18-6-6 6-6"/>'),
    right: svg('<path d="m9 18 6-6-6-6"/>'),
    close: svg('<path d="M18 6 6 18M6 6l12 12"/>'),
    rows: svg('<path d="M3 6h18M3 12h18M3 18h18"/>'),
    audio: svg('<path d="M2 10v4M6 6v12M10 3v18M14 8v8M18 5v14M22 10v4"/>'),
  };

  // A dialog in Stremio's ModalDialog layout: close button, title row, body, buttons.
  // window.imdbmodDialog is shared with mod.js and downloads.js.
  function dialog(className, html, onClick) {
    var overlay = document.createElement('div');
    overlay.className = 'imdbmod-modal ' + (className || '');
    overlay.setAttribute('role', 'dialog');
    overlay.setAttribute('aria-modal', 'true');
    overlay.innerHTML = '<div class="imdbmod-modal-box"><button type="button" class="imdbmod-modal-close" data-close aria-label="Close">' + ICON.close + '</button>' +
      '<div class="imdbmod-modal-content">' + html + '</div></div>';
    overlay.addEventListener('click', function (e) {
      if (e.target === overlay || e.target.closest('[data-close]')) return close();
      if (onClick) onClick(e);
    });
    function close() {
      overlay.remove();
      document.removeEventListener('keydown', onKey, true);
      if (overlay.onclose) overlay.onclose();
    }
    function onKey(e) { if (e.key === 'Escape') { e.stopPropagation(); close(); } }
    document.addEventListener('keydown', onKey, true);
    document.body.appendChild(overlay);
    overlay.close = close;
    overlay.setContent = function (inner) { overlay.querySelector('.imdbmod-modal-content').innerHTML = inner; };
    // Focus the dialog itself (like Stremio's), so no button shows a focus ring until Tab.
    var box = overlay.querySelector('.imdbmod-modal-box');
    box.tabIndex = -1;
    box.style.outline = 'none';
    box.focus();
    return overlay;
  }
  window.imdbmodDialog = dialog;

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
    var existing = list.querySelector(':scope > .imdbmod-rows-edit');
    if (existing && list.lastElementChild !== existing) list.appendChild(existing);   // Stremio adds rows after it: keep it last
    if (!existing) {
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

  function checkbox(on, attrs) {
    return '<span class="imdbmod-check' + (on ? ' imdbmod-checked' : '') + '" role="checkbox" tabindex="0" aria-checked="' + on + '" ' + attrs + '>' +
      svg('<path d="M20 6 9 17l-5-5"/>') + '</span>';
  }

  function openRowsEditor() {
    var titles = rowsInOrder();
    function render() {
      return '<div class="imdbmod-modal-title">Home rows</div><div class="imdbmod-modal-body"><p class="imdbmod-muted">Untick a row to hide it. Use the arrows to move it.</p>' +
        '<ul class="imdbmod-rows-list">' + titles.map(function (t, i) {
          var shown = rowPrefs.hidden.indexOf(t) < 0;
          return '<li' + (shown ? '' : ' class="imdbmod-off"') + '>' + checkbox(shown, 'data-row="' + i + '" aria-label="Show ' + esc(t) + '"') +
            '<span class="imdbmod-rows-name" data-toggle="' + i + '">' + esc(t) + '</span>' +
            '<button type="button" class="imdbmod-round" data-move="-1" data-row="' + i + '" aria-label="Move up"' + (i === 0 ? ' disabled' : '') + '>' + ICON.up + '</button>' +
            '<button type="button" class="imdbmod-round" data-move="1" data-row="' + i + '" aria-label="Move down"' + (i === titles.length - 1 ? ' disabled' : '') + '>' + ICON.down + '</button></li>';
        }).join('') + '</ul></div><div class="imdbmod-modal-buttons"><button type="button" class="imdbmod-action imdbmod-action-secondary" data-reset>Reset</button>' +
        '<button type="button" class="imdbmod-action" data-close>Done</button></div>';
    }
    function toggle(i) {
      var t = titles[i];
      var hidden = rowPrefs.hidden.indexOf(t) >= 0;
      rowPrefs.hidden = rowPrefs.hidden.filter(function (x) { return x !== t; });
      if (!hidden) rowPrefs.hidden.push(t);
    }
    var box = dialog('imdbmod-rows-dialog', render(), function (e) {
      var move = e.target.closest('[data-move]');
      var check = e.target.closest('.imdbmod-check, [data-toggle]');
      var focus = null;
      if (move) {
        var i = +move.getAttribute('data-row'), j = i + +move.getAttribute('data-move');
        var t = titles[i]; titles[i] = titles[j]; titles[j] = t;
        rowPrefs.order = titles.slice();
        focus = '[data-move="' + move.getAttribute('data-move') + '"][data-row="' + j + '"]';
      } else if (check) {
        var n = +(check.getAttribute('data-row') || check.getAttribute('data-toggle'));
        toggle(n);
        focus = '.imdbmod-check[data-row="' + n + '"]';
      } else if (e.target.closest('[data-reset]')) {
        rowPrefs = { order: [], hidden: [] };
        titles = rowsInOrder();
      } else {
        return;
      }
      saveRows();
      applyRows();
      var scroll = box.querySelector('.imdbmod-modal-body').scrollTop;
      box.setContent(render());
      box.querySelector('.imdbmod-modal-body').scrollTop = scroll;
      var again = focus && box.querySelector(focus);
      if (again && !again.disabled) again.focus();
    });
    box.addEventListener('keydown', function (e) {
      if ((e.key === ' ' || e.key === 'Enter') && e.target.classList.contains('imdbmod-check')) { e.preventDefault(); e.target.click(); }
    });
  }

  // ---- Title page: More like this row ---------------------------------------------------
  // A row of posters under the title's details: titles from Cinemeta's Popular and
  // Featured lists for its genres, ranked by shared genres, IMDb rating and year.

  var CINEMETA = 'https://v3-cinemeta.strem.io';
  var similarCache = {};
  function detailRoute() {
    var m = location.hash.match(/^#\/detail\/(movie|series)\/(tt\d+)/);
    return m ? { type: m[1], id: m[2] } : null;
  }
  function genresOf(m) { return Array.isArray(m.genres) ? m.genres : Array.isArray(m.genre) ? m.genre : []; }
  function getJson(url) { return fetch(url).then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); }); }

  function findSimilar(route) {
    if (similarCache[route.id]) return similarCache[route.id];
    similarCache[route.id] = getJson(CINEMETA + '/meta/' + route.type + '/' + route.id + '.json').then(function (body) {
      var me = body.meta || {};
      var mine = genresOf(me);
      var year = parseInt(me.year || me.releaseInfo, 10) || 0;
      var urls = [];
      mine.slice(0, 2).forEach(function (g) {
        ['top', 'imdbRating'].forEach(function (list) {
          urls.push(CINEMETA + '/catalog/' + route.type + '/' + list + '/genre=' + encodeURIComponent(g) + '.json');
        });
      });
      return Promise.all(urls.map(function (u) { return getJson(u).then(function (b) { return b.metas || []; }, function () { return []; }); }))
        .then(function (lists) {
          var seen = {};
          var picks = [];
          lists.forEach(function (list) {
            list.forEach(function (m) {
              if (!m || !m.id || m.id === route.id || seen[m.id]) return;
              seen[m.id] = true;
              var shared = genresOf(m).filter(function (g) { return mine.indexOf(g) >= 0; }).length;
              var rating = parseFloat(m.imdbRating) || 0;
              var y = parseInt(m.year || m.releaseInfo, 10) || 0;
              picks.push({ m: m, rating: rating, score: shared * 3 + rating - (year && y ? Math.abs(year - y) / 15 : 1) });
            });
          });
          return picks.sort(function (a, b) { return b.score - a.score; }).slice(0, 20);
        });
    }).catch(function () { delete similarCache[route.id]; return []; });
    return similarCache[route.id];
  }

  // Stremio's own class names for a Board row and its posters. Its CSS is loaded on every
  // page but the names carry a build hash (meta-item-container-Tj0Ib), so read them from
  // the style sheets. Using them gives the row exactly the Board's look.
  var stremioClasses = null;
  function findStremioClasses() {
    if (stremioClasses) return stremioClasses;
    var selectors = [];
    var widths = [];
    function walk(rules, media) {
      for (var i = 0; i < rules.length; i++) {
        var r = rules[i];
        if (r.selectorText) {
          selectors.push(r.selectorText);
          // Board: how many posters a row shows below each window width.
          var n = media && /board-row-poster-[\w-]{5} \.meta-item-[\w-]{5}:nth-child\(n\+(\d+)\)/.exec(r.selectorText);
          var w = n && /max-width:\s*(\d+)px/.exec(media);
          if (w) widths.push([+w[1], +n[1] - 1]);
        } else if (r.cssRules) walk(r.cssRules, r.conditionText || media);
      }
    }
    for (var s = 0; s < document.styleSheets.length; s++) {
      try { walk(document.styleSheets[s].cssRules, ''); } catch (e) { /* another site's sheet */ }
    }
    var all = selectors.join('\n');
    var H = '([\\w-]{5})(?![\\w-])';
    function grab(re) { return new RegExp(re).exec(all); }
    var head = grab('\\.meta-row-container-' + H + ' \\.header-container-' + H + ' \\.title-container-' + H + ' \\.title-' + H);
    var items = grab('\\.meta-row-container-[\\w-]{5} \\.meta-items-container-' + H + ' \\.meta-item-' + H + '\\.poster-shape-poster-' + H);
    var item = grab('\\.meta-item-container-' + H + '\\.poster-shape-poster-' + H + ' \\.poster-container-' + H);
    var link = grab('\\.meta-item-link-' + H);
    var image = grab('\\.poster-image-layer-' + H + ' \\.poster-image-' + H);
    var play = grab('\\.play-icon-layer-' + H + ' \\.play-icon-' + H);
    var playOuter = grab('\\.play-icon-outer-' + H);
    var playBack = grab('\\.play-icon-background-' + H);
    var title = grab('\\.title-bar-container-' + H + ' \\.title-label-' + H);
    if (!(head && items && item && link && image && play && playOuter && playBack && title)) return null;
    stremioClasses = {
      row: 'meta-row-container-' + head[1], header: 'header-container-' + head[2],
      titleBox: 'title-container-' + head[3], title: 'title-' + head[4],
      items: 'meta-items-container-' + items[1],
      item: 'meta-item-' + items[2] + ' poster-shape-poster-' + items[3] + ' meta-item-container-' + item[1] + ' poster-shape-poster-' + item[2],
      poster: 'poster-container-' + item[3], link: 'meta-item-link-' + link[1],
      imageLayer: 'poster-image-layer-' + image[1], image: 'poster-image-' + image[2],
      playLayer: 'play-icon-layer-' + play[1], play: 'play-icon-' + play[2],
      playOuter: 'play-icon-outer-' + playOuter[1], playBack: 'play-icon-background-' + playBack[1],
      titleBar: 'title-bar-container-' + title[1], titleLabel: 'title-label-' + title[2],
      widths: widths.sort(function (a, b) { return a[0] - b[0]; }),
    };
    return stremioClasses;
  }

  // The poster width the Board uses at this window size: its row width split into as
  // many posters as it shows (7 at 1440 px wide).
  function boardPosterWidth(C) {
    var count = 10;
    for (var i = 0; i < C.widths.length; i++) { if (innerWidth <= C.widths[i][0]) { count = C.widths[i][1]; break; } }
    var root = getComputedStyle(document.documentElement);
    var rem = parseFloat(root.fontSize) || 16;
    var nav = root.getPropertyValue('--vertical-nav-bar-size').trim();
    var navPx = /rem$/.test(nav) ? parseFloat(nav) * rem : parseFloat(nav) || 6 * rem;
    return Math.floor((innerWidth - navPx - 2 * rem) / count);
  }

  var PLAY_ICON = '<svg viewBox="0 0 512 512" aria-hidden="true"><path d="M396.097 246.1 164.194 85.5a13.5 13.5 0 0 0-4.787-2.08c-1.717-.37-3.492-.4-5.219-.07-1.728.3-3.377.97-4.852 1.91a13.4 13.4 0 0 0-3.743 3.64 13.7 13.7 0 0 0-2.4 7.61v321.4a13.3 13.3 0 0 0 1.029 5.1 13.2 13.2 0 0 0 2.909 4.32 13.4 13.4 0 0 0 4.347 2.89c1.624.65 3.363 1 5.116.98 2.723.03 5.382-.82 7.6-2.39l231.903-160.6c1.448-1 2.684-2.28 3.64-3.75a13.4 13.4 0 0 0 1.925-4.85c.316-1.72.287-3.51-.084-5.22a13.2 13.2 0 0 0-2.08-4.78 13.8 13.8 0 0 0-3.401-3.41z" style="fill:currentcolor"/></svg>';

  function addSimilarRow() {
    var route = detailRoute();
    var old = document.querySelector('.imdbmod-similar-row');
    // Stremio's title page: an inner block with the logo, facts, description, Genres /
    // Cast links and buttons, inside an outer block that scrolls.
    var links = route && document.querySelector('[class*="hero-"] > [class*="hero-"] > [class*="links-"]');
    var inner = links && links.parentElement;
    var outer = inner && inner.parentElement;
    var C = outer && findStremioClasses();
    if (!C) { if (old) old.remove(); return; }
    if (old && old.getAttribute('data-id') === route.id && old.parentElement === outer) {
      // Stremio may re-insert its own block after ours: keep the row right under it.
      if (inner.nextElementSibling !== old) outer.insertBefore(old, inner.nextSibling);
      return;
    }
    if (old) old.remove();

    var row = document.createElement('section');
    row.className = C.row + ' imdbmod-similar-row';
    row.setAttribute('data-id', route.id);
    row.setAttribute('aria-label', 'More like this');
    row.style.setProperty('--imdbmod-poster-width', boardPosterWidth(C) + 'px');
    function tile(inside, name) {
      return '<div class="' + C.poster + '">' + inside + '</div>' +
        '<div class="' + C.titleBar + '"><div class="' + C.titleLabel + '">' + name + '</div></div>';
    }
    row.innerHTML = '<div class="' + C.header + '"><div class="' + C.titleBox + '"><div class="' + C.title + '">More like this</div></div></div>' +
      '<div class="imdbmod-similar-frame"><div class="' + C.items + ' imdbmod-similar-track">' +
      new Array(8).join('<div class="' + C.item + ' imdbmod-similar-item imdbmod-placeholder">' + tile('', '&nbsp;') + '</div>') +
      '</div><button type="button" class="imdbmod-similar-arrow imdbmod-similar-prev" aria-label="Scroll left" tabindex="-1">' + ICON.left + '</button>' +
      '<button type="button" class="imdbmod-similar-arrow imdbmod-similar-next" aria-label="Scroll right" tabindex="-1">' + ICON.right + '</button></div>';
    outer.insertBefore(row, inner.nextSibling);

    var track = row.querySelector('.imdbmod-similar-track');
    function arrows() {
      row.classList.toggle('imdbmod-can-prev', track.scrollLeft > 4);
      row.classList.toggle('imdbmod-can-next', track.scrollLeft + track.clientWidth < track.scrollWidth - 4);
    }
    track.addEventListener('scroll', arrows, { passive: true });
    row.querySelector('.imdbmod-similar-prev').addEventListener('click', function () { track.scrollBy({ left: -track.clientWidth * 0.8, behavior: 'smooth' }); });
    row.querySelector('.imdbmod-similar-next').addEventListener('click', function () { track.scrollBy({ left: track.clientWidth * 0.8, behavior: 'smooth' }); });
    // Stremio marks the poster under the pointer "hovered" (outline, zoom, purple play button).
    track.addEventListener('mouseover', function (e) {
      var it = e.target.closest && e.target.closest('.imdbmod-similar-item');
      track.querySelectorAll('.imdbmod-similar-item.hovered').forEach(function (x) { if (x !== it) x.classList.remove('hovered'); });
      if (it) it.classList.add('hovered');
    });
    track.addEventListener('mouseleave', function () {
      track.querySelectorAll('.imdbmod-similar-item.hovered').forEach(function (x) { x.classList.remove('hovered'); });
    });

    findSimilar(route).then(function (picks) {
      if (!row.isConnected) return;
      if (!picks.length) { row.remove(); return; }
      track.innerHTML = picks.map(function (p) {
        var poster = '<div class="' + C.imageLayer + '">' + (p.m.poster ? '<img class="' + C.image + '" src="' + esc(p.m.poster) + '" alt=" " loading="lazy">' : '') + '</div>' +
          (p.rating ? '<span class="imdbmod-badge">★ ' + p.rating.toFixed(1) + '</span>' : '') +
          '<div class="' + C.playLayer + '">' + PLAY_ICON.replace('<svg', '<svg class="' + C.play + '"') +
          '<div class="' + C.playOuter + '"></div><div class="' + C.playBack + '"></div></div>';
        return '<div class="' + C.item + ' imdbmod-similar-item"><a class="' + C.link + '" href="#/detail/' + route.type + '/' + esc(p.m.id) + '" title="' + esc(p.m.name) + '">' +
          tile(poster, esc(p.m.name)) + '</a></div>';
      }).join('');
      track.scrollLeft = 0;
      arrows();
    });
  }
  addEventListener('resize', function () {
    var row = document.querySelector('.imdbmod-similar-row');
    if (row && stremioClasses) row.style.setProperty('--imdbmod-poster-width', boardPosterWidth(stremioClasses) + 'px');
  });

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
    var label = ms === 0 ? 'In sync' : (ms > 0 ? 'Sound ' + ms + ' ms later' : 'Sound ' + -ms + ' ms earlier');
    popover.innerHTML = '<div class="imdbmod-audio-heading">Audio</div>' +
      '<div class="imdbmod-audio-row"><div class="imdbmod-audio-text"><div class="imdbmod-audio-title">Audio delay</div><div class="imdbmod-muted">' + esc(label) + '</div></div>' +
      '<div class="imdbmod-audio-steps"><button type="button" class="imdbmod-round" data-audio="minus" aria-label="Sound 50 ms earlier">' + svg('<path d="M5 12h14"/>') + '</button>' +
      '<span>' + (ms > 0 ? '+' : '') + ms + ' ms</span><button type="button" class="imdbmod-round" data-audio="plus" aria-label="Sound 50 ms later">' + svg('<path d="M12 5v14M5 12h14"/>') + '</button></div></div>' +
      (ms ? '<button type="button" class="imdbmod-text-button" data-audio="reset">Reset to 0</button>' : '') +
      '<div class="imdbmod-audio-row"><div class="imdbmod-audio-text"><div class="imdbmod-audio-title">Night mode</div><div class="imdbmod-muted">Quiet dialogue louder, loud scenes softer</div></div>' +
      '<button type="button" class="imdbmod-toggle' + (audio.night ? ' imdbmod-checked' : '') + '" role="switch" aria-checked="' + audio.night + '" data-audio="night" aria-label="Night mode"></button></div>' +
      (unconfirmed ? '<p class="imdbmod-audio-warn">Stremio\'s player didn\'t confirm this change, so it may not work in this version of Stremio.</p>' : '');
  }

  // ---- Styles -----------------------------------------------------------------------
  // Values from Stremio's ModalDialog, Checkbox, Toggle, MetaRow, MetaItem and
  // MetaPreview Links components, with its theme variables.

  var MUTED = 'var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent))';
  var style = document.createElement('style');
  style.textContent = [
    // Dialog (ModalDialog)
    '.imdbmod-modal { position: fixed; inset: 0; z-index: 99999; display: flex; align-items: center; justify-content: center; background-color: var(--modal-backdrop-color, rgba(0,0,0,.4)); }',
    '.imdbmod-modal-box { position: relative; display: flex; flex-direction: column; width: 32rem; max-width: 80%; max-height: 80%; padding: 0 2rem;',
    '  border-radius: var(--border-radius); background-color: var(--modal-background-color); box-shadow: var(--outer-glow); color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-modal-close { position: absolute; top: .5rem; right: .5rem; z-index: 2; width: 3rem; height: 3rem; padding: .5rem; border: 0; border-radius: var(--border-radius);',
    '  background: none; color: var(--foreground-color-primary, var(--primary-foreground-color)); cursor: pointer; }',
    '.imdbmod-modal-close svg { display: block; width: 100%; height: 100%; opacity: .4; }',
    '.imdbmod-modal-close:hover svg, .imdbmod-modal-close:focus-visible svg { opacity: 1; }',
    '.imdbmod-modal-close:focus-visible { outline: var(--focus-outline-size, 2px) solid var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-modal-content { position: relative; z-index: 1; display: flex; flex-direction: column; min-height: 0; overflow: hidden; }',
    '.imdbmod-modal-title { flex: none; display: flex; align-items: center; height: 4.5rem; padding-right: 2.5rem; font-size: 1.2rem; font-weight: 500; }',
    '.imdbmod-modal-body { flex: 1; min-height: 0; overflow-y: auto; font-size: 1rem; line-height: 1.5; }',
    '.imdbmod-modal-body > p { margin: 0 0 1rem; }',
    '.imdbmod-muted { color: ' + MUTED + '; }',
    '.imdbmod-modal-buttons { flex: none; display: flex; flex-wrap: wrap; gap: 1rem; margin: 2rem 0; }',
    // Buttons (ModalDialog .action-button): green main action, overlay for the other one.
    '.imdbmod-action { flex: 1; display: flex; align-items: center; justify-content: center; height: 3.5rem; padding: 1.2rem; border: 0; border-radius: 3.5rem;',
    '  background-color: var(--action-background-color, var(--secondary-accent-color)); color: var(--foreground-color-primary, var(--primary-foreground-color)); font: inherit; font-size: 1.1rem; font-weight: 700; cursor: pointer; white-space: nowrap; }',
    '.imdbmod-action:hover { background-color: transparent; box-shadow: inset 0 0 0 var(--focus-outline-size, 2px) var(--action-background-color, var(--secondary-accent-color)); }',
    '.imdbmod-action:focus-visible { outline: none; box-shadow: inset 0 0 0 var(--focus-outline-size, 2px) var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-action.imdbmod-action-secondary { background-color: var(--surface-background-color, var(--overlay-color)); }',
    '.imdbmod-action.imdbmod-action-secondary:hover { background-color: transparent; box-shadow: inset 0 0 0 var(--focus-outline-size, 2px) var(--surface-background-color, var(--overlay-color)); }',
    '.imdbmod-action.imdbmod-action-danger { background-color: var(--danger-color, var(--danger-accent-color)); }',
    '.imdbmod-action.imdbmod-action-danger:hover { background-color: transparent; box-shadow: inset 0 0 0 var(--focus-outline-size, 2px) var(--danger-color, var(--danger-accent-color)); }',
    // Round icon buttons and a text button
    '.imdbmod-round { display: flex; align-items: center; justify-content: center; flex: none; width: 2.5rem; height: 2.5rem; padding: .6rem; border: 0; border-radius: 50%;',
    '  background: none; color: var(--foreground-color-primary, var(--primary-foreground-color)); cursor: pointer; }',
    '.imdbmod-round svg { width: 100%; height: 100%; opacity: .6; }',
    '.imdbmod-round:hover:not(:disabled), .imdbmod-round:focus-visible { background-color: var(--surface-background-color, var(--overlay-color)); outline: none; }',
    '.imdbmod-round:hover:not(:disabled) svg, .imdbmod-round:focus-visible svg { opacity: 1; }',
    '.imdbmod-round:disabled { opacity: .3; cursor: default; }',
    '.imdbmod-text-button { padding: 0; border: 0; background: none; cursor: pointer; font: inherit; font-size: .9rem; color: var(--accent-color, var(--primary-accent-color)); }',
    '.imdbmod-text-button:hover { text-decoration: underline; }',
    // Checkbox (Stremio Checkbox)
    '.imdbmod-check { position: relative; flex: none; display: flex; align-items: center; justify-content: center; width: 1.5rem; height: 1.5rem; padding: .1rem;',
    '  border-radius: .3rem; background-color: var(--surface-background-color, var(--overlay-color)); color: var(--foreground-color-primary, var(--primary-foreground-color)); cursor: pointer; transition: background-color .2s ease-in-out;',
    '  outline: none; outline-offset: 2px; outline-width: var(--focus-outline-size, 2px); outline-color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-check svg { width: 100%; height: 100%; opacity: 0; }',
    '.imdbmod-check.imdbmod-checked { background-color: var(--accent-color, var(--primary-accent-color)); }',
    '.imdbmod-check.imdbmod-checked svg { opacity: 1; }',
    '.imdbmod-check:hover, .imdbmod-check:focus-visible { outline-style: solid; }',
    // Switch (Stremio Toggle)
    '.imdbmod-toggle { position: relative; flex: none; width: 3.2rem; height: 1.7rem; padding: 0; border: 0; border-radius: 1.7rem; cursor: pointer;',
    '  background-color: var(--surface-background-color, var(--overlay-color)); transition: background-color .1s ease-in-out; }',
    '.imdbmod-toggle::before { content: ""; position: absolute; top: .25rem; left: .25rem; width: 1.2rem; height: 1.2rem; border-radius: 50%;',
    '  background-color: var(--foreground-color-primary, var(--primary-foreground-color)); transition: transform .1s ease-in-out; }',
    '.imdbmod-toggle.imdbmod-checked { background-color: var(--action-background-color, var(--secondary-accent-color)); }',
    '.imdbmod-toggle.imdbmod-checked::before { transform: translateX(1.5rem); }',
    '.imdbmod-toggle:focus-visible { outline: var(--focus-outline-size, 2px) solid var(--foreground-color-primary, var(--primary-foreground-color)); outline-offset: 2px; }',
    // Board rows
    '.imdbmod-rows-ordered { display: flex !important; flex-direction: column; }',
    '.imdbmod-rows-ordered > [class*="board-spotlight"] { order: -1; }',
    '.imdbmod-rows-ordered > [class*="board-row"] + [class*="board-row"] { margin-top: 0 !important; }',
    '[data-imdbmod-rowhidden] { display: none !important; }',
    // "Edit home rows": same pill as Stremio's Genres / Cast links.
    '.imdbmod-rows-edit { order: 99999; display: flex; align-items: center; gap: .6rem; height: 2.5rem; margin: 1rem auto 2.5rem; padding: 0 1.25rem; border: 0; border-radius: 999px;',
    '  background-color: var(--surface-background-color, var(--overlay-color)); color: var(--foreground-color-primary, var(--primary-foreground-color)); font: inherit; font-size: 1rem; font-weight: 500; cursor: pointer; transition: background-color .15s; }',
    '.imdbmod-rows-edit svg { width: 1.2rem; height: 1.2rem; opacity: .6; }',
    '.imdbmod-rows-edit:hover, .imdbmod-rows-edit:focus-visible { background-color: rgba(255,255,255,.12); outline: none; }',
    '.imdbmod-rows-list { list-style: none; margin: 0; padding: 0; }',
    '.imdbmod-rows-list li { display: flex; align-items: center; gap: .25rem; padding: .25rem 0; }',
    '.imdbmod-rows-list .imdbmod-check { margin: 0 .75rem 0 .3rem; }',
    '.imdbmod-rows-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; cursor: pointer; }',
    '.imdbmod-rows-list li.imdbmod-off .imdbmod-rows-name { opacity: .4; }',
    // More like this row: Stremio's Board row and poster classes, scrolling sideways
    '.imdbmod-similar-row { flex: none; margin: 2rem -1rem 1rem; }',
    '.imdbmod-similar-frame { position: relative; }',
    '.imdbmod-similar-row .imdbmod-similar-track.imdbmod-similar-track { overflow-x: auto; overflow-y: hidden; scroll-snap-type: x proximity; scrollbar-width: none; overscroll-behavior-x: contain; }',
    '.imdbmod-similar-track::-webkit-scrollbar { display: none; }',
    // Fade the edge where more posters are hidden, so the row does not end in a hard cut.
    '.imdbmod-can-next .imdbmod-similar-track { -webkit-mask-image: linear-gradient(to right, #000 calc(100% - 5rem), transparent); mask-image: linear-gradient(to right, #000 calc(100% - 5rem), transparent); }',
    '.imdbmod-can-prev .imdbmod-similar-track { -webkit-mask-image: linear-gradient(to left, #000 calc(100% - 5rem), transparent); mask-image: linear-gradient(to left, #000 calc(100% - 5rem), transparent); }',
    '.imdbmod-can-prev.imdbmod-can-next .imdbmod-similar-track { -webkit-mask-image: linear-gradient(to right, transparent, #000 5rem, #000 calc(100% - 5rem), transparent); mask-image: linear-gradient(to right, transparent, #000 5rem, #000 calc(100% - 5rem), transparent); }',
    '.imdbmod-similar-row .imdbmod-similar-track.imdbmod-similar-track > .imdbmod-similar-item.imdbmod-similar-item { flex: none; width: var(--imdbmod-poster-width, 13.5rem); scroll-snap-align: start; }',
    '.imdbmod-placeholder > div:first-child { animation: imdbmod-pulse-bg 1.4s ease-in-out infinite; }',
    '@keyframes imdbmod-pulse-bg { 50% { opacity: .5; } }',
    '.imdbmod-similar-arrow { position: absolute; top: calc(50% - 3rem); z-index: 2; display: flex; align-items: center; justify-content: center; width: 3rem; height: 3rem; padding: .7rem;',
    '  border: 0; border-radius: 50%; background-color: var(--modal-background-color); box-shadow: var(--outer-glow); color: var(--foreground-color-primary, var(--primary-foreground-color)); cursor: pointer;',
    '  opacity: 0; pointer-events: none; transition: opacity .15s; }',
    '.imdbmod-similar-arrow svg { width: 100%; height: 100%; }',
    '.imdbmod-similar-prev { left: .25rem; }',
    '.imdbmod-similar-next { right: .25rem; }',
    '.imdbmod-similar-row:hover.imdbmod-can-prev .imdbmod-similar-prev, .imdbmod-similar-row:hover.imdbmod-can-next .imdbmod-similar-next { opacity: 1; pointer-events: auto; }',
    '.imdbmod-similar-arrow:hover { background-color: var(--accent-color, var(--primary-accent-color)); }',
    // Player audio menu (like Stremio's player menus)
    '.imdbmod-audio-btn { display: flex; align-items: center; justify-content: center; cursor: pointer; color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-audio-btn svg { width: var(--imdbmod-icon, 1.5rem); height: var(--imdbmod-icon, 1.5rem); }',
    '.imdbmod-audio { position: fixed; right: 2rem; bottom: 7rem; z-index: 99999; width: 22rem; max-width: calc(100vw - 4rem); padding: 1.25rem 1.5rem 1.5rem;',
    '  border-radius: var(--border-radius); background-color: var(--modal-background-color); box-shadow: var(--outer-glow); color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-audio-heading { margin-bottom: .5rem; font-size: .95rem; font-weight: 700; text-transform: uppercase; opacity: .3; }',
    '.imdbmod-audio-row { display: flex; align-items: center; justify-content: space-between; gap: 1rem; padding: .75rem 0; }',
    '.imdbmod-audio-text { min-width: 0; }',
    '.imdbmod-audio-title { font-size: 1rem; font-weight: 500; }',
    '.imdbmod-audio-text .imdbmod-muted { margin-top: .2rem; font-size: .9rem; }',
    '.imdbmod-audio-steps { display: flex; align-items: center; gap: .25rem; font-variant-numeric: tabular-nums; }',
    '.imdbmod-audio-steps .imdbmod-round { background-color: var(--surface-background-color, var(--overlay-color)); }',
    '.imdbmod-audio-steps span { min-width: 4.5rem; text-align: center; font-weight: 500; }',
    '.imdbmod-audio .imdbmod-text-button { margin: -.25rem 0 .25rem; }',
    '.imdbmod-audio-warn { margin: .75rem 0 0; font-size: .9rem; line-height: 1.5; color: var(--warning-color, var(--warning-accent-color)); }',
    // Library: Local files. While it's on, only our switch stays in the bar and our grid
    // takes the place of Stremio's (same grid and tile classes as the Library's own).
    '.imdbmod-local-on [class*="library-content"] > [class*="selectable-inputs-container"] > :not(.imdbmod-libbar),',
    '.imdbmod-local-on [class*="library-content"] > [class*="meta-items-container"],',
    '.imdbmod-local-on [class*="library-content"] > [class*="message-container"],',
    '.imdbmod-local-on .imdbmod-libbar > :not([data-local]) { display: none !important; }',
    '.imdbmod-local { flex: 1; min-height: 0; display: flex; flex-direction: column; }',
    '.imdbmod-local-folders { display: flex; flex-wrap: wrap; gap: 1rem; padding: 0 1.5rem 1rem; }',
    '.imdbmod-local-folders .imdbmod-sort { margin-left: 0; }',
    '.imdbmod-local-folders svg { width: 1.2rem; height: 1.2rem; flex: none; }',
    '.imdbmod-local-folder { cursor: default; padding-right: .75rem; }',
    '.imdbmod-local-folder span { max-width: 16rem; overflow: hidden; text-overflow: ellipsis; }',
    '.imdbmod-local-remove { display: flex; align-items: center; justify-content: center; width: 1.75rem; height: 1.75rem; padding: 0; border: 0; border-radius: 50%;',
    '  background: none; color: inherit; opacity: .6; cursor: pointer; }',
    '.imdbmod-local-remove:hover, .imdbmod-local-remove:focus-visible { opacity: 1; background: rgba(255,255,255,.12); outline: none; }',
    '.imdbmod-local-remove svg { width: 1rem; height: 1rem; }',
    '.imdbmod-local-grid { flex: 1; min-height: 0; }',
    '.imdbmod-local-noposter { display: flex; align-items: center; justify-content: center; width: 100%; height: 100%;',
    '  background: var(--overlay-color, rgba(255,255,255,.05)); color: var(--foreground-color-primary, #fff); opacity: .5; }',
    '.imdbmod-local-noposter svg { width: 30%; height: auto; }'
  ].join('\n');
  document.documentElement.appendChild(style);

  // ---- Library: local files ----------------------------------------------------------
  // A "Local files" switch in the Library bar shows the videos in the downloads folder and in
  // folders the user adds (listed by the helper), as Stremio poster tiles. Posters and names
  // come from Cinemeta, guessed from the file name. Clicking one plays it in Stremio's own
  // player, with the title's details, subtitles and watch progress when it was recognised.

  var LOCAL_KEY = 'imdbmod.localFiles';            // '1' while the Local files view is on
  var LOCAL_META_KEY = 'imdbmod.localMeta';        // file name -> Cinemeta match (0 = none found)
  var CINEMETA = 'https://v3-cinemeta.strem.io';
  var localOn = localStorage.getItem(LOCAL_KEY) === '1';
  var localMeta = {};
  try { localMeta = JSON.parse(localStorage.getItem(LOCAL_META_KEY)) || {}; } catch (e) {}
  var localData = null;                            // last list from the helper
  var localLoading = false;
  ICON.folder = svg('<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>');
  ICON.plus = svg('<path d="M12 5v14M5 12h14"/>');

  function isLibrary() { return /^#\/library/.test(location.hash); }
  function localApi(op, method) {
    return fetch('/__imdb/local/' + op, { method: method || 'GET', headers: { 'x-imdbmod': '1' } }).then(function (r) { return r.json(); });
  }

  // "Night.of.the.Living.Dead.1968.1080p.mkv" -> title, year; "Show.S01E02..." -> season, episode.
  function parseVideoName(name) {
    var s = name.replace(/\.[^.]+$/, '').replace(/[._]+/g, ' ');
    var ep = /\bS(\d{1,2}) ?E(\d{1,3})\b/i.exec(s) || /\b(\d{1,2})x(\d{2})\b/.exec(s);
    var cut = ep ? ep.index : s.length;
    // The last year in the name ("Blade Runner 2049 (2017)" is from 2017).
    var year = null;
    var re = /[\[( ](18[89]\d|19\d\d|20[0-4]\d)\b/g;
    for (var y; (y = re.exec(s));) year = y;
    if (year && year.index > 0) cut = Math.min(cut, year.index);
    var tag = /\b(2160p|1080p|720p|480p|4k|uhd|web ?dl|webrip|bluray|brrip|hdrip|dvdrip|hdtv|x264|x265|h264|h265|hevc|remux|proper|repack)\b/i.exec(s);
    if (tag) cut = Math.min(cut, tag.index);
    return {
      title: s.slice(0, cut).replace(/[\[\]()\-\s]+$/, '').trim(),
      year: year ? +year[1] : 0,
      season: ep ? +ep[1] : 0, episode: ep ? +ep[2] : 0,
    };
  }
  function guessFor(file) {
    var g = parseVideoName(file.name);
    // A generic file name ("S01E02.mkv", "video.mp4"): the folder it's in may have the title.
    if (g.title.length < 2 && file.sub) {
      var folder = parseVideoName(file.sub.split('/').pop() + '.x');
      g.title = folder.title;
      g.year = g.year || folder.year;
    }
    return g;
  }

  // Looks titles up on Cinemeta, three at a time, once per file name.
  var metaQueue = [];
  var metaBusy = 0;
  function lookUpLocal(files) {
    files.forEach(function (f) {
      if (f.name in localMeta || metaQueue.indexOf(f) >= 0) return;
      metaQueue.push(f);
    });
    while (metaBusy < 3 && metaQueue.length) {
      var f = metaQueue.shift();
      var g = guessFor(f);
      if (!g.title) { localMeta[f.name] = 0; continue; }
      metaBusy++;
      matchFile(f).then(function () { metaBusy--; renderLocal(); lookUpLocal([]); });
    }
  }
  function matchFile(f) {
    if (f.name in localMeta) return Promise.resolve();
    var g = guessFor(f);
    if (!g.title) { localMeta[f.name] = 0; return Promise.resolve(); }
    var type = g.season ? 'series' : 'movie';
    return fetch(CINEMETA + '/catalog/' + type + '/top/search=' + encodeURIComponent(g.title) + '.json')
      .then(function (r) { return r.json(); })
      .then(function (body) {
        var metas = (body && body.metas) || [];
        var m = (g.year && metas.filter(function (x) { return parseInt(x.releaseInfo || x.year, 10) === g.year; })[0]) || metas[0];
        localMeta[f.name] = m && /^tt\d+$/.test(m.id)
          ? { id: m.id, type: type, name: m.name, poster: m.poster || '', season: g.season, episode: g.episode } : 0;
        try { localStorage.setItem(LOCAL_META_KEY, JSON.stringify(localMeta)); } catch (e) {}
      }, function () { /* offline: try again next time */ });
  }

  // Stremio's player link: the stream, encoded the way Stremio does (zlib + base64), plus
  // the title's details from Cinemeta when it was recognised.
  function encodeStream(stream) {
    var cs = new CompressionStream('deflate');
    var w = cs.writable.getWriter();
    w.write(new TextEncoder().encode(JSON.stringify(stream)));
    w.close();
    return new Response(cs.readable).arrayBuffer().then(function (buf) {
      var bytes = new Uint8Array(buf);
      var s = '';
      for (var i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
      return btoa(s);
    });
  }
  function playLocal(file) {
    if (!(file.name in localMeta)) return matchFile(file).then(function () { playLocal(file); });
    var m = localMeta[file.name];
    encodeStream({ url: file.url, name: 'Stremio Plus', description: file.name }).then(function (enc) {
      var hash = '#/player/' + encodeURIComponent(enc);
      if (m) {
        var t = encodeURIComponent(CINEMETA + '/manifest.json');
        var video = m.type === 'series' ? m.id + ':' + m.season + ':' + m.episode : m.id;
        hash += '/' + t + '/' + t + '/' + m.type + '/' + m.id + '/' + encodeURIComponent(video);
      }
      location.hash = hash;
    });
  }

  // Downloads panel: Play a finished download here too (downloads.js).
  window.imdbmodPlayDownload = function (id) {
    return localApi('for-download?id=' + encodeURIComponent(id)).then(function (file) {
      if (!file || !file.url) throw new Error((file && file.error) || "Couldn't find the file.");
      playLocal(file);
    });
  };

  function libraryClasses() {
    var C = findStremioClasses();
    if (!C) return null;
    if (!C.libGrid) {
      var sel = [];
      for (var s = 0; s < document.styleSheets.length; s++) {
        try { for (var i = 0; i < document.styleSheets[s].cssRules.length; i++) sel.push(document.styleSheets[s].cssRules[i].selectorText || ''); } catch (e) {}
      }
      var all = sel.join('\n');
      var grid = /\.library-content-[\w-]{5} \.meta-items-container-([\w-]{5})(?![\w-])/.exec(all);
      var msg = /\.library-content-[\w-]{5} \.message-container-([\w-]{5}) \.message-label-([\w-]{5})(?![\w-])/.exec(all);
      if (!grid) return null;
      C.libGrid = 'meta-items-container-' + grid[1];
      C.libMessage = msg ? 'message-container-' + msg[1] : '';
      C.libMessageLabel = msg ? 'message-label-' + msg[2] : '';
    }
    return C;
  }

  function localTitle(file) {
    var m = localMeta[file.name];
    var g = guessFor(file);
    var name = (m && m.name) || g.title || file.name.replace(/\.[^.]+$/, '');
    var ep = m ? m.season : g.season;
    return ep ? name + ' S' + ep + ' E' + (m ? m.episode : g.episode) : name;
  }

  function renderLocal() {
    var view = document.querySelector('.imdbmod-local');
    var C = libraryClasses();
    if (!view || !C) return;
    var d = localData;
    var folders = d ? d.folders : [];
    var chips = folders.map(function (f) {
      return '<div class="imdbmod-sort imdbmod-local-folder" title="' + esc(f.path) + (f.missing ? ' (not found)' : '') + '">' + ICON.folder +
        '<span>' + esc(f.downloads ? 'Downloads' : f.name) + '</span>' +
        (f.downloads ? '' : '<button type="button" class="imdbmod-local-remove" data-remove="' + esc(f.path) + '" aria-label="Stop showing ' + esc(f.name) + '">' + ICON.close + '</button>') +
        '</div>';
    }).join('') + '<div class="imdbmod-sort" tabindex="0" role="button" data-add-folder>' + ICON.plus + '<span>Add folder</span></div>';
    var body;
    if (!d) body = '';
    else if (!d.files.length) {
      body = '<div class="' + C.libMessage + ' imdbmod-local-empty"><div class="' + C.libMessageLabel + '">' +
        (folders.length ? 'No videos in these folders yet.' : 'Add a folder with videos to watch them here. Videos you download show here too.') + '</div></div>';
    } else {
      var files = d.files.slice().sort(function (a, b) { return b.mtime - a.mtime; });
      lookUpLocal(files);
      body = '<div class="' + C.libGrid + ' imdbmod-local-grid">' + files.map(function (f) {
        var m = localMeta[f.name];
        var poster = '<div class="' + C.imageLayer + '">' + (m && m.poster ? '<img class="' + C.image + '" src="' + esc(m.poster) + '" alt=" " loading="lazy">'
          : '<div class="imdbmod-local-noposter">' + ICON.folder + '</div>') + '</div>' +
          '<div class="' + C.playLayer + '">' + PLAY_ICON.replace('<svg', '<svg class="' + C.play + '"') +
          '<div class="' + C.playOuter + '"></div><div class="' + C.playBack + '"></div></div>';
        return '<div class="' + C.item + ' imdbmod-local-item"><a class="' + C.link + '" href="#" data-file="' + esc(f.id) + '" title="' + esc(f.name) + '">' +
          '<div class="' + C.poster + '">' + poster + '</div>' +
          '<div class="' + C.titleBar + '"><div class="' + C.titleLabel + '">' + esc(localTitle(f)) + '</div></div></a></div>';
      }).join('') + '</div>';
    }
    var html = '<div class="imdbmod-local-folders">' + chips + '</div>' + body;
    if (view.getAttribute('data-html') !== html) {   // only redraw when something changed
      view.setAttribute('data-html', html);
      view.innerHTML = html;
    }
  }

  function loadLocal() {
    if (localLoading) return;
    localLoading = true;
    localApi('list').then(function (d) { if (d && d.files) localData = d; }, function () {})
      .then(function () { localLoading = false; renderLocal(); });
  }

  function addLocalFiles() {
    var content = isLibrary() && document.querySelector('[class*="library-content"]');
    var bar = content && content.querySelector('.imdbmod-libbar');
    document.documentElement.classList.toggle('imdbmod-local-on', !!(bar && localOn));
    if (!bar) return;
    var button = bar.querySelector('[data-local]');
    if (!button) {
      button = document.createElement('div');
      button.className = 'imdbmod-sort imdbmod-watched';
      button.tabIndex = 0;
      button.setAttribute('role', 'button');
      button.setAttribute('data-local', '');
      button.title = 'Videos on this Mac: your downloads and folders you add';
      button.innerHTML = ICON.folder + '<span class="imdbmod-label">Local files</span>';
      button.addEventListener('click', function () {
        localOn = !localOn;
        localStorage.setItem(LOCAL_KEY, localOn ? '1' : '0');
        schedule();
      });
      button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); button.click(); } });
      bar.insertBefore(button, bar.firstChild);
    }
    button.classList.toggle('on', localOn);
    button.setAttribute('aria-pressed', String(localOn));
    var view = content.querySelector('.imdbmod-local');
    if (!localOn) { if (view) view.remove(); return; }
    if (!view) {
      view = document.createElement('div');
      view.className = 'imdbmod-local';
      view.addEventListener('click', onLocalClick);
      view.addEventListener('keydown', function (e) {
        var add = e.target.closest('[data-add-folder]');
        if (add && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); add.click(); }
      });
      view.addEventListener('mouseover', function (e) {       // Stremio's hover look (outline, purple play button)
        var it = e.target.closest && e.target.closest('.imdbmod-local-item');
        view.querySelectorAll('.imdbmod-local-item.hovered').forEach(function (x) { if (x !== it) x.classList.remove('hovered'); });
        if (it) it.classList.add('hovered');
      });
      view.addEventListener('mouseleave', function () {
        view.querySelectorAll('.imdbmod-local-item.hovered').forEach(function (x) { x.classList.remove('hovered'); });
      });
      content.appendChild(view);
      loadLocal();                                  // fresh list each time the view opens
    }
    if (view.parentElement.lastElementChild !== view) content.appendChild(view);
    renderLocal();
  }

  function onLocalClick(e) {
    var link = e.target.closest('[data-file]');
    if (link) {
      e.preventDefault();
      var file = localData && localData.files.filter(function (f) { return f.id === link.getAttribute('data-file'); })[0];
      if (file) playLocal(file);
      return;
    }
    var remove = e.target.closest('[data-remove]');
    if (remove) {
      localApi('remove-folder?path=' + encodeURIComponent(remove.getAttribute('data-remove')), 'POST').then(loadLocal);
      return;
    }
    if (e.target.closest('[data-add-folder]')) {
      localApi('add-folder', 'POST').then(function (r) { if (r && r.success) loadLocal(); });
    }
  }
  // Right-click a local video: show it in Finder.
  document.addEventListener('contextmenu', function (e) {
    var link = e.target.closest && e.target.closest('.imdbmod-local [data-file]');
    if (!link) return;
    e.preventDefault();
    localApi('reveal?id=' + encodeURIComponent(link.getAttribute('data-file')), 'POST');
  }, true);

  // ---- Keep everything in place ------------------------------------------------------

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(function () {
      scheduled = false;
      if (isBoard()) applyRows();
      addSimilarRow();
      addLocalFiles();
      if (isPlayer()) addAudioButton(); else if (popover) closeAudio();
    });
  }
  function start() {
    new MutationObserver(function (mutations) {
      for (var i = 0; i < mutations.length; i++) {
        var t = mutations[i].target;
        if (!(t.closest && t.closest('.imdbmod-modal, .imdbmod-audio, .imdbmod-rows-edit, .imdbmod-similar-row, .imdbmod-audio-btn, .imdbmod-local'))) return schedule();
      }
    }).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    schedule();
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
