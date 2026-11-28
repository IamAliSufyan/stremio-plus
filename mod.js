// Injected into Stremio's web UI. Shows an IMDb rating badge on each poster
// and adds a "Sort by IMDb" toggle to Discover. Ratings come from the catalog
// responses Stremio itself loads (see worker-hook.js).
(function () {
  if (window.__imdbMod) return;
  window.__imdbMod = true;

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
    // Narrow windows: icons only (the label is in the tooltip), so nothing gets cut off.
    '@media (max-width: 1200px) { [class*="selectable-inputs-"] > .imdbmod-sort { padding: 0 1rem; } [class*="selectable-inputs-"] > .imdbmod-sort .imdbmod-label { display: none; } }',
    '  color: rgba(255,255,255,.9); background: rgba(255,255,255,.05); border: 2px solid transparent; }',
    '.imdbmod-sort:hover, .imdbmod-sort:focus { background: rgba(255,255,255,.12); outline: none; }',
    '.imdbmod-sort.on { background: #f5c518; color: #000; }',
    '.imdbmod-watched svg { width: 1.2rem; height: 1.2rem; flex: none; }',
    '.imdbmod-watched.on { background: var(--accent-color, #7b5bf5); color: #fff; }',
    '.imdbmod-libbar { display: flex; flex-wrap: wrap; align-items: center; gap: 1rem 1.5rem; margin-left: 1.5rem; }',
    '.imdbmod-libbar .imdbmod-sort { margin-left: 0; }',
    '.imdbmod-select { height: 3rem; padding: 0 2.5rem 0 1.25rem; border: 0; border-radius: 3rem; cursor: pointer; font: inherit; font-weight: 500;',
    '  color: rgba(255,255,255,.9); background: rgba(255,255,255,.05) url("data:image/svg+xml,%3Csvg xmlns=%27http://www.w3.org/2000/svg%27 viewBox=%270 0 512 512%27%3E%3Cpath fill=%27%23fff%27 d=%27m91.7 213.8 145.4 169.6a25 25 0 0 0 37.8 0l145.4-169.6A25 25 0 0 0 401.4 172H110.6a25 25 0 0 0-18.9 41.8%27/%3E%3C/svg%3E") no-repeat right 1.1rem center / .8rem;',
    '  -webkit-appearance: none; appearance: none; outline: none; }',
    '.imdbmod-select:hover, .imdbmod-select:focus-visible { background-color: rgba(255,255,255,.12); }',
    '.imdbmod-select.on { background-color: var(--accent-color, #7b5bf5); color: #fff; }',
    '.imdbmod-select option { background: #1e1d33; color: #fff; }'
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
  function libFilterOn() { return !!(libFilter.genre || libFilter.years || libFilter.min); }
  function inYears(year) {
    if (!libFilter.years) return true;
    if (!year) return false;
    var from = +libFilter.years;
    return from === 0 ? year < 1980 : year >= from && year < from + 10;
  }
  function libraryKeeps(id) {
    var i = info[id];
    if (libFilter.genre && !(i && i[0].indexOf(libFilter.genre) >= 0)) return false;
    if (!inYears(i && i[1])) return false;
    if (libFilter.min && !(parseFloat(ratings[id]) >= libFilter.min)) return false;
    return true;
  }
  function option(value, label, selected) {
    return '<option value="' + value + '"' + (String(selected) === String(value) ? ' selected' : '') + '>' + label + '</option>';
  }
  function addLibraryBar() {
    var box = document.querySelector('[class*="library-content"] > [class*="selectable-inputs-container"]');
    if (!box) return;
    var bar = box.querySelector('.imdbmod-libbar');
    if (!bar) {
      bar = document.createElement('div');
      bar.className = 'imdbmod-libbar';
      bar.innerHTML = '<select class="imdbmod-select" data-lib="genre" aria-label="Genre"></select>' +
        '<select class="imdbmod-select" data-lib="years" aria-label="Year">' + YEARS.map(function (y) { return option(y[0], y[1], libFilter.years); }).join('') + '</select>' +
        '<select class="imdbmod-select" data-lib="min" aria-label="IMDb rating">' + RATINGS.map(function (r) { return option(r[0], r[1], libFilter.min); }).join('') + '</select>' +
        '<div class="imdbmod-sort" tabindex="0" role="button" data-lib="sort" title="Sort by IMDb rating (highest first)"></div>';
      bar.addEventListener('change', function (e) {
        var key = e.target.getAttribute('data-lib');
        libFilter[key] = key === 'min' ? +e.target.value : e.target.value;
        saveLibFilter();
        apply();
      });
      var sortButton = bar.querySelector('[data-lib="sort"]');
      sortButton.addEventListener('click', function () { libFilter.sort = !libFilter.sort; saveLibFilter(); apply(); });
      sortButton.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); sortButton.click(); } });
      box.appendChild(bar);
    }
    // Genres of the titles loaded so far (plus the chosen one).
    var genres = {};
    document.querySelectorAll('[class*="library-content"] [class*="meta-items-container"] a[href^="#/detail/"]').forEach(function (link) {
      var i = info[idOf(link)];
      if (i) i[0].forEach(function (g) { genres[g] = true; });
    });
    if (libFilter.genre) genres[libFilter.genre] = true;
    var list = Object.keys(genres).sort();
    var select = bar.querySelector('[data-lib="genre"]');
    var sig = list.join('|') + '#' + libFilter.genre;
    if (select.getAttribute('data-sig') !== sig) {
      select.setAttribute('data-sig', sig);
      select.innerHTML = option('', 'All genres', libFilter.genre) + list.map(function (g) { return option(g, g, libFilter.genre); }).join('');
    }
    var sortButton = bar.querySelector('[data-lib="sort"]');
    var label = libFilter.sort ? '★ Sorted by IMDb' : '★ Sort by IMDb';
    if (sortButton.textContent !== label) sortButton.textContent = label;
    sortButton.classList.toggle('on', libFilter.sort);
    bar.querySelectorAll('select').forEach(function (sel) { sel.classList.toggle('on', !!sel.value && sel.value !== '0'); });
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

  function addButton() {
    var bar = document.querySelector('[class*="selectable-inputs-container"] > [class*="selectable-inputs-"]');
    if (!bar || bar.querySelector('.imdbmod-sort')) return;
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
    bar.appendChild(button);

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
    bar.appendChild(watched);
  }

  // When the filter hides most of a page, ask Stremio for the next one (it loads
  // more when the list is scrolled to the end, which can't happen if it's short).
  var lastLoadMore = 0;
  function loadMoreIfShort() {
    var scroller = document.querySelector('[class*="discover-content"] [class*="meta-items-container"], [class*="library-content"] > [class*="meta-items-container"]');
    var filtering = isLibrary() ? libFilterOn() : watchedMode !== 'all';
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
      if (rating > 0) {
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
      var sortable = inLibrary ? libFilter.sort : sortOn && link.closest('[class*="discover-content"]');
      var order = sortable ? (rating > 0 ? String(-Math.round(rating * 10)) : '1') : '';
      if (item.style.order !== order) item.style.order = order;

      // Stremio marks watched titles with a check layer on the poster.
      var filterable = watchedMode !== 'all' && link.closest('[class*="discover-content"]');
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

  // First run: the mod runs Stremio from a local address, so the login saved by
  // the normal Stremio app isn't available here. Tell the user once and offer
  // the login page. Skipped if the user is already signed in.
  var NOTICE_KEY = 'imdbmod.loginNoticeShown';
  function isSignedIn() {
    try { var p = JSON.parse(localStorage.getItem('profile')); return !!(p && p.auth); } catch (e) { return false; }
  }
  function showLoginNotice() {
    if (localStorage.getItem(NOTICE_KEY) || isSignedIn() || /form=login/.test(location.hash)) return;
    localStorage.setItem(NOTICE_KEY, '1');

    var overlay = document.createElement('div');
    overlay.className = 'imdbmod-overlay';
    overlay.innerHTML =
      '<div class="imdbmod-dialog" role="dialog" aria-modal="true" aria-labelledby="imdbmod-title">' +
      '<div class="imdbmod-dialog-badge">Stremio Plus</div>' +
      '<h2 id="imdbmod-title">Please sign in to Stremio</h2>' +
      '<p>Stremio Plus opens Stremio from a separate local address, so your existing Stremio login ' +
      "couldn't be carried over.</p>" +
      '<p>Sign in once to get your library, addons and watch progress back. You only need to do this one time.</p>' +
      '<div class="imdbmod-dialog-actions">' +
      '<button type="button" class="imdbmod-later">Not now</button>' +
      '<button type="button" class="imdbmod-login">Sign in</button>' +
      '</div></div>';
    function close() { overlay.remove(); }
    overlay.querySelector('.imdbmod-later').addEventListener('click', close);
    overlay.querySelector('.imdbmod-login').addEventListener('click', function () {
      close();
      location.hash = '#/intro?form=login';
    });
    document.body.appendChild(overlay);
    overlay.querySelector('.imdbmod-login').focus();
  }

  style.textContent += [
    '',
    '.imdbmod-overlay { position: fixed; inset: 0; z-index: 100000; display: flex; align-items: center;',
    '  justify-content: center; background: rgba(0,0,0,.6); }',
    '.imdbmod-dialog { width: min(28rem, 90vw); padding: 2rem; border-radius: 1.25rem; background: #1e1d33;',
    '  color: #fff; box-shadow: 0 1rem 3rem rgba(0,0,0,.6); font-size: 1rem; line-height: 1.5; }',
    '.imdbmod-dialog h2 { margin: 1rem 0 .75rem; font-size: 1.4rem; }',
    '.imdbmod-dialog p { margin: 0 0 .75rem; color: rgba(255,255,255,.75); }',
    '.imdbmod-dialog-badge { display: inline-block; padding: .2rem .5rem; border-radius: .35rem;',
    '  background: #f5c518; color: #000; font-weight: 900; }',
    '.imdbmod-dialog-actions { display: flex; justify-content: flex-end; gap: .75rem; margin-top: 1.5rem; }',
    '.imdbmod-dialog button { height: 2.75rem; padding: 0 1.5rem; border: 0; border-radius: 2.75rem;',
    '  font: inherit; font-weight: 600; cursor: pointer; }',
    '.imdbmod-later { background: rgba(255,255,255,.1); color: #fff; }',
    '.imdbmod-login { background: #7b5bf5; color: #fff; }',
    '.imdbmod-dialog button:hover, .imdbmod-dialog button:focus { filter: brightness(1.15); outline: none; }'
  ].join('\n');

  function start() {
    new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    schedule();
    setTimeout(showLoginNotice, 2500);   // let Stremio restore its profile first
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
