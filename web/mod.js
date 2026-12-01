// Injected into Stremio's web UI. Shows an IMDb rating badge on each poster
// and adds a "Sort by IMDb" toggle to Discover. Ratings come from the catalog
// responses Stremio itself loads (see worker-hook.js).
(function () {
  if (window.__imdbMod) return;
  window.__imdbMod = true;

  // First open: start signed in, with the same addons and Library as plain Stremio.
  // Stremio keeps these in local storage, separately for each address, and the mod's page
  // has a different address. This runs before Stremio's own code reads the storage. It
  // happens once: after that, signing out in the mod stays signed out.
  (function carryLogin() {
    var CARRIED = 'imdbmod.loginCarried';
    if (localStorage.getItem(CARRIED)) return;
    try {
      var p = JSON.parse(localStorage.getItem('profile'));
      if (typeof p === 'string') p = JSON.parse(p);
      if (p && p.auth && p.auth.key) { localStorage.setItem(CARRIED, '1'); return; }
    } catch (e) { /* no profile yet */ }
    var items = null;
    try {
      var xhr = new XMLHttpRequest();
      xhr.open('GET', '/__imdb/carry-login', false);   // synchronous on purpose: before Stremio starts
      xhr.setRequestHeader('x-imdbmod', '1');
      xhr.send();
      items = JSON.parse(xhr.responseText).items;
    } catch (e) { return; }
    if (!items) return;                                 // plain Stremio isn't signed in: try again next time
    try {
      Object.keys(items).forEach(function (k) { localStorage.setItem(k, items[k]); });
      localStorage.setItem(CARRIED, '1');
    } catch (e) { /* storage full: Stremio's own sign-in still works */ }
  })();

  // Feature switches (Settings → Stremio Plus, in features.js); everything is on by default.
  // The mod's scripts check imdbmodOn(name) before adding a button or changing anything,
  // and redraw on the "imdbmod-features" event when a switch changes.
  var FEATURES_KEY = 'imdbmod.features';
  var featureState = null;
  // What this platform can't do (set by the platform's app before these scripts, e.g. the
  // Android TV app's shell.js). On the Mac everything is supported.
  var unsupported = (window.imdbmodHost && window.imdbmodHost.unsupported) || [];
  window.imdbmodSupports = function (name) { return unsupported.indexOf(name) < 0; };
  window.imdbmodOn = function (name) {
    if (!window.imdbmodSupports(name)) return false;
    if (!featureState) { try { featureState = JSON.parse(localStorage.getItem(FEATURES_KEY)) || {}; } catch (e) { featureState = {}; } }
    return featureState[name] !== false;
  };
  window.imdbmodSetFeature = function (name, on) {
    window.imdbmodOn(name);
    featureState[name] = !!on;
    try { localStorage.setItem(FEATURES_KEY, JSON.stringify(featureState)); } catch (e) {}
    window.dispatchEvent(new Event('imdbmod-features'));
  };
  var on = window.imdbmodOn;

  var RATINGS_KEY = 'imdbmod.ratings';
  var SORT_KEY = 'imdbmod.sort';
  var MAX_SAVED = 20000;

  var ratings = {};
  try { ratings = JSON.parse(localStorage.getItem(RATINGS_KEY)) || {}; } catch (e) {}
  var sortOn = localStorage.getItem(SORT_KEY) === '1';

  var saveTimer;
  function saveRatings() {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(function () {
      var ids = Object.keys(ratings);
      ids.slice(0, Math.max(0, ids.length - MAX_SAVED)).forEach(function (id) { delete ratings[id]; });
      try { localStorage.setItem(RATINGS_KEY, JSON.stringify(ratings)); } catch (e) {}
    }, 1000);
  }

  // Genres and year per title, for the Library filters (from Stremio's own responses,
  // or looked up on Cinemeta for Library titles that weren't seen yet).
  var INFO_KEY = 'imdbmod.info';
  var info = {};
  try { info = JSON.parse(localStorage.getItem(INFO_KEY)) || {}; } catch (e) {}
  var infoTimer;
  function saveInfo() {
    clearTimeout(infoTimer);
    infoTimer = setTimeout(function () {
      var ids = Object.keys(info);
      ids.slice(0, Math.max(0, ids.length - MAX_SAVED)).forEach(function (id) { delete info[id]; });
      try { localStorage.setItem(INFO_KEY, JSON.stringify(info)); } catch (e) {}
    }, 1000);
  }
  new BroadcastChannel('imdb-mod-info').onmessage = function (event) {
    Object.assign(info, event.data);
    saveInfo();
    schedule();
  };

  new BroadcastChannel('imdb-mod').onmessage = function (event) {
    Object.assign(ratings, event.data);
    saveRatings();
    schedule();
  };

  var style = document.createElement('style');
  style.textContent = [
    '[class*="meta-items-container"] [class*="poster-container"] { position: relative; }',
    '.imdbmod-badge { position: absolute; top: 0.4rem; right: 0.4rem; z-index: 2; pointer-events: none;',
    '  background: #f5c518; color: #000; font-weight: 700; font-size: 0.8rem; line-height: 1;',
    '  padding: 0.25rem 0.4rem; border-radius: 0.35rem; box-shadow: 0 1px 4px rgba(0,0,0,.5); }',
    '.imdbmod-sort { display: flex; align-items: center; gap: 0.5rem; height: 3rem; padding: 0 1.25rem;',
    '  border-radius: 3rem; cursor: pointer; user-select: none; white-space: nowrap; font-weight: 500;',
    '  flex: none; margin-left: 1.5rem;',   // same spacing as Stremio's own dropdowns; never squeezed
    '  color: rgba(255,255,255,.9); background: rgba(255,255,255,.05); border: 2px solid transparent; }',
    // Narrow windows, or a filter row too wide for its column (.imdbmod-compact): icons only (the label is in the tooltip), so nothing gets cut off.
    '@media (max-width: 1200px) { [class*="selectable-inputs-"] > .imdbmod-sort { padding: 0 1rem; } [class*="selectable-inputs-"] > .imdbmod-sort .imdbmod-label { display: none; } }',
    '.imdbmod-compact > .imdbmod-sort { padding: 0 1rem; } .imdbmod-compact > .imdbmod-sort .imdbmod-label { display: none; }',
    '.imdbmod-sort:hover, .imdbmod-sort:focus { background: rgba(255,255,255,.12); outline: none; }',
    '.imdbmod-sort.on { background: #f5c518; color: #000; }',
    '.imdbmod-watched svg { width: 1.2rem; height: 1.2rem; flex: none; }',
    '.imdbmod-watched.on { background: var(--accent-color, var(--primary-accent-color)); color: #fff; }',
    // Library: our filters get their own line under Stremio's controls, left-aligned with them.
    '[class*="selectable-inputs-container"]:has(> .imdbmod-libbar) { flex-wrap: wrap; row-gap: 1rem; }',
    '.imdbmod-libbar { flex: 0 0 100%; display: flex; flex-wrap: wrap; align-items: center; gap: 1rem 1.5rem; overflow: visible; }',
    '.imdbmod-libbar .imdbmod-sort { margin-left: 0; }',
    '.imdbmod-libbar-nofilters > .imdbmod-menu, .imdbmod-libbar-nofilters > [data-lib="sort"] { display: none !important; }',
    // Open dropdown list: Stremio's Dropdown and Option styles.
    '.imdbmod-menu { position: relative; flex: 0 1 auto; min-width: 11rem; height: 3rem; border-radius: 2.75rem; overflow: visible !important;',
    '  background-color: var(--surface-background-color, var(--overlay-color)); color: var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-menu-button { display: flex; align-items: center; justify-content: space-between; gap: .5rem; height: 3rem; padding: .75rem 1.5rem; border-radius: 2.75rem; cursor: pointer; outline: none; }',
    '.imdbmod-menu-button:hover, .imdbmod-menu.imdbmod-open .imdbmod-menu-button { background-color: var(--surface-background-color, var(--overlay-color)); }',
    '.imdbmod-menu-button:focus-visible { outline: var(--focus-outline-size, 2px) solid var(--foreground-color-primary, var(--primary-foreground-color)); }',
    '.imdbmod-menu-text { flex: 0 1 auto; font-size: 1rem; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }',
    '.imdbmod-menu-button svg { flex: none; width: 1rem; height: 1rem; opacity: .6; transition: transform .1s; }',
    '.imdbmod-menu.imdbmod-open .imdbmod-menu-button svg { transform: rotate(180deg); }',
    '.imdbmod-menu-list { display: none; position: absolute; top: 100%; left: 0; z-index: 10; width: 100%; min-width: 11rem; max-height: 21rem; overflow: auto;',
    '  background: var(--modal-background-color); box-shadow: var(--outer-glow); border-radius: var(--border-radius);  --spatial-navigation-contain: contain; }',
    '.imdbmod-menu.imdbmod-open .imdbmod-menu-list { display: block; }',
    '.imdbmod-menu-option { display: flex; align-items: center; height: 3rem; padding: 1rem; color: var(--foreground-color-primary, var(--primary-foreground-color)); cursor: pointer; outline: none; white-space: nowrap; }',
    '.imdbmod-menu-option span { flex: 1; }',
    '.imdbmod-menu-option i { flex: none; width: .5rem; height: .5rem; margin-left: 1rem; border-radius: 100%; background-color: var(--action-background-color, var(--secondary-accent-color)); }',
    '.imdbmod-menu-option:hover, .imdbmod-menu-option:focus-visible { background-color: rgba(255,255,255,.15); }',
    // Phones: the bar is one row that scrolls sideways, like Stremio's own chips; an open list is
    // placed over the page under its button (see placeMenuList), so the scrolling row doesn't cut it off.
    '@media (max-width: 640px) {',
    '  .imdbmod-libbar { flex-wrap: nowrap; overflow-x: auto !important; scrollbar-width: none; gap: 1rem; }',
    '  .imdbmod-libbar::-webkit-scrollbar { display: none; }',
    '  .imdbmod-libbar > * { flex: none; }',
    '  .imdbmod-libbar .imdbmod-menu { min-width: 0; }',
    '  .imdbmod-libbar .imdbmod-menu-list { position: fixed; width: auto; z-index: 1000; }',
    '}'
  ].join('\n');
  document.documentElement.appendChild(style);

  function isDiscover() { return /^#\/discover/.test(location.hash); }
  function isLibrary() { return /^#\/library/.test(location.hash); }

  // ---- Library: filter by genre, year and IMDb rating; sort by IMDb rating --------
  var LIB_KEY = 'imdbmod.libraryFilter';
  var libFilter = { genre: '', years: '', min: 0, sort: false };
  try { Object.assign(libFilter, JSON.parse(localStorage.getItem(LIB_KEY)) || {}); } catch (e) {}
  var YEARS = [['', 'All years'], ['2020', '2020s'], ['2010', '2010s'], ['2000', '2000s'], ['1990', '1990s'], ['1980', '1980s'], ['0', 'Before 1980']];
  var RATINGS = [[0, 'Any rating'], [6, '6+ on IMDb'], [7, '7+ on IMDb'], [8, '8+ on IMDb']];
  function saveLibFilter() { localStorage.setItem(LIB_KEY, JSON.stringify(libFilter)); }
  function libFilterOn() { return on('libraryFilters') && !!(libFilter.genre || libFilter.years || libFilter.min); }
  function inYears(year) {
    if (!libFilter.years) return true;
    if (!year) return false;
    var from = +libFilter.years;
    return from === 0 ? year < 1980 : year >= from && year < from + 10;
  }
  function libraryKeeps(id) {
    if (!on('libraryFilters')) return true;
    var i = info[id];
    if (libFilter.genre && !(i && i[0].indexOf(libFilter.genre) >= 0)) return false;
    if (!inYears(i && i[1])) return false;
    if (libFilter.min && !(parseFloat(ratings[id]) >= libFilter.min)) return false;
    return true;
  }
  // Dropdowns built like Stremio's own (MultiselectMenu pill, Dropdown list, Option rows),
  // with the sizes measured from Stremio's dropdowns in Discover.
  var CARET = '<svg viewBox="0 0 512 512" aria-hidden="true"><path fill="currentColor" d="m91.7 213.8 145.4 169.6a25 25 0 0 0 37.8 0l145.4-169.6A25 25 0 0 0 401.4 172H110.6a25 25 0 0 0-18.9 41.8"/></svg>';
  function makeMenu(key, label) {
    var menu = document.createElement('div');
    menu.className = 'imdbmod-menu';
    menu.setAttribute('data-lib', key);
    menu.innerHTML = '<div class="imdbmod-menu-button" tabindex="0" role="button" aria-haspopup="listbox" aria-expanded="false" aria-label="' + label + '">' +
      '<div class="imdbmod-menu-text"></div>' + CARET + '</div><div class="imdbmod-menu-list" role="listbox"></div>';
    return menu;
  }
  function fillMenu(menu, options, value) {
    var sig = JSON.stringify(options) + '#' + value;
    if (menu.getAttribute('data-sig') === sig) return;
    menu.setAttribute('data-sig', sig);
    var current = options.filter(function (o) { return String(o[0]) === String(value); })[0] || options[0];
    menu.querySelector('.imdbmod-menu-text').textContent = current[1];
    menu.querySelector('.imdbmod-menu-list').innerHTML = options.map(function (o) {
      var on = String(o[0]) === String(current[0]);
      return '<div class="imdbmod-menu-option" role="option" tabindex="0" aria-selected="' + on + '" data-value="' + String(o[0]).replace(/"/g, '&quot;') + '">' +
        '<span>' + String(o[1]).replace(/</g, '&lt;') + '</span>' + (on ? '<i></i>' : '') + '</div>';
    }).join('');
  }
  function closeMenus(except) {
    document.querySelectorAll('.imdbmod-menu.imdbmod-open').forEach(function (m) {
      if (m === except) return;
      m.classList.remove('imdbmod-open');
      m.querySelector('.imdbmod-menu-button').setAttribute('aria-expanded', 'false');
    });
  }
  document.addEventListener('mousedown', function (e) { if (!e.target.closest('.imdbmod-menu')) closeMenus(); }, true);
  document.addEventListener('keydown', function (e) {
    var open = e.key === 'Escape' && document.querySelector('.imdbmod-menu.imdbmod-open');
    if (open) { e.stopPropagation(); closeMenus(); open.querySelector('.imdbmod-menu-button').focus(); }   // keep the remote's place
  }, true);

  // A list placed over the page (phones, see the CSS): put it under its button, inside the screen.
  function placeMenuList(menu) {
    var list = menu.querySelector('.imdbmod-menu-list');
    if (!list || getComputedStyle(list).position !== 'fixed') return;
    var r = menu.getBoundingClientRect();
    list.style.minWidth = Math.max(r.width, 176) + 'px';
    list.style.top = r.bottom + 'px';
    list.style.left = Math.max(8, Math.min(r.left, window.innerWidth - list.offsetWidth - 8)) + 'px';
    list.style.maxHeight = Math.max(160, window.innerHeight - r.bottom - 16) + 'px';
  }

  function addLibraryBar() {
    var box = document.querySelector('[class*="library-content"] > [class*="selectable-inputs-container"]');
    if (!box) return;
    var bar = box.querySelector('.imdbmod-libbar');
    if (!bar) {
      bar = document.createElement('div');
      bar.className = 'imdbmod-libbar';
      bar.appendChild(makeMenu('genre', 'Genre'));
      bar.appendChild(makeMenu('years', 'Year'));
      bar.appendChild(makeMenu('min', 'IMDb rating'));
      var sortButton = document.createElement('div');
      sortButton.className = 'imdbmod-sort';
      sortButton.tabIndex = 0;
      sortButton.setAttribute('role', 'button');
      sortButton.setAttribute('data-lib', 'sort');
      sortButton.title = 'Sort by IMDb rating (highest first)';
      bar.appendChild(sortButton);
      bar.addEventListener('click', function (e) {
        if (e.target.closest('[data-lib="sort"]')) { libFilter.sort = !libFilter.sort; saveLibFilter(); return apply(); }
        var menu = e.target.closest('.imdbmod-menu');
        if (!menu) return;
        var opt = e.target.closest('.imdbmod-menu-option');
        if (opt) {
          var key = menu.getAttribute('data-lib');
          var v = opt.getAttribute('data-value');
          libFilter[key] = key === 'min' ? +v : v;
          saveLibFilter();
          closeMenus();
          menu.querySelector('.imdbmod-menu-button').focus();   // the chosen option hides; keep the remote's place
          return apply();
        }
        if (e.target.closest('.imdbmod-menu-button')) {
          var open = !menu.classList.contains('imdbmod-open');
          closeMenus(menu);
          menu.classList.toggle('imdbmod-open', open);
          menu.querySelector('.imdbmod-menu-button').setAttribute('aria-expanded', String(open));
          if (open) placeMenuList(menu);
          var sel = open && menu.querySelector('[aria-selected="true"]');
          if (sel) sel.focus();
        }
      });
      bar.addEventListener('keydown', function (e) {
        if (e.key !== 'Enter' && e.key !== ' ') return;
        var target = e.target.closest('.imdbmod-menu-button, .imdbmod-menu-option, [data-lib="sort"]');
        if (target) { e.preventDefault(); target.click(); }
      });
      bar.addEventListener('scroll', function () { closeMenus(); }, { passive: true });   // a placed list would stay behind
      box.appendChild(bar);
    }
    bar.classList.toggle('imdbmod-libbar-nofilters', !on('libraryFilters'));
    // Genres of the titles loaded so far (plus the chosen one).
    var genres = {};
    document.querySelectorAll('[class*="library-content"] [class*="meta-items-container"] a[href^="#/detail/"]').forEach(function (link) {
      var i = info[idOf(link)];
      if (i) i[0].forEach(function (g) { genres[g] = true; });
    });
    if (libFilter.genre) genres[libFilter.genre] = true;
    fillMenu(bar.querySelector('[data-lib="genre"]'), [['', 'All genres']].concat(Object.keys(genres).sort().map(function (g) { return [g, g]; })), libFilter.genre);
    fillMenu(bar.querySelector('[data-lib="years"]'), YEARS, libFilter.years);
    fillMenu(bar.querySelector('[data-lib="min"]'), RATINGS, libFilter.min);
    var sortButton = bar.querySelector('[data-lib="sort"]');
    var label = '<span aria-hidden="true">★</span><span class="imdbmod-label">' + (libFilter.sort ? 'Sorted by IMDb' : 'Sort by IMDb') + '</span>';
    if (sortButton.innerHTML !== label) sortButton.innerHTML = label;
    sortButton.classList.toggle('on', libFilter.sort);
  }

  // Library titles not seen in a catalog yet: look up genre, year and rating on
  // Cinemeta (a few at a time, once per title).
  var lookedUp = {};
  var lookups = 0;
  function lookUpMissing(links) {
    links.forEach(function (link) {
      var id = idOf(link);
      if (lookups >= 4 || lookedUp[id] || !/^tt\d+$/.test(id) || (info[id] && ratings[id])) return;
      var type = link.getAttribute('href').split('/')[2];
      if (type !== 'movie' && type !== 'series') return;
      lookedUp[id] = true;
      lookups++;
      fetch('https://v3-cinemeta.strem.io/meta/' + type + '/' + id + '.json').then(function (r) { return r.json(); }).then(function (body) {
        var m = body.meta || {};
        var genres = Array.isArray(m.genres) ? m.genres : Array.isArray(m.genre) ? m.genre : [];
        info[id] = [genres.slice(0, 6), parseInt(m.year || m.releaseInfo, 10) || 0];
        if (m.imdbRating) ratings[id] = m.imdbRating;
        saveInfo();
        saveRatings();
      }).catch(function () {}).then(function () { lookups--; schedule(); });
    });
  }
  function idOf(link) { return decodeURIComponent(link.getAttribute('href').split('/')[3] || ''); }

  // Hide watched: All titles → Hiding watched → Only watched (Discover only).
  var WATCHED_KEY = 'imdbmod.watchedFilter';
  var WATCHED_MODES = {
    all: { label: 'All titles', next: 'hide', tip: 'Showing watched and unwatched titles. Click to hide watched ones.' },
    hide: { label: 'Hiding watched', next: 'only', tip: 'Watched titles are hidden. Click to show only watched ones.' },
    only: { label: 'Only watched', next: 'all', tip: 'Showing only watched titles. Click to show everything.' },
  };
  var watchedMode = WATCHED_MODES[localStorage.getItem(WATCHED_KEY)] ? localStorage.getItem(WATCHED_KEY) : 'all';
  var EYE = '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
    '<path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/></svg>';
  var EYE_OFF = '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
    '<path d="M10.7 5.1A10 10 0 0 1 12 5c6.5 0 10 7 10 7a17 17 0 0 1-2.2 3.1M6.6 6.6A17 17 0 0 0 2 12s3.5 7 10 7a9.7 9.7 0 0 0 5.4-1.6"/><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2M2 2l20 20"/></svg>';
  var CHECK_ICON = '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6 9 17l-5-5"/></svg>';

  function renderWatchedButton(button) {
    var m = WATCHED_MODES[watchedMode];
    button.innerHTML = (watchedMode === 'hide' ? EYE_OFF : watchedMode === 'only' ? CHECK_ICON : EYE) + '<span class="imdbmod-label">' + m.label + '</span>';
    button.setAttribute('aria-label', m.label);
    button.title = m.tip;
    button.classList.toggle('on', watchedMode !== 'all');
  }

  function renderButton(button) {
    button.innerHTML = '<span aria-hidden="true">★</span><span class="imdbmod-label">' + (sortOn ? 'Sorted by IMDb' : 'Sort by IMDb') + '</span>';
    button.setAttribute('aria-label', sortOn ? 'Sorted by IMDb' : 'Sort by IMDb');
    button.classList.toggle('on', sortOn);
  }

  // On a phone Stremio swaps the filter row for a short bar (the catalog's name and a
  // Filters button); our buttons go in that bar, before Filters, as icons only.
  function mobileFilterButton(bar) {
    return bar.matches('[class*="mobile-filters-"]') ? bar.querySelector(':scope > [class*="mobile-filter-button-"]') : null;
  }
  function addButton() {
    var bar = document.querySelector('[class*="selectable-inputs-container"] > [class*="selectable-inputs-"]') ||
      document.querySelector('[class*="discover-content"] [class*="selectable-inputs-container"] > [class*="mobile-filters-"]');
    if (!bar) return;
    var oldSort = bar.querySelector('.imdbmod-sort:not(.imdbmod-watched)');
    var oldWatched = bar.querySelector('.imdbmod-watched');
    if (oldSort && !on('discoverSort')) oldSort.remove();
    if (oldWatched && !on('hideWatched')) oldWatched.remove();
    if (!oldSort && on('discoverSort')) addSortButton(bar);
    if (!oldWatched && on('hideWatched')) addWatchedButton(bar);
    // Not enough room for the row (a narrow window, or a TV with Stremio's details panel open):
    // our buttons show only their icons, so nothing is pushed out of sight.
    var box = bar.parentElement;
    bar.classList.remove('imdbmod-compact');
    var filters = mobileFilterButton(bar);
    if (filters || (box && box.scrollWidth > box.clientWidth + 1)) bar.classList.add('imdbmod-compact');
    if (filters) {                                        // same size and shape as Stremio's Filters button
      var fs = getComputedStyle(filters);
      bar.querySelectorAll(':scope > .imdbmod-sort').forEach(function (b) {
        b.style.height = fs.height; b.style.padding = fs.padding; b.style.borderRadius = fs.borderRadius; b.style.marginLeft = '0';
      });
    }
  }
  function addSortButton(bar) {
    var button = document.createElement('div');
    button.className = 'imdbmod-sort';
    button.tabIndex = 0;
    button.title = 'Sort the loaded titles by IMDb rating (highest first)';
    button.addEventListener('click', function () {
      sortOn = !sortOn;
      localStorage.setItem(SORT_KEY, sortOn ? '1' : '0');
      renderButton(button);
      apply();
      var scroller = document.querySelector('[class*="meta-items-container"]');
      if (scroller) scroller.scrollTop = 0;
    });
    renderButton(button);
    var watchedButton = bar.querySelector('.imdbmod-watched');
    bar.insertBefore(button, watchedButton || mobileFilterButton(bar));   // keep the order: Sort, Hide watched, (Filters)
  }
  function addWatchedButton(bar) {
    var watched = document.createElement('div');
    watched.className = 'imdbmod-sort imdbmod-watched';
    watched.tabIndex = 0;
    watched.setAttribute('role', 'button');
    watched.addEventListener('click', function () {
      watchedMode = WATCHED_MODES[watchedMode].next;
      localStorage.setItem(WATCHED_KEY, watchedMode);
      renderWatchedButton(watched);
      apply();
    });
    watched.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); watched.click(); } });
    renderWatchedButton(watched);
    bar.insertBefore(watched, mobileFilterButton(bar));
  }

  // When the filter hides most of a page, ask Stremio for the next one (it loads
  // more when the list is scrolled to the end, which can't happen if it's short).
  var lastLoadMore = 0;
  function loadMoreIfShort() {
    var scroller = document.querySelector('[class*="discover-content"] [class*="meta-items-container"], [class*="library-content"] > [class*="meta-items-container"]');
    var filtering = isLibrary() ? libFilterOn() : on('hideWatched') && watchedMode !== 'all';
    if (!scroller || !filtering || Date.now() - lastLoadMore < 1500) return;
    if (scroller.scrollHeight - scroller.clientHeight > 400) return;   // Stremio's own threshold
    if (scroller.querySelectorAll('a[href^="#/detail/"]').length > 600) return;   // don't page through a whole catalog
    lastLoadMore = Date.now();
    scroller.dispatchEvent(new Event('scroll'));
  }

  // Badges show on every poster grid (Board, Discover, Library, Search);
  // the sort button and sorting apply to Discover only.
  function apply() {
    if (isDiscover()) addButton();
    if (isLibrary()) addLibraryBar();
    var links = document.querySelectorAll('[class*="meta-items-container"] a[href^="#/detail/"]');
    var libraryLinks = [];
    links.forEach(function (link) {
      var id = idOf(link);
      var rating = parseFloat(ratings[id]);
      var poster = link.querySelector('[class*="poster-container"]');
      if (!poster) return;

      var badge = poster.querySelector('.imdbmod-badge');
      if (rating > 0 && on('badges')) {
        if (!badge) {
          badge = document.createElement('span');
          badge.className = 'imdbmod-badge';
          poster.appendChild(badge);
        }
        var text = '★ ' + rating.toFixed(1);
        if (badge.textContent !== text) badge.textContent = text;
      } else if (badge) {
        badge.remove();
      }

      // Grid items are reordered with CSS `order`, so React's DOM is untouched.
      var item = link.closest('[class*="meta-items-container"] > *') || link.parentElement;
      var inLibrary = !!link.closest('[class*="library-content"]');
      if (inLibrary) libraryLinks.push(link);
      var sortable = inLibrary ? libFilter.sort && on('libraryFilters') : sortOn && on('discoverSort') && link.closest('[class*="discover-content"]');
      var order = sortable ? (rating > 0 ? String(-Math.round(rating * 10)) : '1') : '';
      if (item.style.order !== order) item.style.order = order;

      // Stremio marks watched titles with a check layer on the poster.
      var filterable = on('hideWatched') && watchedMode !== 'all' && link.closest('[class*="discover-content"]');
      var isWatched = !!link.querySelector('[class*="watched-icon-layer"]');
      var hide = (filterable && (watchedMode === 'hide' ? isWatched : !isWatched)) || (inLibrary && !libraryKeeps(id)) ? 'none' : '';
      if (item.style.display !== hide) item.style.display = hide;
    });
    if (isDiscover() || (isLibrary() && libFilterOn())) loadMoreIfShort();
    if (libraryLinks.length) lookUpMissing(libraryLinks);
  }

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(function () { scheduled = false; apply(); });
  }
  window.addEventListener('imdbmod-features', schedule);

  // First run when there was no sign-in to bring over (Stremio wasn't signed in on this
  // Mac, see carryLogin above): tell the user once and offer the login page.
  // Skipped if the user is already signed in.
  var NOTICE_KEY = 'imdbmod.loginNoticeShown';
  function isSignedIn() {
    try { var p = JSON.parse(localStorage.getItem('profile')); return !!(p && p.auth); } catch (e) { return false; }
  }
  function showLoginNotice() {
    if (localStorage.getItem(NOTICE_KEY) || isSignedIn() || /form=login/.test(location.hash)) return;
    localStorage.setItem(NOTICE_KEY, '1');

    var box = window.imdbmodDialog('imdbmod-login-dialog',
      '<div class="imdbmod-modal-title">Sign in to Stremio</div><div class="imdbmod-modal-body">' +
      (window.imdbmodSupports('carryLogin') ? '<p class="imdbmod-muted">Stremio isn\'t signed in on this Mac yet, so there was no account to bring over.</p>' : '') +
      '<p class="imdbmod-muted">Sign in to get your library, addons and watch progress. After that, Stremio stays signed in with the mod.</p></div>' +
      '<div class="imdbmod-modal-buttons"><button type="button" class="imdbmod-action imdbmod-action-secondary" data-close>Not now</button>' +
      '<button type="button" class="imdbmod-action" data-login>Sign in</button></div>',
      function (e) {
        if (!e.target.closest('[data-login]')) return;
        box.close();
        location.hash = '#/intro?form=login';
      });
    box.querySelector('[data-login]').focus();
  }

  function start() {
    new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    schedule();
    setTimeout(showLoginNotice, 2500);   // let Stremio restore its profile first
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
