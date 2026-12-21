(() => {
'use strict';
// Textures drawn by code: block tiles (from the block name and the game's own map colour) and player/mob skins.
// Nothing here comes from the game's resource packs: it is a small, original pixel style.

const T = 16;          // tile size in pixels
const COLS = 16;       // tiles per atlas row

function hash(x, y, s) {
  let h = (x * 374761393 + y * 668265263 + s * 2147483647) | 0;
  h = (h ^ (h >>> 13)) * 1274126177 | 0;
  return ((h ^ (h >>> 16)) >>> 0) / 4294967295;
}
const clamp8 = (v) => (v < 0 ? 0 : v > 255 ? 255 : v | 0);
function rgbOf(c) { return [(c >> 16) & 255, (c >> 8) & 255, c & 255]; }
function mix(a, b, t) { return [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t]; }
function shade(c, k) { return [c[0] * k, c[1] * k, c[2] * k]; }

const ORE = {
  coal: [38, 38, 42], iron: [216, 175, 147], gold: [252, 238, 77], diamond: [92, 219, 213], redstone: [220, 30, 30],
  lapis: [38, 82, 190], emerald: [23, 221, 98], copper: [224, 130, 90], quartz: [235, 228, 220], debris: [110, 70, 60],
};

// Draws one 16x16 tile into ImageData-like pixel array px (RGBA, 16*16*4). kind: 0 top, 1 side, 2 bottom.
function paint(px, name, rgb, kind) {
  const base = rgbOf(rgb);
  const n = name;
  const put = (x, y, c, a) => {
    const i = (y * T + x) * 4;
    px[i] = clamp8(c[0]); px[i + 1] = clamp8(c[1]); px[i + 2] = clamp8(c[2]); px[i + 3] = a == null ? 255 : a;
  };
  const noise = (amp, seed, col) => {
    for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
      const k = 1 + (hash(x, y, seed) - 0.5) * amp;
      put(x, y, shade(col, k));
    }
  };
  const has = (s) => n.indexOf(s) >= 0;
  const seed = n.length * 31 + n.charCodeAt(0) * 7 + n.charCodeAt(n.length - 1);

  if (n === 'water') {
    for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
      const k = 1 + (hash(x >> 1, y >> 1, 5) - 0.5) * 0.18;
      put(x, y, shade([58, 110, 220], k), 190);
    }
    return;
  }
  if (n === 'lava') {
    for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
      const k = hash(x >> 1, y >> 1, 9);
      put(x, y, mix([200, 70, 10], [255, 200, 60], k));
    }
    return;
  }
  if (n === 'grass_block' || n === 'mycelium' || n === 'podzol' || n === 'dirt_path') {
    const dirt = [121, 85, 58];
    const green = n === 'grass_block' ? [96, 156, 62] : n === 'mycelium' ? [120, 100, 120] : n === 'podzol' ? [96, 66, 34] : [148, 122, 65];
    if (kind === 0) { noise(0.22, seed, green); return; }
    if (kind === 2) { noise(0.25, seed, dirt); return; }
    noise(0.25, seed, dirt);
    for (let x = 0; x < T; x++) {
      const depth = 3 + Math.floor(hash(x, 0, seed) * 3);
      for (let y = 0; y < depth; y++) put(x, y, shade(green, 1 + (hash(x, y, seed + 3) - 0.5) * 0.22));
    }
    return;
  }
  if (has('_log') || has('_stem') || n === 'bamboo_block' || (has('_wood') && !has('wood_')) || has('hyphae')) {
    if (kind !== 1) {
      for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
        const d = Math.max(Math.abs(x - 7.5), Math.abs(y - 7.5));
        const ring = d > 6.2 ? 0.7 : (Math.floor(d) % 2 === 0 ? 1.0 : 0.88);
        put(x, y, shade(mix(base, [190, 160, 110], 0.55), ring * (1 + (hash(x, y, seed) - 0.5) * 0.08)));
      }
    } else {
      for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
        const k = 0.78 + hash(x, 0, seed) * 0.34 + (hash(x, y, seed + 1) - 0.5) * 0.1;
        put(x, y, shade(base, k));
      }
    }
    return;
  }
  if (has('leaves') || n === 'azalea_leaves' || n === 'moss_block') {
    for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
      const r = hash(x, y, seed);
      const k = r < 0.22 ? 0.55 : r > 0.82 ? 1.2 : 0.9 + r * 0.2;
      put(x, y, shade(base, k));
    }
    return;
  }
  if (has('planks') || has('_slab') && has('plank') || n === 'bamboo_planks') {
    for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
      const row = y >> 2;
      const edge = (y & 3) === 3 ? 0.78 : 1;
      const joint = ((x + row * 5) % 16 === 0) ? 0.82 : 1;
      put(x, y, shade(base, edge * joint * (1 + (hash(x, y >> 1, seed + row) - 0.5) * 0.12)));
    }
    return;
  }
  if (has('cobble') || has('mossy_stone_brick') || has('stone_brick') || n === 'bricks' || has('_bricks')) {
    const brick = n === 'bricks' || has('_bricks') || has('stone_brick');
    for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
      let k = 1 + (hash(x, y, seed) - 0.5) * 0.16;
      if (brick) {
        const row = y >> 2, off = (row & 1) * 4;
        if ((y & 3) === 3 || ((x + off) & 7) === 7) k *= 0.72;
      } else {
        const cx = (x + ((y >> 2) & 1) * 3) % 8, cy = y % 6;
        if (cx === 7 || cy === 5) k *= 0.68;
        k *= 0.88 + hash(x >> 2, y >> 2, seed + 4) * 0.24;
      }
      put(x, y, shade(base, k));
    }
    return;
  }
  if (n.endsWith('_ore') || n === 'ancient_debris') {
    const deep = n.startsWith('deepslate_');
    const host = deep ? [88, 88, 94] : [128, 128, 128];
    noise(0.18, seed, host);
    let kind2 = n.replace('deepslate_', '').replace('nether_', '').replace('_ore', '');
    let oc = ORE[kind2] || base;
    for (let b = 0; b < 7; b++) {
      const bx = 1 + Math.floor(hash(b, 1, seed) * 12), by = 1 + Math.floor(hash(b, 2, seed) * 12);
      for (let dy = 0; dy < 2; dy++) for (let dx = 0; dx < 2; dx++) {
        if (hash(bx + dx, by + dy, seed + 8) > 0.2) put(bx + dx, by + dy, shade(oc, 0.9 + hash(dx, dy, b) * 0.2));
      }
    }
    return;
  }
  if (has('sand') && !has('stone')) { noise(0.14, seed, base); return; }
  if (n === 'sandstone' || n === 'red_sandstone' || has('cut_sandstone')) {
    noise(0.08, seed, base);
    if (kind === 1) for (let x = 0; x < T; x++) { put(x, 3, shade(base, 0.82)); put(x, 12, shade(base, 0.86)); }
    return;
  }
  if (n === 'snow' || n === 'snow_block' || n === 'powder_snow') { noise(0.05, seed, [244, 248, 252]); return; }
  if (has('ice')) { noise(0.1, seed, [150, 190, 240]); return; }
  if (n === 'glass' || has('glass')) {
    for (let y = 0; y < T; y++) for (let x = 0; x < T; x++) {
      const edge = x === 0 || y === 0 || x === 15 || y === 15;
      put(x, y, edge ? [210, 240, 245] : [190, 225, 240], edge ? 230 : 90);
    }
    return;
  }
  if (n === 'bedrock') { noise(0.7, seed, [70, 70, 74]); return; }
  if (n === 'gravel') { noise(0.6, seed, [135, 130, 128]); return; }
  if (has('dirt') || n === 'farmland' || n === 'mud' || n === 'clay' || has('terracotta')) { noise(0.25, seed, base); return; }
  if (has('stone') || has('deepslate') || has('tuff') || has('andesite') || has('diorite') || has('granite') || has('basalt') || has('netherrack') || has('calcite')) {
    noise(0.2, seed, base);
    for (let i = 0; i < 6; i++) put(Math.floor(hash(i, 3, seed) * 16), Math.floor(hash(i, 4, seed) * 16), shade(base, 0.8));
    return;
  }
  if (n === 'crafting_table') {
    noise(0.1, seed, [150, 110, 62]);
    if (kind === 0) for (let i = 0; i < T; i++) { put(i, 0, [90, 60, 30]); put(i, 15, [90, 60, 30]); put(0, i, [90, 60, 30]); put(15, i, [90, 60, 30]); put(i, 7, [70, 50, 30]); put(7, i, [70, 50, 30]); }
    return;
  }
  if (n === 'furnace' || n === 'blast_furnace') {
    noise(0.16, seed, [125, 125, 125]);
    if (kind === 1) for (let y = 7; y < 13; y++) for (let x = 4; x < 12; x++) put(x, y, y > 10 ? [240, 150, 40] : [40, 40, 40]);
    return;
  }
  noise(0.14, seed, base);
}

