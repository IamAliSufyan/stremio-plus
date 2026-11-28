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

  // Badges show on every poster grid (Board, Discover, Library, Search);
  // the sort button and sorting apply to Discover only.
  function apply() {
    if (isDiscover()) addButton();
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
      var sortable = sortOn && link.closest('[class*="discover-content"]');
      var order = sortable ? (rating > 0 ? String(-Math.round(rating * 10)) : '1') : '';
      if (item.style.order !== order) item.style.order = order;
    });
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
      '<div class="imdbmod-dialog-badge">IMDb</div>' +
      '<h2 id="imdbmod-title">Please sign in to Stremio</h2>' +
      '<p>Stremio IMDb opens Stremio from a separate local address, so your existing Stremio login ' +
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
