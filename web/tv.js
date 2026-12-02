// Stremio Plus: TV remote layer (shared page script; only acts in an app that says it's used
// with a remote, today the Android TV app). Stremio's web app is made for a mouse and keyboard;
// this makes its main screens work with a remote's arrows, OK and Back:
//  - Side menu: wider, so every tab's name fits; the focused tab is filled with the accent colour;
//    moving onto a tab opens its page (as in YouTube's TV app), and focus stays on the tab.
//  - Title page: only the title, its facts (year, runtime, IMDb), More like this and the sources;
//    focus starts on the first source, and Up/Down move one source per press. Right reaches a
//    source's download button.
//  - Player: Up/Down bring up the bottom bar and move into it, Left/Right move between its buttons,
//    and OK presses the focused button. A menu it opens takes the focus, and Back closes it.
(function () {
  'use strict';
  var host = window.imdbmodHost;
  if (!host || !host.remote || window.__imdbmodTv) return;
  window.__imdbmodTv = true;

  var route = function () { return location.hash || '#/'; };
  var onDetail = function () { return /^#\/detail\//.test(route()); };
  var onPlayer = function () { return /^#\/player\//.test(route()); };
  var visible = function (el) {
    if (!el || !el.isConnected) return false;
    var r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0 && getComputedStyle(el).visibility !== 'hidden';
  };
  var arrows = { ArrowUp: 1, ArrowDown: 1, ArrowLeft: 1, ArrowRight: 1 };
  function stop(e) { e.preventDefault(); e.stopPropagation(); e.stopImmediatePropagation(); }

  // ---- Side menu: a tab opens its page when the remote moves onto it ----------------------
  var NAV_TAB = '[class*="vertical-nav-bar"] a[class*="nav-tab-button"]';
  var navTimer = null;
  // The new page draws its own side menu a moment later, and Stremio may focus something on it:
  // keep the focus on the tab for a second, unless the remote has been pressed since.
  var lastKey = 0;
  document.addEventListener('keydown', function () { lastKey = Date.now(); }, true);
  function refocusTab(href, since, tries) {
    if (lastKey > since) return;
    var tabs = Array.prototype.filter.call(document.querySelectorAll(NAV_TAB + '[href="' + href + '"]'), visible);
    var tab = tabs[tabs.length - 1];
    if (tab && document.activeElement !== tab) tab.focus({ preventScroll: true });
    if (tries > 0) setTimeout(function () { refocusTab(href, since, tries - 1); }, 100);
  }
  document.addEventListener('focusin', function (e) {
    var tab = e.target.closest && e.target.closest(NAV_TAB);
    clearTimeout(navTimer);
    if (!tab) return;
    var href = tab.getAttribute('href');
    if (!href || route() === href || route().indexOf(href + '?') === 0 || route().indexOf(href + '/') === 0) return;
    // A short wait, so moving quickly past a tab doesn't open it.
    navTimer = setTimeout(function () {
      if (document.activeElement !== tab) return;
      location.hash = href;
      refocusTab(href, Date.now(), 12);
    }, 350);
  }, true);

  // ---- Title page ------------------------------------------------------------------------
  var STREAMS = 'section[class*="streams-"]';
  var STREAM = 'a[class*="stream-"]';
  function streamItems() {
    var list = document.querySelector(STREAMS);
    return list ? Array.prototype.filter.call(list.querySelectorAll(STREAM), visible) : [];
  }
  function focusStream(a) {
    a.focus({ preventScroll: true });
    a.scrollIntoView({ block: 'nearest' });
  }
  // Focus starts on the first source once the list has loaded (once per title page, and only if
  // the remote hasn't moved somewhere else on the page in the meantime).
  var landedOn = '';
  function landOnSources() {
    if (!onDetail() || landedOn === route()) return;
    var items = streamItems();
    if (!items.length) return;
    var active = document.activeElement;
    landedOn = route();
    if (active && active !== document.body && !active.closest('[class*="nav-bar"]')) return;
    focusStream(items[0]);
  }

  document.addEventListener('keydown', function (e) {
    if (!arrows[e.key] || e.altKey || e.ctrlKey || e.metaKey) return;
    var active = document.activeElement;
    if (!active || !onDetail()) return;
    var row = active.closest && active.closest(STREAM);
    if (!row || !row.closest(STREAMS)) return;
    var onButton = active !== row;                    // the download button inside the row
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      var items = streamItems();
      var i = items.indexOf(row) + (e.key === 'ArrowDown' ? 1 : -1);
      stop(e);
      if (i >= 0 && i < items.length) { focusStream(items[i]); return; }
      if (e.key === 'ArrowUp') {
        // Above the first source: the Filters button (the search box would open the keyboard).
        var filters = document.querySelector(STREAMS + ' .imdbmod-srcfilter-toggle');
        if (filters && visible(filters)) filters.focus();
      }
      return;                                         // the end of the list: stay
    }
    if (e.key === 'ArrowRight' && !onButton) {
      stop(e);
      var dl = row.querySelector('.imdbmod-dl-source');
      if (dl && visible(dl)) dl.focus();
      return;
    }
    if (e.key === 'ArrowLeft' && onButton) { stop(e); row.focus({ preventScroll: true }); }
  }, true);

  // ---- Player ----------------------------------------------------------------------------
  var BAR = '[class*="control-bar-container"]';
  // Its buttons, and the "..." button that holds the ones that don't fit (not the row or the menu itself).
  var BAR_BUTTON = '[class*="control-bar-button-"], [class*="control-bar-buttons-menu-button-"]';
  // Stremio's player buttons can't take focus (they're for a mouse): make them focusable.
  function barButtons() {
    var bar = document.querySelector(BAR);
    if (!bar) return [];
    var list = Array.prototype.filter.call(bar.querySelectorAll(BAR_BUTTON), function (b) {
      return visible(b) && !/\bdisabled\b/.test(b.className);
    });
    list.forEach(function (b) { if (b.tabIndex < 0) b.tabIndex = 0; });
    return list.sort(function (a, b) { return a.getBoundingClientRect().left - b.getBoundingClientRect().left; });
  }
  // Stremio shows the bar while the mouse moves; a remote has no mouse, so nudge it.
  var nudge = 0;
  function wake() {
    var p = document.querySelector('[class*="player-container"]');
    nudge = (nudge + 1) % 2;
    if (p) p.dispatchEvent(new MouseEvent('mousemove', { bubbles: true, clientX: 10 + nudge, clientY: 10 }));
  }
  var keepAwake = null;
  function inBar(el) { return !!(el && el.closest && el.closest(BAR)); }
  document.addEventListener('focusin', function (e) {
    clearInterval(keepAwake);
    if (onPlayer() && inBar(e.target)) keepAwake = setInterval(function () {
      if (!onPlayer() || !inBar(document.activeElement)) return clearInterval(keepAwake);
      wake();
    }, 1500);
  }, true);

  // Inside an open player menu (subtitles, audio, speed...), Stremio's own arrow navigation works:
  // leave the arrows alone.
  function inPlayerMenu(el) {
    return !!(el && el.closest && el.closest('[class*="menu-layer"], [class*="popover"], .imdbmod-audio, [role="dialog"]'));
  }
  // A bar button that opens a menu (subtitles, audio, the "..." options): focus moves into the
  // menu, where the remote's arrows go from item to item; once it closes, back to that button.
  var MENU = '[class*="menu-layer"], .imdbmod-audio';
  var openedBy = null;
  function openMenu() { return Array.prototype.filter.call(document.querySelectorAll(MENU), visible)[0]; }
  // The remote's Back closes an open player menu by pressing its button again (Escape, which the
  // app's Back sends elsewhere, would leave the player). The app asks this first.
  window.__imdbmodTvBack = function () {
    if (!onPlayer() || !openMenu()) return false;
    if (openedBy && openedBy.isConnected) { openedBy.click(); openedBy.focus(); wake(); }
    return true;
  };
  function focusMenu(button) {
    openedBy = button;
    setTimeout(function () {
      var menu = openMenu();
      var first = menu && Array.prototype.filter.call(menu.querySelectorAll('[tabindex="0"], button:not([disabled]), input'), visible)[0];
      if (!first) return;
      first.focus();
      var back = setInterval(function () {
        if (!onPlayer()) return clearInterval(back);
        if (menu.isConnected && visible(menu)) return;
        clearInterval(back);
        if (!document.activeElement || document.activeElement === document.body || !document.activeElement.isConnected) {
          if (button.isConnected) { button.focus(); wake(); }
        }
      }, 200);
    }, 250);
  }

  document.addEventListener('keydown', function (e) {
    if (!onPlayer() || e.altKey || e.ctrlKey || e.metaKey) return;
    var active = document.activeElement;
    if (inPlayerMenu(active)) {
      // OK arrives as Space in the player (the app turns it into Stremio's play/pause key).
      if (e.key === ' ' && active !== document.body) { stop(e); active.click(); }
      return;
    }
    var buttons;
    if (inBar(active)) {
      if (e.key === ' ' || e.key === 'Enter') { stop(e); active.click(); wake(); focusMenu(active); return; }
      if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
        buttons = barButtons();
        var i = buttons.indexOf(active) + (e.key === 'ArrowRight' ? 1 : -1);
        stop(e);
        if (i >= 0 && i < buttons.length) buttons[i].focus();
        wake();
        return;
      }
      if (e.key === 'ArrowUp') { stop(e); active.blur(); return; }   // back to the video
      if (e.key === 'ArrowDown') { stop(e); wake(); }
      return;
    }
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      buttons = barButtons();
      if (!buttons.length) return;
      stop(e);
      wake();
      buttons[0].focus();
    }
  }, true);

  // ---- Look ------------------------------------------------------------------------------
  var style = document.createElement('style');
  style.textContent = [
    // Side menu: room for each tab's name, which shows on the focused tab.
    ':root { --vertical-nav-bar-size: 7rem !important; }',
    NAV_TAB + ':focus, ' + NAV_TAB + ':focus-visible { outline: none !important;',
    '  background-color: var(--accent-background-color) !important; }',
    NAV_TAB + ':focus [class*="icon-"], ' + NAV_TAB + ':focus [class*="label-"] {',
    '  color: var(--accent-foreground-color) !important; opacity: 1 !important; }',
    NAV_TAB + ' [class*="label-"] { white-space: nowrap; }',
    // Player: the focused button looks like Stremio's hovered one.
    BAR + ' [class*="control-bar-button-"]:focus, ' + BAR + ' [class*="control-bar-buttons-menu-button-"]:focus {',
    '  outline: none !important; background-color: var(--surface-background-color); }',
    // Title page: the title, facts, More like this and the sources; no description, people or genre pills
    // (each was one more stop for the remote on the way to the sources).
    '[class*="details-"] [class*="hero-"] [class*="description-"],',
    '[class*="details-"] [class*="hero-"] [class*="links-"],',
    '[class*="details-"] [class*="hero-"] [class*="actions-"],',
    '[class*="details-"] [class*="hero-"] [class*="spacer-"] { display: none !important; }',
    // ...and More like this right under them, not a screen further down.
    '[class*="details-"] [class*="hero-"] > [class*="hero-"] { min-height: 0 !important; margin-bottom: 2rem; }',
    // What OK and Right do on a source.
    '.imdbmod-tv-hint { margin: .5rem 1rem 0; font-size: .85rem; color: var(--foreground-color-secondary); }',
  ].join('\n');
  (document.head || document.documentElement).appendChild(style);

  function addHint() {
    var header = document.querySelector(STREAMS + ' [class*="header-"]');
    if (!header || header.querySelector('.imdbmod-tv-hint') || !document.querySelector(STREAMS + ' .imdbmod-dl-source')) return;
    var hint = document.createElement('div');
    hint.className = 'imdbmod-tv-hint';
    hint.textContent = 'OK: play  ·  Right: download';
    header.appendChild(hint);
  }

  setInterval(function () {
    if (onDetail()) { addHint(); landOnSources(); }
    if (onPlayer()) barButtons();                   // makes the bar's buttons reachable
  }, 400);
})();