// ---- block atlas: three tiles (top, side, bottom) per block id; id 0 is "unknown", the white tile is last ----
function buildAtlas(pal, into) {
  // a fixed size, so that the texture coordinates of old tiles never change when the palette grows
  const rows = 48;
  const canvas = into ? into.canvas : document.createElement('canvas');
  if (!into) { canvas.width = COLS * T; canvas.height = rows * T; }
  const ctx = canvas.getContext('2d');
  const img = ctx.createImageData(T, T);
  const from = into ? into.done : 0;
  for (let id = from; id < pal.length && id < 250; id++) {
    const entry = pal[id] || ['unknown', 0x808080];
    for (let k = 0; k < 3; k++) {
      img.data.fill(0);
      paint(img.data, entry[0], entry[1], k);
      const ti = id * 3 + k;
      ctx.putImageData(img, (ti % COLS) * T, Math.floor(ti / COLS) * T);
    }
  }
  // the last tile is plain white, for flat coloured things
  ctx.fillStyle = '#fff';
  ctx.fillRect((COLS - 1) * T, (rows - 1) * T, T, T);
  return { canvas, done: Math.min(pal.length, 250), cols: COLS, rows, size: T };
}

// ---- skins (64x64, the usual player layout) ----
function rect(ctx, x, y, w, h, c) { ctx.fillStyle = c; ctx.fillRect(x, y, w, h); }
function speckle(ctx, x, y, w, h, c, a, seed) {
  for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) {
    if (hash(x + i, y + j, seed) < a) { ctx.fillStyle = c; ctx.fillRect(x + i, y + j, 1, 1); }
  }
}

