// Android TV: makes this app look like Stremio's desktop shell to Stremio's page, so the
// page plays video through the app's mpv player (ShellBridge.java). It must run before
// Stremio's own scripts, which check for window.chrome.webview once when they load.
(function () {
  var listeners = [];
  window.chrome = window.chrome || {};
  window.chrome.webview = {
    postMessage: function (message) {
      window.StremioPlusShell.postMessage(typeof message === 'string' ? message : JSON.stringify(message));
    },
    addEventListener: function (type, fn) { if (type === 'message') listeners.push(fn); },
    removeEventListener: function (type, fn) {
      var i = listeners.indexOf(fn);
      if (i >= 0) listeners.splice(i, 1);
    },
  };
  window.__plusShell = function (data) {
    listeners.slice().forEach(function (fn) {
      try { fn({ data: data }); } catch (e) { console.error('Stremio Plus shell', e); }
    });
  };

  // The TV's own streaming server: Stremio's TV app runs it at 127.0.0.1:11470, which is Stremio's
  // default server, but only opening Stremio's app starts it. While it is the selected server and
  // offline: if it answers, ask Stremio to recheck it (what Settings → Streaming → Reload does);
  // if it doesn't, start it by opening Stremio's app for a moment (MainActivity brings this app
  // back), twice at most. Never during a video, which that would interrupt: then, or when starting
  // it didn't work, a banner says why and offers to open Stremio. A server chosen elsewhere is left alone.
  var LOCAL_SERVER = 'http://127.0.0.1:11470/';
  var AUTO_STARTS = 2;
  var autoStarts = 0;
  var toldNoServer = false;
  var lastReload = 0;
  var quietUntil = 0;                                 // while Stremio's server is starting
  function startServer() {
    quietUntil = Date.now() + 20000;
    window.StremioPlusShell.openStremioApp();
  }
  function checkStreamingServer() {
    var core = window.core;
    if (!core || typeof core.getState !== 'function') return;
    Promise.resolve(core.getState('streaming_server')).then(function (state) {
      if (!state || !state.selected || state.selected.transportUrl !== LOCAL_SERVER) return;
      var type = state.settings && state.settings.type;
      if (type === 'Ready') { toldNoServer = false; autoStarts = 0; return; }
      if (type !== 'Err') return;                     // still loading
      return fetch(LOCAL_SERVER + 'settings', { cache: 'no-store' }).then(function (r) { return r.ok; }, function () { return false; })
        .then(function (up) {
          if (up) {
            if (Date.now() - lastReload < 30000) return;
            lastReload = Date.now();
            core.dispatch({ action: 'StreamingServer', args: { action: 'Reload' } });
            return;
          }
          if (Date.now() < quietUntil) return;
          var hasApp = window.StremioPlusShell.hasStremioApp();
          if (hasApp && autoStarts < AUTO_STARTS && !/^#\/player\//.test(location.hash)) {
            autoStarts++;
            startServer();
          } else if (!toldNoServer && window.imdbmodToast) {
            toldNoServer = true;
            if (hasApp) {
              window.imdbmodToast("Stremio's streaming server isn't running on this TV. Open Stremio to start it, or choose another server in Settings → Streaming.",
                { label: 'Open Stremio', run: function () {
                  toldNoServer = false;                 // say it again if it still hasn't started in 20 s
                  startServer();
                } });
            } else {
              window.imdbmodToast('No streaming server on this TV. Install Stremio\'s TV app, or choose a server on your network in Settings → Streaming.');
            }
          }
        });
    }).catch(function () { /* Stremio not ready yet */ });
  }
  setInterval(checkStreamingServer, 2000);            // often enough to start it while the app opens

  // The page's requests to the helper (/__imdb/downloads/..., /__imdb/settings, ...): on the Mac
  // a local Node helper answers them; here the app does (Downloads.java), through the bridge,
  // which unlike the WebView's request hook also gets the request's body.
  var HELPER = /^(?:https:\/\/web\.stremio\.com)?(\/__imdb\/(?:downloads\/|local\/|settings)[^#]*)$/;
  var pageFetch = window.fetch;
  window.fetch = function (input, init) {
    var url = typeof input === 'string' ? input : (input && input.url) || '';
    var m = HELPER.exec(url);
    if (!m) return pageFetch.apply(this, arguments);
    return new Promise(function (resolve) {
      var r = JSON.parse(window.StremioPlusShell.helper((init && init.method) || 'GET', m[1], (init && typeof init.body === 'string') ? init.body : ''));
      resolve(new Response(JSON.stringify(r.body), { status: r.status, headers: { 'content-type': 'application/json' } }));
    });
  };

  // The remote's Back: first close our open panel, dialog or menu (they all close on Escape, which
  // a remote doesn't have), as Back does in Stremio's TV app; only then go back a page.
  // MainActivity calls this and goes back when it returns false.
  var CLOSES_ON_ESCAPE = '.imdbmod-modal, .imdbmod-dl-panel, .imdbmod-srcfilter.imdbmod-open, .imdbmod-srcsort.imdbmod-open, .imdbmod-menu.imdbmod-open';
  window.__plusBack = function () {
    if (window.__imdbmodTvBack && window.__imdbmodTvBack()) return true;   // a player menu (web/tv.js)
    if (!document.querySelector(CLOSES_ON_ESCAPE)) return false;
    (document.activeElement || document.body).dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true, cancelable: true }));
    return true;
  };

  // Tells the shared page scripts (web/) what this platform can't do yet, so they hide it.
  window.imdbmodHost = {
    platform: 'android-tv',
    remote: true,   // used with a TV remote: no mouse, and typing means the on-screen keyboard
    folderPicker: 'page',   // no system folder picker on Android TV: the page shows its own
    unsupported: ['menuBarIcon', 'carryLogin', 'showInFolder', 'trash', 'nightMode', 'dialogueBoost'],
  };
})();
