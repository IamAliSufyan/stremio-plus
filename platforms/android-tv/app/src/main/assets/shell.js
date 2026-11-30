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
  // default server. It starts when the Stremio app is opened, which can be after this page loaded,
  // and then Stremio's page keeps it marked offline. While it is the selected server and offline,
  // check now and then: once it answers, ask Stremio to recheck it (what Settings → Streaming →
  // Reload does); while it doesn't, say why once. A server chosen elsewhere is left alone.
  var LOCAL_SERVER = 'http://127.0.0.1:11470/';
  var toldNoServer = false;
  var lastReload = 0;
  var quietUntil = 0;                                 // while Stremio's server is starting
  function checkStreamingServer() {
    var core = window.core;
    if (!core || typeof core.getState !== 'function') return;
    Promise.resolve(core.getState('streaming_server')).then(function (state) {
      if (!state || !state.selected || state.selected.transportUrl !== LOCAL_SERVER) return;
      var type = state.settings && state.settings.type;
      if (type === 'Ready') { toldNoServer = false; return; }
      if (type !== 'Err') return;                     // still loading
      return fetch(LOCAL_SERVER + 'settings', { cache: 'no-store' }).then(function (r) { return r.ok; }, function () { return false; })
        .then(function (up) {
          if (up) {
            if (Date.now() - lastReload < 30000) return;
            lastReload = Date.now();
            core.dispatch({ action: 'StreamingServer', args: { action: 'Reload' } });
          } else if (!toldNoServer && Date.now() > quietUntil && window.imdbmodToast) {
            toldNoServer = true;
            if (window.StremioPlusShell.hasStremioApp()) {
              // Opening Stremio's app starts its server; back here, this check picks it up.
              window.imdbmodToast("Stremio's streaming server isn't running on this TV. Open the Stremio app once to start it, or choose another server in Settings → Streaming.",
                { label: 'Open Stremio', run: function () {
                  toldNoServer = false;                 // say it again if it still hasn't started in 20 s
                  quietUntil = Date.now() + 20000;
                  window.StremioPlusShell.openStremioApp();
                } });
            } else {
              window.imdbmodToast('No streaming server on this TV. Install Stremio\'s TV app, or choose a server on your network in Settings → Streaming.');
            }
          }
        });
    }).catch(function () { /* Stremio not ready yet */ });
  }
  setInterval(checkStreamingServer, 5000);

  // Tells the shared page scripts (web/) what this platform can't do yet, so they hide it.
  window.imdbmodHost = {
    platform: 'android-tv',
    unsupported: ['downloads', 'localFiles', 'sourceDownload', 'seasonDownload', 'playerDownload', 'menuBarIcon', 'carryLogin'],
  };
})();