// Paints the six faces of a box whose layout starts at (u, v) with width w, height h, depth d.
function faces(u, v, w, h, d) {
  return {
    top: [u + d, v, w, d], bottom: [u + d + w, v, w, d],
    right: [u, v + d, d, h], front: [u + d, v + d, w, h], left: [u + d + w, v + d, d, h], back: [u + 2 * d + w, v + d, w, h],
  };
}

const SKINS = {
  survivor: { skin: '#c68e6b', hair: '#4a3020', shirt: '#2fa8c9', pants: '#3b4aa8', shoe: '#555a60' },
  soldier: { skin: '#c68e6b', hair: '#2c2c30', shirt: '#9aa4ad', pants: '#5f6a74', shoe: '#3a3f45' },
  archer: { skin: '#d2a07c', hair: '#6b4a22', shirt: '#4c9a52', pants: '#5b4a30', shoe: '#3a2f20' },
  worker: { skin: '#c68e6b', hair: '#5a3a1a', shirt: '#e0a23a', pants: '#6b5b3d', shoe: '#4a3a28' },
  owner: { skin: '#e2b08a', hair: '#e0c05a', shirt: '#7468ff', pants: '#2c2f55', shoe: '#2a2a2a' },
  zombie: { skin: '#5f8f5a', hair: '#3f6a3c', shirt: '#2f7f9a', pants: '#3a3a8a', shoe: '#2a2a40', eyes: '#101010' },
  skeleton: { skin: '#d8d8d0', hair: '#c8c8c0', shirt: '#d0d0c8', pants: '#c0c0b8', shoe: '#b0b0a8', eyes: '#202020' },
  generic: { skin: '#8a5fb0', hair: '#6a4590', shirt: '#7a50a0', pants: '#5a3a80', shoe: '#3a2a50', eyes: '#f0f0f0' },
};

