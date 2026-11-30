// Prepended to Stremio's worker.js. Reads imdbRating from the catalog/meta
// responses Stremio already loads and shares them with the page. Also shares
// the player's current download link (see downloads.js).
(function () {
  var channel = new BroadcastChannel('imdb-mod');
  var infoChannel = new BroadcastChannel('imdb-mod-info');
  var originalFetch = self.fetch;
  self.fetch = function () {
    var promise = originalFetch.apply(this, arguments);
    promise.then(function (response) {
      if (!/\/(catalog|meta)\//.test(response.url)) return;
      response.clone().json().then(function (body) {
        var items = body.metas || (body.meta ? [body.meta] : []);
        var ratings = {};
        var info = {};                              // id -> [genres, year], for the Library filters
        items.forEach(function (m) {
          if (!m || !m.id) return;
          if (m.imdbRating) ratings[m.id] = m.imdbRating;
          var genres = Array.isArray(m.genres) ? m.genres : Array.isArray(m.genre) ? m.genre : [];
          var year = parseInt(m.year || m.releaseInfo, 10);
          if (genres.length || year) info[m.id] = [genres.slice(0, 6), year || 0];
        });
        channel.postMessage(ratings);
        infoChannel.postMessage(info);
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
  var streamsChannel = new BroadcastChannel('imdb-mod-streams');
  var lastStreams = '';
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
      // Movie / episode page: share each source's download link, keyed by the
      // link Stremio puts on the source row, for the download buttons there.
      if (data && Array.isArray(data.streams) && data.selected && data.selected.streamPath) {
        var links2 = {};
        data.streams.forEach(function (group) {
          var list = group && group.content && group.content.type === 'Ready' ? group.content.content : [];
          (list || []).forEach(function (s) {
            var d = s && s.deepLinks;
            if (d && d.player && d.externalPlayer && d.externalPlayer.download) links2[d.player] = d.externalPlayer.download;
          });
        });
        // The title page's meta: "metaItem" in current Stremio, "metaItems" in older versions.
        var metaReady = (data.metaItems || (data.metaItem ? [data.metaItem] : [])).map(function (m) { return m && m.content && m.content.type === 'Ready' ? m.content.content : null; })
          .filter(Boolean)[0];
        var name = (metaReady && metaReady.name) || '';
        var parts = String(data.selected.streamPath.id || '').split(':');
        if (parts.length >= 3 && /^\d+$/.test(parts[parts.length - 2])) name += ' S' + pad(+parts[parts.length - 2]) + 'E' + pad(+parts[parts.length - 1]);
        var payload2 = { title: name, poster: (metaReady && metaReady.poster) || null, links: links2 };
        var key2 = JSON.stringify(payload2);
        if (key2 !== lastStreams) { lastStreams = key2; streamsChannel.postMessage(payload2); }
      }
    } catch (e) {}
    return originalPost.apply(self, arguments);
  };
})();
