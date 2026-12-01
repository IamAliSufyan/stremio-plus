// iOS app's part of the page (runs before Stremio and the shared scripts in web/):
// tells the shared scripts which platform this is and what it can't do.
(function () {
  if (window.imdbmodHost) return;
  window.imdbmodHost = {
    platform: 'ios',
    unsupported: ['menuBarIcon', 'carryLogin', 'showInFolder', 'trash'],
  };
})();
