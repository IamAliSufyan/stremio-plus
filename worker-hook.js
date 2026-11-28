// Prepended to Stremio's worker.js. Reads imdbRating from the catalog/meta
// responses Stremio already loads and shares them with the page.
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
})();
