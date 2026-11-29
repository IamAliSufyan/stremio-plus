// The helper's system-specific code, picked by the system it runs on.
// To add a platform, add a file with the same exports as mac.js and list it here.
const byPlatform = { darwin: './mac' };

const file = byPlatform[process.platform];
if (!file) throw new Error(`Stremio Plus helper doesn't support ${process.platform} yet.`);
module.exports = require(file);
