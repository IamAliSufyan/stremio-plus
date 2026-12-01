// iOS app's part of the page (runs before Stremio and the shared scripts in web/).
(function () {
  if (window.imdbmodHost) return;

  // Makes this app look like Stremio's desktop shell to Stremio's page, so the page plays video
  // through the app's mpv player (ShellBridge.swift). Stremio's scripts check for
  // window.chrome.webview once when they load.
  var listeners = [];
  window.chrome = window.chrome || {};
  window.chrome.webview = {
    postMessage: function (message) {
      window.webkit.messageHandlers.shell.postMessage(typeof message === 'string' ? message : JSON.stringify(message));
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

  // Tells the shared page scripts (web/) which platform this is and what it can't do.
  window.imdbmodHost = {
    platform: 'ios',
    unsupported: ['menuBarIcon', 'carryLogin', 'showInFolder', 'trash'],
  };
})();
