// Prepended to Stremio's worker.js. Reads imdbRating from the catalog/meta
// responses Stremio already loads and shares them with the page. Also shares
// the player's current download link (see downloads.js).
(function () {
  var channel = new BroadcastChannel('imdb-mod');
  var originalFetch = self.fetch;
  self.fetch = function () {
    var promise = originalFetch.apply(this, arguments);
    promise.then(function (response) {
      if (!/\/(catalog|meta)\//.test(response.url)) return;
      response.clone().json().then(function (body) {
        var items = body.metas || (body.meta ? [body.meta] : []);
        var ratings = {};
        items.forEach(function (m) {
          if (m && m.id && m.imdbRating) ratings[m.id] = m.imdbRating;
        });
        channel.postMessage(ratings);
      }).catch(function () {});
    }).catch(function () {});
    return promise;
  };

  // The worker sends Stremio's state to the page. When it's the player's state,
  // share the current stream's download link (Stremio computes it for every
  // stream type) with the mod's download button.
  var playerChannel = new BroadcastChannel('imdb-mod-player');
  var originalPost = self.postMessage;
  var last = '';
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  self.postMessage = function (message) {
    try {
      var data = message && message.response && message.response.result && message.response.result.data;
      var stream = data && data.selected && data.selected.stream;
      if (stream) {
        var links = stream.deepLinks && stream.deepLinks.externalPlayer;
        var meta = data.metaItem && data.metaItem.content;
        var title = (meta && meta.name) || stream.title || stream.name || '';
        var info = data.seriesInfo;
        if (info && info.season != null && info.episode != null) title += ' S' + pad(info.season) + 'E' + pad(info.episode);
        var payload = { url: (links && links.download) || null, title: title, poster: (meta && meta.poster) || null };
        var key = JSON.stringify(payload);
        if (key !== last) { last = key; playerChannel.postMessage(payload); }
      }
    } catch (e) {}
    return originalPost.apply(self, arguments);
  };
})();
