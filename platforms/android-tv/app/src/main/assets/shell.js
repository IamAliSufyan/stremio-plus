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

  // Tells the shared page scripts (web/) what this platform can't do yet, so they hide it.
  window.imdbmodHost = {
    platform: 'android-tv',
    unsupported: ['downloads', 'localFiles', 'sourceDownload', 'seasonDownload', 'playerDownload', 'menuBarIcon', 'carryLogin'],
  };
})();
