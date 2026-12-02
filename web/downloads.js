// Download manager for the Stremio web UI (served together with mod.js).
// - A download button in the player's bottom bar starts the download at once and
//   shows its progress as a ring; clicking it again opens the Downloads panel on it.
// - Stremio's own "Download video" menu item does the same instead of opening a browser.
// - A Downloads button in the top bar (every tab) opens the Downloads panel:
//   progress, speed, pause / resume / cancel, Play, Show in Finder, and the
//   download folder (changeable).
// Downloads run in Stremio's streaming server, which the Stremio Plus helper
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
  var downloadsDirLabel = '';                       // how a platform names the folder ("USB drive › Movies"), if it does
  var folderChosen = true;                          // false until the user picks a download folder
  var folderNote = false;                           // "only new downloads go to the new folder" note showing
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
    done: svg('<path fill="currentColor" d="M9 16.17 4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z"/>'),
    back: svg('<path fill="currentColor" d="M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z"/>'),
    drive: svg('<path fill="currentColor" d="M20 13H4c-.55 0-1 .45-1 1v6c0 .55.45 1 1 1h16c.55 0 1-.45 1-1v-6c0-.55-.45-1-1-1zM7 19c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zM20 3H4c-.55 0-1 .45-1 1v6c0 .55.45 1 1 1h16c.55 0 1-.45 1-1V4c0-.55-.45-1-1-1z"/>'),
    add: svg('<path fill="currentColor" d="M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z"/>')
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
      downloadsDirLabel = body.dirLabel || '';
      folderChosen = !!body.chosen;
      queue = body.queue || [];
      // Episodes the season queue started: the page didn't start them, so take their titles from the helper.
      var started = body.started || {};
      var added = false;
      Object.keys(started).forEach(function (id) {
        if (!meta[id]) { meta[id] = { title: started[id].title || '', poster: started[id].poster || '' }; added = true; }
      });
      if (added) saveMeta();
      loadError = '';
      update();
    }, function (err) {
      items = [];
      queue = [];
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
    if (!folderChosen) {
      return chooseFolder().then(function (r) {
        if (r && !r.cancelled) startDownload(url, info);
        else if (r) toast('Download not started: choose a folder to save it in.');
      });
    }
    api('add', { url: url }).then(function (d) {
      meta[d.id] = { title: (info && info.title) || '', poster: (info && info.poster) || '' };
      saveMeta();
      items.push(d);
      update();
      toast('Downloading ' + (meta[d.id].title || 'video'));
      refresh();
    }, function (err) {
      if (/folder/.test(err.message)) { folderChosen = false; return startDownload(url, info); }
      toast("Couldn't start the download. " + err.message);
    });
  }

  function unfinished() {
    return items.filter(function (d) { return d.status === 'running' || d.status === 'paused'; });
  }

  // Opens the system folder picker (macOS), or the page's own where there is none (Android TV).
  // Resolves { cancelled } or { dir, unfinished }; null on error.
  function chooseFolder() {
    var inPage = window.imdbmodHost && window.imdbmodHost.folderPicker === 'page';
    if (!inPage) {
      toast(folderChosen ? 'Choose a new folder in the window that just opened.'
        : 'Choose where to save your downloads in the window that just opened.');
    }
    return (inPage ? pickFolderInPage() : api('change-folder')).then(function (r) {
      if (!r.cancelled) {
        var where = r.label || String(r.dir).replace(/^\/Users\/[^/]+/, '~');
        var left = r.unfinished ? ' ' + (r.unfinished === 1 ? 'The download in progress' : 'The ' + r.unfinished + ' downloads in progress') +
          ' will finish in the old folder.' : '';
        toast((folderChosen ? 'New downloads will be saved in ' : 'Downloads will be saved in ') + where + '.' + left);
        folderChosen = true;
      }
      refresh();
      return r;
    }, function (err) { toast(err.message); refresh(); return null; });
  }

  window.imdbmodChooseDownloadsFolder = chooseFolder;   // Settings → Stremio Plus (features.js)
  window.imdbmodPickFolder = function (opts) { return pickFolderInPage(opts); };   // the Library's "Add folder" (features.js)

  // The folder browser for platforms without a system folder picker (Android TV): the drives
  // (the device itself and any USB drive), their folders, New folder and Use this folder.
  // The platform's helper may first need file access, which the user turns on in its settings.
  // By default it chooses the downloads folder; the Library's "Add folder" passes its own
  // options (features.js): title, intro, why it needs access, and use(path) -> Promise of the result.
  var DOWNLOAD_FOLDER = {
    title: 'Choose a download folder',
    intro: 'Where should downloads be saved? A USB drive has the most room.',
    access: 'To save downloads in a folder you choose, on this device or a USB drive, Stremio Plus needs access to files.',
    needsWrite: true,
    use: function (path) {
      return api('set-folder', { path: path }).then(function (set) { return { dir: set.dir, label: set.label, unfinished: set.unfinished }; });
    },
  };
  function pickFolderInPage(opts) {
    opts = opts || DOWNLOAD_FOLDER;
    return new Promise(function (resolve) {
      var at = null;                                  // the folder shown: { path, label, parent, folders }
      var naming = false;
      var waiting = null;                             // checking for file access while the settings are open
      var box = window.imdbmodDialog('imdbmod-folder-dialog', '', onClick);
      box.onclose = function () { clearInterval(waiting); finish({ cancelled: true }); };
      function finish(r) { if (resolve) { var res = resolve; resolve = null; res(r); } }
      var CANCEL = '<button type="button" class="imdbmod-action imdbmod-action-secondary" data-close>Cancel</button>';

      function show(title, body, buttons, focus) {
        box.setContent('<div class="imdbmod-modal-title">' + esc(title) + '</div><div class="imdbmod-modal-body">' + body + '</div>' +
          '<div class="imdbmod-modal-buttons">' + buttons + '</div>');
        var el = (focus && box.querySelector(focus)) || box.querySelector('.imdbmod-folder-row') || box.querySelector('.imdbmod-modal-buttons button:last-child');
        if (el) el.focus({ preventScroll: true });
      }
      function row(kind, path, icon, name, note) {
        return '<button type="button" class="imdbmod-folder-row" data-kind="' + kind + '" data-path="' + esc(path) + '">' + icon +
          '<span class="imdbmod-folder-name">' + esc(name) + '</span>' + (note ? '<span class="imdbmod-folder-note">' + esc(note) + '</span>' : '') + '</button>';
      }
      function failed(err) {
        show(opts.title, '<p>' + esc(err.message) + '</p>', CANCEL + '<button type="button" class="imdbmod-action" data-drives>Start again</button>');
      }

      function drives() {
        at = null;
        api('drives', null, 'GET').then(function (r) {
          if (!r.access) return askAccess();
          show(opts.title, '<p class="imdbmod-muted">' + esc(opts.intro) + '</p>' +
            '<div class="imdbmod-folder-list">' + r.drives.map(function (d) {
              return row('drive', d.path, ICON.drive, d.name, size(d.free) + ' free');
            }).join('') + '</div>', CANCEL);
        }, failed);
      }
      function askAccess() {
        show('Allow access to files', '<p>' + esc(opts.access) + '</p>' +
          '<p class="imdbmod-muted">On the next screen, find <b>Stremio Plus</b> in the list, turn it on, then press Back to come back here.</p>',
          CANCEL + '<button type="button" class="imdbmod-action" data-grant>Open settings</button>', '[data-grant]');
      }
      function open(path) {
        api('folders', { path: path }, 'GET').then(function (r) {
          at = r;
          var rows = [r.parent ? row('folder', r.parent, ICON.back, 'Back') : row('drives', '', ICON.back, 'All drives')]
            .concat(r.folders.map(function (f) { return row('folder', r.path + '/' + f, ICON.folder, f); }));
          var name = naming ? '<div class="imdbmod-folder-new"><input type="text" class="imdbmod-folder-input" placeholder="New folder name" aria-label="New folder name" spellcheck="false">' +
            '<button type="button" class="imdbmod-action" data-create>Create</button></div>' : '';
          var usable = r.writable || !opts.needsWrite;
          show(opts.title, '<p class="imdbmod-folder-where">' + ICON.folder + '<span>' + esc(r.label) + '</span><span class="imdbmod-folder-note">' + size(r.free) + ' free</span></p>' +
            name + '<div class="imdbmod-folder-list">' + rows.join('') + '</div>' +
            (usable ? '' : '<p class="imdbmod-muted">Stremio Plus can\'t save in this folder. Open another one.</p>'),
            CANCEL + '<button type="button" class="imdbmod-action imdbmod-action-secondary" data-new>' + ICON.add + 'New folder</button>' +
            '<button type="button" class="imdbmod-action" data-use' + (usable ? '' : ' disabled') + '>Use this folder</button>',
            naming ? '.imdbmod-folder-input' : null);
        }, failed);
      }

      function onClick(e) {
        var t = e.target;
        var r = t.closest('.imdbmod-folder-row');
        if (r) { naming = false; return r.getAttribute('data-kind') === 'drives' ? drives() : open(r.getAttribute('data-path')); }
        if (t.closest('[data-drives]')) return drives();
        if (t.closest('[data-new]') && at) { naming = !naming; return open(at.path); }
        if (t.closest('[data-create]') && at) {
          var input = box.querySelector('.imdbmod-folder-input');
          var name = input ? input.value.trim() : '';
          if (!name) return input && input.focus();
          return api('mkdir', { path: at.path, name: name }).then(function (made) { naming = false; open(made.path); }, failed);
        }
        if (t.closest('[data-use]') && at && (at.writable || !opts.needsWrite)) {
          return opts.use(at.path).then(function (result) {
            finish(result);
            box.close();
          }, failed);
        }
        if (t.closest('[data-grant]')) {
          api('grant-access').then(function () {
            clearInterval(waiting);
            waiting = setInterval(function () {     // back from the settings with access: carry on
              api('drives', null, 'GET').then(function (d) { if (d.access) { clearInterval(waiting); drives(); } }, function () {});
            }, 1000);
          }, failed);
        }
      }
      box.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && e.target.classList.contains('imdbmod-folder-input')) { e.preventDefault(); var b = box.querySelector('[data-create]'); if (b) b.click(); }
      });
      drives();
    });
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

  var RING_GLYPH = '<span class="imdbmod-dl-glyph">' +
    '<svg class="imdbmod-ring" viewBox="0 0 36 36" aria-hidden="true"><circle class="imdbmod-ring-track" cx="18" cy="18" r="' + RING_R + '"/>' +
    '<circle class="imdbmod-ring-fill" cx="18" cy="18" r="' + RING_R + '" stroke-dasharray="' + RING_C + '" stroke-dashoffset="' + RING_C + '"/></svg>' +
    '<span class="imdbmod-dl-state"></span></span>';

  // Shows a download's state on a ring button; returns [status, progress].
  function setRingState(button, url) {
    var d = itemFor(url);
    var status = d ? d.status : (url ? 'idle' : 'unavailable');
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
    return d;
  }

  function addPlayerButton() {
    var bar = document.querySelector('[class*="control-bar-buttons-container"]');
    if (!bar) return;
    var button = bar.querySelector('.imdbmod-dl-player');
    if (!button) {
      var sample = bar.querySelector('[class*="control-bar-button"]:not(.imdbmod-dl-player)');
      button = document.createElement('div');
      button.className = (sample ? sample.className.split(' ')[0] + ' ' : '') + 'imdbmod-dl-player imdbmod-dl-ringbtn';
      button.tabIndex = 0;
      button.setAttribute('role', 'button');
      button.innerHTML = RING_GLYPH;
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
    // A file from the Library's Local files is already on this Mac: nothing to download.
    button.style.display = current && /\/__imdb\/local\/file\//.test(current.url || '') ? 'none' : '';
    setRingState(button, current && current.url);
  }

  // ---- Source list on a movie / episode page ----------------------------------

  var sources = { title: '', poster: null, links: {} };   // row link -> download link (from worker-hook.js)
  new BroadcastChannel('imdb-mod-streams').onmessage = function (event) { sources = event.data || sources; schedule(); };

  function isDetail() { return /^#\/detail\//.test(location.hash); }

  function sourceRows() {
    return Array.prototype.filter.call(document.querySelectorAll('a[class*="stream-"]'), function (a) {
      return a.querySelector(':scope > [class*="play-"]');
    });
  }

  function addSourceButtons() {
    var on = window.imdbmodOn || function () { return true; };
    sourceRows().forEach(function (row) {
      if (on('sourceTools')) tidyDescription(row); else untidyDescription(row);
      var url = on('sourceDownload') && sources.links[row.getAttribute('href')] || null;
      var button = row.querySelector(':scope > .imdbmod-dl-source');
      if (!url) { if (button) button.remove(); return; }
      if (!button) {
        var play = row.querySelector(':scope > [class*="play-"]');
        button = document.createElement('div');
        button.className = play.className.split(' ')[0] + ' imdbmod-dl-source imdbmod-dl-ringbtn';
        button.setAttribute('role', 'button');
        button.tabIndex = 0;
        button.innerHTML = RING_GLYPH;
        matchIconSize(button, play);
        button.addEventListener('click', onSourceButton);
        button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') onSourceButton(e); });
        row.insertBefore(button, play);
      }
      button.setAttribute('data-url', url);
      setRingState(button, url);
    });
  }

  // ---- Sort the source list ----------------------------------------------------
  // A dropdown in the list's header, like Stremio's own addon picker. Rows are
  // reordered with CSS `order` inside each addon group, so Stremio's list itself
  // is left alone.

  var SORT_KEY = 'imdbmod.sourceSort';
  var SORTS = [
    { id: 'seeders', label: 'Most seeders' },
    { id: 'quality', label: 'Best quality' },
    { id: 'size-desc', label: 'Largest first' },
    { id: 'size-asc', label: 'Smallest first' },
  ];
  // The ticked sorts, in the order they were ticked: the first decides, the next breaks ties.
  var sortBy = (function () {
    var saved = localStorage.getItem(SORT_KEY) || '';
    var ids = saved.charAt(0) === '[' ? JSON.parse(saved) : saved.split(',');
    return ids.filter(function (id) { return SORTS.some(function (o) { return o.id === id; }); });
  })();
  var CARET = '<svg viewBox="0 0 512 512" aria-hidden="true"><path fill="currentColor" d="m91.7 213.8 145.4 169.6a25 25 0 0 0 37.8 0l145.4-169.6A25 25 0 0 0 401.4 172H110.6a25 25 0 0 0-18.9 41.8"/></svg>';

  function rowFacts(row) {
    var desc = row.querySelector('[class*="description-"]:not(.imdbmod-sr-desc)');
    var name = row.querySelector('[class*="name-"]');
    return textFacts((name ? name.textContent : '') + '\n' + (desc ? desc.textContent : ''));
  }
  function textFacts(text) {
    var seeds = text.match(/(?:👤|👥)\s*(\d+)/) || text.match(/seed(?:er)?s?\W{0,3}(\d+)/i);
    var size = text.match(/(?:💾|📦)\s*([\d.,]+)\s*(TB|GB|MB)/i) || text.match(/([\d.]+)\s*(TB|GB|MB)\b/i);
    var q = /2160p|\b4k\b|\buhd\b/i.test(text) ? 4 : /1080p/i.test(text) ? 3 : /720p/i.test(text) ? 2 : /480p|\bsd\b/i.test(text) ? 1 : 0;
    return {
      seeders: seeds ? +seeds[1] : -1,
      size: size ? parseFloat(size[1].replace(',', '.')) * ({ TB: 1024, GB: 1, MB: 1 / 1024 })[size[2].toUpperCase()] : -1,
      quality: q,
    };
  }

  function compare(id, x, y) {
    if (id === 'seeders') return y.seeders - x.seeders;
    if (id === 'quality') return y.quality - x.quality;
    if (id === 'size-desc') return y.size - x.size;
    return (x.size < 0 ? 1e9 : x.size) - (y.size < 0 ? 1e9 : y.size);   // size-asc, unknown sizes last
  }

  function applySort() {
    document.querySelectorAll('[class*="streams-"] section').forEach(function (group) {
      var rows = Array.prototype.filter.call(group.children, function (el) { return el.matches('a[class*="stream-"]'); });
      if (!sortBy.length) { rows.forEach(function (r) { r.style.order = ''; }); return; }
      var keys = sortBy.concat(sortBy.indexOf('seeders') < 0 ? ['seeders'] : []);   // seeders break any tie left
      var list = rows.map(function (r, i) { return { row: r, i: i, f: rowFacts(r) }; });
      list.sort(function (a, b) {
        for (var k = 0; k < keys.length; k++) { var d = compare(keys[k], a.f, b.f); if (d) return d; }
        return a.i - b.i;                          // full ties keep the addon's order
      });
      list.forEach(function (item, n) { if (item.row.style.order !== String(n + 1)) item.row.style.order = String(n + 1); });
    });
  }

  // ---- Source filters: search box + chips (4K, HDR, Dolby Vision, language...) --
  // Chips in the same group widen the choice (4K or 1080p); different groups
  // narrow it (4K and HDR). Chips are remembered, the search text isn't.

  var FILTER_KEY = 'imdbmod.sourceFilters';
  var FILTERS = [
    { id: '4k', label: '4K', group: 'res', re: /2160p|\b4k\b|\buhd\b/i },
    { id: '1080p', label: '1080p', group: 'res', re: /1080p/i },
    { id: '720p', label: '720p', group: 'res', re: /720p/i },
    { id: 'hdr', label: 'HDR', group: 'hdr', re: /\bhdr(?:10\+?)?\b/i },
    { id: 'dv', label: 'Dolby Vision', group: 'dv', re: /\bdv\b|dolby ?vision|\bdovi\b/i },
    { id: 'hevc', label: 'HEVC', group: 'hevc', re: /\bx265\b|\bhevc\b|\bh\.?265\b/i },
  ];
  var filterOn = [];
  try { filterOn = (JSON.parse(localStorage.getItem(FILTER_KEY)) || []).filter(function (id) { return typeof id === 'string'; }); } catch (e) {}
  var searchText = '';
  var FLAG_RE = /(?:\uD83C[\uDDE6-\uDDFF]){2}/g;

  function rowText(row) {
    var desc = row.querySelector('[class*="description-"]:not(.imdbmod-sr-desc)');
    var name = row.querySelector('[class*="name-"]');
    return (name ? name.textContent : '') + '\n' + (desc ? desc.textContent : '');
  }
  function chipsFor(rows) {
    // Only chips that match something here (plus any that are on), and the languages present.
    var texts = rows.map(rowText);
    var chips = FILTERS.filter(function (f) {
      return filterOn.indexOf(f.id) >= 0 || texts.some(function (t) { return f.re.test(t); });
    }).map(function (f) { return { id: f.id, label: f.label, group: f.group === 'res' ? 'Quality' : 'Video' }; });
    var flags = {};
    texts.forEach(function (t) { (t.match(FLAG_RE) || []).forEach(function (fl) { flags[fl] = (flags[fl] || 0) + 1; }); });
    filterOn.forEach(function (id) { if (/^lang:/.test(id)) flags[id.slice(5)] = flags[id.slice(5)] || 0; });
    Object.keys(flags).sort(function (a, b) { return flags[b] - flags[a]; }).slice(0, 16).forEach(function (fl) {
      chips.push({ id: 'lang:' + fl, label: fl, lang: true, group: 'Language' });
    });
    return chips;
  }
  function matches(text, chipsOnly) {
    var groups = {};
    filterOn.forEach(function (id) {
      var f = FILTERS.filter(function (x) { return x.id === id; })[0];
      var g = f ? f.group : 'lang';
      (groups[g] = groups[g] || []).push(f ? function (t) { return f.re.test(t); } : function (t) { return t.indexOf(id.slice(5)) >= 0; });
    });
    var ok = Object.keys(groups).every(function (g) { return groups[g].some(function (test) { return test(text); }); });
    var words = chipsOnly ? [] : searchText.toLowerCase().split(/\s+/).filter(Boolean);
    var lower = text.toLowerCase();
    return ok && words.every(function (w) { return lower.indexOf(w) >= 0; });
  }
  function applyFilters() {
    document.querySelectorAll('.imdbmod-srcfilter').forEach(function (bar) {
      var panel = bar.closest('[class*="streams-"]');
      if (!panel) return;
      var rows = Array.prototype.slice.call(panel.querySelectorAll('a[class*="stream-"]'));
      var shown = 0;
      rows.forEach(function (row) {
        var ok = matches(rowText(row));
        if (ok) shown++;
        if (ok) row.removeAttribute('data-imdbmod-filtered'); else row.setAttribute('data-imdbmod-filtered', '');
      });
      // Rebuild the dropdown and the active row only when they change, so focus stays put.
      var chips = chipsFor(rows);
      var sig = chips.map(function (c) { return c.id + (filterOn.indexOf(c.id) >= 0 ? '*' : ''); }).join('|');
      var list = bar.querySelector('.imdbmod-srcfilter-list');
      if (list.getAttribute('data-sig') !== sig) {
        list.setAttribute('data-sig', sig);
        list.innerHTML = ['Quality', 'Video', 'Language'].map(function (g) {
          var inGroup = chips.filter(function (c) { return c.group === g; });
          if (!inGroup.length) return '';
          return '<div class="imdbmod-srcfilter-group"><p>' + g + '</p><div class="imdbmod-srcfilter-chips">' + inGroup.map(function (c) {
            var on = filterOn.indexOf(c.id) >= 0;
            return '<button type="button" class="imdbmod-srcfilter-chip' + (c.lang ? ' imdbmod-srcfilter-lang' : '') + '" data-filter="' + esc(c.id) + '" aria-pressed="' + on + '"' +
              (c.lang ? ' title="Audio or subtitles in this language"' : '') + '>' + esc(c.label) + '</button>';
          }).join('') + '</div></div>';
        }).join('') || '<p class="imdbmod-srcfilter-none">Nothing to filter by in these sources.</p>';
      }
      var count = bar.querySelector('.imdbmod-srcfilter-count');
      count.textContent = filterOn.length ? String(filterOn.length) : '';
      bar.querySelector('.imdbmod-srcfilter-toggle').classList.toggle('imdbmod-on', filterOn.length > 0);

      // One thin line while filtering: the active chips (click to remove), the count and Clear.
      var activeText = !(filterOn.length || searchText.trim()) ? '' : shown ? shown + ' of ' + rows.length : 'No matches';
      var activeSig = filterOn.join('|') + '#' + activeText;
      var line = bar.querySelector('.imdbmod-srcfilter-active');
      if (line.getAttribute('data-sig') !== activeSig) {
        line.setAttribute('data-sig', activeSig);
        line.innerHTML = !activeText ? '' : '<div class="imdbmod-srcfilter-tags">' + filterOn.map(function (id) {
          var f = FILTERS.filter(function (x) { return x.id === id; })[0];
          var label = f ? f.label : id.slice(5);
          return '<button type="button" class="imdbmod-srcfilter-tag" data-filter="' + esc(id) + '" title="Remove this filter">' + esc(label) + '<span aria-hidden="true">×</span></button>';
        }).join('') + '</div><span class="imdbmod-srcfilter-shown">' + esc(activeText) + '</span>' +
          '<button type="button" class="imdbmod-srcfilter-clear" data-filter-clear>Clear</button>';
      }
    });
  }
  function closeFilterLists(except) {
    document.querySelectorAll('.imdbmod-srcfilter.imdbmod-open').forEach(function (b) {
      if (b === except) return;
      b.classList.remove('imdbmod-open');
      b.querySelector('.imdbmod-srcfilter-toggle').setAttribute('aria-expanded', 'false');
    });
  }
  function onFilterClick(e) {
    var bar = e.currentTarget;
    var toggle = e.target.closest('.imdbmod-srcfilter-toggle');
    if (toggle) {
      var open = !bar.classList.contains('imdbmod-open');
      closeFilterLists(bar);
      bar.classList.toggle('imdbmod-open', open);
      toggle.setAttribute('aria-expanded', String(open));
      // Like the Sort by menu: start on the first chip, so a TV remote's arrows move between the chips.
      var first = open && bar.querySelector('.imdbmod-srcfilter-list [data-filter], .imdbmod-srcfilter-list button');
      if (first) first.focus({ preventScroll: true });
      return;
    }
    var chip = e.target.closest('[data-filter]');
    if (chip) {
      var id = chip.getAttribute('data-filter');
      var n = filterOn.indexOf(id);
      if (n >= 0) filterOn.splice(n, 1); else filterOn.push(id);
    } else if (e.target.closest('[data-filter-clear]')) {
      filterOn = [];
      searchText = '';
      document.querySelectorAll('.imdbmod-srcfilter-search input').forEach(function (i) { i.value = ''; });
    } else return;
    try { localStorage.setItem(FILTER_KEY, JSON.stringify(filterOn)); } catch (err) {}
    applyFilters();
    var again = chip && bar.querySelector('.imdbmod-srcfilter-list [data-filter="' + chip.getAttribute('data-filter') + '"]');
    if (again && bar.classList.contains('imdbmod-open')) again.focus({ preventScroll: true });
  }
  document.addEventListener('mousedown', function (e) {
    var open = document.querySelector('.imdbmod-srcfilter.imdbmod-open');
    if (open && !open.contains(e.target)) closeFilterLists();
  }, true);
  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape' && document.querySelector('.imdbmod-srcfilter.imdbmod-open')) { e.stopPropagation(); closeFilterLists(); }
  }, true);

  function makeFilterBar() {
    var bar = document.createElement('div');
    bar.className = 'imdbmod-srcfilter';
    bar.innerHTML = '<label class="imdbmod-srcfilter-search">' +
      '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>' +
      '<input type="search" placeholder="Search sources" aria-label="Search sources" spellcheck="false">' +
      '<button type="button" class="imdbmod-srcfilter-toggle" aria-haspopup="true" aria-expanded="false" title="Filters">' +
      '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 5h18l-7 8.5V19l-4 2v-7.5z"/></svg>' +
      '<span>Filters</span><b class="imdbmod-srcfilter-count"></b></button></label>' +
      '<div class="imdbmod-srcfilter-list" role="group" aria-label="Filters"></div><div class="imdbmod-srcfilter-active"></div>';
    var input = bar.querySelector('input');
    input.value = searchText;
    input.addEventListener('input', function () { searchText = input.value; applyFilters(); });
    // Keep Stremio's keyboard shortcuts out of the search box.
    ['keydown', 'keyup', 'keypress'].forEach(function (t) {
      input.addEventListener(t, function (e) { if (e.key !== 'Escape') e.stopPropagation(); });
    });
    bar.addEventListener('click', onFilterClick);
    return bar;
  }

  function addSortMenu() {
    document.querySelectorAll('[class*="loading-line-"]').forEach(function (line) {
      var panel = line.closest('[class*="streams-"]');
      if (!panel) return;
      var many = panel.querySelectorAll('a[class*="stream-"]').length > 1;
      var menu = panel.querySelector('.imdbmod-srcsort');
      var bar = panel.querySelector('.imdbmod-srcfilter');
      if (!many) { if (menu) menu.remove(); if (bar) bar.remove(); return; }
      if (menu && bar && menu.nextElementSibling === bar && bar.nextElementSibling === line) return;
      if (menu) menu.remove();
      if (bar) bar.remove();
      line.parentNode.insertBefore(makeFilterBar(), line);
      menu = document.createElement('div');
      menu.className = 'imdbmod-srcsort';
      menu.addEventListener('click', onSortClick);
      menu.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') { menu.classList.remove('imdbmod-open'); renderSortMenu(menu); return focusSortButton(menu); }
        if ((e.key === 'Enter' || e.key === ' ') && e.target.closest('[data-sort], .imdbmod-srcsort-button')) { e.preventDefault(); onSortClick(e); }
      });
      line.parentNode.insertBefore(menu, panel.querySelector('.imdbmod-srcfilter'));
      renderSortMenu(menu);
    });
    applySort();
    applyFilters();
  }

  var CHECK = '<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" d="M5 12.5l4.5 4.5L19 7.5"/></svg>';

  function renderSortMenu(menu) {
    var labels = sortBy.map(function (id) { return SORTS.filter(function (o) { return o.id === id; })[0].label; });
    var open = menu.classList.contains('imdbmod-open');
    menu.innerHTML = '<div class="imdbmod-srcsort-button" role="button" tabindex="0" aria-haspopup="listbox" aria-expanded="' + open + '">' +
      '<span class="imdbmod-srcsort-text">' + esc(labels.length ? labels.join(', ') : 'Sort by') + '</span>' + CARET + '</div>' +
      '<div class="imdbmod-srcsort-list" role="listbox" aria-multiselectable="true">' + SORTS.map(function (o) {
        var n = sortBy.indexOf(o.id);
        // With two or more ticked, each box shows its rank so the order is clear.
        var mark = n < 0 ? '' : sortBy.length > 1 ? String(n + 1) : CHECK;
        return '<div class="imdbmod-srcsort-option" role="option" tabindex="0" data-sort="' + o.id + '" aria-selected="' + (n >= 0) + '">' +
          '<b class="imdbmod-srcsort-check">' + mark + '</b><span>' + esc(o.label) + '</span></div>';
      }).join('') + '</div>';
  }

  function onSortClick(event) {
    var menu = event.currentTarget;
    var option = event.target.closest('[data-sort]');
    var focusId = null;
    if (option) {
      var id = focusId = option.getAttribute('data-sort');
      var n = sortBy.indexOf(id);
      if (n >= 0) sortBy.splice(n, 1);
      else {
        // Largest and smallest can't both apply.
        var other = { 'size-desc': 'size-asc', 'size-asc': 'size-desc' }[id];
        if (other && sortBy.indexOf(other) >= 0) sortBy.splice(sortBy.indexOf(other), 1);
        sortBy.push(id);
      }
      try { localStorage.setItem(SORT_KEY, sortBy.join(',')); } catch (e) {}
      document.querySelectorAll('.imdbmod-srcsort').forEach(function (m) { if (m !== menu) renderSortMenu(m); });
      applySort();
    } else if (event.target.closest('.imdbmod-srcsort-button')) {
      menu.classList.toggle('imdbmod-open');
    }
    renderSortMenu(menu);
    if (menu.classList.contains('imdbmod-open')) {
      var el = menu.querySelector(focusId ? '[data-sort="' + focusId + '"]' : '[data-sort]');
      if (el) el.focus({ preventScroll: true });
    } else {
      focusSortButton(menu);
    }
  }

  // The button is redrawn on close: keep focus on it, or a TV remote's next arrow starts from the page.
  function focusSortButton(menu) {
    var button = menu.querySelector('.imdbmod-srcsort-button');
    if (button) button.focus({ preventScroll: true });
  }

  document.addEventListener('mousedown', function (e) {
    var menu = document.querySelector('.imdbmod-srcsort.imdbmod-open');
    if (menu && !menu.contains(e.target)) { menu.classList.remove('imdbmod-open'); renderSortMenu(menu); }
  }, true);

  function onSourceButton(event) {
    // Don't let the row open the player.
    event.preventDefault();
    event.stopPropagation();
    var url = event.currentTarget.getAttribute('data-url');
    var d = itemFor(url);
    if (d) return openPanel(d.id);
    startDownload(url, { title: sources.title, poster: sources.poster });
  }

  function updateSourceButtons() {
    document.querySelectorAll('.imdbmod-dl-source').forEach(function (b) { setRingState(b, b.getAttribute('data-url')); });
  }

  // Addons write seeders / size / source with emoji (👤 2944 💾 19.81 GB ⚙️ EXT).
  // Show them as clean icons with spacing instead.
  function lucide(body) {
    return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + body + '</svg>';
  }
  var USER = lucide('<path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>');
  var DRIVE = lucide('<path d="M22 12H2"/><path d="M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z"/><path d="M6 16h.01M10 16h.01"/>');
  var SERVER = lucide('<rect width="20" height="8" x="2" y="2" rx="2"/><rect width="20" height="8" x="2" y="14" rx="2"/><path d="M6 6h.01M6 18h.01"/>');
  var GLOBE = lucide('<circle cx="12" cy="12" r="10"/><path d="M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20"/><path d="M2 12h20"/>');
  var SPEAKER = lucide('<path d="M11 5 6 9H2v6h4l5 4V5z"/><path d="M15.5 8.5a5 5 0 0 1 0 7"/>');
  var SOURCE_ICONS = { '👤': [USER, 'Seeders'], '👥': [USER, 'Seeders'], '💾': [DRIVE, 'Size'], '📦': [DRIVE, 'Size'],
    '⚙': [SERVER, 'Source'], '🌐': [GLOBE, 'Language'], '🌍': [GLOBE, 'Language'], '🔊': [SPEAKER, 'Audio'] };
  var SOURCE_RE = /(👤|👥|💾|📦|⚙\uFE0F?|🌐|🌍|🔊)/;

  function tidyLine(line) {
    var parts = line.split(SOURCE_RE);
    if (parts.length < 2) {
      // Language flags: drop the " / " between them and just space them out.
      if (/[\u{1F1E6}-\u{1F1FF}]{2}/u.test(line)) {
        return '<div class="imdbmod-sr-flags">' + line.split('/').map(function (t) { return t.trim(); }).filter(Boolean)
          .map(function (t) { return '<span>' + esc(t) + '</span>'; }).join('') + '</div>';
      }
      return '<div class="imdbmod-sr-line">' + esc(line) + '</div>';
    }
    var html = parts[0].trim() ? '<span class="imdbmod-sr-chip">' + esc(parts[0].trim()) + '</span>' : '';
    for (var i = 1; i < parts.length; i += 2) {
      var icon = SOURCE_ICONS[parts[i].replace('\uFE0F', '')];
      var text = (parts[i + 1] || '').trim();
      if (text) html += '<span class="imdbmod-sr-chip" title="' + icon[1] + '">' + icon[0] + esc(text) + '</span>';
    }
    return '<div class="imdbmod-sr-chips">' + html + '</div>';
  }

  function untidyDescription(row) {
    var mine = row.querySelector('.imdbmod-sr-desc');
    if (mine) mine.remove();
    var desc = row.querySelector('[data-imdbmod-hidden]');
    if (desc) desc.removeAttribute('data-imdbmod-hidden');
  }

  function tidyDescription(row) {
    var desc = row.querySelector('[class*="description-"]:not(.imdbmod-sr-desc)');
    if (!desc) return;
    var text = desc.textContent || '';
    var mine = desc.nextElementSibling && desc.nextElementSibling.classList.contains('imdbmod-sr-desc') ? desc.nextElementSibling : null;
    if (!SOURCE_RE.test(text)) {           // nothing to tidy: show Stremio's own text
      if (mine) mine.remove();
      desc.removeAttribute('data-imdbmod-hidden');
      return;
    }
    if (mine && mine.getAttribute('data-src') === text) return;
    if (!mine) {
      mine = document.createElement('div');
      mine.className = 'imdbmod-sr-desc';
      desc.parentNode.insertBefore(mine, desc.nextSibling);
    }
    mine.setAttribute('data-src', text);
    mine.title = "";                       // no tooltip: it would only repeat the text shown
    mine.innerHTML = text.split('\n').filter(function (l) { return l.trim(); }).map(tidyLine).join('');
    desc.setAttribute('data-imdbmod-hidden', '');
  }

  // ---- Download a whole season --------------------------------------------------
  // A download button in the series page's season bar. It asks the user's own
  // addons for every episode of that season, picks one source per episode with
  // the user's source sort and filters, asks to confirm, then hands the list to
  // the helper, which downloads them one at a time (also after Stremio closes).

  var STREAM_SERVER = 'http://127.0.0.1:11470/';
  var queue = [];                                   // seasons the helper is working through
  var seasonDialog = null;
  var seasonRun = 0;                                // bumped on cancel, so a late lookup is ignored

  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function seriesId() {
    var m = location.hash.match(/^#\/detail\/series\/([^/?]+)/);
    return m ? decodeURIComponent(m[1]) : null;
  }
  // Stremio's phone layout shows the seasons as tabs (a segmented control) instead of the
  // season bar's dropdown; each tab's data-value is its season number (0 for specials).
  function seasonTabs() {
    return Array.prototype.find.call(document.querySelectorAll('[class*="segmented-control"]'), function (c) {
      var tab = c.querySelector('[role="tab"]');
      return tab && /^(season\s*\d+|specials?)$/i.test((tab.title || tab.textContent).trim());
    }) || null;
  }
  function selectedSeason() {
    var tabs = !document.querySelector('[class*="seasons-bar"]') && seasonTabs();
    if (tabs) {
      var tab = tabs.querySelector('[role="tab"][aria-selected="true"]');
      return tab && /^\d+$/.test(tab.getAttribute('data-value')) ? +tab.getAttribute('data-value') : null;
    }
    var label = document.querySelector('[class*="seasons-bar"] [class*="multiselect-menu"] [class*="text-"]');
    var text = label ? label.textContent : '';
    if (/special/i.test(text)) return 0;
    var n = text.match(/\d+/);
    return n ? +n[0] : null;
  }
  function profileAddons() {
    try {
      var p = JSON.parse(localStorage.getItem('profile'));
      if (typeof p === 'string') p = JSON.parse(p);
      return (p && p.addons) || [];
    } catch (e) { return []; }
  }
  function serves(addon, resource, type, id) {
    var m = addon.manifest || {};
    return (m.resources || []).some(function (r) {
      var name = typeof r === 'string' ? r : r && r.name;
      if (name !== resource) return false;
      var types = (typeof r === 'object' && r.types) || m.types || [];
      var prefixes = (typeof r === 'object' && r.idPrefixes) || m.idPrefixes;
      return types.indexOf(type) >= 0 && (!prefixes || prefixes.some(function (x) { return id.indexOf(x) === 0; }));
    });
  }
  function addonBase(addon) { return String(addon.transportUrl).replace(/\/manifest\.json$/, ''); }
  function isLocal(url) { return /^https?:\/\/(127\.0\.0\.1|localhost)[:/]/.test(url); }
  function getJson(url) {
    var ctrl = new AbortController();
    var timer = setTimeout(function () { ctrl.abort(); }, 15000);
    return fetch(url, { signal: ctrl.signal }).then(function (r) {
      clearTimeout(timer);
      if (!r.ok) throw new Error('HTTP ' + r.status);
      return r.json();
    }, function (err) { clearTimeout(timer); throw err; });
  }

  // The same download link Stremio makes for a source (stremio-core get_download_url).
  function downloadLink(st) {
    if (st.infoHash && /^[a-f0-9]{40}$/i.test(st.infoHash)) {
      return STREAM_SERVER + st.infoHash.toLowerCase() + '/' + (st.fileIdx != null ? st.fileIdx : -1) + '?external=1&download=1';
    }
    if (st.url && /^https?:\/\//.test(st.url) && !isLocal(st.url)) return st.url;
    return null;
  }

  function seasonEpisodes(id, season) {
    var metaAddon = profileAddons().filter(function (a) { return serves(a, 'meta', 'series', id); })[0];
    var base = metaAddon ? addonBase(metaAddon) : 'https://v3-cinemeta.strem.io';
    return getJson(base + '/meta/series/' + encodeURIComponent(id) + '.json').then(function (body) {
      var m = body.meta || {};
      var now = Date.now();
      var episodes = (m.videos || []).filter(function (v) {
        return v && v.season === season && !(v.released && Date.parse(v.released) > now);   // not out yet
      }).sort(function (a, b) { return (a.episode || a.number || 0) - (b.episode || b.number || 0); });
      return { name: m.name || '', poster: m.poster || '', episodes: episodes };
    });
  }

  function episodeSources(addons, videoId) {
    return Promise.all(addons.map(function (a) {
      return getJson(addonBase(a) + '/stream/series/' + encodeURIComponent(videoId) + '.json')
        .then(function (b) { return b.streams || []; }, function () { return []; });
    })).then(function (lists) {
      var out = [];
      lists.forEach(function (list) {
        list.forEach(function (st) {
          var url = st && downloadLink(st);
          if (!url) return;
          var text = (st.name || '') + '\n' + (st.title || st.description || '');
          out.push({ url: url, text: text, facts: textFacts(text), group: (st.behaviorHints && st.behaviorHints.bingeGroup) || '', i: out.length });
        });
      });
      return out;
    });
  }

  // Best source first: the user's sort (most seeders when none), only ones that pass their filters.
  function rankSources(list) {
    var keys = sortBy.length ? sortBy.concat(sortBy.indexOf('seeders') < 0 ? ['seeders'] : []) : ['seeders'];
    return list.filter(function (c) { return matches(c.text, true); }).sort(function (a, b) {
      for (var k = 0; k < keys.length; k++) { var d = compare(keys[k], a.facts, b.facts); if (d) return d; }
      return a.i - b.i;
    });
  }

  // Already downloaded, downloading or queued (by link or by "Show S01E02" title).
  function alreadyHave(title, url) {
    var have = items.some(function (d) {
      return d.status !== 'error' && (d.url === url || (meta[d.id] && meta[d.id].title === title));
    });
    return have || queue.some(function (g) { return g.queued.some(function (e) { return e.title === title; }); });
  }

  function onSeasonButton(event) {
    event.stopPropagation();
    var id = seriesId();
    var season = selectedSeason();
    if (!id || season == null) return toast('Choose a season first.');
    var run = ++seasonRun;
    var label = season === 0 ? 'Specials' : 'Season ' + season;
    showSeasonDialog({ state: 'loading', label: label, text: 'Getting the episode list…' });
    var addons = profileAddons().filter(function (a) { return !isLocal(a.transportUrl) && serves(a, 'stream', 'series', id); });
    if (!addons.length) return showSeasonDialog({ state: 'done', label: label, text: 'None of your addons give sources for this show.' });
    seasonEpisodes(id, season).then(function (show) {
      if (run !== seasonRun) return;
      if (!show.episodes.length) return showSeasonDialog({ state: 'done', label: label, text: 'This season has no episodes out yet.' });
      var found = new Array(show.episodes.length);
      var next = 0, finished = 0;
      function work() {
        var n = next++;
        if (n >= show.episodes.length) return Promise.resolve();
        return episodeSources(addons, show.episodes[n].id).then(function (list) {
          found[n] = list;
          finished++;
          if (run === seasonRun) showSeasonDialog({ state: 'loading', label: label, text: 'Finding sources: episode ' + finished + ' of ' + show.episodes.length + '…' });
          return work();
        });
      }
      return Promise.all([work(), work(), work()]).then(function () {
        if (run !== seasonRun) return;
        var plan = [], skipped = [], have = [];
        var preferGroup = '';
        show.episodes.forEach(function (v, n) {
          var ep = v.episode || v.number || n + 1;
          var title = show.name + ' S' + pad(season) + 'E' + pad(ep);
          var ranked = rankSources(found[n] || []);
          // Stay with the first episode's release (same pack), so quality and subtitles match.
          var pick = (preferGroup && ranked.filter(function (c) { return c.group === preferGroup; })[0]) || ranked[0];
          if (!pick) return skipped.push('E' + pad(ep));
          if (alreadyHave(title, pick.url)) return have.push('E' + pad(ep));
          if (!preferGroup && pick.group) preferGroup = pick.group;
          plan.push({ url: pick.url, title: title, ep: ep, name: v.name || v.title || '', facts: pick.facts });
        });
        showSeasonDialog({ state: 'confirm', label: label, show: show, plan: plan, skipped: skipped, have: have });
      });
    }).catch(function () {
      if (run === seasonRun) showSeasonDialog({ state: 'done', label: label, text: 'Couldn\'t get the episode list. Check your connection and try again.' });
    });
  }

  var QUALITY = ['', 'SD', '720p', '1080p', '4K'];
  // Uses the Stremio-style dialog from features.js (window.imdbmodDialog).
  function showSeasonDialog(view) {
    var html;
    if (view.state === 'loading' || view.state === 'done') {
      html = '<div class="imdbmod-modal-title">Download ' + esc(view.label) + '</div><div class="imdbmod-modal-body"><p class="imdbmod-season-text imdbmod-muted">' +
        (view.state === 'loading' ? '<span class="imdbmod-season-spin"></span>' : '') + esc(view.text) + '</p></div>' +
        '<div class="imdbmod-modal-buttons"><button type="button" class="imdbmod-action imdbmod-action-secondary" data-close>' + (view.state === 'loading' ? 'Cancel' : 'Close') + '</button></div>';
    } else {
      var known = view.plan.filter(function (p) { return p.facts.size > 0; });
      var gb = known.reduce(function (sum, p) { return sum + p.facts.size; }, 0);
      var sizeText = known.length ? 'About ' + (gb >= 10 ? Math.round(gb) : gb.toFixed(1)) + ' GB' + (known.length < view.plan.length ? ', plus ' + (view.plan.length - known.length) + ' of unknown size' : '') + '. ' : '';
      var count = view.plan.length === 1 ? '1 episode' : view.plan.length + ' episodes';
      var summary = [view.show.name, count, known.length ? 'about ' + (gb >= 10 ? Math.round(gb) : gb.toFixed(1)) + ' GB' : ''].filter(Boolean).join(' · ');
      html = '<div class="imdbmod-modal-title">' + (view.plan.length ? 'Download ' + esc(view.label) : 'Nothing new to download') + '</div><div class="imdbmod-modal-body">' +
        '<p class="imdbmod-season-summary imdbmod-muted">' + esc(view.plan.length ? summary : view.show.name) + '</p>';
      if (view.plan.length) {
        html += '<ul class="imdbmod-season-list">' + view.plan.map(function (p) {
          var q = QUALITY[p.facts.quality];
          var sz = p.facts.size > 0 ? (p.facts.size >= 1 ? p.facts.size.toFixed(1) + ' GB' : Math.round(p.facts.size * 1024) + ' MB') : '';
          return '<li><span class="imdbmod-season-ep">' + pad(p.ep) + '</span><span class="imdbmod-season-name">' + esc(p.name || 'Episode ' + p.ep) + '</span>' +
            (q ? '<span class="imdbmod-season-q">' + q + '</span>' : '') + '<span class="imdbmod-season-size">' + esc(sz) + '</span></li>';
        }).join('') + '</ul>';
      }
      if (view.have.length) html += '<p class="imdbmod-season-note imdbmod-muted">Already in Downloads: ' + esc(view.have.join(', ')) + '</p>';
      if (view.skipped.length) html += '<p class="imdbmod-season-note imdbmod-muted">No source' + (filterOn.length ? ' that matches your filters' : '') + ': ' + esc(view.skipped.join(', ')) + '</p>';
      if (view.plan.length) html += '<p class="imdbmod-season-note imdbmod-muted">Episodes download one at a time' +
        (supportsHere('backgroundDownloads') ? ' and keep going after you close Stremio' : ' while the app is open') + '. Sources follow your Sort by and Filters' + (sizeText && known.length < view.plan.length ? '; ' + (view.plan.length - known.length) + ' of unknown size' : '') + '.</p>';
      html += '</div><div class="imdbmod-modal-buttons"><button type="button" class="imdbmod-action imdbmod-action-secondary" data-close>' + (view.plan.length ? 'Cancel' : 'Close') + '</button>' +
        (view.plan.length ? '<button type="button" class="imdbmod-action" data-season="go">Download ' + count + '</button>' : '') + '</div>';
    }
    if (!seasonDialog) {
      seasonDialog = window.imdbmodDialog('imdbmod-season', html, function (e) {
        if (!e.target.closest('[data-season="go"]')) return;
        var v = seasonDialog.__view;
        seasonDialog.close();
        queueSeason(v);
      });
      seasonDialog.onclose = function () { seasonRun++; seasonDialog = null; };
    } else {
      seasonDialog.setContent(html);
    }
    seasonDialog.__view = view;
    var go = seasonDialog.querySelector('[data-season="go"]');
    if (go) go.focus();
  }
  function closeSeasonDialog() { if (seasonDialog) seasonDialog.close(); }

  function queueSeason(view) {
    if (!folderChosen) {
      return chooseFolder().then(function (r) {
        if (r && !r.cancelled) queueSeason(view);
        else if (r) toast('Download not started: choose a folder to save it in.');
      });
    }
    fetch('/__imdb/downloads/season', {
      method: 'POST', headers: { 'x-imdbmod': '1', 'content-type': 'application/json' },
      body: JSON.stringify({ name: view.show.name + ' · ' + view.label, poster: view.show.poster,
        episodes: view.plan.map(function (p) { return { url: p.url, title: p.title }; }) }),
    }).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (body) { if (!r.ok) throw new Error(body.error || 'Something went wrong'); return body; });
    }).then(function (body) {
      toast(view.label + ': ' + body.queued + (body.queued === 1 ? ' episode' : ' episodes') + ' added to Downloads. They download one at a time.');
      refresh().then(function () { openPanel(); });
    }, function (err) {
      if (/folder/.test(err.message)) { folderChosen = false; return queueSeason(view); }
      toast("Couldn't add the season. " + err.message);
    });
  }

  function addSeasonButton() {
    var bar = document.querySelector('[class*="seasons-bar"]');
    var tabs = !bar && seasonTabs();
    if (tabs) bar = tabs.parentElement;     // phone: the button goes beside the season tabs
    var old = document.querySelector('.imdbmod-dl-seasonbtn');
    if (!bar || !seriesId()) { if (old) old.remove(); return; }
    var button = bar.querySelector(':scope > .imdbmod-dl-seasonbtn');
    if (!button) {
      if (old) old.remove();
      var step = bar.querySelector('[class*="step-"]');
      button = document.createElement('div');
      button.className = (step ? step.className.split(' ')[0] + ' ' : '') + 'imdbmod-dl-seasonbtn';
      if (tabs) {
        // A round button the height of the tab strip, in its own colours (read from the live page).
        var look = getComputedStyle(tabs);
        button.classList.add('imdbmod-dl-seasonbtn-tabs');
        button.style.width = button.style.height = look.height;
        button.style.background = look.backgroundColor;
        button.style.borderRadius = look.borderRadius;
      }
      button.setAttribute('role', 'button');
      button.tabIndex = 0;
      button.innerHTML = ICON.download;
      button.addEventListener('click', onSeasonButton);
      button.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onSeasonButton(e); } });
      bar.appendChild(button);
    }
    var season = selectedSeason();
    var label = 'Download ' + (season === 0 ? 'all specials' : 'all of Season ' + (season == null ? '' : season));
    if (button.title !== label) { button.title = label; button.setAttribute('aria-label', label); }
  }

  // ---- Top bar button (every tab) ---------------------------------------------

  function addNavButtons() {
    document.querySelectorAll('[class*="horizontal-nav-bar"] [class*="buttons-container"]').forEach(function (box) {
      // Not in the profile menu's row of buttons (it opens inside the top bar too).
      if (box.querySelector('.imdbmod-dl-nav') || box.closest('[class*="nav-menu"]')) return;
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
      // Touch screens: act when the finger lifts. The panel redraws every second, and a redraw
      // during a tap makes iOS drop the tap's click; the touch still knows the button it began on.
      var touch = null;
      panel.addEventListener('touchstart', function (e) {
        var t = e.touches.length === 1 && e.touches[0];
        touch = t ? { x: t.clientX, y: t.clientY } : null;
      }, { passive: true });
      panel.addEventListener('touchend', function (e) {
        var t = e.changedTouches[0], start = touch;
        touch = null;
        if (!start || !t || Math.abs(t.clientX - start.x) > 10 || Math.abs(t.clientY - start.y) > 10) return;   // a scroll
        if (!e.target.closest || !e.target.closest('[data-action]')) return;
        e.preventDefault();          // no click afterwards: it would run the action twice
        onPanelClick(e);
      });
      // Arrow keys (a TV remote's) stay in the panel: Stremio's arrow navigation asks with this
      // event before it looks outside a container.
      panel.addEventListener('navnotarget', function (e) { e.preventDefault(); });
      // Up and Down are handled here: Stremio's arrow navigation skips rows the list has scrolled
      // out of view and scrolls a little per press instead, and the player would change the volume.
      panel.addEventListener('keydown', function (e) {
        var up = e.key === 'ArrowUp', down = e.key === 'ArrowDown';
        if ((!up && !down) || e.altKey || e.ctrlKey || e.metaKey || e.target.matches('input, textarea')) return;
        e.preventDefault();
        e.stopPropagation();
        var from = document.activeElement;
        if (!panel.contains(from)) return;
        // Positions as if the list were unrolled: rows scrolled out of view keep their place
        // between the header and the folder line below the list.
        var list = panel.querySelector('.imdbmod-dl-list');
        var lr = list && list.getBoundingClientRect(), extra = list ? list.scrollHeight - list.clientHeight : 0;
        function place(el) {
          var r = el.getBoundingClientRect(), shift = 0;
          if (list && list.contains(el)) shift = list.scrollTop;
          else if (list && r.top >= lr.bottom) shift = extra;
          return { top: r.top + shift, bottom: r.bottom + shift, left: r.left, right: r.right };
        }
        var f = place(from), best = null, bestScore = Infinity;
        panel.querySelectorAll('button').forEach(function (b) {
          if (b === from || !b.offsetParent) return;
          var r = place(b);
          var gap = up ? f.top - r.bottom : r.top - f.bottom;
          if (gap < -1) return;
          var score = gap * 4 + Math.abs((r.left + r.right) / 2 - (f.left + f.right) / 2);
          if (score < bestScore) { best = b; bestScore = score; }
        });
        if (best) best.focus();             // scrolls it into view
      });
      var sheet = asSheet();
      if (sheet) {
        // iPhone: Stremio's own bottom sheet (its classes), sliding up over a dimmed page.
        sheetRoot = document.createElement('div');
        sheetRoot.className = sheet.root;
        var backdrop = document.createElement('div');
        backdrop.className = sheet.backdrop;
        sheetRoot.appendChild(backdrop);
        panel.className += ' ' + sheet.container + ' imdbmod-dl-sheet';
        panel.style.transform = 'translateY(100%)';
        sheetRoot.appendChild(panel);
        document.body.appendChild(sheetRoot);
        var root = sheetRoot, el = panel;
        requestAnimationFrame(function () { requestAnimationFrame(function () { root.classList.add(sheet.open); el.style.transform = ''; }); });
        dragToClose(panel);
      } else {
        document.body.appendChild(panel);
      }
      document.addEventListener('mousedown', onOutside, true);
    }
    panel.classList.toggle('imdbmod-dl-onplayer', isPlayer() && !sheetRoot);
    renderPanel();
    // Like a dialog: focus goes into the panel (no ring after a click: :focus-visible).
    if (!panel.contains(document.activeElement)) { var first = firstPanelButton(); if (first) first.focus({ preventScroll: true }); }
    refresh().then(function () {
      // The fresh list can put other rows on top: start at the top if focus hasn't moved yet.
      if (first && panel && document.activeElement && document.activeElement.getAttribute('data-action') === first.getAttribute('data-action') &&
          document.activeElement.getAttribute('data-id') === first.getAttribute('data-id')) {
        var top = firstPanelButton();
        if (top) top.focus({ preventScroll: true });
        var list = panel.querySelector('.imdbmod-dl-list');
        if (list) list.scrollTop = 0;
      }
    });
  }
  function firstPanelButton() {
    return panel && (panel.querySelector('.imdbmod-dl-list button') || panel.querySelector('.imdbmod-dl-foot button') || panel.querySelector('button'));
  }
  function closePanel() {
    if (!panel) return;
    var hadFocus = panel.contains(document.activeElement);
    if (sheetRoot) {
      // Slides back down, then goes.
      var root = sheetRoot, el = panel;
      sheetRoot = null;
      root.classList.remove(asSheet().open);
      el.style.transition = '';
      el.style.transform = 'translateY(100%)';
      setTimeout(function () { root.remove(); }, 250);
    } else {
      panel.remove();
    }
    if (hadFocus) {
      var nav = [].filter.call(document.querySelectorAll('.imdbmod-dl-nav, .imdbmod-dl-player'), function (b) { return b.offsetParent; })[0];
      if (nav) nav.focus({ preventScroll: true });
    }
    panel = null;
    focusId = null;
    document.removeEventListener('mousedown', onOutside, true);
  }
  // ---- iPhone: the panel as a bottom sheet -------------------------------------------

  var sheetRoot = null, sheetClasses;
  function asSheet() {
    if (!document.documentElement.classList.contains('imdbmod-phone-app') || !window.matchMedia('(max-width: 640px)').matches) return null;
    if (sheetClasses !== undefined) return sheetClasses;
    var all = [];
    function walk(rules) {
      for (var i = 0; i < rules.length; i++) {
        if (rules[i].selectorText) all.push(rules[i].selectorText);
        else if (rules[i].cssRules) walk(rules[i].cssRules);
      }
    }
    for (var s = 0; s < document.styleSheets.length; s++) {
      try { walk(document.styleSheets[s].cssRules); } catch (e) { /* another site's sheet */ }
    }
    all = all.join('\n');
    var open = /\.(bottom-sheet-[\w-]{5})\.(open-[\w-]{5})(?![\w-])/.exec(all);
    var parts = /\.bottom-sheet-[\w-]{5} \.(container-[\w-]{5}) \.(handle-[\w-]{5})(?![\w-])/.exec(all);
    var backdrop = /\.bottom-sheet-[\w-]{5} \.(backdrop-[\w-]{5})(?![\w-])/.exec(all);
    sheetClasses = open && parts && backdrop ?
      { root: open[1], open: open[2], container: parts[1], handle: parts[2], backdrop: backdrop[1] } : null;
    return sheetClasses;
  }
  // Pull the sheet down by its handle or heading to close it, like an iPhone sheet.
  function dragToClose(el) {
    var startY = null, dy = 0;
    el.addEventListener('touchstart', function (e) {
      var t = e.target;
      if (e.touches.length !== 1 || t.closest('button') || !t.closest('.imdbmod-dl-head, .' + sheetClasses.handle)) return;
      startY = e.touches[0].clientY;
      dy = 0;
      el.style.transition = 'none';
    }, { passive: true });
    el.addEventListener('touchmove', function (e) {
      if (startY == null) return;
      dy = Math.max(0, e.touches[0].clientY - startY);
      el.style.transform = dy ? 'translateY(' + dy + 'px)' : '';
    }, { passive: true });
    el.addEventListener('touchend', function () {
      if (startY == null) return;
      startY = null;
      el.style.transition = '';
      if (dy > el.offsetHeight / 4 || dy > 120) closePanel();
      else el.style.transform = '';
    });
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
    if (d.status === 'finished' && d.missing) return 'File not found: it was moved or deleted';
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
    if (d.missing) return iconButton('forget', d.id, ICON.close, 'Remove from list');
    return iconButton('open', d.id, ICON.play, 'Play', 'imdbmod-dl-accent') + (canShowFolder() ? iconButton('reveal', d.id, ICON.folder, 'Show in Finder') : '') +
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
    return '<li class="imdbmod-dl-row imdbmod-dl-' + esc(d.status) + (d.missing ? ' imdbmod-dl-missing' : '') + (d.id === focusId ? ' imdbmod-dl-focus' : '') + '" data-row="' + esc(d.id) + '">' +
      (m.poster ? '<img class="imdbmod-dl-poster" src="' + esc(m.poster) + '" alt="">' : '<div class="imdbmod-dl-poster">' + ICON.download + '</div>') +
      '<div class="imdbmod-dl-info">' +
      '<div class="imdbmod-dl-title" title="' + esc(d.fileName || title) + '">' + esc(title) + '</div>' +
      '<div class="imdbmod-dl-status">' + esc(statusLine(d)) + '</div>' +
      (d.status === 'finished' ? '' : '<div class="imdbmod-dl-bar"><span style="width:' + progress + '%"></span></div>') +
      confirmHtml(d) +
      '</div><div class="imdbmod-dl-actions">' + actions(d) + '</div></li>';
  }

  // A season being downloaded: one row for the season, then a row per episode still waiting.
  function queueHtml(g) {
    var waiting = g.queued.length;
    var asking = confirming && confirming.id === 'q:' + g.id;
    var status = (g.paused ? 'Paused · ' : '') + g.done + ' of ' + g.total + ' done · ' + waiting + ' waiting';
    var buttons = asking ? '' : (g.paused ? iconButton('qresume', '', ICON.resume, 'Continue the season') : iconButton('qpause', '', ICON.pause, 'Pause the season after this episode')) +
      iconButton('qcancel', '', ICON.close, 'Cancel the episodes still waiting');
    var html = '<li class="imdbmod-dl-row imdbmod-dl-seasonrow' + (g.paused ? ' imdbmod-dl-paused' : '') + '" data-group="' + esc(g.id) + '">' +
      (g.poster ? '<img class="imdbmod-dl-poster" src="' + esc(g.poster) + '" alt="">' : '<div class="imdbmod-dl-poster">' + ICON.download + '</div>') +
      '<div class="imdbmod-dl-info"><div class="imdbmod-dl-title" title="' + esc(g.name) + '">' + esc(g.name) + '</div>' +
      '<div class="imdbmod-dl-status">' + esc(status) + '</div>' +
      '<div class="imdbmod-dl-bar"><span style="width:' + Math.round(100 * g.done / Math.max(1, g.total)) + '%"></span></div>' +
      (asking ? '<div class="imdbmod-dl-confirm"><span>Cancel the ' + (waiting === 1 ? 'episode' : waiting + ' episodes') + ' still waiting? The one downloading now keeps going.</span>' +
        '<button type="button" class="imdbmod-dl-link imdbmod-dl-danger" data-action="qcancel-yes" data-group="' + esc(g.id) + '">Yes, cancel</button>' +
        '<button type="button" class="imdbmod-dl-link" data-action="keep">No</button></div>' : '') +
      '</div><div class="imdbmod-dl-actions" data-group="' + esc(g.id) + '">' + buttons + '</div></li>';
    return html + g.queued.map(function (e) {
      return '<li class="imdbmod-dl-row imdbmod-dl-queued"><div class="imdbmod-dl-info"><div class="imdbmod-dl-title">' + esc(e.title) + '</div>' +
        '<div class="imdbmod-dl-status">' + (g.paused ? 'Paused' : 'Queued') + '</div></div><div class="imdbmod-dl-actions" data-group="' + esc(g.id) + '">' +
        '<button type="button" class="imdbmod-dl-ib" data-action="qremove" data-index="' + e.i + '" title="Don\'t download this episode" aria-label="Don\'t download this episode">' + ICON.close + '</button></div></li>';
    }).join('');
  }

  function renderPanel() {
    if (!panel) return;
    var visible = items.filter(function (d) { return !(meta[d.id] && meta[d.id].hidden); }).reverse();
    var html = (sheetRoot ? '<div class="' + sheetClasses.handle + '"></div>' : '') +
      '<div class="imdbmod-dl-head"><div class="imdbmod-dl-heading">Downloads</div>' +
      (folderChosen && canShowFolder() ? iconButton('folder', '', ICON.folder, 'Open downloads folder') : '') + iconButton('close', '', ICON.close, 'Close') + '</div>';
    if (loadError) {
      html += '<div class="imdbmod-dl-empty">' + ICON.download + '<p>Downloads aren\'t available right now.</p>' +
        '<p class="imdbmod-dl-sub">Quit Stremio and open it again to turn them on.<br>(' + esc(loadError) + ')</p></div>';
    } else if (!visible.length && !queue.length) {
      html += '<div class="imdbmod-dl-empty">' + ICON.download + '<p>No downloads yet</p>' +
        '<p class="imdbmod-dl-sub">Play a movie or episode and click the download button in the player.</p></div>';
    } else {
      html += '<ul class="imdbmod-dl-list">' + queue.map(queueHtml).join('') + visible.map(rowHtml).join('') + '</ul>';
    }
    var pending = unfinished().length;
    if (folderNote && pending && !loadError) {
      html += '<div class="imdbmod-dl-foot imdbmod-dl-warn"><span>Only new downloads will go to the new folder. ' +
        (pending === 1 ? 'The download in progress stays' : 'The ' + pending + ' downloads in progress stay') +
        ' in the current folder and finish there.</span>' +
        '<span class="imdbmod-dl-confirm-buttons"><button type="button" class="imdbmod-dl-link" data-action="change-folder-go">Choose folder</button>' +
        '<button type="button" class="imdbmod-dl-link imdbmod-dl-muted" data-action="change-folder-cancel">Cancel</button></span></div>';
    } else if (!loadError && !folderChosen) {
      html += '<div class="imdbmod-dl-foot"><span class="imdbmod-dl-path">' + ICON.folder + 'No download folder chosen yet</span>' +
        '<button type="button" class="imdbmod-dl-link" data-action="change-folder-go">Choose</button></div>';
    } else if (downloadsDir && !loadError) {
      html += '<div class="imdbmod-dl-foot"><span class="imdbmod-dl-path" title="' + esc(downloadsDir) + '">' + ICON.folder +
        esc(downloadsDirLabel || downloadsDir.replace(/^\/Users\/[^/]+/, '~')) + '</span>' +
        (supportsHere('chooseFolder') ? '<button type="button" class="imdbmod-dl-link" data-action="change-folder">Change</button>' : '') + '</div>' +
        (supportsHere('backgroundDownloads') ? '<div class="imdbmod-dl-note">Downloads keep going after you close Stremio.</div>' : '');
    }
    var scroll = panel.querySelector('.imdbmod-dl-list');
    var top = scroll ? scroll.scrollTop : 0;
    // The panel redraws every second while downloading: keep a keyboard's or TV remote's focus
    // on the same button (or its row, or the panel) instead of losing it each time.
    var had = panel.contains(document.activeElement) ? document.activeElement : null;
    // The same button again: same action, for the same download, season or episode.
    var hadKey = had && ['data-action', 'data-id', 'data-group', 'data-index'].map(function (n) {
      return had.hasAttribute(n) ? '[' + n + '="' + had.getAttribute(n).replace(/"/g, '\\"') + '"]' : ':not([' + n + '])';
    }).join('');
    var hadRow = had && had.closest('[data-row]') && had.closest('[data-row]').getAttribute('data-row');
    panel.innerHTML = html;
    var list = panel.querySelector('.imdbmod-dl-list');
    if (list) list.scrollTop = top;
    if (had) {
      var again = panel.querySelector('button' + hadKey) ||
        // A question just opened (on a download or a season): start on its safe answer ("No", "Keep").
        panel.querySelector('[data-action="keep"]') ||
        (hadRow && panel.querySelector('[data-row="' + hadRow + '"] button')) ||
        firstPanelButton();
      if (again) again.focus({ preventScroll: true });
    }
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
    var holder = el.closest('[data-group]');
    var group = holder && holder.getAttribute('data-group');
    if (action === 'qcancel') { confirming = { id: 'q:' + group, action: action }; return renderPanel(); }
    if (/^q/.test(action) && group) {
      confirming = null;
      var qop = { qpause: 'queue-pause', qresume: 'queue-resume', 'qcancel-yes': 'queue-cancel', qremove: 'queue-remove' }[action];
      var params = { group: group };
      if (action === 'qremove') params.index = el.getAttribute('data-index');
      return api(qop, params).then(refresh, function (err) { toast(err.message); });
    }
    if (action === 'hide') { meta[id] = Object.assign(meta[id] || {}, { hidden: true }); saveMeta(); return renderPanel(); }
    // Stremio's window doesn't show browser confirm() dialogs, so confirm inside the panel.
    if (action === 'delete' || action === 'cancel') { confirming = { id: id, action: action }; return renderPanel(); }
    if (action === 'keep') { confirming = null; return renderPanel(); }
    if (action === 'confirm') { action = confirming && confirming.id === id ? confirming.action : ''; confirming = null; }
    if (action === 'change-folder-cancel') { folderNote = false; return renderPanel(); }
    if (action === 'change-folder' && unfinished().length) { folderNote = true; return renderPanel(); }
    if (action === 'change-folder' || action === 'change-folder-go') {
      folderNote = false;
      renderPanel();
      return chooseFolder();
    }
    // Play: in Stremio's own player (features.js), not in another app.
    if (action === 'open' && window.imdbmodPlayDownload) {
      return window.imdbmodPlayDownload(id).then(closePanel, function (err) { toast(err.message); });
    }
    var op = { pause: 'pause', resume: 'resume', cancel: 'remove', delete: 'remove', forget: 'remove', reveal: 'reveal', open: 'open', folder: 'folder' }[action];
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
    updateSourceButtons();
    renderPanel();
  }

  // ---- Toast -------------------------------------------------------------------

  window.imdbmodToast = toast;   // shared with features.js
  window.imdbmodOpenDownloads = function () { openPanel(); };   // the iPhone's Profile page (features.js)
  // action (optional): { label, run }. A message with a button stays until it's used or closed
  // with "Not now", and the button takes the focus so a TV remote can reach it.
  function toast(message, action) {
    var old = document.querySelector('.imdbmod-toast');
    if (old) old.remove();
    var el = document.createElement('div');
    el.className = 'imdbmod-toast' + (action ? ' imdbmod-toast-has-action' : '');
    el.setAttribute('role', action ? 'alert' : 'status');
    var text = document.createElement('span');
    text.textContent = message;
    el.appendChild(text);
    function hide() {
      el.classList.add('imdbmod-toast-out');
      setTimeout(function () { el.remove(); }, 400);
    }
    if (!action) {
      document.body.appendChild(el);
      setTimeout(hide, 3500);
      return;
    }
    var buttons = document.createElement('div');
    buttons.className = 'imdbmod-toast-buttons';
    buttons.innerHTML = '<button type="button" class="imdbmod-action imdbmod-action-secondary" data-toast="close">Not now</button>' +
      '<button type="button" class="imdbmod-action" data-toast="run"></button>';
    var run = buttons.querySelector('[data-toast="run"]');
    run.textContent = action.label;
    buttons.addEventListener('click', function (e) {
      var b = e.target.closest('[data-toast]');
      if (!b) return;
      hide();
      if (b.getAttribute('data-toast') === 'run') action.run();
    });
    el.appendChild(buttons);
    document.body.appendChild(el);
    run.focus();
  }

  // ---- Styles (Stremio's own theme variables, so it matches the app) ----------

  var style = document.createElement('style');
  style.textContent = [
    // Top bar button
    '.imdbmod-dl-nav { position: relative; display: flex; align-items: center; justify-content: center; cursor: pointer; color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-dl-nav > svg { width: var(--imdbmod-icon, 1.5rem); height: var(--imdbmod-icon, 1.5rem); overflow: hidden; }',
    '.imdbmod-dl-count { position: absolute; top: .55rem; right: .45rem; min-width: 1.05rem; height: 1.05rem; padding: 0 .25rem; display: none;',
    '  border-radius: 1rem; background: var(--accent-color, var(--primary-accent-color)); color: #fff; font-size: .65rem; font-weight: 700; line-height: 1.05rem; text-align: center; }',
    '.imdbmod-dl-active .imdbmod-dl-count { display: block; animation: imdbmod-pulse 1.6s ease-in-out infinite; }',
    '.imdbmod-dl-active .imdbmod-arrow, .imdbmod-dl-ringbtn[data-status="running"] .imdbmod-arrow { animation: imdbmod-drop 1.4s ease-in-out infinite; }',
    '.imdbmod-arrow { transform-box: fill-box; }',
    '@keyframes imdbmod-drop { 0% { transform: translateY(-35%); opacity: 0; } 30% { opacity: 1; } 70% { transform: translateY(0); opacity: 1; } 100% { transform: translateY(15%); opacity: 0; } }',
    '@keyframes imdbmod-pulse { 0%, 100% { box-shadow: 0 0 0 0 color-mix(in srgb, var(--accent-color, var(--primary-accent-color)) 60%, transparent); } 50% { box-shadow: 0 0 0 .3rem transparent; } }',
    // Player button
    '.imdbmod-dl-ringbtn { display: flex; align-items: center; justify-content: center; cursor: pointer; }',
    // Source rows: our button sits next to Stremio's play button, same size and look.
    // The row is also an arrow-key container (like Stremio's dropdowns), so a TV remote's Right reaches the button.
    '[class*="stream-"]:has(> .imdbmod-dl-source) { grid-template-columns: minmax(0, 1fr) auto auto !important; --spatial-navigation-contain: contain; }',
    '.imdbmod-dl-source .imdbmod-dl-glyph { width: 100%; height: 100%; }',
    '.imdbmod-dl-source .imdbmod-dl-state { color: inherit; }',
    '.imdbmod-dl-source[data-status="idle"] .imdbmod-dl-state svg { width: var(--imdbmod-icon, 1rem); height: var(--imdbmod-icon, 1rem); }',
    '.imdbmod-dl-source:hover { filter: brightness(1.25); }',
    '[data-imdbmod-hidden] { display: none !important; }',
    '.imdbmod-sr-desc { margin-top: .35rem; font-size: .9rem; line-height: 1.45; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); overflow-wrap: anywhere; }',
    '.imdbmod-sr-chips { display: flex; flex-wrap: wrap; align-items: center; gap: .3rem 1rem; margin-top: .3rem; }',
    '.imdbmod-sr-chip { display: inline-flex; align-items: center; gap: .35rem; white-space: nowrap; color: var(--foreground-color-primary, var(--primary-foreground-color)); opacity: .85; }',
    // Sort dropdown: same look as Stremio's addon picker in this list.
    '.imdbmod-srcsort { position: relative; z-index: 20; overflow: visible !important; margin-top: .5rem; border-radius: 2.5rem; background-color: var(--surface-background-color, var(--overlay-color)); color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-srcsort-button { display: flex; align-items: center; justify-content: space-between; gap: .5rem; height: 3rem; padding: 0 1.125rem; border-radius: 2.5rem;',
    '  font-size: .875rem; font-weight: 600; cursor: pointer; outline: none; transition: background-color .15s cubic-bezier(.2,.7,.2,1); }',
    '.imdbmod-srcsort-button:hover, .imdbmod-srcsort-button:focus-visible { background-color: color-mix(in srgb, var(--foreground-color-primary, var(--primary-foreground-color)) 10%, transparent); }',
    '.imdbmod-srcsort-text { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-srcsort-button svg { width: 1rem; height: 1rem; flex: none; transition: transform .15s; }',
    '.imdbmod-srcsort.imdbmod-open .imdbmod-srcsort-button svg { transform: rotate(180deg); }',
    '.imdbmod-srcsort-list { display: none; position: absolute; left: 0; top: 100%; width: 100%; z-index: 10; overflow: auto; max-height: 21rem;',
    '  background: var(--modal-background-color); border-radius: var(--border-radius); box-shadow: var(--outer-glow); }',
    '.imdbmod-srcsort.imdbmod-open .imdbmod-srcsort-list { display: block; }',
    '.imdbmod-srcsort-option { display: flex; align-items: center; height: 3rem; padding: 1rem; font-size: var(--font-size-normal, 1rem); cursor: pointer; outline: none; }',
    '.imdbmod-srcsort-option span { flex: 1; }',
    // Folder browser (platforms without a system folder picker): rows like Stremio's dropdown options,
    // the name box like the sources search box.
    '.imdbmod-folder-dialog .imdbmod-modal-box { width: 40rem; }',
    '.imdbmod-folder-list { display: flex; flex-direction: column; max-height: 21rem; overflow-y: auto; border-radius: var(--border-radius); }',
    '.imdbmod-folder-row { display: flex; align-items: center; gap: 1rem; flex: none; height: 3rem; padding: 1rem; border: 0; border-radius: var(--border-radius);',
    '  background: none; color: inherit; font: inherit; font-size: var(--font-size-normal, 1rem); text-align: left; cursor: pointer; outline: none; }',
    '.imdbmod-folder-row:hover, .imdbmod-folder-row:focus-visible { background-color: var(--surface-background-color, var(--overlay-color)); }',
    '.imdbmod-folder-row svg, .imdbmod-folder-where svg { flex: none; width: 1.25rem; height: 1.25rem; }',
    '.imdbmod-folder-name { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-folder-note { flex: none; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); }',
    '.imdbmod-folder-where { display: flex; align-items: center; gap: 1rem; margin: 0 0 .5rem; padding: 0 1rem; font-weight: 500; }',
    '.imdbmod-folder-where span:nth-child(2) { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-folder-new { display: flex; gap: 1rem; margin: 0 0 .5rem; }',
    '.imdbmod-folder-input { flex: 1; min-width: 0; height: 3.5rem; padding: 0 1.125rem; border: 0; border-radius: 2.5rem; outline: none; font: inherit;',
    '  background-color: var(--surface-background-color, var(--overlay-color)); color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-folder-input:focus { box-shadow: inset 0 0 0 2px var(--accent-color, var(--primary-accent-color)); }',
    '.imdbmod-folder-new .imdbmod-action { flex: none; }',
    '.imdbmod-folder-dialog .imdbmod-action svg { flex: none; width: 1.3rem; height: 1.3rem; margin-right: .5rem; }',
    '.imdbmod-folder-dialog .imdbmod-action[disabled] { opacity: .4; cursor: default; }',
    '[data-imdbmod-filtered] { display: none !important; }',
    '.imdbmod-srcfilter { position: relative; z-index: 19; display: flex; flex-direction: column; gap: .5rem; margin-top: .6rem; overflow: visible !important; }',
    '.imdbmod-srcfilter-search { display: flex; align-items: center; gap: .6rem; height: 3rem; padding: 0 .375rem 0 1.125rem; border-radius: 2.5rem; cursor: text;',
    '  background-color: var(--surface-background-color, var(--overlay-color)); color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); }',
    '.imdbmod-srcfilter-search:focus-within { box-shadow: inset 0 0 0 2px var(--accent-color, var(--primary-accent-color)); }',
    '.imdbmod-srcfilter-search > svg { width: 1.1rem; height: 1.1rem; flex: none; opacity: .7; }',
    '.imdbmod-srcfilter-search input { flex: 1; min-width: 0; border: 0; outline: none; background: transparent; color: var(--foreground-color-primary, var(--primary-foreground-color)); font: inherit; font-size: .875rem; }',
    '.imdbmod-srcfilter-search input::placeholder { color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); opacity: .7; }',
    '.imdbmod-srcfilter-toggle { flex: none; display: flex; align-items: center; gap: .4rem; height: 2.25rem; padding: 0 .8rem; border: 0; border-radius: 2rem; cursor: pointer;',
    '  background: transparent; color: var(--foreground-color-primary, var(--primary-foreground-color)); font: inherit; font-size: .8rem; font-weight: 600; }',
    '.imdbmod-srcfilter-toggle svg { width: 1rem; height: 1rem; }',
    '.imdbmod-srcfilter-toggle:hover, .imdbmod-srcfilter-toggle:focus-visible, .imdbmod-open .imdbmod-srcfilter-toggle { background-color: color-mix(in srgb, var(--foreground-color-primary, var(--primary-foreground-color)) 10%, transparent); outline: none; }',
    '.imdbmod-srcfilter-count:empty { display: none; }',
    '.imdbmod-srcfilter-count { min-width: 1.15rem; height: 1.15rem; padding: 0 .3rem; border-radius: 1rem; background: var(--accent-color, var(--primary-accent-color)); color: #fff; font-size: .7rem; line-height: 1.15rem; text-align: center; }',
    '.imdbmod-srcfilter-list { display: none; position: absolute; left: 0; right: 0; top: 3.25rem; z-index: 10; max-height: 21rem; overflow: auto; padding: .5rem 1rem 1rem;',
    '  border-radius: var(--border-radius); background-color: var(--modal-background-color); box-shadow: var(--outer-glow); }',
    '.imdbmod-srcfilter.imdbmod-open .imdbmod-srcfilter-list { display: block; }',
    '.imdbmod-srcfilter-group p { margin: .6rem 0 .45rem; font-size: .75rem; font-weight: 600; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); }',
    '.imdbmod-srcfilter-none { margin: .5rem 0 0; font-size: .85rem; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); }',
    '.imdbmod-srcfilter-chips { display: flex; flex-wrap: wrap; gap: .4rem; }',
    '.imdbmod-srcfilter-chip { height: 2rem; padding: 0 .85rem; border: 0; border-radius: 2rem; cursor: pointer; font: inherit; font-size: .8rem; font-weight: 600;',
    '  background-color: var(--surface-background-color, var(--overlay-color)); color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-srcfilter-chip:hover, .imdbmod-srcfilter-chip:focus-visible { background-color: color-mix(in srgb, var(--foreground-color-primary, var(--primary-foreground-color)) 12%, transparent); outline: none; }',
    '.imdbmod-srcfilter-chip[aria-pressed="true"] { background-color: var(--accent-color, var(--primary-accent-color)); color: #fff; }',
    '.imdbmod-srcfilter-lang { padding: 0 .6rem; font-size: 1rem; }',
    '.imdbmod-srcfilter-active { display: flex; align-items: center; gap: .5rem; font-size: .8rem; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); }',
    '.imdbmod-srcfilter-active:empty { display: none; }',
    '.imdbmod-srcfilter-tags { flex: 1; min-width: 0; display: flex; gap: .3rem; overflow-x: auto; scrollbar-width: none; }',
    '.imdbmod-srcfilter-tags::-webkit-scrollbar { display: none; }',
    '.imdbmod-srcfilter-tag { flex: none; display: flex; align-items: center; gap: .3rem; height: 1.6rem; padding: 0 .55rem; border: 0; border-radius: 2rem; cursor: pointer;',
    '  background: color-mix(in srgb, var(--accent-color, var(--primary-accent-color)) 30%, transparent); color: var(--foreground-color-primary, var(--primary-foreground-color)); font: inherit; font-size: .75rem; font-weight: 600; }',
    '.imdbmod-srcfilter-tag span { opacity: .7; }',
    '.imdbmod-srcfilter-tag:hover, .imdbmod-srcfilter-tag:focus-visible { background: var(--accent-color, var(--primary-accent-color)); outline: none; }',
    '.imdbmod-srcfilter-shown { flex: none; white-space: nowrap; }',
    '.imdbmod-srcfilter-clear { flex: none; border: 0; padding: .2rem .1rem; background: none; cursor: pointer; font: inherit; font-weight: 600; color: var(--accent-color, var(--primary-accent-color)); }',
    // Same as Stremio's Checkbox: overlay box, purple when ticked.
    '.imdbmod-srcsort-check { flex: none; display: flex; align-items: center; justify-content: center; width: 1.5rem; height: 1.5rem; padding: .1rem; margin-right: 1rem;',
    '  border-radius: .3rem; background-color: var(--surface-background-color, var(--overlay-color)); font-size: .8rem; font-weight: 700; color: var(--foreground-color-primary, var(--primary-foreground-color)); transition: background-color .2s ease-in-out; }',
    '.imdbmod-srcsort-check svg { width: 100%; height: 100%; }',
    '.imdbmod-srcsort-option[aria-selected="true"] .imdbmod-srcsort-check { background-color: var(--accent-color, var(--primary-accent-color)); }',
    '.imdbmod-srcsort-option:hover, .imdbmod-srcsort-option:focus-visible { background-color: var(--surface-background-color, var(--overlay-color)); }',
    '.imdbmod-sr-flags { display: flex; flex-wrap: wrap; align-items: center; gap: .2rem .6em; margin-top: .3rem; }',
    '.imdbmod-sr-chip svg { width: 1em; height: 1em; flex: none; opacity: .65; }',
    // The glyph box is exactly the size of Stremio's other player icons; while downloading,
    // the ring fills that box and a smaller arrow / pause / tick sits inside it.
    '.imdbmod-dl-glyph { position: relative; display: flex; align-items: center; justify-content: center; width: var(--imdbmod-icon, 2rem); height: var(--imdbmod-icon, 2rem); }',
    '.imdbmod-dl-state { display: flex; align-items: center; justify-content: center; width: 100%; height: 100%; color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-dl-state svg { width: 100%; height: 100%; overflow: visible; }',
    '.imdbmod-dl-ringbtn:not([data-status="idle"]):not([data-status="unavailable"]) .imdbmod-dl-state svg { width: 46%; height: 46%; }',
    '.imdbmod-dl-ringbtn[data-status="running"] .imdbmod-dl-state svg path { stroke-width: 44; }',
    '.imdbmod-dl-player[data-status="unavailable"] { opacity: .35; cursor: default; }',
    '.imdbmod-ring { position: absolute; inset: 0; width: 100%; height: 100%; transform: rotate(-90deg); display: none; }',
    '.imdbmod-dl-ringbtn:not([data-status="idle"]):not([data-status="unavailable"]) .imdbmod-ring { display: block; }',
    '.imdbmod-ring circle { fill: none; stroke-width: 2.1; }',
    '.imdbmod-ring-track { stroke: rgba(255,255,255,.2); }',
    '.imdbmod-ring-fill { stroke: var(--accent-color, var(--primary-accent-color)); stroke-linecap: round; transition: stroke-dashoffset .6s ease; }',
    '.imdbmod-dl-ringbtn[data-status="finished"] .imdbmod-ring-fill { stroke: var(--action-background-color, var(--secondary-accent-color)); }',
    '.imdbmod-dl-ringbtn[data-status="paused"] .imdbmod-ring-fill { stroke: rgba(255,255,255,.55); }',
    // Panel (dropdown under the top bar, like Stremio's own menus)
    // An arrow-key container (like Stremio's dropdowns): a TV remote's arrows stay in the panel.
    '.imdbmod-dl-panel { --spatial-navigation-contain: contain; position: fixed; top: calc(var(--horizontal-nav-bar-size, 5.5rem) - .5rem); right: 1.5rem; z-index: 99999;',
    '  width: min(27rem, calc(100vw - 3rem)); max-height: calc(100vh - var(--horizontal-nav-bar-size, 5.5rem) - 1.5rem); display: flex; flex-direction: column;',
    '  border-radius: var(--border-radius); background: var(--modal-background-color); color: var(--foreground-color-primary, var(--primary-foreground-color));',
    '  box-shadow: var(--outer-glow); overflow: hidden; animation: imdbmod-in .16s ease-out; }',
    // iPhone: Stremio's bottom sheet (its classes do the rest), its values where ours differ.
    '.imdbmod-dl-panel.imdbmod-dl-sheet { position: absolute; top: auto; right: auto; bottom: 0; width: 100%; max-height: calc(100% - var(--horizontal-nav-bar-size));',
    '  border-radius: 2rem 2rem 0 0; gap: 0; animation: none; z-index: 1; padding-bottom: calc(1rem + var(--safe-area-inset-bottom)); }',
    '.imdbmod-dl-sheet .imdbmod-dl-head { padding-top: 1.75rem; touch-action: none; }',
    '.imdbmod-dl-sheet .imdbmod-dl-heading { font-size: 1.25rem; font-weight: 600; }',
    // iPhone: Downloads is at the top in place of the profile button (features.js moves that to the tab bar).
    // iPhone: Downloads takes the profile button's place at the top, its icon as big as the others there.
    '@media (max-width: 640px) { .imdbmod-phone-app [class*="horizontal-nav-bar"] .imdbmod-dl-nav { display: flex !important; margin-right: 1rem; }',
    '  .imdbmod-phone-app [class*="horizontal-nav-bar"] .imdbmod-dl-nav > svg { width: 2.2rem; height: 2.2rem; } }',
    '.imdbmod-dl-panel.imdbmod-dl-onplayer { top: 5rem; bottom: auto; max-height: calc(100vh - 13rem); }',
    '@keyframes imdbmod-in { from { opacity: 0; transform: translateY(-.4rem); } to { opacity: 1; transform: none; } }',
    '.imdbmod-dl-head { display: flex; align-items: center; gap: .25rem; min-height: 4rem; padding: .5rem .75rem 0 1.5rem; }',
    '.imdbmod-dl-heading { flex: 1; font-size: 1.2rem; font-weight: 500; }',
    '.imdbmod-dl-ib { display: flex; align-items: center; justify-content: center; flex: none; width: 2.25rem; height: 2.25rem; padding: 0;',
    '  border: 0; border-radius: 50%; background: transparent; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); cursor: pointer; }',
    '.imdbmod-dl-ib svg { width: 1.2rem; height: 1.2rem; }',
    '.imdbmod-dl-ib:hover, .imdbmod-dl-ib:focus-visible { background: var(--surface-background-color, var(--overlay-color)); color: var(--foreground-color-primary, var(--primary-foreground-color)); outline: none; }',
    '.imdbmod-dl-ib.imdbmod-dl-accent { background: var(--accent-color, var(--primary-accent-color)); color: #fff; }',
    '.imdbmod-dl-ib.imdbmod-dl-accent:hover { filter: brightness(1.15); }',
    '.imdbmod-dl-list { list-style: none; margin: 0; padding: .25rem .5rem; overflow-y: auto; flex: 1; }',
    '.imdbmod-dl-row { display: flex; align-items: center; gap: .85rem; padding: .6rem .75rem; border-radius: calc(var(--border-radius) - .15rem); transition: background .2s; }',
    '.imdbmod-dl-row:hover { background: var(--surface-background-color, var(--overlay-color)); }',
    '.imdbmod-dl-row.imdbmod-dl-focus { background: color-mix(in srgb, var(--accent-color, var(--primary-accent-color)) 16%, transparent); }',
    '.imdbmod-dl-poster { width: 2.8rem; height: 4.1rem; flex: none; border-radius: .45rem; object-fit: cover; background: var(--surface-background-color, var(--overlay-color));',
    '  display: flex; align-items: center; justify-content: center; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); }',
    '.imdbmod-dl-poster svg { width: 1.3rem; height: 1.3rem; opacity: .6; }',
    '.imdbmod-dl-info { flex: 1; min-width: 0; }',
    '.imdbmod-dl-title { font-size: .95rem; font-weight: 500; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-dl-status { margin-top: .2rem; font-size: .78rem; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); opacity: .85; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-dl-error .imdbmod-dl-status { color: var(--danger-color, var(--danger-accent-color)); opacity: 1; }',
    '.imdbmod-dl-bar { height: .22rem; margin-top: .5rem; border-radius: 1rem; background: rgba(255,255,255,.1); overflow: hidden; }',
    '.imdbmod-dl-bar span { display: block; height: 100%; border-radius: 1rem; background: var(--accent-color, var(--primary-accent-color)); transition: width .6s ease; }',
    '.imdbmod-dl-paused .imdbmod-dl-bar span { background: rgba(255,255,255,.4); }',
    '.imdbmod-dl-error .imdbmod-dl-bar span { background: var(--danger-color, var(--danger-accent-color)); }',
    '.imdbmod-dl-actions { display: flex; gap: .15rem; flex: none; }',
    // Finished downloads, like Chrome: Play / Show in Finder / Delete appear when you point at the row.
    '.imdbmod-dl-finished .imdbmod-dl-actions { opacity: 0; transition: opacity .15s; }',
    '.imdbmod-dl-finished:hover .imdbmod-dl-actions, .imdbmod-dl-finished:focus-within .imdbmod-dl-actions, .imdbmod-dl-finished.imdbmod-dl-focus .imdbmod-dl-actions { opacity: 1; }',
    '@media (hover: none) { .imdbmod-dl-finished .imdbmod-dl-actions { opacity: 1; } }',
    '.imdbmod-dl-missing .imdbmod-dl-poster, .imdbmod-dl-missing .imdbmod-dl-title { opacity: .4; }',
    '.imdbmod-dl-missing .imdbmod-dl-actions { opacity: 1; }',
    '.imdbmod-dl-empty { padding: 2rem 1.5rem 2.25rem; text-align: center; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); }',
    '.imdbmod-dl-empty > svg { width: 2.5rem; height: 2.5rem; opacity: .5; }',
    '.imdbmod-dl-empty p { margin: .6rem 0 0; color: var(--foreground-color-primary, var(--primary-foreground-color)); font-weight: 500; }',
    '.imdbmod-dl-empty p.imdbmod-dl-sub { margin-top: .35rem; font-size: .85rem; font-weight: 400; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); line-height: 1.45; }',
    '.imdbmod-dl-foot { display: flex; align-items: center; gap: .75rem; margin-top: .25rem; padding: .8rem 1.25rem .2rem; border-top: 1px solid rgba(255,255,255,.06); font-size: .8rem; }',
    '.imdbmod-dl-path { flex: 1; min-width: 0; display: flex; align-items: center; gap: .45rem; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }',
    '.imdbmod-dl-path svg { width: 1rem; height: 1rem; flex: none; opacity: .7; }',
    '.imdbmod-dl-link { flex: none; padding: .35rem .8rem; border: 0; border-radius: 2rem; background: var(--surface-background-color, var(--overlay-color));',
    '  color: var(--foreground-color-primary, var(--primary-foreground-color)); font: inherit; font-weight: 600; cursor: pointer; }',
    '.imdbmod-dl-link:hover, .imdbmod-dl-link:focus-visible { background: rgba(255,255,255,.12); outline: none; }',
    '.imdbmod-dl-confirm { display: flex; align-items: center; flex-wrap: wrap; gap: .4rem; margin-top: .55rem; font-size: .8rem; }',
    '.imdbmod-dl-confirm span { flex: 1 1 100%; color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-dl-confirm .imdbmod-dl-link { padding: .3rem .8rem; font-size: .78rem; }',
    '.imdbmod-dl-link.imdbmod-dl-danger { background: var(--danger-color, var(--danger-accent-color)); color: #fff; }',
    '.imdbmod-dl-warn { flex-wrap: wrap; gap: .55rem; line-height: 1.45; color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-dl-warn > span:first-child { flex: 1 1 100%; }',
    '.imdbmod-dl-confirm-buttons { display: flex; gap: .4rem; }',
    '.imdbmod-dl-link.imdbmod-dl-muted { background: transparent; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); }',
    '.imdbmod-dl-note { padding: .35rem 1.25rem 1rem; font-size: .75rem; color: var(--foreground-color-secondary, color-mix(in srgb, var(--foreground-color-primary) 60%, transparent)); opacity: .7; }',
    // Season download: button in the season bar, dialog, rows in the panel
    '.imdbmod-dl-seasonbtn { flex: none; display: flex; align-items: center; justify-content: center; cursor: pointer; color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-dl-seasonbtn svg { width: 1.35rem; height: 1.35rem; }',
    '.imdbmod-dl-seasonbtn:hover { filter: brightness(1.25); }',
    // Phone season tabs: the row is found through our button (:has), since Stremio re-renders the
    // header and would drop a class we put on it.
    ':has(> .imdbmod-dl-seasonbtn-tabs) { display: flex !important; align-items: center; gap: 0.75rem; }',
    ':has(> .imdbmod-dl-seasonbtn-tabs) > [class*="segmented-control"] { flex: 1 1 auto; min-width: 0; }',
    '.imdbmod-season .imdbmod-modal-box { width: 36rem; }',
    '.imdbmod-season-text { display: flex; align-items: center; gap: .75rem; }',
    '.imdbmod-season-spin { flex: none; width: 1.25rem; height: 1.25rem; border-radius: 50%; border: 2px solid var(--surface-background-color, var(--overlay-color)); border-top-color: var(--accent-color, var(--primary-accent-color)); animation: imdbmod-spin .8s linear infinite; }',
    '@keyframes imdbmod-spin { to { transform: rotate(360deg); } }',
    '.imdbmod-season-summary { margin: 0 0 1rem !important; }',
    '.imdbmod-season-list { list-style: none; margin: 0; padding: 0; border-top: 1px solid var(--surface-background-color, rgba(255,255,255,.05)); }',
    '.imdbmod-season-list li { display: flex; align-items: center; gap: 1rem; height: 3rem; padding: 0 .25rem; border-bottom: 1px solid var(--surface-background-color, rgba(255,255,255,.05)); }',
    '.imdbmod-season-ep { flex: none; width: 1.75rem; font-variant-numeric: tabular-nums; color: var(--foreground-color-secondary, rgba(255,255,255,.6)); }',
    '.imdbmod-season-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-weight: 500; }',
    '.imdbmod-season-q { flex: none; padding: .15rem .5rem; border-radius: .35rem; background-color: var(--surface-background-color, rgba(255,255,255,.05)); font-size: .8rem; font-weight: 600; }',
    '.imdbmod-season-size { flex: none; width: 4.5rem; text-align: right; font-size: .9rem; font-variant-numeric: tabular-nums; color: var(--foreground-color-secondary, rgba(255,255,255,.6)); }',
    '.imdbmod-season-note { margin: 1rem 0 0 !important; font-size: .9rem; line-height: 1.5; }',
    '.imdbmod-dl-queued { padding: .3rem .75rem .3rem 4.4rem; opacity: .75; }',
    '.imdbmod-dl-queued + .imdbmod-dl-row:not(.imdbmod-dl-queued):not(.imdbmod-dl-seasonrow), .imdbmod-dl-seasonrow + .imdbmod-dl-row:not(.imdbmod-dl-queued) { margin-top: .5rem; border-top: 1px solid var(--surface-background-color, rgba(255,255,255,.05)); border-radius: 0; }',
    '.imdbmod-dl-queued .imdbmod-dl-title { font-size: .85rem; }',
    '.imdbmod-dl-queued .imdbmod-dl-actions { opacity: 0; transition: opacity .15s; }',
    '.imdbmod-dl-queued:hover .imdbmod-dl-actions, .imdbmod-dl-queued:focus-within .imdbmod-dl-actions { opacity: 1; }',
    // Toast
    '.imdbmod-toast { position: fixed; left: 50%; bottom: 2rem; z-index: 100000; transform: translateX(-50%); max-width: 90vw;',
    '  padding: .8rem 1.25rem; border-radius: var(--border-radius); background: var(--modal-background-color);',
    '  color: var(--foreground-color-primary, var(--primary-foreground-color)); box-shadow: 0 .75rem 2rem rgba(0,0,0,.5); font-size: .95rem; transition: opacity .4s; animation: imdbmod-in .16s ease-out; }',
    '.imdbmod-toast-out { opacity: 0; }',
    // Higher than plain messages: Stremio shows its own banners (with buttons) along the bottom.
    '.imdbmod-toast-has-action { bottom: 7rem; display: flex; align-items: center; gap: 1.5rem; }',
    '.imdbmod-toast-buttons { display: flex; gap: 1rem; flex: none; }',
    '.imdbmod-toast .imdbmod-action { flex: none; white-space: nowrap; }',
    // Focus moved by the page (not a key press) gets no :focus-visible ring, so show it on :focus too.
    '.imdbmod-toast .imdbmod-action:focus { outline: none; box-shadow: inset 0 0 0 var(--focus-outline-size, 2px) var(--foreground-color-primary, var(--primary-foreground-color)); }'
  ].join('\n');
  document.documentElement.appendChild(style);

  // ---- Tell the menu bar icon what the player is doing -------------------------

  function playerState() {
    if (!isPlayer()) return 'none';
    if (document.querySelector('[class*="buffering-layer"]')) return 'buffering';
    var s = navigator.mediaSession && navigator.mediaSession.playbackState;
    return s === 'playing' || s === 'paused' ? s : 'buffering';
  }
  function sendPlayerState() {
    var md = navigator.mediaSession && navigator.mediaSession.metadata;
    var titles = {};
    Object.keys(meta).forEach(function (id) { if (meta[id].title) titles[id] = meta[id].title; });
    fetch('/__imdb/downloads/player', {
      method: 'POST', headers: { 'x-imdbmod': '1', 'content-type': 'application/json' },
      body: JSON.stringify({ state: playerState(), title: isPlayer() && md ? md.title : '', titles: titles }),
    }).catch(function () {});
  }

  // ---- Keep buttons in place and progress fresh --------------------------------

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(function () {
      scheduled = false;
      if (hasDownloads()) addNavButtons();
      // Feature switches (Settings → Stremio Plus): remove what's been turned off.
      var on = window.imdbmodOn || function () { return true; };
      if (isPlayer() && on('playerDownload')) addPlayerButton(); else removeAll('.imdbmod-dl-player');
      if (isDetail()) {
        addSourceButtons();
        if (on('sourceTools')) addSortMenu(); else removeSourceTools();
        if (on('seasonDownload')) addSeasonButton(); else removeAll('.imdbmod-dl-seasonbtn');
      }
    });
  }
  window.addEventListener('imdbmod-features', schedule);
  function hasDownloads() { return supportsHere('downloads'); }
  function supportsHere(name) { return !window.imdbmodSupports || window.imdbmodSupports(name); }
  // "Show in Finder" and "Open downloads folder": desktops only.
  function canShowFolder() { return supportsHere('showInFolder'); }
  function removeAll(selector) { document.querySelectorAll(selector).forEach(function (el) { el.remove(); }); }
  // Source list back to Stremio's own: no sort or filters, rows in the addon's order.
  function removeSourceTools() {
    removeAll('.imdbmod-srcsort, .imdbmod-srcfilter');
    sourceRows().forEach(function (row) { row.style.order = ''; row.removeAttribute('data-imdbmod-filtered'); });
  }
  function start() {
    new MutationObserver(function (mutations) {
      // Ignore changes inside our own panel / buttons.
      for (var i = 0; i < mutations.length; i++) {
        var t = mutations[i].target;
        if (!(t.closest && t.closest('.imdbmod-dl-panel, .imdbmod-dl-nav, .imdbmod-dl-player, .imdbmod-dl-source, .imdbmod-sr-desc, .imdbmod-srcsort, .imdbmod-srcfilter, .imdbmod-toast, .imdbmod-dl-seasonbtn, .imdbmod-season'))) return schedule();
      }
    }).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    schedule();
    if (!hasDownloads()) return;
    refresh();
    // Every second while the panel is open or something is downloading, otherwise every 5 s.
    var tick = 0;
    setInterval(function () {
      tick++;
      sendPlayerState();
      var busy = panel || items.some(function (d) { return d.status === 'running'; });
      if (busy || tick % 5 === 0) refresh();
    }, 1000);
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
