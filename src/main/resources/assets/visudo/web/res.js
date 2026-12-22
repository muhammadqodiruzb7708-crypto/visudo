'use strict';
// Reads the game's own resource files (block states, models, textures) for the 3D map. The page key goes in the header.
(function () {
  window.VCBytes = async function (path) {
    const r = await fetch(path, { headers: { 'X-Token': VC.token } });
    if (!r.ok) return null;
    return r.arrayBuffer();
  };
})();
