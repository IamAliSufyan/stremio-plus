// More Stremio Plus features (served together with mod.js and downloads.js):
// - Board: hide and reorder the home rows ("Edit home rows" at the end of the Board).
// - Title page: a "More like this" row under the title's details.
// - Player (Stremio's Mac app, which plays with mpv): audio delay and night mode.
// - Sign-in screen: "Sign in with your phone" (a code or QR code from Stremio's link service).
// Also the shared look for our dialogs, buttons, checkboxes and switches, copied
// from Stremio's own components (ModalDialog, Checkbox, Toggle) and its theme variables.
(function () {
  if (window.__imdbFeatures) return;
  window.__imdbFeatures = true;

  function on(name) { return window.imdbmodOn ? window.imdbmodOn(name) : true; }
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
    // Focus goes back to what opened the dialog (a TV remote would otherwise start from nowhere).
    var opener = document.activeElement;
    function close() {
      var hadFocus = overlay.contains(document.activeElement) || document.activeElement === document.body;
      overlay.remove();
      document.removeEventListener('keydown', onKey, true);
      if (hadFocus && opener && opener !== document.body && opener.isConnected) opener.focus({ preventScroll: true });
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
    // Arrow keys (a TV remote's) stay in the dialog: Stremio's arrow navigation asks with this
    // event before it looks outside a container.
    box.addEventListener('navnotarget', function (e) { e.preventDefault(); });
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
    if (!on('homeRows')) {                          // switched off: Stremio's own rows and order
      list.classList.remove('imdbmod-rows-ordered');
      boardRows(list).forEach(function (row) { row.removeAttribute('data-imdbmod-rowhidden'); row.style.order = ''; });
      var edit = list.querySelector(':scope > .imdbmod-rows-edit');
      if (edit) edit.remove();
      return;
    }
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
        focus = '[data-reset]';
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
  // Stremio's "⋮" icon from its poster tiles.
  var DOTS_ICON = '<svg viewBox="0 0 512 512" aria-hidden="true"><path d="M256 293.594c7.4-.016 14.7-2.219 20.9-6.338 6.2-4.11 11-9.989 13.8-16.872 2.9-6.863 3.6-14.421 2.2-21.719-1.5-7.273-5.1-13.958-10.3-19.247a38.2 38.2 0 0 0-15.7-9.399 37.5 37.5 0 0 0-18.2-.9c-9.2 1.827-17.3 6.987-22.9 14.481-5.5 7.495-8.1 16.789-7.2 26.077.6 6.165 2.7 12.087 6 17.234 3.6 5.148 8.2 9.356 13.7 12.247 5.4 2.921 11.5 4.447 17.7 4.436M256 418.902c7.4-.016 14.7-2.219 20.9-6.339 6.2-4.109 11-9.989 13.8-16.872 2.9-6.862 3.6-14.421 2.2-21.718-1.5-7.274-5.1-13.957-10.3-19.247a38.2 38.2 0 0 0-15.7-9.4 37.44 37.44 0 0 0-18.2-.899c-6.1 1.21-11.7 3.893-16.5 7.814-4.8 3.919-8.5 8.955-10.9 14.662s-3.3 11.919-2.7 18.074c.6 6.164 2.7 12.087 6 17.234 3.6 5.147 8.2 9.356 13.7 12.246 5.4 2.925 11.5 4.454 17.7 4.445M256 168.285c7.4-.016 14.7-2.221 20.9-6.339 6.2-4.109 11-9.99 13.8-16.872 2.9-6.862 3.6-14.421 2.2-21.721-1.5-7.272-5.1-13.954-10.3-19.244a38.2 38.2 0 0 0-15.7-9.4 37.5 37.5 0 0 0-18.2-.901c-6.1 1.212-11.7 3.897-16.5 7.817-4.8 3.922-8.5 8.959-10.9 14.666s-3.3 11.921-2.7 18.076c.6 6.163 2.7 12.087 6 17.234 3.6 5.146 8.2 9.356 13.7 12.246 5.4 2.922 11.5 4.446 17.7 4.438" style="fill:currentcolor"/></svg>';

  function addSimilarRow() {
    var route = detailRoute();
    var old = document.querySelector('.imdbmod-similar-row');
    // Stremio's title page: an inner block with the logo, facts, description, Genres /
    // Cast links and buttons, inside an outer block that scrolls.
    // On a phone the block has no Genres / Cast links; its action buttons are the last part.
    var links = route && (document.querySelector('[class*="hero-"] > [class*="hero-"] > [class*="links-"]') ||
      document.querySelector('[class*="hero-"] > [class*="hero-"] > [class*="actions-"]'));
    var inner = links && links.parentElement;
    var outer = inner && inner.parentElement;
    var C = outer && on('similar') && findStremioClasses();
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
          (p.rating && on('badges') ? '<span class="imdbmod-badge">★ ' + p.rating.toFixed(1) + '</span>' : '') +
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

  // ---- Player: audio delay, night mode and dialogue boost ------------------------------
  // Stremio's Mac app plays with mpv and lets its page send mpv commands through
  // chrome.webview (the same way Stremio's own player does). A change only shows as
  // done once mpv reports the new value back.

  var NIGHT_KEY = 'imdbmod.nightMode';
  var NIGHT_FILTER = '@plusnight:lavfi=[dynaudnorm=f=200:g=21:m=8]';   // evens out loud and quiet sounds
  // Dialogue boost: in 5.1 / 7.1 sound the voices are in the centre channel, so raise it
  // (+6 dB) and lower the others a little (-3 dB): voices about 9 dB clearer, same loudness.
  var VOICE_KEY = 'imdbmod.dialogueBoost';
  var LAYOUTS = { '3.0': 'fl-fr-fc', '3.1': 'fl-fr-fc-lfe', '4.0': 'fl-fr-fc-bc', '4.1': 'fl-fr-fc-lfe-bc', '5.0': 'fl-fr-fc-bl-br',
    '5.0(side)': 'fl-fr-fc-sl-sr', '5.1': 'fl-fr-fc-lfe-bl-br', '5.1(side)': 'fl-fr-fc-lfe-sl-sr', '6.0': 'fl-fr-fc-bc-sl-sr',
    '6.1': 'fl-fr-fc-lfe-bc-sl-sr', '7.0': 'fl-fr-fc-bl-br-sl-sr', '7.1': 'fl-fr-fc-lfe-bl-br-sl-sr', '7.1(wide)': 'fl-fr-fc-lfe-bl-br-flc-frc' };
  var audio = { delay: 0, night: localStorage.getItem(NIGHT_KEY) === '1', voice: localStorage.getItem(VOICE_KEY) === '1', layout: '', observing: false };
  // The mpv filter for the video's channel layout ("5.1(side)" or "fl-fr-fc-..."), or '' without a centre channel.
  function voiceFilter(layout) {
    var names = String(LAYOUTS[layout] || layout || '').toLowerCase().split('-');
    var centre = names.indexOf('fc');
    if (centre < 0 || names.length < 3) return '';
    return '@plusvoice:lavfi=[pan=' + names.map(function (n) { return n.toUpperCase(); }).join('+') + '|' +
      names.map(function (n, i) { return 'c' + i + '=' + (i === centre ? '2' : '0.7') + '*c' + i; }).join('|') + ']';
  }
  function applyVoice() {
    if (!voiceHere()) return;
    mpv('mpv-command', ['af', 'remove', '@plusvoice']);
    var filter = audio.voice && voiceFilter(audio.layout);
    if (filter) { mpv('mpv-command', ['af', 'add', filter]); expectReply('af'); }
  }
  function setVoice(on) {
    audio.voice = on;
    localStorage.setItem(VOICE_KEY, on ? '1' : '0');
    applyVoice();
    renderAudio();
  }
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
    if (name === 'audio-params/channels') {             // a new video, or another audio track
      var layout = String(args[1].data || '');
      if (layout !== audio.layout) { audio.layout = layout; if (audio.voice) applyVoice(); renderAudio(); }
      return;
    }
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
    mpv('mpv-observe-prop', 'audio-params/channels');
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
  // The iPhone and Android TV apps' ffmpeg has no dynaudnorm (or any compressor), so night mode isn't
  // offered there; the TV's has no pan filter either, so no dialogue boost. (Asking mpv for a filter it
  // doesn't have before a video's sound starts makes it play the video with no sound at all.)
  function nightHere() { return !window.imdbmodSupports || window.imdbmodSupports('nightMode'); }
  function voiceHere() { return !window.imdbmodSupports || window.imdbmodSupports('dialogueBoost'); }
  function audioLabel() {
    return 'Audio delay' + (nightHere() ? (voiceHere() ? ', night mode and dialogue boost' : ' and night mode') : voiceHere() ? ' and dialogue boost' : '');
  }
  function setNight(on) {
    if (!nightHere()) return;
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
      audio.layout = '';                            // reported again once the new video's sound starts
      if (audio.delay) setDelay(0);
      if (audio.night && nightHere()) setTimeout(function () { mpv('mpv-command', ['af', 'add', NIGHT_FILTER]); }, 1500);
    }
    var bar = document.querySelector('[class*="control-bar-buttons-container"]');
    if (!bar || bar.querySelector('.imdbmod-audio-btn')) return;
    var sample = bar.querySelector('[class*="control-bar-button"]:not(.imdbmod-dl-player)');
    var button = document.createElement('div');
    button.className = (sample ? sample.className.split(' ')[0] + ' ' : '') + 'imdbmod-audio-btn';
    button.setAttribute('role', 'button');
    button.tabIndex = 0;
    button.title = audioLabel();
    button.innerHTML = ICON.audio;
    var size = sample && sample.querySelector('svg') ? sample.querySelector('svg').getBoundingClientRect().width : 0;
    if (size > 0) button.style.setProperty('--imdbmod-icon', size.toFixed(2) + 'px');
    button.addEventListener('click', function (e) { e.stopPropagation(); popover ? closeAudio() : openAudio(); });
    button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); button.click(); } });
    button.addEventListener('keydown', ownPlayerKeys);
    button.addEventListener('keyup', ownPlayerKeys);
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
      if (what === 'voice' && !b.disabled) setVoice(!audio.voice);
    });
    popover.addEventListener('keydown', ownPlayerKeys);
    popover.addEventListener('keyup', ownPlayerKeys);
    document.body.appendChild(popover);
    document.addEventListener('mousedown', outsideAudio, true);
    renderAudio();
  }
  function closeAudio() {
    if (popover) popover.remove();
    popover = null;
    document.removeEventListener('mousedown', outsideAudio, true);
  }
  // Space and Enter on our controls press them; they mustn't also reach Stremio's player,
  // which pauses on Space (a TV remote's OK arrives as Space in the player).
  function ownPlayerKeys(e) { if (e.key === ' ' || e.key === 'Enter') e.stopPropagation(); }
  function outsideAudio(e) { if (popover && !popover.contains(e.target) && !e.target.closest('.imdbmod-audio-btn')) closeAudio(); }

  function renderAudio() {
    if (!popover) return;
    var ms = Math.round(audio.delay * 1000);
    var label = ms === 0 ? 'In sync' : (ms > 0 ? 'Sound ' + ms + ' ms later' : 'Sound ' + -ms + ' ms earlier');
    // Redrawing drops focus: put it back on the same control (for a TV remote or a keyboard).
    var was = popover.contains(document.activeElement) && document.activeElement.getAttribute('data-audio');
    if (was === 'reset') was = 'plus';   // "Reset to 0" goes away once the delay is 0
    popover.innerHTML = '<div class="imdbmod-audio-heading">Audio</div>' +
      '<div class="imdbmod-audio-row"><div class="imdbmod-audio-text"><div class="imdbmod-audio-title">Audio delay</div><div class="imdbmod-muted">' + esc(label) + '</div></div>' +
      '<div class="imdbmod-audio-steps"><button type="button" class="imdbmod-round" data-audio="minus" aria-label="Sound 50 ms earlier">' + svg('<path d="M5 12h14"/>') + '</button>' +
      '<span>' + (ms > 0 ? '+' : '') + ms + ' ms</span><button type="button" class="imdbmod-round" data-audio="plus" aria-label="Sound 50 ms later">' + svg('<path d="M12 5v14M5 12h14"/>') + '</button></div></div>' +
      (ms ? '<button type="button" class="imdbmod-text-button" data-audio="reset">Reset to 0</button>' : '') +
      (nightHere() ? '<div class="imdbmod-audio-row"><div class="imdbmod-audio-text"><div class="imdbmod-audio-title">Night mode</div><div class="imdbmod-muted">Quiet dialogue louder, loud scenes softer</div></div>' +
      '<button type="button" class="imdbmod-toggle' + (audio.night ? ' imdbmod-checked' : '') + '" role="switch" aria-checked="' + audio.night + '" data-audio="night" aria-label="Night mode"></button></div>' : '') +
      (voiceHere() ? voiceRow() : '') +
      (unconfirmed ? '<p class="imdbmod-audio-warn">Stremio\'s player didn\'t confirm this change, so it may not work in this version of Stremio.</p>' : '');
    var again = was && popover.querySelector('[data-audio="' + was + '"]');
    if (again && !again.disabled) again.focus({ preventScroll: true });
  }

  function voiceRow() {
    var stereo = audio.layout && !voiceFilter(audio.layout);   // this video's sound has no centre channel
    var note = stereo ? "Needs 5.1 or 7.1 sound. This video's sound is " + (audio.layout === 'stereo' ? 'stereo' : audio.layout) + '.'
      : 'Clearer voices in 5.1 and 7.1 sound';
    return '<div class="imdbmod-audio-row"><div class="imdbmod-audio-text"><div class="imdbmod-audio-title">Dialogue boost</div><div class="imdbmod-muted">' + esc(note) + '</div></div>' +
      '<button type="button" class="imdbmod-toggle' + (audio.voice && !stereo ? ' imdbmod-checked' : '') + '" role="switch" aria-checked="' + (audio.voice && !stereo) +
      '" data-audio="voice" aria-label="Dialogue boost"' + (stereo ? ' disabled' : '') + '></button></div>';
  }

  // ---- Sign in with your phone ---------------------------------------------------------
  // For a screen where typing a password is a chore (a TV), or where there's no plain Stremio
  // to bring the sign-in over from. Stremio's link service (the one its own TV apps use) gives
  // a code and a QR code; the user signs in to Stremio on their phone with it (or creates an
  // account there), and this page signs in with the key Stremio hands back. The key goes
  // straight to Stremio's core and nowhere else.

  var LINK_API = 'https://link.stremio.com/api/v2/';
  var PHONE_ICON = svg('<rect x="6" y="2" width="12" height="20" rx="2"/><path d="M11 18h2"/>');

  function addCodeSignIn() {
    if (!/^#\/intro/.test(location.hash)) return;
    var options = document.querySelector('[class*="options-container"]');
    var sample = options && options.querySelector('[class*="signup-form-button"]');
    if (!sample || options.querySelector('.imdbmod-code-signin')) return;
    // Stremio's own buttons on this screen: the outlined "Sign up with email" look, with an
    // icon like the Facebook and Apple buttons have.
    var icon = options.querySelector('[class*="facebook-button"] svg');
    var label = sample.querySelector('[class*="label"]');
    var button = document.createElement('div');
    button.className = sample.className + ' imdbmod-code-signin';
    button.tabIndex = 0;
    button.setAttribute('role', 'button');
    button.innerHTML = PHONE_ICON.replace('<svg ', '<svg class="' + esc(icon ? icon.getAttribute('class') : '') + '" ') +
      '<div class="' + esc(label ? label.className : '') + '">Sign in with your phone</div>';
    // First in the column: no space above, and Stremio's gap below (the one under its Facebook button).
    var facebook = icon && icon.parentElement;
    button.style.marginTop = '0';
    button.style.marginBottom = facebook ? getComputedStyle(facebook).marginBottom : '';
    button.addEventListener('click', openCodeSignIn);
    button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openCodeSignIn(); } });
    options.insertBefore(button, options.firstChild);
    // With a TV remote, Stremio's own start in the Email box means the on-screen keyboard
    // first; start on the phone option instead (Email is still one press away).
    if (window.imdbmodHost && window.imdbmodHost.remote) {
      var active = document.activeElement;
      if (!active || active === document.body || (active.tagName === 'INPUT' && !active.value)) button.focus({ preventScroll: true });
    }
  }

  function isSignedIn() {
    try { var p = JSON.parse(localStorage.getItem('profile')); if (typeof p === 'string') p = JSON.parse(p); return !!(p && p.auth && p.auth.key); } catch (e) { return false; }
  }

  function openCodeSignIn() {
    var timer = null, started = 0, closed = false;
    var CANCEL = '<button type="button" class="imdbmod-action imdbmod-action-secondary" data-close>Cancel</button>';
    var box = window.imdbmodDialog('imdbmod-code-dialog', '', function (e) {
      if (e.target.closest('[data-new-code]')) newCode();
    });
    box.onclose = function () { closed = true; clearTimeout(timer); };
    function show(body, buttons) {
      box.setContent('<div class="imdbmod-modal-title">Sign in with your phone</div><div class="imdbmod-modal-body">' + body + '</div>' +
        '<div class="imdbmod-modal-buttons">' + buttons + '</div>');
      // Redrawn: keep a TV remote's focus inside the dialog.
      if (!box.contains(document.activeElement)) {
        var main = box.querySelector('[data-new-code]') || box.querySelector('.imdbmod-modal-box');
        if (main) main.focus({ preventScroll: true });
      }
    }
    function tryAgain(message, label) {
      show('<p class="imdbmod-muted">' + message + '</p>', CANCEL + '<button type="button" class="imdbmod-action" data-new-code>' + label + '</button>');
    }
    function newCode() {
      clearTimeout(timer);
      show('<p class="imdbmod-muted">Getting a code…</p>', CANCEL);
      fetch(LINK_API + 'create?type=Create').then(function (r) { return r.json(); }).then(function (res) {
        var c = res && res.result;
        if (!c || !c.code || !c.link) throw new Error('no code');
        if (closed) return;
        var link = c.link.replace(/^https?:\/\//, '');
        show('<div class="imdbmod-code-box"><img class="imdbmod-code-qr" alt="QR code for ' + esc(link) + '" src="' + esc(c.qrcode) + '">' +
          '<ol class="imdbmod-code-steps"><li>Scan the QR code with your phone\'s camera, or open this link on any device:' +
          '<div class="imdbmod-code-link">' + esc(link.slice(0, link.length - c.code.length)) + '<b>' + esc(c.code) + '</b></div></li>' +
          '<li>Sign in to Stremio there, or create an account.</li><li>This screen signs in by itself.</li></ol></div>' +
          '<p class="imdbmod-muted imdbmod-code-wait">Waiting for you to sign in…</p>', CANCEL);
        started = Date.now();
        poll(c.code);
      }).catch(function () {
        if (!closed) tryAgain('Couldn\'t get a sign-in code from Stremio. Check the internet connection and try again.', 'Try again');
      });
    }
    function poll(code) {
      timer = setTimeout(function () {
        if (closed) return;
        if (Date.now() - started > 10 * 60 * 1000) return tryAgain('This code has expired.', 'Get a new code');
        fetch(LINK_API + 'read?type=Read&code=' + encodeURIComponent(code)).then(function (r) { return r.json(); }).then(function (res) {
          if (closed) return;
          var key = res && res.result && res.result.authKey;
          if (!key) return poll(code);   // not signed in on the phone yet
          signIn(key);
        }).catch(function () { if (!closed) poll(code); });
      }, 3000);
    }
    function signIn(key) {
      show('<p class="imdbmod-muted">Signing in…</p>', '');
      window.core.dispatch({ action: 'Ctx', args: { action: 'Authenticate', args: { type: 'LoginWithToken', token: key } } });
      var until = Date.now() + 15000;
      (function wait() {
        if (closed) return;
        if (isSignedIn()) {
          box.close();
          location.hash = '#/';
          if (window.imdbmodToast) window.imdbmodToast('Signed in to Stremio.');
        } else if (Date.now() > until) {
          tryAgain('Stremio didn\'t finish signing in. Try again with a new code.', 'Get a new code');
        } else setTimeout(wait, 500);
      })();
    }
    newCode();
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
    '  border-radius: var(--border-radius); background-color: var(--modal-background-color); box-shadow: var(--outer-glow); color: var(--foreground-color-primary, var(--primary-foreground-color)); ',
    // TV remote: Stremio's arrow-key navigation moves into the dialog and stays there (as in Stremio's dropdowns).
    '  --spatial-navigation-contain: contain; }',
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
    // Sign in with your phone. The QR code sits on white so phone cameras can read it.
    '.imdbmod-code-dialog .imdbmod-modal-box { width: 44rem; }',
    '.imdbmod-code-box { display: flex; align-items: center; gap: 2rem; }',
    '.imdbmod-code-qr { flex: none; width: 12rem; height: 12rem; padding: .75rem; border-radius: var(--border-radius); background-color: #fff; }',
    '.imdbmod-code-steps { margin: 0; padding-left: 1.2rem; } .imdbmod-code-steps li { margin-bottom: .75rem; }',
    '.imdbmod-code-link { margin-top: .25rem; font-size: 1.3rem; } .imdbmod-code-link b { font-size: 1.8rem; letter-spacing: .2rem; }',
    '.imdbmod-code-wait { margin: 1.5rem 0 0; }',
    '.imdbmod-modal-buttons { flex: none; display: flex; flex-wrap: wrap; gap: 1rem; margin: 2rem 0; }',
    // Buttons (ModalDialog .action-button): green main action, overlay for the other one.
    // min-width: a label too long to share the row (on a phone) moves its button to its own row.
    '.imdbmod-action { flex: 1; min-width: max-content; display: flex; align-items: center; justify-content: center; height: 3.5rem; padding: 1.2rem; border: 0; border-radius: 3.5rem;',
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
    '.imdbmod-toggle:disabled { opacity: .4; cursor: default; }',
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
    '@media (max-width: 640px) { .imdbmod-similar-row { margin: 1.5rem 0 1rem; } }',   // phones: line up with the sources list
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
    // Phones: one row that scrolls sideways, like Stremio's own chips, instead of a stack of rows.
    '@media (max-width: 640px) { .imdbmod-local-folders { flex-wrap: nowrap; overflow-x: auto; scrollbar-width: none; } .imdbmod-local-folders::-webkit-scrollbar { display: none; } }',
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
    '.imdbmod-local-noposter svg { width: 30%; height: auto; }',
    // Settings: our page takes the place of the Interface page Stremio shows for our address.
    '.imdbmod-settings-on [class*="settings-content"] [class*="pane-"] > :not(.imdbmod-settings-page) { display: none !important; }'
  ].join('\n');
  document.documentElement.appendChild(style);

  // ---- Settings: a Stremio Plus group with "Features" and "About" -----------------------
  // Stremio shows its Interface page for a settings address it doesn't know, so on our two
  // addresses we hide that page and show ours in its place, built from the same components:
  // the class names come from Stremio's live page and stylesheets (they carry a build hash).

  var REPO = 'https://github.com/IamAliSufyan/stremio-plus';
  var SUPPORT_URL = '';                            // "Buy the developer a coffee" link; the row shows once it's set
  var SETTINGS_PAGES = { 'stremio-plus': 'Features', 'stremio-plus-about': 'About' };
  var FEATURE_GROUPS = [
    { title: 'Ratings', rows: [
      ['badges', 'IMDb rating on posters', 'A ★ rating on posters on the Board, Discover, Library and Search, and in More like this.'],
      ['discoverSort', 'Sort by IMDb in Discover', "A button next to Discover's filters that puts the highest rated titles first."]] },
    { title: 'Discover and Library', rows: [
      ['hideWatched', 'Hide watched in Discover', 'A button in Discover that hides watched titles, or shows only them.'],
      ['libraryFilters', 'Library filters', 'Genre, decade and IMDb rating filters in the Library, and Sort by IMDb.'],
      ['localFiles', 'Local files in the Library', "Videos you downloaded and folders you add, played in Stremio's player."]] },
    { title: 'Board and title pages', rows: [
      ['homeRows', 'Edit home rows', "Hide and reorder the Board's rows (Edit home rows, at the end of the Board). When off, the Board shows Stremio's own rows and order."],
      ['similar', 'More like this', 'A row of similar titles on every movie and series page.'],
      ['spotlight', 'Spotlight', "Stremio's own large featured titles at the top of the Board, with Play and Library buttons. Saved in your Stremio account, so it shows in every Stremio app you use."]] },
    { title: 'Sources', rows: [
      ['sourceTools', 'Sort, filters and icons', 'Sort by, Filters and a search box above the sources list, with seeders, size and source shown as icons.'],
      ['sourceDownload', 'Download button on each source', 'Download a source without playing it first.'],
      ['seasonDownload', 'Download a whole season', "A button in a series' season bar that downloads every episode, one at a time."]] },
    { title: 'Player', rows: [
      ['playerDownload', 'Download button in the player', "Downloads the video you're watching."],
      ['audio', 'Audio delay, night mode and dialogue boost', "A button in the player's bottom bar."]] },
  ];
  var helperSettings = null;                        // { version, downloadsDir, menuBarIcon } from the helper

  // Stremio's own Board spotlight is a setting of the Stremio account (boardSpotlight), with no
  // switch in Stremio's settings; this is that switch.
  var spotlightOn = false;
  function readSpotlight() {
    if (!window.core || !window.core.getState) return;
    window.core.getState('ctx').then(function (ctx) {
      var b = ctx && ctx.profile && ctx.profile.settings && ctx.profile.settings.boardSpotlight;
      var now = !!(b && b.enabled);
      if (now !== spotlightOn) { spotlightOn = now; schedule(); }
    }, function () {});
  }
  function setSpotlight(enabled) {
    window.core.getState('ctx').then(function (ctx) {
      var settings = ctx.profile.settings;
      var b = Object.assign({ catalogs: [], showCatalogRows: true }, settings.boardSpotlight, { enabled: enabled });
      window.core.dispatch({ action: 'Ctx', args: { action: 'UpdateSettings', args: Object.assign({}, settings, { boardSpotlight: b }) } });
      spotlightOn = enabled;
      schedule();
    });
  }

  // On a phone Stremio's Settings is a list (a "hub") that it shows for any address it doesn't
  // know, so our pages there live at the Interface page's address: #/settings/interface?plus=...
  function settingsPage() {
    var m = /^#\/settings\/interface\?(?:.*&)?plus=([\w-]+)/.exec(location.hash) || /^#\/settings\/([\w-]+)/.exec(location.hash);
    return m && SETTINGS_PAGES[m[1]] ? m[1] : '';
  }
  function hostName() {
    var p = window.imdbmodHost && window.imdbmodHost.platform;
    return p === 'ios' ? 'iPhone' : p ? 'TV' : 'Mac';
  }

  var settingsClasses = null;
  function findSettingsClasses() {
    if (settingsClasses) return settingsClasses;
    var nav = document.querySelector('nav[class*="menu-"]');
    var group = nav && nav.querySelector(':scope > [class*="group-"]');
    var item = group && group.querySelector('a[class*="item-"]');
    var pane = document.querySelector('[class*="settings-content"] [class*="pane-"]');
    var page = pane && pane.querySelector('[class*="page-container-"]');
    var row = page && page.querySelector('[class*="row-"][data-row]');
    var toggle = page && page.querySelector('[role="switch"][class*="toggle-container-"]');
    function cls(el, prefix) {
      var m = el && new RegExp('(?:^|\\s)(' + prefix + '-[\\w-]{5})(?=\\s|$)').exec(el.className);
      return m ? m[1] : '';
    }
    if (!item && nav) return null;
    var anyButton = document.querySelector('[class*="settings-content"] [class*="button-container-"]');
    var navC = !item ? { button: cls(anyButton, 'button-container') } : {
      group: cls(group, 'group'), groupLabel: cls(group.querySelector('[class*="label-"]'), 'label'),
      item: cls(item, 'item'), itemLabel: cls(item.querySelector('[class*="item-label-"]'), 'item-label'),
      itemIcon: item.querySelector('svg') ? item.querySelector('svg').getAttribute('class') : '',
      button: cls(item, 'button-container'),
      selected: cls(nav && nav.querySelector('a[aria-current="page"]'), 'selected'),
    };
    // The page parts are only on Stremio's Interface page (shown under our addresses too).
    if (!(page && row && toggle && (navC.selected || !nav))) return navC;
    var text = row.querySelector('[class*="text-"]');
    var C = Object.assign(navC, {
      pageContainer: cls(page, 'page-container'), page: cls(page.firstElementChild, 'page'),
      head: cls(page.querySelector('[class*="head-"]'), 'head'), h1: cls(page.querySelector('h1'), 'title'),
      scope: cls(page.querySelector('[class*="head-"] [class*="scope-"]'), 'scope'),
      section: cls(page.querySelector('section'), 'group'), heading: cls(page.querySelector('section > [class*="heading-"]'), 'heading'),
      h2: cls(page.querySelector('section h2'), 'title'), card: cls(page.querySelector('[class*="card-"]'), 'card'),
      row: cls(row, 'row'), rowHeading: cls(row.querySelector('[class*="heading-"]'), 'heading'),
      text: cls(text, 'text'), label: cls(row.querySelector('[class*="label-"]'), 'label'),
      control: cls(row.querySelector('[class*="control-"]'), 'control'),
      toggle: cls(toggle, 'toggle-container'), toggleKnob: cls(toggle.firstElementChild, 'toggle'),
    });
    // The rest isn't on the Interface page: read it from Stremio's stylesheets.
    var rules = [];
    function walk(list) {
      for (var i = 0; i < list.length; i++) {
        if (list[i].selectorText) rules.push(list[i]);
        else if (list[i].cssRules) walk(list[i].cssRules);
      }
    }
    for (var s = 0; s < document.styleSheets.length; s++) { try { walk(document.styleSheets[s].cssRules); } catch (e) {} }
    var all = rules.map(function (r) { return r.selectorText; }).join('\n');
    var H = '([\\w-]{5})(?![\\w-])';
    function grab(re) { var m = new RegExp(re).exec(all); return m ? m.slice(1) : []; }
    var d = grab('\\.' + C.text + ' \\.description-' + H);
    var link = grab('\\.link-row-' + H + ' \\.icon-' + H + ' \\.svg-' + H);
    var rb = grab('\\.row-button-' + H + '\\.primary-' + H);
    var thin = grab('\\.' + C.row + '\\.thin-' + H);
    var value = rules.filter(function (r) { return /^\.value-[\w-]{5}$/.test(r.selectorText) && /tabular-nums/.test(r.style.cssText); })[0];
    C.description = d[0] ? 'description-' + d[0] : '';
    C.linkRow = link[0] ? 'link-row-' + link[0] : ''; C.linkIcon = link[1] ? 'icon-' + link[1] : ''; C.linkSvg = link[2] ? 'svg-' + link[2] : '';
    C.rowButton = rb[0] ? 'row-button-' + rb[0] : ''; C.primary = rb[1] ? 'primary-' + rb[1] : '';
    C.thin = thin[0] ? 'thin-' + thin[0] : '';
    C.value = value ? value.selectorText.slice(1) : '';
    C.complete = true;
    settingsClasses = C;
    return C;
  }

  // Stremio's own icons for the menu (Plus) and the "opens in a new tab" mark.
  var PLUS_MENU_ICON = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="3" width="18" height="18" rx="5"/><path d="M12 8v8M8 12h8"/></svg>';
  var INFO_MENU_ICON = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 8h.01"/></svg>';
  var EXTERNAL_ICON = '<svg viewBox="0 0 512 512"><path d="M372.1 225.6v150.7c0 4.75-.92 9.45-2.75 13.86a35.9 35.9 0 0 1-7.85 11.74 36.1 36.1 0 0 1-11.73 7.85 36.3 36.3 0 0 1-13.87 2.75H118.8c-4.75 0-9.46-.93-13.86-2.75a36.23 36.23 0 0 1-19.59-19.6c-1.82-4.4-2.75-9.1-2.75-13.85V159.2c0-4.76.93-9.46 2.75-13.86 1.82-4.39 4.48-8.38 7.85-11.74 3.36-3.37 7.35-6.03 11.74-7.85 4.4-1.82 9.11-2.75 13.86-2.75h151.5M328.71 65.2H429.9v101.19M221.6 263.7 420.11 84.99" style="stroke:currentcolor;stroke-linecap:round;stroke-linejoin:round;stroke-width:39.699;fill:none"/></svg>';

  function settingsRow(C, id, label, desc, control, extra) {
    return '<div class="' + C.row + (extra ? ' ' + extra : '') + '" data-row="' + id + '"><div class="' + C.rowHeading + '"><div class="' + C.text + '">' +
      '<div class="' + C.label + '">' + esc(label) + '</div>' + (desc ? '<div class="' + C.description + '">' + esc(desc) + '</div>' : '') +
      '</div></div><div class="' + C.control + '">' + control + '</div></div>';
  }
  function settingsToggle(C, key, label, isOn) {
    return '<div tabindex="0" role="switch" aria-checked="' + isOn + '" aria-label="' + esc(label) + '" data-feature="' + key + '" class="' +
      C.toggle + (isOn ? ' checked' : '') + ' ' + C.button + '"><div class="' + C.toggleKnob + '"></div></div>';
  }
  function settingsSection(C, title, inner) {
    return '<section class="' + C.section + '" aria-label="' + esc(title) + '"><div class="' + C.heading + '"><h2 class="' + C.h2 + '">' + esc(title) +
      '</h2></div><div class="' + C.card + '">' + inner + '</div></section>';
  }
  function linkRow(C, label, href) {
    return '<a tabindex="0" title="' + esc(label) + '" target="_blank" rel="noopener" class="' + C.linkRow + ' ' + C.button + '" href="' + esc(href) + '">' +
      '<div>' + esc(label) + '</div><div class="' + C.linkIcon + '" role="img" aria-label="Opens in a new tab">' + EXTERNAL_ICON.replace('<svg', '<svg class="' + C.linkSvg + '"') + '</div></a>';
  }

  function settingsHtml(C, which) {
    var hs = helperSettings || {};
    var head = '<div class="' + C.head + '"><h1 class="' + C.h1 + '">' + (which === 'stremio-plus' ? 'Stremio Plus' : 'About Stremio Plus') + '</h1>' +
      (which === 'stremio-plus' && C.scope ? '<p class="' + C.scope + '">' + (syncAccount() ? 'Synced with your Stremio account' : 'Saved on this ' + hostName()) + '</p>' : '') + '</div>';
    if (which === 'stremio-plus') {
      var supports = window.imdbmodSupports || function () { return true; };
      var groups = FEATURE_GROUPS.map(function (g) {
        var rows = g.rows.filter(function (r) { return supports(r[0]); });
        return rows.length ? settingsSection(C, g.title, rows.map(function (r) {
          var name = r[0] === 'audio' ? audioLabel() : r[1];
          return settingsRow(C, r[0], name, r[2], settingsToggle(C, r[0], name, r[0] === 'spotlight' ? spotlightOn : on(r[0])));
        }).join('')) : '';
      }).join('');
      if (!supports('downloads')) return head + groups;
      var folder = hs.downloadsDir ? hs.downloadsDirLabel || String(hs.downloadsDir).replace(/^\/Users\/[^/]+/, '~') : '';
      groups += settingsSection(C, 'Downloads',
        settingsRow(C, 'folder', 'Download folder', folder || "You choose it on your first download.",
          supports('chooseFolder') ? '<div tabindex="0" role="button" data-action="folder" class="' + C.rowButton + ' ' + C.button + '"><div>' + (folder ? 'Change' : 'Choose') + '</div></div>' : '') +
        (supports('menuBarIcon') ? settingsRow(C, 'menuBarIcon', 'Menu bar icon', 'Shows play, pause and download progress in the Mac menu bar.',
          settingsToggle(C, 'menuBarIcon', 'Menu bar icon', hs.menuBarIcon !== false)) : ''));
      return head + groups;
    }
    var about = settingsSection(C, 'Stremio Plus',
      settingsRow(C, 'intro', 'Made by IamAliSufyan',
        'A free, open-source mod for the Stremio app on macOS: IMDb ratings, downloads, local files and better source lists. Not made by or connected with Stremio.', '') +
      settingsRow(C, 'version', 'Version', '', '<div class="' + C.value + '">' + esc(hs.version || '') + '</div>', C.thin));
    var links = settingsSection(C, 'Links', linkRow(C, 'Source code on GitHub', REPO) + linkRow(C, "What's new", REPO + '/releases') +
      linkRow(C, 'Report a problem', REPO + '/issues/new'));
    var support = SUPPORT_URL ? settingsSection(C, 'Support', linkRow(C, 'Buy the developer a coffee', SUPPORT_URL)) : '';
    return head + about + links + support;
  }

  function loadHelperSettings(body) {
    return fetch('/__imdb/settings', { method: body ? 'POST' : 'GET', headers: { 'x-imdbmod': '1', 'content-type': 'application/json' },
      body: body ? JSON.stringify(body) : undefined }).then(function (r) { return r.json(); })
      .then(function (d) { if (d && 'version' in d) helperSettings = d; schedule(); }, function () {});
  }

  // Phone: a "Stremio Plus" card in Stremio's settings list, made from its own rows.
  function addHubGroup() {
    var hub = document.querySelector('[class*="settings-content"] [class*="hub-"]');
    if (!hub || hub.querySelector('.imdbmod-hub-card')) return;
    var sampleRow = hub.querySelector(':scope > div[class*="card-"] > a[class*="row-"][data-page]');
    var label = hub.querySelector(':scope > [class*="label-"]');
    var firstCard = sampleRow && sampleRow.parentElement;
    if (!label || !firstCard) return;
    var ourLabel = label.cloneNode(false);
    ourLabel.textContent = 'Stremio Plus';
    ourLabel.classList.add('imdbmod-hub-label');
    var card = firstCard.cloneNode(false);
    card.classList.add('imdbmod-hub-card');
    [['stremio-plus', 'Features', 'Ratings, filters, downloads', PLUS_MENU_ICON], ['stremio-plus-about', 'About', 'Version, links', INFO_MENU_ICON]].forEach(function (p) {
      var row = sampleRow.cloneNode(true);
      row.setAttribute('href', '#/settings/interface?plus=' + p[0]);
      row.setAttribute('title', p[1]);
      row.setAttribute('data-page', p[0]);
      var icon = row.querySelector('svg');
      icon.outerHTML = p[3].replace('<svg', '<svg class="' + icon.getAttribute('class') + '"');
      var texts = row.querySelectorAll('[class*="text-"] > div');
      if (texts[0]) texts[0].textContent = p[1];
      if (texts[1]) texts[1].textContent = p[2];
      card.appendChild(row);
    });
    hub.insertBefore(card, firstCard.nextSibling);
    hub.insertBefore(ourLabel, card);
  }

  function addSettings() {
    var nav = document.querySelector('nav[class*="menu-"]');
    var ours = document.querySelector('.imdbmod-settings-group');
    if (/^#\/settings/.test(location.hash) && !nav) addHubGroup();
    var phonePage = !nav && settingsPage() && document.querySelector('[class*="settings-content"] [class*="pane-"] [class*="page-container-"]:not(.imdbmod-settings-page)');
    if (!/^#\/settings/.test(location.hash) || !nav && !phonePage) {
      document.documentElement.classList.remove('imdbmod-settings-on');
      return;
    }
    var C = findSettingsClasses();
    if (!C || nav && !C.selected && !settingsClasses) return;
    if (nav && (!ours || ours.parentElement !== nav)) {
      if (ours) ours.remove();
      ours = document.createElement('div');
      ours.className = C.group + ' imdbmod-settings-group';
      ours.innerHTML = '<div class="' + C.groupLabel + '">Stremio Plus</div>' +
        [['stremio-plus', 'Features', PLUS_MENU_ICON], ['stremio-plus-about', 'About', INFO_MENU_ICON]].map(function (p) {
          return '<a tabindex="0" title="' + p[1] + '" class="' + C.item + ' ' + C.button + '" href="#/settings/' + p[0] + '" data-page="' + p[0] + '">' +
            p[2].replace('<svg', '<svg class="' + C.itemIcon + '"') + '<div class="' + C.itemLabel + '">' + p[1] + '</div></a>';
        }).join('');
      var first = nav.querySelector(':scope > [class*="group-"]');
      nav.insertBefore(ours, first ? first.nextElementSibling : null);   // right after Preferences
    }
    var which = settingsPage();
    document.documentElement.classList.toggle('imdbmod-settings-on', !!which);
    // Selected item: ours on our pages, Stremio's own otherwise.
    if (nav) ours.querySelectorAll('a[data-page]').forEach(function (a) {
      var sel = a.getAttribute('data-page') === which;
      a.classList.toggle(C.selected, sel);
      if (sel) a.setAttribute('aria-current', 'page'); else a.removeAttribute('aria-current');
    });
    if (nav) nav.querySelectorAll('a[aria-current="page"]:not([data-page])').forEach(function (a) {
      if (!which) return;
      a.classList.remove(C.selected);
      a.removeAttribute('aria-current');
    });
    var pane = document.querySelector('[class*="settings-content"] [class*="pane-"]');
    var page = pane && pane.querySelector('.imdbmod-settings-page');
    if (!which || !pane || !C.complete) { if (page) page.remove(); return; }
    if (!helperSettings) { helperSettings = {}; loadHelperSettings(); }
    if (which === 'stremio-plus') readSpotlight();
    if (!page) {
      page = document.createElement('div');
      page.className = C.pageContainer + ' imdbmod-settings-page';
      page.innerHTML = '<div class="' + C.page + '"></div>';
      page.addEventListener('click', onSettingsClick);
      page.addEventListener('keydown', function (e) {
        var t = e.target.closest('[data-feature], [data-action]');
        if (t && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); t.click(); }
      });
      pane.appendChild(page);
    }
    var html = settingsHtml(C, which);
    // Phone: Stremio's own "< Settings" link at the top, as on its other settings pages.
    var back = !nav && pane.querySelector('[class*="page-container-"]:not(.imdbmod-settings-page) a[class*="back-"]');
    if (back) html = back.outerHTML + html;
    var inner = page.firstElementChild;
    if (inner.getAttribute('data-html') !== html) {
      // Rebuilding drops the focused switch; put focus back on it so the remote keeps working.
      var focused = inner.contains(document.activeElement) && document.activeElement.closest('[data-feature], [data-action]');
      var focusSel = focused && (focused.hasAttribute('data-feature')
        ? '[data-feature="' + focused.getAttribute('data-feature') + '"]' : '[data-action="' + focused.getAttribute('data-action') + '"]');
      inner.setAttribute('data-html', html);
      inner.innerHTML = html;
      var refocus = focusSel && inner.querySelector(focusSel);
      if (refocus) refocus.focus({ preventScroll: true });
      if (page.getAttribute('data-page') !== which) { page.setAttribute('data-page', which); page.scrollTop = 0; }
    }
  }

  function onSettingsClick(e) {
    var sw = e.target.closest('[data-feature]');
    if (sw) {
      var key = sw.getAttribute('data-feature');
      if (key === 'menuBarIcon') return loadHelperSettings({ menuBarIcon: sw.getAttribute('aria-checked') !== 'true' }).then(schedulePush);
      if (key === 'spotlight') return setSpotlight(!spotlightOn);
      window.imdbmodSetFeature(key, !on(key));
      return schedule();
    }
    if (e.target.closest('[data-action="folder"]') && window.imdbmodChooseDownloadsFolder) {
      window.imdbmodChooseDownloadsFolder().then(function () { loadHelperSettings(); });
    }
  }

  // ---- Settings sync through the Stremio account ------------------------------------
  // Stremio's server only keeps the account, addons and Library, and a Library entry only
  // keeps Stremio's own fields. So the mod's choices live in one hidden Library entry
  // (marked removed, so it never shows), as JSON in its poster field. It syncs to every
  // device with the account, and comes back on sign-in. Things that belong to one Mac
  // (download folder, local folders, rating caches) aren't synced. Newest change wins.

  var SYNC_KEYS = ['imdbmod.features', 'imdbmod.boardRows', 'imdbmod.libraryFilter', 'imdbmod.sort', 'imdbmod.sourceFilters',
    'imdbmod.sourceSort', 'imdbmod.watchedFilter', 'imdbmod.nightMode', 'imdbmod.dialogueBoost', 'imdbmod.localFiles'];
  var SYNC_ID = 'stremioplus:settings';
  var SYNCED_AT_KEY = 'imdbmod.syncedAt';          // account id -> time of the settings applied or sent last
  var STREMIO_API = 'https://api.strem.io/api/';
  var syncCtime = null;
  var syncKey = '';
  var pushTimer = null;
  var applyingSync = false;

  function syncAccount() {
    try {
      var p = JSON.parse(localStorage.getItem('profile'));
      if (typeof p === 'string') p = JSON.parse(p);
      return p && p.auth && p.auth.key ? { key: p.auth.key, id: (p.auth.user && p.auth.user._id) || 'user' } : null;
    } catch (e) { return null; }
  }
  function stremioApi(method, body) {
    return fetch(STREMIO_API + method, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) })
      .then(function (r) { return r.json(); })
      .then(function (d) { if (d.error) throw new Error(d.error.message); return d.result; });
  }
  function syncedAt(acc) {
    try { return (JSON.parse(localStorage.getItem(SYNCED_AT_KEY)) || {})[acc.id] || 0; } catch (e) { return 0; }
  }
  function setSyncedAt(acc, t) {
    var all = {};
    try { all = JSON.parse(localStorage.getItem(SYNCED_AT_KEY)) || {}; } catch (e) {}
    all[acc.id] = t;
    localStorage.setItem(SYNCED_AT_KEY, JSON.stringify(all));
  }
  function toBase64(text) {
    var bytes = new TextEncoder().encode(text);
    var s = '';
    for (var i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
    return btoa(s);
  }
  function fromBase64(b64) {
    var s = atob(b64);
    var bytes = new Uint8Array(s.length);
    for (var i = 0; i < s.length; i++) bytes[i] = s.charCodeAt(i);
    return new TextDecoder().decode(bytes);
  }
  // A Library entry in the exact shape Stremio's own entries have.
  function syncRecord(data) {
    var now = new Date().toISOString();
    return {
      _id: SYNC_ID, name: 'Stremio Plus settings', type: 'other', posterShape: 'poster',
      poster: 'data:application/json;base64,' + toBase64(JSON.stringify(data)),
      removed: true, temp: true, _ctime: syncCtime || now, _mtime: now,
      state: { lastWatched: null, timeWatched: 0, timeOffset: 0, overallTimeWatched: 0, timesWatched: 0, flaggedWatched: 0,
        duration: 0, video_id: null, watched: null, noNotif: true },
      behaviorHints: { defaultVideoId: null, featuredVideoId: null, hasScheduledVideos: false },
    };
  }

  // Writes the synced choices here; true if anything the page reads at start changed.
  // A choice the account doesn't have yet is kept as it is (and sent back with the rest).
  function applySynced(settings) {
    var changed = false;
    applyingSync = true;
    SYNC_KEYS.forEach(function (k) {
      if (!Object.prototype.hasOwnProperty.call(settings, k)) return;
      var v = String(settings[k]);
      if (localStorage.getItem(k) === v) return;
      localStorage.setItem(k, v);
      changed = true;
    });
    applyingSync = false;
    if (typeof settings.menuBarIcon === 'boolean') {
      fetch('/__imdb/settings', { method: 'POST', headers: { 'x-imdbmod': '1', 'content-type': 'application/json' },
        body: JSON.stringify({ menuBarIcon: settings.menuBarIcon }) }).catch(function () {});
    }
    return changed;
  }

  function pushSettings() {
    var acc = syncAccount();
    if (!acc) return;
    fetch('/__imdb/settings', { headers: { 'x-imdbmod': '1' } }).then(function (r) { return r.json(); }, function () { return {}; })
      .then(function (hs) {
        var settings = {};
        SYNC_KEYS.forEach(function (k) { var v = localStorage.getItem(k); if (v !== null) settings[k] = v; });
        if (hs && typeof hs.menuBarIcon === 'boolean') settings.menuBarIcon = hs.menuBarIcon;
        var t = Date.now();
        return stremioApi('datastorePut', { authKey: acc.key, collection: 'libraryItem', changes: [syncRecord({ v: 1, t: t, settings: settings })] })
          .then(function () { setSyncedAt(acc, t); if (!syncCtime) syncCtime = new Date(t).toISOString(); });
      })
      .catch(function () { /* offline: sent with the next change */ });
  }
  function schedulePush() {
    clearTimeout(pushTimer);
    pushTimer = setTimeout(pushSettings, 2000);
  }

  // On start (and after signing in): take the account's settings if they're newer than the
  // ones here, otherwise send ours. Taking them reloads the page once so everything uses them.
  function startSync() {
    var acc = syncAccount();
    if (!acc) return;
    stremioApi('datastoreGet', { authKey: acc.key, collection: 'libraryItem', ids: [SYNC_ID], all: false }).then(function (items) {
      var item = items && items[0];
      var data = null;
      if (item) {
        syncCtime = item._ctime || null;
        try { data = JSON.parse(fromBase64(String(item.poster || '').split(',')[1] || '')); } catch (e) {}
      }
      var mine = syncedAt(acc);
      if (data && data.t && data.settings && data.t > mine) {
        // Choices set here that the account doesn't have: send them back merged in.
        var extra = SYNC_KEYS.some(function (k) { return localStorage.getItem(k) !== null && !(k in data.settings); });
        var changed = applySynced(data.settings);
        setSyncedAt(acc, data.t);
        if (extra) pushSettings();
        if (changed) setTimeout(function () { location.reload(); }, extra ? 1500 : 0);
      } else if (!data || !data.t || data.t < mine || !mine) {
        schedulePush();
      }
    }).catch(function () {});
  }

  // A synced choice changed here: send it (a moment later, so several changes go together).
  var originalSetItem = Storage.prototype.setItem;
  var originalRemoveItem = Storage.prototype.removeItem;
  Storage.prototype.setItem = function (k) {
    var result = originalSetItem.apply(this, arguments);
    if (this === localStorage && !applyingSync && SYNC_KEYS.indexOf(k) >= 0) schedulePush();
    return result;
  };
  Storage.prototype.removeItem = function (k) {
    var result = originalRemoveItem.apply(this, arguments);
    if (this === localStorage && !applyingSync && SYNC_KEYS.indexOf(k) >= 0) schedulePush();
    return result;
  };
  function checkSyncAccount() {
    var acc = syncAccount();
    var key = acc ? acc.key : '';
    if (key === syncKey) return;
    syncKey = key;
    if (acc) startSync();
  }

  // ---- Library: local files ----------------------------------------------------------
  // A "Local files" switch in the Library bar shows the videos in the downloads folder and in
  // folders the user adds (listed by the helper), as Stremio poster tiles. Posters and names
  // come from Cinemeta, guessed from the file name. Clicking one plays it in Stremio's own
  // player, with the title's details, subtitles and watch progress when it was recognised.

  var LOCAL_KEY = 'imdbmod.localFiles';            // '1' while the Local files view is on
  var LOCAL_META_KEY = 'imdbmod.localMeta2';       // file name -> Cinemeta match (0 = none found); "2": stricter matching, so guesses are made again
  try { localStorage.removeItem('imdbmod.localMeta'); } catch (e) {}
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
  // "Spider-Man: No Way Home" and "spider man no way home", "Amélie" and "Amelie" are the same title.
  function titleKey(s) {
    return String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()
      .replace(/&/g, ' and ').replace(/[^a-z0-9]+/g, ' ').trim().replace(/^(the|a|an) /, '');
  }
  function sameTitle(a, b) { var k = titleKey(a); return !!k && k === titleKey(b); }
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
        // Cinemeta's search is loose ("Sintel" finds "SinÉl" first), so only a title with the
        // same name counts; the year, when the file has one, picks between remakes.
        var same = ((body && body.metas) || []).filter(function (x) { return x && sameTitle(x.name, g.title); });
        var m = (g.year && same.filter(function (x) { return parseInt(x.releaseInfo || x.year, 10) === g.year; })[0]) || same[0];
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
      // The "⋮" menu on Stremio's poster tiles (title bar, button, popup, options).
      var H = '([\\w-]{5})(?![\\w-])';
      var hasMenu = new RegExp('\\.title-bar-container-[\\w-]{5}\\.has-menu-' + H).exec(all);
      var label = new RegExp('\\.meta-item-container-[\\w-]{5} \\.menu-label-container-' + H + ' \\.icon-' + H).exec(all);
      var menu = new RegExp('\\.label-container-' + H + ' \\.menu-container-' + H + '\\.menu-direction-top-right-' + H).exec(all);
      var opt = new RegExp('\\.menu-container-[\\w-]{5} \\.menu-container-' + H + ' \\.option-container-' + H + ' \\.label-' + H).exec(all);
      var optIcon = new RegExp('\\.menu-container-[\\w-]{5} \\.menu-container-[\\w-]{5} \\.option-container-[\\w-]{5} \\.icon-' + H).exec(all);
      var label2 = new RegExp('\\.label-container-' + H + '\\.active \\.icon-' + H).exec(all);
      var button = new RegExp('\\.button-container-' + H).exec(all);
      C.localMenu = hasMenu && label && menu && opt && optIcon && label2 && button ? {
        hasMenu: 'has-menu-' + hasMenu[1],
        label: 'menu-label-container-' + label[1] + ' label-container-' + menu[1] + ' label-container-' + label2[1] + ' button-container-' + button[1],
        icon: 'icon-' + label[2],
        popup: 'menu-container-' + menu[2] + ' menu-direction-top-right-' + menu[3],
        list: 'menu-container-' + opt[1],
        option: 'option-container-' + opt[2] + ' button-container-' + button[1],
        optionLabel: 'label-' + opt[3], optionIcon: 'icon-' + optIcon[1],
      } : null;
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
        var M = C.localMenu;
        return '<div class="' + C.item + ' imdbmod-local-item"><a class="' + C.link + '" href="#" data-file="' + esc(f.id) + '" title="' + esc(f.name) + '">' +
          '<div class="' + C.poster + '">' + poster + '</div>' +
          '<div class="' + C.titleBar + (M ? ' ' + M.hasMenu : '') + '"><div class="' + C.titleLabel + '">' + esc(localTitle(f)) + '</div></div></a>' +
          (M ? '<div tabindex="-1" class="' + M.label + '" data-local-menu="' + esc(f.id) + '" title="More">' + DOTS_ICON.replace('<svg', '<svg class="' + M.icon + '"') + '</div>' : '') +
          '</div>';
      }).join('') + '</div>';
    }
    var html = '<div class="imdbmod-local-folders">' + chips + '</div>' + body;
    if (view.getAttribute('data-html') !== html) {   // only redraw when something changed
      view.setAttribute('data-html', html);
      view.innerHTML = html;
    }
  }

  function loadLocal() {
    if (localLoading) return localLoading;
    localLoading = localApi('list').then(function (d) { if (d && d.files) localData = d; }, function () {})
      .then(function () { localLoading = null; renderLocal(); });
    return localLoading;
  }
  // Videos deleted or moved in Finder drop out of the list when you come back to Stremio.
  function refreshLocal() { if (document.querySelector('.imdbmod-local') && !document.hidden) loadLocal(); }
  window.addEventListener('focus', refreshLocal);
  document.addEventListener('visibilitychange', refreshLocal);

  function findLocal(id) { return localData && localData.files.filter(function (f) { return f.id === id; })[0]; }
  function toastLocal(message) { if (window.imdbmodToast) window.imdbmodToast(message); }
  // Play only a video that's still there (it may have been deleted since the list loaded).
  function playLocalId(id) {
    loadLocal().then(function () {
      var file = findLocal(id);
      if (file) playLocal(file);
      else toastLocal('This video was moved or deleted, so it was taken off Local files.');
    });
  }
  // Platforms without a Trash (Android TV) delete for good, so they ask first.
  function hasTrash() { return !window.imdbmodSupports || window.imdbmodSupports('trash'); }
  function canReveal() { return !window.imdbmodSupports || window.imdbmodSupports('showInFolder'); }
  function deleteLocal(id) {
    var file = findLocal(id);
    if (!file) return;
    if (hasTrash()) return doDeleteLocal(id, file);
    var box = dialog('imdbmod-local-delete', '<div class="imdbmod-modal-title">Delete "' + esc(localTitle(file)) + '"?</div>' +
      '<div class="imdbmod-modal-body"><p>The video file is deleted from this device. This can\'t be undone.</p></div>' +
      '<div class="imdbmod-modal-buttons"><button type="button" class="imdbmod-action imdbmod-action-secondary" data-close>Keep</button>' +
      '<button type="button" class="imdbmod-action" data-delete>Delete</button></div>', function (e) {
      if (e.target.closest('[data-delete]')) { box.close(); doDeleteLocal(id, file); }
    });
    var keep = box.querySelector('.imdbmod-modal-buttons [data-close]');
    if (keep) keep.focus({ preventScroll: true });          // the safe answer first
  }
  function doDeleteLocal(id, file) {
    localApi('delete?id=' + encodeURIComponent(id), 'POST').then(function (r) {
      if (r && r.error) toastLocal(r.error);
      else toastLocal('"' + localTitle(file) + '" was ' + (hasTrash() ? 'moved to the Trash.' : 'deleted.'));
      loadLocal();
    }, function () { toastLocal("Couldn't delete the video."); });
  }
  // Add a folder of videos: the system's folder picker, or the page's own where there's none.
  function addLocalFolder() {
    var inPage = window.imdbmodHost && window.imdbmodHost.folderPicker === 'page' && window.imdbmodPickFolder;
    var pick = inPage ? window.imdbmodPickFolder({
      title: 'Add a folder to your Library',
      intro: 'Choose a folder with videos, on this device or a USB drive.',
      access: 'To show videos from a folder you choose, on this device or a USB drive, Stremio Plus needs access to files.',
      needsWrite: false,
      use: function (path) {
        return localApi('add-folder?path=' + encodeURIComponent(path), 'POST').then(function (r) {
          if (r && r.error) throw new Error(r.error);
          return r;
        });
      },
    }) : localApi('add-folder', 'POST');
    pick.then(function (r) { if (r && r.success) loadLocal(); });
  }

  // Stremio's poster menu: open below the "⋮" button, close on any other click or Escape.
  function closeLocalMenu() {
    document.querySelectorAll('.imdbmod-local [data-local-menu].active').forEach(function (b) {
      b.classList.remove('active');
      var p = b.querySelector('[data-local-popup]');
      if (p) p.remove();
      var it = b.closest('.imdbmod-local-item');
      if (it) it.classList.remove('active');
    });
  }
  function openLocalMenu(button) {
    var M = libraryClasses().localMenu;
    var id = button.getAttribute('data-local-menu');
    closeLocalMenu();
    var option = function (action, label) {
      return '<div tabindex="0" title="' + label + '" data-local-action="' + action + '" class="' + M.option + '"><div class="' + M.optionLabel + '">' + label + '</div><div class="' + M.optionIcon + '"></div></div>';
    };
    button.classList.add('active');
    button.closest('.imdbmod-local-item').classList.add('active');
    button.insertAdjacentHTML('beforeend', '<div class="' + M.popup + '" data-local-popup="' + esc(id) + '"><div class="' + M.list + '">' +
      option('play', 'Play') + (canReveal() ? option('reveal', 'Show in Finder') : '') + option('delete', hasTrash() ? 'Move to Trash' : 'Delete') + '</div></div>');
  }
  document.addEventListener('click', function (e) {
    if (!(e.target.closest && e.target.closest('.imdbmod-local [data-local-menu]'))) closeLocalMenu();
  }, true);
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') closeLocalMenu(); });

  function addLocalFiles() {
    var content = isLibrary() && document.querySelector('[class*="library-content"]');
    var bar = content && content.querySelector('.imdbmod-libbar');
    if (bar && !on('localFiles')) {                 // switched off in Settings
      var b = bar.querySelector('[data-local]');
      var v = content.querySelector('.imdbmod-local');
      if (b) b.remove();
      if (v) v.remove();
      bar = null;
    }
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
    var action = e.target.closest('[data-local-action]');
    if (action) {
      var id = action.closest('[data-local-popup]').getAttribute('data-local-popup');
      var what = action.getAttribute('data-local-action');
      closeLocalMenu();
      if (what === 'play') playLocalId(id);
      if (what === 'reveal') localApi('reveal?id=' + encodeURIComponent(id), 'POST');
      if (what === 'delete') deleteLocal(id);
      return;
    }
    var menuButton = e.target.closest('[data-local-menu]');
    if (menuButton) {
      if (menuButton.classList.contains('active')) closeLocalMenu();
      else openLocalMenu(menuButton);
      return;
    }
    var link = e.target.closest('[data-file]');
    if (link) {
      e.preventDefault();
      playLocalId(link.getAttribute('data-file'));
      return;
    }
    var remove = e.target.closest('[data-remove]');
    if (remove) {
      localApi('remove-folder?path=' + encodeURIComponent(remove.getAttribute('data-remove')), 'POST').then(loadLocal);
      return;
    }
    if (e.target.closest('[data-add-folder]')) addLocalFolder();
  }
  // Right-click a local video: show it in Finder.
  document.addEventListener('contextmenu', function (e) {
    var link = e.target.closest && e.target.closest('.imdbmod-local [data-file]');
    if (!link || !canReveal()) return;
    e.preventDefault();
    localApi('reveal?id=' + encodeURIComponent(link.getAttribute('data-file')), 'POST');
  }, true);

  // ---- iPhone app: tab bar and profile ---------------------------------------------
  // Stremio's phone layout, made to feel like an iPhone app: the page runs behind the status
  // bar and the home bar (the app shows it edge to edge), the tab bar is see-through glass over
  // the content, and the profile picture is the last tab. Its menu also holds Calendar, which
  // leaves the tab bar. Downloads takes the profile's place at the top (downloads.js).

  var phoneApp = !!(window.imdbmodHost && window.imdbmodHost.platform === 'ios');
  if (phoneApp) document.documentElement.classList.add('imdbmod-phone-app');
  var PHONE = '@media (max-width: 640px)';

  function phoneLayout() { return phoneApp && window.matchMedia('(max-width: 640px)').matches; }

  // Stremio keeps each screen it has opened, each with its own bars, so every tab bar gets a
  // profile tab tied to the profile button of its own screen.
  function addProfileTab() {
    document.querySelectorAll('[class*="main-nav-bars-container"] > [class*="vertical-nav-bar"]').forEach(function (bar) {
      var toggle = bar.parentNode.querySelector('[class*="horizontal-nav-bar"] [class*="menu-toggle"]');
      if (toggle) addProfileTabTo(bar, toggle);
    });
    addCalendarToMenu();
  }

  function addProfileTabTo(bar, toggle) {
    var tab = bar.querySelector('.imdbmod-profile-tab');
    if (!tab) {
      var calendar = bar.querySelector('a[href="#/calendar"]');
      if (!calendar) return;
      // A copy of a Stremio tab, so it looks and moves like the others. Stremio hides the last
      // tab (Settings) on phones, so the new one goes just before it.
      tab = calendar.cloneNode(true);
      tab.removeAttribute('href');
      tab.classList.remove('selected');
      tab.classList.add('imdbmod-profile-tab');
      tab.setAttribute('role', 'button');
      tab.title = 'Profile';
      var label = tab.querySelector('[class*="label"]');
      if (label) label.textContent = 'Profile';
      // The profile menu, shown as a full page (see the style below); a second tap closes it.
      tab.addEventListener('click', function (e) {
        e.preventDefault();
        var t = bar.parentNode.querySelector('[class*="horizontal-nav-bar"] [class*="menu-toggle"]');
        if (t) t.click();
      });
      bar.insertBefore(tab, bar.lastElementChild);
    }
    addSearchTab(bar);
    // The picture, kept in step with the profile.
    var avatar = toggle.querySelector('[class*="avatar"]');
    var icon = tab.firstElementChild;
    var src = function (el) { var img = el.querySelector('img'); return img ? img.src : el.style.backgroundImage; };
    if (avatar && (!icon.classList.contains('imdbmod-profile-avatar') || icon.getAttribute('data-from') !== src(avatar))) {
      var copy = avatar.cloneNode(true);
      copy.className = avatar.className + ' imdbmod-profile-avatar';
      copy.setAttribute('data-from', src(avatar));
      // Stremio loads it lazily, which never happens for the hidden profile button's copy, and a
      // picture that doesn't load gets Stremio's default one (as in the profile menu).
      copy.querySelectorAll('img').forEach(function (img) {
        img.loading = 'eager';
        img.onerror = function () { img.onerror = null; img.src = new URL('images/default_avatar.png', location.href).href; };
        img.src = img.src;
      });
      tab.replaceChild(copy, icon);
    }
    // Lit while the profile page is open, or on a page that's only reached from it. The other
    // tabs then go dark, as only one tab is ever the current one.
    var open = toggle.classList.contains('active');
    var on = open || /^#\/(calendar|settings|addons)/.test(location.hash);
    tab.classList.toggle('selected', on);
    bar.classList.toggle('imdbmod-profile-open', open);
    var search = bar.querySelector('.imdbmod-search-tab');
    if (search) search.classList.toggle('selected', /^#\/search/.test(location.hash));
  }

  // Search, as a tab of its own after Discover (a copy of the Discover tab with Stremio's search
  // icon). The search field at the top then shows on the Search screen only.
  function addSearchTab(bar) {
    if (bar.querySelector('.imdbmod-search-tab')) return;
    var discover = bar.querySelector('a[href="#/discover"]');
    var icon = document.querySelector('[class*="search-bar"] [class*="submit-button"] svg');
    if (!discover || !icon) return;
    var tab = discover.cloneNode(true);
    tab.setAttribute('href', '#/search');
    tab.classList.remove('selected');
    tab.classList.add('imdbmod-search-tab');
    tab.title = 'Search';
    var label = tab.querySelector('[class*="label"]');
    if (label) label.textContent = 'Search';
    var old = tab.querySelector('svg');
    if (old) { var svg = icon.cloneNode(true); svg.setAttribute('class', old.getAttribute('class')); old.replaceWith(svg); }
    discover.parentNode.insertBefore(tab, discover.nextSibling);
  }

  // Calendar, at the top of the profile menu's links (copy of its Settings link).
  function addCalendarToMenu() {
    var tabIcon = document.querySelector('[class*="vertical-nav-bar"] a[href="#/calendar"] svg');
    document.querySelectorAll('[class*="nav-menu-container"] a[href="#/settings"]').forEach(function (settings) {
      if (tabIcon && !settings.parentNode.querySelector('.imdbmod-menu-calendar')) addCalendarLink(settings, tabIcon);
    });
    if (phoneApp) document.querySelectorAll('[class*="nav-menu-container"]').forEach(addProfileExtras);
    // "Install app" installs Stremio's web app; this already is the app.
    document.querySelectorAll('[class*="nav-menu-container"] [class*="nav-menu-option-label"]').forEach(function (label) {
      if (label.textContent.trim() !== 'Install app') return;
      var section = label.closest('[class*="nav-menu-section"]');
      var option = label.closest('[class*="nav-menu-option-container"]');
      (section && section.children.length === 1 ? section : option).style.display = 'none';
    });
  }
  function addCalendarLink(settings, tabIcon) {
    var link = settings.cloneNode(true);
    link.classList.add('imdbmod-menu-calendar');
    link.href = '#/calendar';
    link.title = 'Calendar';
    var icon = link.querySelector('svg');
    if (icon) { var svg = tabIcon.cloneNode(true); svg.setAttribute('class', icon.getAttribute('class')); icon.replaceWith(svg); }
    var label = link.querySelector('[class*="label"]');
    if (label) label.textContent = 'Calendar';
    settings.parentNode.insertBefore(link, settings);
  }

  // The Profile page, like a phone app's "My" tab: Continue watching at the top and Downloads
  // first in the list (it opens the Downloads sheet).
  function addProfileExtras(menu) {
    var settings = menu.querySelector('a[href="#/settings"]');
    if (settings && !menu.querySelector('.imdbmod-menu-downloads')) {
      var dl = settings.cloneNode(true);
      dl.removeAttribute('href');
      dl.setAttribute('role', 'button');
      dl.classList.add('imdbmod-menu-downloads');
      dl.title = 'Downloads';
      var icon = dl.querySelector('svg');
      var top = document.querySelector('.imdbmod-dl-nav svg');
      if (icon && top) { var svg = top.cloneNode(true); svg.setAttribute('class', icon.getAttribute('class')); icon.replaceWith(svg); }
      var label = dl.querySelector('[class*="label"]');
      if (label) label.textContent = 'Downloads';
      dl.addEventListener('click', function (e) {
        e.preventDefault();
        e.stopPropagation();
        if (window.imdbmodOpenDownloads) window.imdbmodOpenDownloads();
      });
      settings.parentNode.insertBefore(dl, settings.parentNode.firstChild);
    }
    var info = menu.querySelector('[class*="user-info-container"]');
    var section = menu.querySelector('[class*="nav-menu-section"]');
    if (!info || !section || menu.querySelector('.imdbmod-profile-recent') || !window.core || !window.core.getState) return;
    var box = document.createElement('div');
    box.className = section.className + ' imdbmod-profile-recent';
    info.parentNode.insertBefore(box, info.nextSibling);
    window.core.getState('continue_watching_preview').then(function (state) {
      var items = (state && state.items || []).slice(0, 20);
      if (!items.length) { box.remove(); return; }
      box.innerHTML = '<div class="imdbmod-profile-recent-title">Continue watching</div><div class="imdbmod-profile-recent-list">' +
        items.map(function (it) {
          var links = it.deepLinks || {};
          var href = links.player || links.metaDetailsStreams || links.metaDetailsVideos || '';
          var progress = Math.max(0, Math.min(100, Number(it.progress) || 0));
          return '<a class="imdbmod-profile-recent-item" href="' + esc(href) + '" title="' + esc(it.name) + '">' +
            '<img loading="lazy" src="' + esc(it.poster || '') + '" alt="">' +
            (progress ? '<div class="imdbmod-profile-recent-progress"><div style="width:' + progress + '%"></div></div>' : '') + '</a>';
        }).join('') + '</div>';
    }, function () { box.remove(); });
    // Opening a title closes the Profile page.
    box.addEventListener('click', function (e) {
      if (!e.target.closest('a[href]')) return;
      setTimeout(function () {
        var t = menu.closest('[class*="menu-toggle"]');
        if (t && t.classList.contains('active')) t.click();
      }, 0);
    });
  }

  // Board: Movies and Series chips above the rows (Stremio's own chip buttons), like the Shows
  // and Films filters of phone video apps. Rows of the other kind hide; mixed rows (Continue
  // watching) keep only that kind's titles.
  var boardType = '';
  try { boardType = sessionStorage.getItem('imdbmod-board-type') || ''; } catch (e) {}
  var chipClasses;
  function findChipClasses() {
    if (chipClasses) return chipClasses;
    var c = {};
    [].forEach.call(document.styleSheets, function (sheet) {
      var rules; try { rules = sheet.cssRules; } catch (e) { return; }
      [].forEach.call(rules || [], function (r) {
        var m = /^\.(button-[\w-]+)\.(chip-[\w-]+)\.(active-[\w-]+)$/.exec(r.selectorText || '');
        if (m) { c.button = m[1]; c.chip = m[2]; c.active = m[3]; }
        m = /^\.(chips-[\w-]+)\.(chip-[\w-]+)$/.exec(r.selectorText || '');
        if (m) c.chips = m[1] + ' ' + m[2];
      });
    });
    if (c.button && c.chips) chipClasses = c;
    return chipClasses;
  }
  // The rows of the Board on screen (Stremio keeps other screens' Boards hidden), hidden ones too.
  function boardRows() {
    var isRow = function (el) { return /(^|\s)board-row-[A-Za-z0-9_]+(\s|$)/.test(el.className); };
    var shown = [].filter.call(document.querySelectorAll('[class*="board-row-"]'), function (el) {
      return isRow(el) && el.getBoundingClientRect().height > 0;
    })[0] || [].filter.call(document.querySelectorAll('.imdbmod-board-chips'), function (el) { return el.getBoundingClientRect().height > 0; })[0];
    return shown ? [].filter.call(shown.parentNode.children, isRow) : [];
  }
  function addBoardChips() {
    var C = findChipClasses();
    var rows = boardRows();
    if (!C || !rows.length) return;
    var box = rows[0].parentNode;
    var chips = box.querySelector(':scope > .imdbmod-board-chips');
    if (!chips) {
      chips = document.createElement('div');
      chips.className = C.chips + ' imdbmod-board-chips';
      chips.innerHTML = [['', 'All'], ['movie', 'Movies'], ['series', 'Series']].map(function (t) {
        return '<div tabindex="0" role="button" class="' + C.button + ' ' + C.chip + '" data-type="' + t[0] + '">' + t[1] + '</div>';
      }).join('');
      chips.addEventListener('click', function (e) {
        var b = e.target.closest('[data-type]');
        if (!b) return;
        boardType = b.getAttribute('data-type');
        try { sessionStorage.setItem('imdbmod-board-type', boardType); } catch (err) {}
        schedule();
      });
    }
    if (chips.nextElementSibling !== rows[0]) box.insertBefore(chips, rows[0]);
    chips.querySelectorAll('[data-type]').forEach(function (b) { b.classList.toggle(C.active, b.getAttribute('data-type') === boardType); });
    rows.forEach(function (row) {
      var links = [].slice.call(row.querySelectorAll('a[href*="#/detail/"]'));
      var typeOf = function (a) { return (/#\/detail\/([^/]+)/.exec(a.getAttribute('href')) || [])[1]; };
      var match = links.filter(function (a) { return typeOf(a) === boardType; });
      row.classList.toggle('imdbmod-type-hidden', !!boardType && links.length > 0 && !match.length);
      links.forEach(function (a) { a.classList.toggle('imdbmod-type-hidden', !!boardType && typeOf(a) !== boardType); });
    });
  }

  // The content now runs under the glass tab bar: its scrolling lists get room at the end, so the
  // last row can still scroll clear of the bar.
  function padUnderTabBar() {
    document.querySelectorAll('[class*="main-nav-bars-container"] > [class*="nav-content-container"]').forEach(function (box) {
      box.querySelectorAll(':scope > *, :scope > * > *, :scope > * > * > *, :scope > * > * > * > *').forEach(function (el) {
        if (el.hasAttribute('data-imdbmod-padded')) return;
        var cs = getComputedStyle(el);
        if (!/(auto|scroll)/.test(cs.overflowY)) return;
        // A row that scrolls sideways (the Library's filter row) also reports overflow-y auto,
        // but it's short: only the page's tall lists get the room.
        if (el.getBoundingClientRect().height < box.getBoundingClientRect().height / 3) return;
        el.setAttribute('data-imdbmod-padded', '');
        el.style.paddingBottom = 'calc(' + cs.paddingBottom + ' + var(--imdbmod-tabbar-space))';
        el.style.scrollPaddingBottom = 'var(--imdbmod-tabbar-space)';
      });
      // A page that doesn't scroll down to the bottom edge (Calendar's month) stops above the bar.
      var bottom = box.getBoundingClientRect().bottom - parseFloat(getComputedStyle(box).paddingBottom);
      var reaches = [].some.call(box.querySelectorAll('[data-imdbmod-padded]'), function (el) {
        var r = el.getBoundingClientRect();
        return r.height > 0 && r.bottom >= bottom - 1;
      });
      box.classList.toggle('imdbmod-tabbar-space', !reaches);
    });
  }

  // Player, laid out like a phone video app: play/pause and back/forward 10 s in the middle,
  // the seek bar and the other buttons along the bottom, the title and full screen at the top.
  var SKIP_ICON = '<svg class="ICON" viewBox="0 0 512 512"><g FLIP><path d="M256 104a152 152 0 1 1-152 152" style="fill:none;stroke:currentcolor;stroke-linecap:round;stroke-width:28"/>' +
    '<path d="M204 104l60-40v80z" fill="currentcolor"/></g><text x="256" y="306" text-anchor="middle" fill="currentcolor" style="font-size: 140px; font-weight: 600;">10</text></svg>';
  function addSkipButtons() {
    var host = window.imdbmodHost;
    var row = document.querySelector('[class*="control-bar-buttons-container"]');
    if (!row || !host || !host.seek || row.querySelector('.imdbmod-skip')) return;
    var sample = row.querySelector('[class*="control-bar-button"]');
    var icon = sample && sample.querySelector('svg');
    [-10, 10].forEach(function (seconds) {
      var b = document.createElement('div');
      b.className = (sample ? sample.className.replace(/\bdisabled\b/, '') + ' ' : '') + 'imdbmod-skip ' + (seconds < 0 ? 'imdbmod-skip-back' : 'imdbmod-skip-forward');
      b.setAttribute('role', 'button');
      b.tabIndex = -1;
      b.title = seconds < 0 ? 'Back 10 seconds' : 'Forward 10 seconds';
      b.innerHTML = SKIP_ICON.replace('ICON', icon ? icon.getAttribute('class') : '')
        .replace('FLIP', seconds < 0 ? '' : 'transform="translate(512 0) scale(-1 1)"');
      b.addEventListener('click', function (e) { e.stopPropagation(); host.seek(seconds); });
      row.appendChild(b);
    });
  }

  // Player extras, like phone video apps: names under the main buttons, Episodes and Next
  // episode (series), Lock and a brightness slider.
  var PLAYER_ICON = {
    lock: svg('<rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/>'),
    next: svg('<path d="m6 4 10 8-10 8z"/><path d="M19 5v14"/>'),
    sun: svg('<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>'),
  };
  // Stremio's buttons have no names; their icons tell them apart. At most four buttons stay on
  // the bar (with their names); the rest go into the "..." menu.
  var PLAYER_BUTTONS = [
    ['M256 74.9', 'Statistics', 'menu'],
    ['m313 231.21', 'Speed', 'bar'],
    ['M91.54 104', '', 'hide'],                      // casting (Chromecast) can't work from inside this app
    ['M498.9 158', '', 'hide'],                      // episodes: the arrow on the right opens the same list
    ['M482.6 216.7', 'Subtitles', 'bar'],
    ['M57.48 223.57', 'Audio tracks', 'menu'],
    ['M75.852 75.852', 'Video size', 'menu'],
    ['M293.6 256', '', 'more'],
  ];
  var DOWNLOAD_ICON = svg('<path d="M12 3v12"/><path d="m7 10 5 5 5-5"/><path d="M5 21h14"/>');
  var playerState = null, playerStateFor = '', playerStateAt = 0, moreMenuWanted = false;

  function addPlayerExtras() {
    var row = document.querySelector('[class*="control-bar-buttons-container"]');
    if (!row) return;
    var sample = row.querySelector('[class*="control-bar-button"]:not(.imdbmod-skip)');
    if (!sample) return;
    var iconClass = (sample.querySelector('svg') || {}).getAttribute ? sample.querySelector('svg').getAttribute('class') : '';
    // What's playing: a series (Episodes) with a next episode (Next episode).
    // (Asked again every few seconds: the series' episodes load after the video starts.)
    if ((playerStateFor !== location.hash || Date.now() - playerStateAt > 5000) && window.core && window.core.getState) {
      if (playerStateFor !== location.hash) playerState = null;
      playerStateFor = location.hash;
      playerStateAt = Date.now();
      window.core.getState('player').then(function (p) { playerState = p; schedule(); }, function () {});
    }
    var label = function (b, text) {
      var l = b.querySelector('.imdbmod-btn-label');
      if (text && !l) b.insertAdjacentHTML('beforeend', '<div class="imdbmod-btn-label">' + text + '</div>');
      if (!text && l) l.remove();
    };
    var toMenu = function (b, text) {
      b.classList.add('imdbmod-hidden-button');
      if (b.getAttribute('data-imdbmod-menu') !== text) b.setAttribute('data-imdbmod-menu', text);
      label(b, '');
    };
    row.querySelectorAll('[class*="control-bar-buttons-menu-container"] > [class*="control-bar-button"]').forEach(function (b) {
      var d = (b.querySelector('path') || { getAttribute: function () { return ''; } }).getAttribute('d') || '';
      // Any other button (Video size, whose icon shows its current mode) goes into the menu.
      if (!PLAYER_BUTTONS.some(function (p) { return d.indexOf(p[0]) === 0; })) return toMenu(b, b.title === 'Fit' || !b.title ? 'Video size' : b.title);
      PLAYER_BUTTONS.forEach(function (p) {
        if (d.indexOf(p[0]) !== 0) return;
        var where = p[2];
        if (where === 'menu') return toMenu(b, p[1]);
        b.removeAttribute('data-imdbmod-menu');
        b.classList.toggle('imdbmod-hidden-button', where === 'hide');
        label(b, where === 'bar' ? p[1] : '');
        if (where === 'more' && !b.hasAttribute('data-imdbmod-more')) {
          b.setAttribute('data-imdbmod-more', '');
          b.addEventListener('click', function () { moreMenuWanted = true; }, true);
        }
      });
    });
    // Stremio's own icon-only "next video" button (series): our Next episode, with its name, replaces it.
    [].forEach.call(row.children, function (b, i) {
      if (i === 0 || !/control-bar-button/.test(b.className) || /imdbmod|menu-button|menu-container/.test(b.className) || /^(Mute|Unmute)$/.test(b.title)) return;
      b.classList.add('imdbmod-hidden-button');
    });
    var dl = row.querySelector('.imdbmod-dl-player');
    if (dl) toMenu(dl, 'Download');
    var fx = row.querySelector('.imdbmod-audio-btn');
    if (fx) toMenu(fx, audioLabel());
    addMenuEntries(row);
    var button = function (cls, icon, label, onClick) {
      var b = row.querySelector('.' + cls);
      if (b) return b;
      b = document.createElement('div');
      b.className = sample.className.replace(/\bdisabled\b/, '') + ' imdbmod-player-extra ' + cls;
      b.setAttribute('role', 'button');
      b.tabIndex = -1;
      b.innerHTML = icon.replace('<svg', '<svg class="' + iconClass + '"') + '<div class="imdbmod-btn-label">' + label + '</div>';
      b.addEventListener('click', function (e) { e.stopPropagation(); onClick(); });
      row.appendChild(b);
      return b;
    };
    addLockButton();
    var nextVideo = playerState && playerState.nextVideo;
    var links = nextVideo && nextVideo.deepLinks || {};
    if (links.player || links.metaDetailsStreams) {
      // The way Stremio's own "next video" popup does it: tell the player, keep the streams page
      // under it in history, then open the next episode.
      var next = button('imdbmod-next-button', PLAYER_ICON.next, 'Next episode', function () {
        var v = playerState && playerState.nextVideo, l = v && v.deepLinks || {};
        if (!l.player && !l.metaDetailsStreams) return;
        try { window.core.dispatch({ action: 'Player', args: { action: 'NextVideo' } }, 'player'); } catch (e) {}
        if (l.metaDetailsStreams && l.player) { location.replace(l.metaDetailsStreams); location.href = l.player; }
        else location.href = l.player || l.metaDetailsStreams;
      });
      // The last seconds count down, as the episode plays straight into the next one.
      var left = timeLeft();
      var text = left != null && left <= 30 ? 'Next episode in ' + Math.max(0, Math.ceil(left)) : 'Next episode';
      var label = next.querySelector('.imdbmod-btn-label');
      if (label.textContent !== text) label.textContent = text;
    }
    addBrightness(row);
  }

  // Lock, at the top next to the full screen button (a copy of that button).
  function addLockButton() {
    var full = document.querySelector('[class*="nav-bar-layer"] [title*="ullscreen"]');
    if (!full || full.parentNode.querySelector('.imdbmod-lock-button')) return;
    var b = document.createElement('div');
    b.className = full.className + ' imdbmod-lock-button';
    b.setAttribute('role', 'button');
    b.title = 'Lock';
    var icon = full.querySelector('svg');
    b.innerHTML = PLAYER_ICON.lock.replace('<svg', '<svg class="' + (icon ? icon.getAttribute('class') : '') + '"');
    b.addEventListener('click', function (e) { e.stopPropagation(); lockPlayer(); });
    full.parentNode.insertBefore(b, full);
  }

  // Seconds left in the video, from the seek bar's two times (0:45 and 1:35:12).
  function timeLeft() {
    var labels = document.querySelectorAll('[class*="seek-bar"] [class*="label"]');
    if (labels.length < 2) return null;
    var secs = function (t) {
      var parts = String(t).trim().split(':').map(Number);
      if (parts.some(isNaN)) return NaN;
      return parts.reduce(function (sum, n) { return sum * 60 + n; }, 0);
    };
    var now = secs(labels[0].textContent), total = secs(labels[labels.length - 1].textContent);
    return isNaN(now) || isNaN(total) || !total ? null : total - now;
  }

  // The buttons that left the bar, added to the "..." menu (copies of its own options). A tap
  // closes the menu and presses the button, which opens its own menu as before.
  function addMenuEntries(row) {
    if (!moreMenuWanted) return;
    var layer = [].filter.call(document.querySelectorAll('[class*="menu-layer"]'), function (l) {
      return l.getBoundingClientRect().height > 0 && l.querySelector(':scope > [class*="option-container"]');
    })[0];
    if (!layer) return;
    moreMenuWanted = false;
    if (layer.querySelector('.imdbmod-menu-extra')) return;
    var sample = layer.querySelector(':scope > [class*="option-container"]');
    // Stremio's own "Download this video" hands the file to Safari; Download below keeps it in the app.
    layer.querySelectorAll(':scope > [class*="option-container"]').forEach(function (o) {
      var l = o.querySelector('[class*="label"]');
      if (l && l.textContent.trim() === 'Download this video' && row.querySelector('.imdbmod-dl-player')) o.style.display = 'none';
    });
    row.querySelectorAll('[data-imdbmod-menu]').forEach(function (b) {
      var o = sample.cloneNode(true);
      o.classList.add('imdbmod-menu-extra');
      o.removeAttribute('title');
      var icon = o.querySelector('svg');
      var src = b.classList.contains('imdbmod-dl-player') ? null : b.querySelector('svg');
      if (icon) {
        var copy = src ? src.cloneNode(true) : new DOMParser().parseFromString(DOWNLOAD_ICON, 'image/svg+xml').documentElement;
        copy.setAttribute('class', icon.getAttribute('class'));
        copy.removeAttribute('style');
        icon.replaceWith(copy);
      }
      var l = o.querySelector('[class*="label"]');
      if (l) l.textContent = b.getAttribute('data-imdbmod-menu');
      if (/\bdisabled\b/.test(b.className)) o.classList.add('imdbmod-menu-extra-off');
      o.addEventListener('click', function (e) {
        e.stopPropagation();
        var more = row.querySelector('[data-imdbmod-more]');
        if (more) more.click();
        moreMenuWanted = false;
        setTimeout(function () { b.click(); }, 80);
      });
      layer.appendChild(o);
    });
  }

  // Brightness, like Netflix's: a tall slider on the left, filled from the bottom, with a sun
  // under it. Dragging anywhere along it sets the screen's brightness.
  function addBrightness(row) {
    var host = window.imdbmodHost;
    if (!host || !host.brightness || row.querySelector('.imdbmod-brightness')) return;
    var box = document.createElement('div');
    box.className = 'imdbmod-brightness';
    box.setAttribute('role', 'slider');
    box.setAttribute('aria-label', 'Brightness');
    box.innerHTML = '<div class="imdbmod-brightness-track"><div class="imdbmod-brightness-fill"></div></div>' + PLAYER_ICON.sun;
    var track = box.querySelector('.imdbmod-brightness-track');
    var show = function (v) { box.style.setProperty('--imdbmod-level', String(v)); box.setAttribute('aria-valuenow', String(Math.round(v * 100))); };
    var pending = null, sending = false;
    var send = function () {
      if (sending || pending == null) return;
      sending = true;
      var v = pending;
      pending = null;
      host.brightness(v).then(function () { sending = false; send(); }, function () { sending = false; });
    };
    var dragging = false;
    var at = function (e) {
      var r = track.getBoundingClientRect();
      var v = Math.max(0, Math.min(1, (r.bottom - e.clientY) / r.height));
      show(v);
      pending = v;
      send();
    };
    box.addEventListener('pointerdown', function (e) {
      e.stopPropagation();
      dragging = true;
      try { box.setPointerCapture(e.pointerId); } catch (err) {}
      at(e);
    });
    box.addEventListener('pointermove', function (e) { if (dragging) at(e); });
    box.addEventListener('pointerup', function () { dragging = false; });
    box.addEventListener('pointercancel', function () { dragging = false; });
    ['click', 'mousedown', 'touchstart', 'dblclick'].forEach(function (t) { box.addEventListener(t, function (e) { e.stopPropagation(); }); });
    show(0.5);
    host.brightness().then(function (v) { if (typeof v === 'number') show(v); });
    row.appendChild(box);
  }

  // Lock: the screen ignores touches until it's unlocked. A tap shows the unlock button.
  function lockPlayer() {
    if (document.querySelector('.imdbmod-lock')) return;
    var overlay = document.createElement('div');
    overlay.className = 'imdbmod-lock';
    overlay.innerHTML = '<div class="imdbmod-lock-unlock" role="button">' + PLAYER_ICON.lock + '<div>Screen locked</div><div class="imdbmod-lock-hint">Tap to unlock</div></div>';
    var hideTimer;
    var show = function () {
      overlay.classList.add('imdbmod-lock-show');
      clearTimeout(hideTimer);
      hideTimer = setTimeout(function () { overlay.classList.remove('imdbmod-lock-show'); }, 3000);
    };
    ['pointerdown', 'pointerup', 'mousedown', 'mouseup', 'mousemove', 'touchstart', 'touchend', 'dblclick'].forEach(function (t) {
      overlay.addEventListener(t, function (e) { e.stopPropagation(); });
    });
    overlay.addEventListener('click', function (e) {
      e.stopPropagation();
      if (e.target.closest('.imdbmod-lock-unlock') && overlay.classList.contains('imdbmod-lock-show')) return unlockPlayer();
      show();
    });
    document.documentElement.classList.add('imdbmod-locked');
    document.body.appendChild(overlay);
    show();
  }
  function unlockPlayer() {
    document.documentElement.classList.remove('imdbmod-locked');
    document.querySelectorAll('.imdbmod-lock').forEach(function (o) { o.remove(); });
  }

  if (phoneApp) {
    var phoneStyle = document.createElement('style');
    phoneStyle.textContent = [
      // The tab bar floats over the content like iOS's own: a glass capsule just above the home
      // bar, with Board, Discover, Library and Profile. Calendar, Addons and Settings are on the
      // Profile page. --imdbmod-tabbar-space is the room it takes at the bottom of the screen.
      '.imdbmod-phone-app { --imdbmod-tabbar-height: 4.5rem; --imdbmod-tabbar-gap: max(1rem, calc(var(--safe-area-inset-bottom) - 1rem));',
      '  --imdbmod-tabbar-space: calc(var(--imdbmod-tabbar-height) + var(--imdbmod-tabbar-gap) + .5rem); }',
      PHONE + ' {',
      '  .imdbmod-phone-app [class*="main-nav-bars-container"] { height: 100% !important; }',
      // Board leaves room for the home bar under its screen; the others don't. Same everywhere now,
      // so the tab bar sits in the same place on every screen.
      '  .imdbmod-phone-app [class*="board-container"]:has(> [class*="main-nav-bars-container"]) { height: 100% !important; }',
      '  .imdbmod-phone-app [class*="main-nav-bars-container"] > [class*="nav-content-container"] { bottom: 0 !important; }',
      '  .imdbmod-phone-app [class*="main-nav-bars-container"] > [class*="vertical-nav-bar"] { left: 1.25rem !important; right: 1.25rem !important; bottom: var(--imdbmod-tabbar-gap) !important;',
      '    width: auto !important; height: var(--imdbmod-tabbar-height) !important; padding: .3rem !important; box-sizing: border-box; gap: 0; justify-content: stretch !important;',
      '    border-radius: 999px; overflow: visible;',
      '    background-color: color-mix(in srgb, var(--background-color-primary) 20%, transparent);',
      '    -webkit-backdrop-filter: blur(1.25rem) saturate(1.8); backdrop-filter: blur(1.25rem) saturate(1.8);',
      '    border: 1px solid color-mix(in srgb, var(--foreground-color-primary) 12%, transparent);',
      '    box-shadow: 0 .5rem 2rem rgba(0, 0, 0, .35), inset 0 1px 0 color-mix(in srgb, var(--foreground-color-primary) 10%, transparent); }',
      '  .imdbmod-phone-app [class*="vertical-nav-bar"] a[href="#/calendar"], .imdbmod-phone-app [class*="vertical-nav-bar"] a[href="#/addons"] { display: none !important; }',
      // Each tab takes a quarter; the current one is filled (no outline) with a bold label.
      '  .imdbmod-phone-app [class*="main-nav-bars-container"] > [class*="vertical-nav-bar"] > * { flex: 1 1 0 !important; width: auto !important; height: 100% !important;',
      '    margin: 0 !important; border-radius: 999px !important; outline: none !important; box-shadow: none !important; gap: .15rem; transition: background-color .2s; }',
      '  .imdbmod-phone-app [class*="main-nav-bars-container"] > [class*="vertical-nav-bar"] > * svg { width: 1.75rem !important; height: 1.75rem !important; margin: 0 !important; }',
      '  .imdbmod-phone-app [class*="main-nav-bars-container"] > [class*="vertical-nav-bar"] > * [class*="label"] { font-size: .75rem !important; margin: 0 !important; }',
      '  .imdbmod-phone-app [class*="main-nav-bars-container"] > [class*="vertical-nav-bar"]:not(.imdbmod-profile-open) > .selected,',
      '  .imdbmod-phone-app [class*="main-nav-bars-container"] > [class*="vertical-nav-bar"] > .imdbmod-profile-tab.selected {',
      '    background-color: color-mix(in srgb, var(--foreground-color-primary) 14%, transparent) !important; }',
      '  .imdbmod-phone-app [class*="vertical-nav-bar"]:not(.imdbmod-profile-open) > .selected [class*="label"], .imdbmod-phone-app [class*="vertical-nav-bar"] > .imdbmod-profile-tab.selected [class*="label"] { font-weight: 700 !important; }',
      // The current tab's icon and name are white (Stremio colours them with its accent).
      '  .imdbmod-phone-app [class*="vertical-nav-bar"]:not(.imdbmod-profile-open) > .selected svg, .imdbmod-phone-app [class*="vertical-nav-bar"]:not(.imdbmod-profile-open) > .selected [class*="label"],',
      '  .imdbmod-phone-app [class*="vertical-nav-bar"] > .imdbmod-profile-tab.selected [class*="label"] { color: var(--foreground-color-primary) !important; }',
      // Search has its own tab: the search field at the top shows on the Search screen only.
      '  .imdbmod-phone-app:not(.imdbmod-on-search) [class*="horizontal-nav-bar"] [class*="search-bar-container"] { visibility: hidden; }',
      // While the Profile page is open, the tab of the screen under it isn't the current one.
      '  .imdbmod-phone-app .imdbmod-profile-open > .selected:not(.imdbmod-profile-tab) svg, .imdbmod-phone-app .imdbmod-profile-open > .selected:not(.imdbmod-profile-tab) [class*="label"] { color: var(--foreground-color-secondary) !important; opacity: .6; }',
      '  .imdbmod-phone-app .imdbmod-tabbar-space { padding-bottom: var(--imdbmod-tabbar-space) !important; }',
      // The profile tab's picture: the size of a tab icon, ringed in the accent colour when current.
      '  .imdbmod-profile-tab .imdbmod-profile-avatar { flex: 0 0 auto; box-sizing: border-box; width: 1.75rem; height: 1.75rem; margin: 0;',
      '    border: 2px solid transparent; border-radius: 50%; overflow: hidden; opacity: .6; }',
      '  .imdbmod-profile-tab .imdbmod-profile-avatar img { width: 100%; height: 100%; object-fit: cover; display: block; }',
      '  .imdbmod-profile-tab.selected .imdbmod-profile-avatar { opacity: 1; border-color: var(--foreground-color-primary); }',
      // The profile button at the top stays (it opens and closes the menu) but out of sight. Its
      // menu becomes the Profile page: the whole screen, scrolling, behind the tab bar.
      '  .imdbmod-phone-app [class*="horizontal-nav-bar"] [class*="menu-toggle"] { position: absolute; right: 0; top: 0; width: 1px; height: 1px;',
      '    margin: 0; padding: 0; overflow: visible; visibility: hidden; pointer-events: none; }',
      '  .imdbmod-phone-app [class*="horizontal-nav-bar"] [class*="menu-toggle"] [class*="nav-menu-container"] { visibility: visible; pointer-events: auto; position: fixed;',
      '    top: 0; left: 0; right: 0; bottom: 0; width: auto; max-width: none; max-height: none; border-radius: 0; box-shadow: none; border: 0; overflow-y: auto;',
      '    padding: calc(var(--safe-area-inset-top) + 1rem) .5rem var(--imdbmod-tabbar-space); animation: none;',
      '    background: linear-gradient(41deg, var(--background-color-primary) 0%, var(--background-color-secondary) 100%); }',
      '}',
      '@media (min-width: 641px) { .imdbmod-profile-tab, .imdbmod-search-tab { display: none !important; } }',
      // Board: Movies / Series chips, and what they hide.
      '.imdbmod-board-chips { margin: .5rem 0 1rem; padding: 0 .25rem; }',
      '.imdbmod-board-chips > [data-type] { padding: .6rem 1.25rem; font-weight: 500; }',
      '.imdbmod-type-hidden { display: none !important; }',
      // Profile page: Continue watching posters under the profile.
      '.imdbmod-profile-recent { padding: 1rem 0 1.25rem; }',
      '.imdbmod-profile-recent-title { padding: 0 1rem .75rem; font-size: 1.1rem; font-weight: 600; color: var(--foreground-color-primary); }',
      '.imdbmod-profile-recent-list { display: flex; gap: .75rem; overflow-x: auto; padding: 0 1rem; scrollbar-width: none; }',
      '.imdbmod-profile-recent-list::-webkit-scrollbar { display: none; }',
      '.imdbmod-profile-recent-item { position: relative; flex: 0 0 auto; width: 6.5rem; height: calc(6.5rem * var(--poster-shape-ratio)); border-radius: var(--border-radius);',
      '  overflow: hidden; background-color: var(--surface-background-color); }',
      '.imdbmod-profile-recent-item img { width: 100%; height: 100%; object-fit: cover; display: block; }',
      '.imdbmod-profile-recent-progress { position: absolute; left: .5rem; right: .5rem; bottom: .5rem; height: .25rem; border-radius: .25rem; background-color: color-mix(in srgb, var(--foreground-color-primary) 30%, transparent); overflow: hidden; }',
      '.imdbmod-profile-recent-progress > div { height: 100%; background-color: var(--foreground-color-primary); }',
      // Player: names next to the main buttons.
      '.imdbmod-phone-app [class*="control-bar-buttons-container"] [class*="control-bar-button"]:has(> .imdbmod-btn-label) { width: auto !important; gap: .4rem; padding: 0 .6rem; flex-direction: row; }',
      '.imdbmod-phone-app .imdbmod-hidden-button { display: none !important; }',
      '.imdbmod-phone-app .imdbmod-btn-label { font-size: .95rem; font-weight: 500; white-space: nowrap; color: var(--player-foreground-color, var(--foreground-color-primary)); }',
      // Brightness: a slider on the left, shown with the other controls.
      '.imdbmod-brightness { position: fixed; left: calc(env(safe-area-inset-left, 0px) + 1rem); top: 48.5%; transform: translateY(-50%); display: flex; flex-direction: column-reverse; align-items: center; gap: .6rem;',
      '  padding: .5rem 1rem; touch-action: none; color: var(--player-foreground-color, var(--foreground-color-primary)); }',
      '.imdbmod-brightness svg { width: 1.25rem; height: 1.25rem; flex: 0 0 auto; }',
      '.imdbmod-brightness-track { position: relative; width: .45rem; height: 32vh; border-radius: .45rem; overflow: hidden;',
      '  background-color: color-mix(in srgb, var(--foreground-color-primary) 30%, transparent); }',
      '.imdbmod-brightness-fill { position: absolute; left: 0; right: 0; bottom: 0; height: calc(var(--imdbmod-level, .5) * 100%); background-color: var(--foreground-color-primary); }',
      // The bar: Stremio's buttons and ours in one row, the "..." menu button last.
      '.imdbmod-phone-app [class*="control-bar-buttons-menu-container"] { display: contents !important; }',
      '.imdbmod-phone-app [data-imdbmod-more] { order: 99 !important; }',
      '.imdbmod-menu-extra-off { opacity: .4; }',
      // The player's menus grow upwards (the "..." menu has more in it now), scrolling past that.
      '.imdbmod-phone-app [class*="player-container"] [class*="menu-layer"] { top: auto !important; max-height: calc(100% - 9rem - var(--safe-area-inset-top)) !important; }',
      // Title pages: the cover at the top 30% shorter (Stremio sizes it with these values).
      '@media (max-width: 800px) { .imdbmod-phone-app [class*="details-"] [class*="hero-art-"] {',
      '  --hero-base: calc(min(calc(var(--dynamic-viewport-width) * 4 / 3), calc(var(--dynamic-viewport-height) * 0.7)) * 0.7) !important;',
      '  --hero-limit: calc(min(calc(var(--dynamic-viewport-width) * 4 / 3), calc(var(--dynamic-viewport-height) * 0.7)) * 0.7 * 0.493) !important; } }',
      // Lock: the controls go, and a tap shows the unlock button.
      '.imdbmod-locked [class*="player-container"] [class*="nav-bar-layer"], .imdbmod-locked [class*="player-container"] [class*="control-bar-layer"],',
      '.imdbmod-locked [class*="player-container"] [class*="side-drawer-button-layer"], .imdbmod-locked [class*="player-container"] [class*="menu-layer"] { opacity: 0 !important; pointer-events: none !important; }',
      '.imdbmod-lock { position: fixed; inset: 0; z-index: 1000; display: flex; align-items: center; justify-content: center; }',
      '.imdbmod-lock-unlock { display: flex; flex-direction: column; align-items: center; gap: .4rem; padding: 1.25rem 1.75rem; border-radius: var(--border-radius);',
      '  background-color: var(--overlay-background-color, rgba(0, 0, 0, .6)); color: var(--foreground-color-primary); font-weight: 600; opacity: 0; transition: opacity .2s; }',
      '.imdbmod-lock-unlock svg { width: 2.25rem; height: 2.25rem; }',
      '.imdbmod-lock-hint { font-size: .85rem; font-weight: 400; color: var(--foreground-color-secondary); }',
      '.imdbmod-lock.imdbmod-lock-show .imdbmod-lock-unlock { opacity: 1; }',   // landscape: Stremio's side bar, as it is
      // Player: Stremio's play/pause button moves to the middle of the screen, bigger, between
      // back and forward 10 s; the rest of its row is centred under the seek bar. Mute goes:
      // the phone's volume buttons do that.
      '.imdbmod-phone-app [class*="control-bar-buttons-container"] > [class*="control-bar-button"]:first-child,',
      '.imdbmod-phone-app .imdbmod-skip { position: fixed; top: 50%; left: 50%; transform: translate(-50%, -50%); width: 7rem !important; height: 7rem !important; }',
      '.imdbmod-phone-app [class*="control-bar-buttons-container"] > [class*="control-bar-button"]:first-child svg { width: 4.5rem !important; height: 4.5rem !important; }',
      '.imdbmod-phone-app .imdbmod-skip svg { width: 3.75rem !important; height: 3.75rem !important; }',
      '.imdbmod-phone-app .imdbmod-skip-back { left: 25%; }',
      '.imdbmod-phone-app .imdbmod-skip-forward { left: 75%; }',
      '.imdbmod-phone-app [class*="control-bar-buttons-container"] { justify-content: center; }',
      '.imdbmod-phone-app [class*="control-bar-buttons-container"] > [class*="spacing"],',
      '.imdbmod-phone-app [class*="control-bar-buttons-container"] > [title="Mute"], .imdbmod-phone-app [class*="control-bar-buttons-container"] > [title="Unmute"] { display: none; }',
    ].join('\n');
    document.documentElement.appendChild(phoneStyle);
  }

  // ---- Keep everything in place ------------------------------------------------------

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(function () {
      scheduled = false;
      if (isBoard()) applyRows();
      if (phoneLayout()) { addProfileTab(); padUnderTabBar(); }
      if (phoneApp && isPlayer()) { addSkipButtons(); addPlayerExtras(); }
      else if (phoneApp) unlockPlayer();
      if (phoneApp) document.documentElement.classList.toggle('imdbmod-on-search', /^#\/search/.test(location.hash));
      if (phoneLayout() && isBoard()) addBoardChips();
      addSimilarRow();
      addLocalFiles();
      addSettings();
      addCodeSignIn();
      checkSyncAccount();
      if (isPlayer() && on('audio')) addAudioButton();
      else {
        if (popover) closeAudio();
        document.querySelectorAll('.imdbmod-audio-btn').forEach(function (b) { b.remove(); });
      }
    });
  }
  function start() {
    new MutationObserver(function (mutations) {
      for (var i = 0; i < mutations.length; i++) {
        var t = mutations[i].target;
        if (!(t.closest && t.closest('.imdbmod-modal, .imdbmod-audio, .imdbmod-rows-edit, .imdbmod-similar-row, .imdbmod-audio-btn, .imdbmod-local, .imdbmod-settings-page, .imdbmod-settings-group'))) return schedule();
      }
    }).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    window.addEventListener('imdbmod-features', schedule);
    schedule();
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