function paintSkin(ctx, ox, oy, s, seed) {
  const P = (x, y, w, h, c) => rect(ctx, ox + x, oy + y, w, h, c);
  // head (0,0) 8x8x8: top, bottom, right, front, left, back
  P(0, 0, 32, 16, s.skin);
  P(8, 0, 8, 8, s.hair);
  P(16, 0, 8, 8, s.hair);
  P(0, 8, 8, 4, s.hair); P(16, 8, 8, 4, s.hair); P(24, 8, 8, 8, s.hair);   // hair on the sides and back
  P(8, 8, 8, 3, s.hair);                                                    // fringe on the front
  P(9, 12, 2, 2, '#ffffff'); P(13, 12, 2, 2, '#ffffff');                    // eyes
  P(10, 12, 1, 2, s.eyes || '#3a4fa0'); P(13, 12, 1, 2, s.eyes || '#3a4fa0');
  P(10, 15, 4, 1, shadeCss(s.skin, 0.72));                                  // mouth
  speckle(ctx, ox, oy, 32, 16, shadeCss(s.skin, 0.85), 0.15, seed);
  // body (16,16) 8x12x4 -> 24 wide, 16 tall
  P(16, 16, 24, 16, s.shirt);
  speckle(ctx, ox + 16, oy + 16, 24, 16, shadeCss(s.shirt, 0.82), 0.12, seed + 1);
  // right leg (0,16), left leg (16,48) 4x12x4
  P(0, 16, 16, 16, s.pants); P(0, 28, 16, 4, s.shoe); P(4, 16, 8, 4, s.pants);
  P(16, 48, 16, 16, s.pants); P(16, 60, 16, 4, s.shoe);
  // right arm (40,16), left arm (32,48) 4x12x4: sleeve on top, skin below
  P(40, 16, 16, 16, s.shirt); P(40, 26, 16, 6, s.skin);
  P(32, 48, 16, 16, s.shirt); P(32, 58, 16, 6, s.skin);
  speckle(ctx, ox + 40, oy + 16, 16, 16, shadeCss(s.shirt, 0.85), 0.1, seed + 2);
}

function shadeCss(css, k) {
  const c = parseInt(css.slice(1), 16);
  const r = clamp8(((c >> 16) & 255) * k), g = clamp8(((c >> 8) & 255) * k), b = clamp8((c & 255) * k);
  return 'rgb(' + r + ',' + g + ',' + b + ')';
}

// A 256x256 sheet with sixteen 64x64 skins (4 x 4) and a white patch in the last corner.
function buildSkins() {
  const canvas = document.createElement('canvas');
  canvas.width = canvas.height = 256;
  const ctx = canvas.getContext('2d');
  const names = Object.keys(SKINS);
  const slot = {};
  names.forEach((nm, i) => {
    slot[nm] = i;
    paintSkin(ctx, (i % 4) * 64, Math.floor(i / 4) * 64, SKINS[nm], 100 + i * 17);
  });
  ctx.fillStyle = '#fff';
  ctx.fillRect(252, 252, 4, 4);
  return { canvas, slot, white: [253 / 256, 253 / 256], size: 256 };
}

window.V = window.V || {};
window.V.Tex = { buildAtlas, buildSkins, faces, hash, SKINS };
})();
