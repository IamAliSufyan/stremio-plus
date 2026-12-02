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

  // The app starts Stremio's streaming server (127.0.0.1:11470) when it opens, which takes a few
  // seconds (longer the first time, when it downloads it). While it's the selected server and
  // Stremio still thinks it's offline, ask Stremio to check again once it answers.
  var LOCAL_SERVER = 'http://127.0.0.1:11470/';
  var lastReload = 0;
  setInterval(function () {
    var core = window.core;
    if (!core || typeof core.getState !== 'function' || Date.now() - lastReload < 5000) return;
    Promise.resolve(core.getState('streaming_server')).then(function (state) {
      if (!state || !state.selected || state.selected.transportUrl !== LOCAL_SERVER) return;
      if (!state.settings || state.settings.type !== 'Err') return;
      return fetch(LOCAL_SERVER + 'settings', { cache: 'no-store' }).then(function (r) {
        if (!r.ok) return;
        lastReload = Date.now();
        core.dispatch({ action: 'StreamingServer', args: { action: 'Reload' } });
      }, function () {});
    }).catch(function () {});
  }, 2000);

  // Tells the shared page scripts (web/) which platform this is and what it can't do.
  window.imdbmodHost = {
    platform: 'ios',
    // Downloads always go to the app's own folder (Files › On My iPhone › Stremio Plus), and a
    // torrent download pauses while the app is closed, so no folder picker and no "keeps going" note.
    // The app's ffmpeg (MPVKit, LGPL build) has no dynaudnorm or other compressor, so no night mode.
    unsupported: ['menuBarIcon', 'carryLogin', 'showInFolder', 'trash', 'chooseFolder', 'backgroundDownloads', 'nightMode', 'dialogueBoost'],
    // The player's back and forward 10 s buttons (features.js): straight to mpv, the way Stremio's
    // page sends its own player commands.
    seek: function (seconds) {
      window.chrome.webview.postMessage({ type: 6, args: ['mpv-command', ['seek', String(seconds), 'relative']] });
    },
    // The player's brightness slider (features.js): sets the screen's brightness (0 to 1) and
    // answers with it; without a value it only answers. The app puts it back when the player closes.
    brightness: function (value) {
      return new Promise(function (resolve) {
        var id = ++brightnessCalls;
        brightnessReplies[id] = resolve;
        window.chrome.webview.postMessage({ type: 6, args: ['imdbmod-brightness', { id: id, value: value == null ? null : value }] });
      });
    },
  };
  var brightnessCalls = 0, brightnessReplies = {};
  window.__plusBrightness = function (id, value) {
    var resolve = brightnessReplies[id];
    delete brightnessReplies[id];
    if (resolve) resolve(value);
  };
})();
