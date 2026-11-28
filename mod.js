// Injected into Stremio's web UI. On Discover: shows an IMDb rating badge on
// each poster and adds a "Sort by IMDb" toggle. Ratings come from the catalog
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
    '  color: rgba(255,255,255,.9); background: rgba(255,255,255,.05); border: 2px solid transparent; }',
    '.imdbmod-sort:hover, .imdbmod-sort:focus { background: rgba(255,255,255,.12); outline: none; }',
    '.imdbmod-sort.on { background: #f5c518; color: #000; }'
  ].join('\n');
  document.documentElement.appendChild(style);

  function isDiscover() { return /^#\/discover/.test(location.hash); }

  function renderButton(button) {
    button.textContent = sortOn ? '★ Sorted by IMDb' : '★ Sort by IMDb';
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
  }

  function apply() {
    if (!isDiscover()) return;
    addButton();
    var links = document.querySelectorAll('[class*="meta-items-container"] a[href^="#/detail/"]');
    links.forEach(function (link) {
      var id = decodeURIComponent(link.getAttribute('href').split('/')[3] || '');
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
      var item = link.parentElement;
      var order = sortOn ? (rating > 0 ? String(-Math.round(rating * 10)) : '1') : '';
      if (item.style.order !== order) item.style.order = order;
    });
  }

  var scheduled = false;
  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(function () { scheduled = false; apply(); });
  }

  function start() {
    new MutationObserver(schedule).observe(document.body, { childList: true, subtree: true });
    window.addEventListener('hashchange', schedule);
    schedule();
  }
  if (document.body) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
