(() => {
'use strict';
// Real Minecraft blocks for the map. The game itself serves its resources (blockstates, block models, textures) over
// /api/res, so the page builds every block the way the game does: blockstate -> model (with parents) -> faces with
// texture, uv, rotation, tint and culling. Resource packs therefore change the map too. No libraries.
const V = window.V = window.V || {};

const TS = 16, TILES = 64, ATLAS = TS * TILES;
// down, up, north(-z), south(+z), west(-x), east(+x)
const DIRS = [[0, -1, 0], [0, 1, 0], [0, 0, -1], [0, 0, 1], [-1, 0, 0], [1, 0, 0]];
const DIRNAME = { down: 0, up: 1, north: 2, south: 3, west: 4, east: 5 };
const OPPOSITE = [1, 0, 3, 2, 5, 4];
// the four corners of each face, in the order the game uses (so that uv rotation matches)
const FACE = [
  [[0, 0, 1], [0, 0, 0], [1, 0, 0], [1, 0, 1]],   // down
  [[0, 1, 0], [0, 1, 1], [1, 1, 1], [1, 1, 0]],   // up
  [[1, 1, 0], [1, 0, 0], [0, 0, 0], [0, 1, 0]],   // north
  [[0, 1, 1], [0, 0, 1], [1, 0, 1], [1, 1, 1]],   // south
  [[0, 1, 0], [0, 0, 0], [0, 0, 1], [0, 1, 1]],   // west
  [[1, 1, 1], [1, 0, 1], [1, 0, 0], [1, 1, 0]],   // east
];

const GRASS = 0x91BD59, FOLIAGE = 0x77AB2F, WATER = 0x3F76E4;
const NOT_SOLID = /leaves|glass|ice$|slime|honey|spawner|water|lava|portal|bars|chain|cobweb|scaffolding|vine|lantern|torch/;

let getRes = null;                     // (path) -> Promise<ArrayBuffer|null>
let onChange = () => {};
const jsonCache = new Map();
const modelCache = new Map();
const stateFiles = new Map();
const tiles = new Map();               // texture id -> { idx, promise, alpha }
let nextTile = 1;                      // tile 0 stays empty
let states = [];                       // parsed palette: { id, props, info }
let atlasCv = null, atlasCtx = null, atlasDirty = false, atlasVer = 0;
const stat = { states: 0, ready: 0, textures: 0, failed: 0, requests: 0 };

function init(opts) {
  getRes = opts.getRes;
  onChange = opts.onChange || onChange;
  atlasCv = document.createElement('canvas');
  atlasCv.width = atlasCv.height = ATLAS;
  atlasCtx = atlasCv.getContext('2d', { willReadFrequently: true });
  atlasCtx.imageSmoothingEnabled = false;
  // tile 0: a visible "missing" pattern is not wanted on a map; it stays transparent
}

// ---------- files ----------
const norm = (id) => (id.indexOf(':') < 0 ? 'minecraft:' + id : id);
function split(id) {
  const i = id.indexOf(':');
  return i < 0 ? ['minecraft', id] : [id.slice(0, i), id.slice(i + 1)];
}
function getJson(path) {
  let p = jsonCache.get(path);
  if (!p) {
    stat.requests++;
    p = getRes(path).then((buf) => (buf ? JSON.parse(new TextDecoder().decode(buf)) : null)).catch(() => null);
    jsonCache.set(path, p);
  }
  return p;
}
function loadModel(id) {
  id = norm(id);
  let p = modelCache.get(id);
  if (p) return p;
  p = (async () => {
    const [ns, path] = split(id);
    const j = await getJson('assets/' + ns + '/models/' + path + '.json');
    if (!j) return null;
    const parent = j.parent && !/^(minecraft:)?builtin\//.test(j.parent) ? await loadModel(j.parent) : null;
    return {
      textures: Object.assign({}, parent && parent.textures, j.textures),
      elements: j.elements || (parent && parent.elements) || null,
    };
  })();
  modelCache.set(id, p);
  return p;
}
function loadBlockstate(id) {
  let p = stateFiles.get(id);
  if (!p) {
    const [ns, path] = split(id);
    p = getJson('assets/' + ns + '/blockstates/' + path + '.json');
    stateFiles.set(id, p);
  }
  return p;
}

// ---------- textures (one atlas of 16x16 tiles; animated textures use their first frame) ----------
function tileOf(tex) {
  tex = norm(tex);
  let t = tiles.get(tex);
  if (t) return t;
  if (nextTile >= TILES * TILES) { t = { idx: 0, promise: Promise.resolve(), alpha: false }; tiles.set(tex, t); return t; }
  const idx = nextTile++;
  t = { idx, alpha: false, promise: null };
  tiles.set(tex, t);
  const [ns, path] = split(tex);
  stat.requests++;
  t.promise = getRes('assets/' + ns + '/textures/' + path + '.png').then(async (buf) => {
    if (!buf) { stat.failed++; return; }
    const bmp = await createImageBitmap(new Blob([buf], { type: 'image/png' }));
    const w = bmp.width, sh = Math.min(bmp.height, bmp.width);   // first frame of a strip
    const x = (idx % TILES) * TS, y = Math.floor(idx / TILES) * TS;
    atlasCtx.imageSmoothingEnabled = w > TS;
    atlasCtx.clearRect(x, y, TS, TS);
    atlasCtx.drawImage(bmp, 0, 0, w, sh, x, y, TS, TS);
    const img = atlasCtx.getImageData(x, y, TS, TS), d = img.data;
    let r = 0, g = 0, b = 0, n = 0, clear = false;
    for (let i = 0; i < d.length; i += 4) {
      if (d[i + 3] < 250) clear = true;
      if (d[i + 3] > 200) { r += d[i]; g += d[i + 1]; b += d[i + 2]; n++; }
    }
    t.alpha = clear;
    if (clear && /leaves$/.test(path)) {
      // leaves are drawn as solid blocks (like "fast" graphics): holes take a dark shade of the leaf colour
      r = n ? r / n * 0.42 : 20; g = n ? g / n * 0.5 : 40; b = n ? b / n * 0.35 : 20;
      for (let i = 0; i < d.length; i += 4) if (d[i + 3] < 200) { d[i] = r; d[i + 1] = g; d[i + 2] = b; d[i + 3] = 255; }
      atlasCtx.putImageData(img, x, y);
      t.alpha = false;
    }
    stat.textures++;
    atlasDirty = true; atlasVer++;
    bmp.close && bmp.close();
  }).catch(() => { stat.failed++; });
  return t;
}

// ---------- tints (plains colours; a resource-neutral approximation of the game's biome colours) ----------
function tintOf(id) {
  const n = id.replace(/^[^:]*:/, '');
  if (n === 'grass_block' || n === 'short_grass' || n === 'tall_grass' || n === 'fern' || n === 'large_fern' || n === 'sugar_cane' || n === 'bush') return GRASS;
  if (/^birch_leaves$/.test(n)) return 0x80A755;
  if (/^spruce_leaves$/.test(n)) return 0x619961;
  if (/^mangrove_leaves$/.test(n)) return 0x8DB127;
  if (/^(cherry|azalea|flowering_azalea|pale_oak)_leaves$/.test(n)) return 0xFFFFFF;
  if (/leaves$/.test(n) || n === 'vine') return FOLIAGE;
  if (n === 'lily_pad') return 0x208030;
  if (n === 'water' || n === 'bubble_column') return WATER;
  return 0xFFFFFF;
}

// ---------- states ----------
function parseState(str) {
  const i = str.indexOf('[');
  const id = norm(i < 0 ? str : str.slice(0, i));
  const props = {};
  if (i >= 0) for (const kv of str.slice(i + 1, str.length - 1).split(',')) { const e = kv.indexOf('='); if (e > 0) props[kv.slice(0, e)] = kv.slice(e + 1); }
  return { id, props, info: null, loading: false };
}
function setStates(from, list) {
  for (let i = 0; i < list.length; i++) states[from + i] = parseState(list[i]);
  stat.states = states.length;
}
function reset() {
  states = [];
  jsonCache.clear(); modelCache.clear(); stateFiles.clear();
}
function matchKey(key, props) {
  if (!key || key === 'normal') return true;
  for (const kv of key.split(',')) {
    const e = kv.indexOf('=');
    if (props[kv.slice(0, e)] !== kv.slice(e + 1)) return false;
  }
  return true;
}
function matchWhen(when, props) {
  if (when.OR) return when.OR.some((w) => matchWhen(w, props));
  if (when.AND) return when.AND.every((w) => matchWhen(w, props));
  for (const k of Object.keys(when)) {
    if (!String(when[k]).split('|').includes(String(props[k]))) return false;
  }
  return true;
}

// ---------- geometry ----------
function rotY(p, a) { const c = Math.cos(a), s = Math.sin(a); return [p[0] * c + p[2] * s, p[1], -p[0] * s + p[2] * c]; }
function rotX(p, a) { const c = Math.cos(a), s = Math.sin(a); return [p[0], p[1] * c - p[2] * s, p[1] * s + p[2] * c]; }
function rotAxis(p, axis, a) {
  const c = Math.cos(a), s = Math.sin(a);
  if (axis === 'x') return [p[0], p[1] * c - p[2] * s, p[1] * s + p[2] * c];
  if (axis === 'y') return [p[0] * c + p[2] * s, p[1], -p[0] * s + p[2] * c];
  return [p[0] * c - p[1] * s, p[0] * s + p[1] * c, p[2]];
}
function shadeOf(n) {
  const x2 = n[0] * n[0], y2 = n[1] * n[1], z2 = n[2] * n[2];
  return x2 * 0.6 + z2 * 0.8 + (n[1] > 0 ? y2 : y2 * 0.5);
}
function nearestDir(n) {
  let best = 0, bd = -2;
  for (let i = 0; i < 6; i++) {
    const d = n[0] * DIRS[i][0] + n[1] * DIRS[i][1] + n[2] * DIRS[i][2];
    if (d > bd) { bd = d; best = i; }
  }
  return bd > 0.99 ? best : -1;
}
function resolveTex(ref, map) {
  let guard = 0;
  while (ref && ref[0] === '#' && guard++ < 8) ref = map[ref.slice(1)];
  return ref && ref[0] !== '#' ? ref : null;
}

/** The faces of a model, turned by the blockstate rotation. Returns [{v, uv, tile, cull, shade, tint}], v in 0..1 block units. */
function bake(model, rx, ry, tint, wait) {
  const out = [];
  if (!model) return out;
  let elements = model.elements;
  if (!elements) {
    // block-entity blocks (chests, beds, signs...) have no elements: a plain box in their particle texture
    const t = resolveTex(model.textures && model.textures.particle, model.textures || {});
    if (!t) return out;
    elements = [{ from: [1, 0, 1], to: [15, 14, 15], faces: Object.fromEntries(['down', 'up', 'north', 'south', 'west', 'east'].map((d) => [d, { texture: t }])) }];
  }
  const ax = -rx * Math.PI / 180, ay = -ry * Math.PI / 180;
  for (const el of elements) {
    const f = el.from, t = el.to;
    if (!f || !t || !el.faces) continue;
    for (const dn of Object.keys(el.faces)) {
      const fc = el.faces[dn], di = DIRNAME[dn];
      if (di === undefined || !fc) continue;
      const tex = resolveTex(fc.texture, model.textures || {});
      if (!tex) continue;
      const tl = tileOf(tex);
      wait.push(tl.promise);
      let uv = fc.uv;
      if (!uv) {
        uv = di === 0 ? [f[0], 16 - t[2], t[0], 16 - f[2]]
          : di === 1 ? [f[0], f[2], t[0], t[2]]
          : di === 2 ? [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]]
          : di === 3 ? [f[0], 16 - t[1], t[0], 16 - f[1]]
          : di === 4 ? [f[2], 16 - t[1], t[2], 16 - f[1]]
          : [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]];
      }
      const corners = [[uv[0], uv[1]], [uv[0], uv[3]], [uv[2], uv[3]], [uv[2], uv[1]]];
      const rot = ((fc.rotation || 0) / 90 | 0) % 4;
      const verts = [], uvs = [];
      for (let i = 0; i < 4; i++) {
        const c = FACE[di][i];
        let p = [c[0] ? t[0] : f[0], c[1] ? t[1] : f[1], c[2] ? t[2] : f[2]];
        if (el.rotation && el.rotation.angle) {
          const o = el.rotation.origin || [8, 8, 8], a = el.rotation.angle * Math.PI / 180;
          p = [p[0] - o[0], p[1] - o[1], p[2] - o[2]];
          p = rotAxis(p, el.rotation.axis, a);
          if (el.rotation.rescale) {
            const k = 1 / Math.cos(a);
            if (el.rotation.axis !== 'x') p[0] *= k;
            if (el.rotation.axis !== 'y') p[1] *= k;
            if (el.rotation.axis !== 'z') p[2] *= k;
          }
          p = [p[0] + o[0], p[1] + o[1], p[2] + o[2]];
        }
        p = [(p[0] - 8) / 16, (p[1] - 8) / 16, (p[2] - 8) / 16];
        if (rx) p = rotX(p, ax);
        if (ry) p = rotY(p, ay);
        verts.push(p[0] + 0.5, p[1] + 0.5, p[2] + 0.5);
        const cu = corners[(i + 4 - rot) % 4];
        uvs.push(cu[0] / 16, cu[1] / 16);
      }
      let n = DIRS[di].slice();
      if (rx) n = rotX(n, ax);
      if (ry) n = rotY(n, ay);
      let cull = -1;
      if (fc.cullface) {
        const cd = DIRNAME[fc.cullface];
        if (cd !== undefined) {
          let cv = DIRS[cd].slice();
          if (rx) cv = rotX(cv, ax);
          if (ry) cv = rotY(cv, ay);
          cull = nearestDir(cv);
        }
      }
      out.push({
        v: new Float32Array(verts), uv: new Float32Array(uvs), tile: tl.idx, cull,
        shade: el.shade === false ? 1 : shadeOf(n), tint: fc.tintindex >= 0 ? tint : 0xFFFFFF,
      });
    }
  }
  return out;
}

function isFullCube(model) {
  if (!model || !model.elements) return false;
  return model.elements.some((e) => e.from && e.to && e.from[0] === 0 && e.from[1] === 0 && e.from[2] === 0
    && e.to[0] === 16 && e.to[1] === 16 && e.to[2] === 16 && !e.rotation && e.faces && Object.keys(e.faces).length === 6);
}

/** Starts resolving a state. info: { ready, alts:[[quads]...] slots, solid, water, lava } */
function resolve(idx) {
  const st = states[idx];
  if (!st) return null;
  if (st.info) return st.info;
  const info = st.info = { ready: false, failed: false, slots: [], solid: false, water: false, lava: false, cullSame: false, id: st.id };
  const n = st.id.replace(/^[^:]*:/, '');
  const wait = [];
  const done = () => { info.ready = true; stat.ready++; onChange(); };
  if (n === 'air' || n === 'cave_air' || n === 'void_air' || n === 'light' || n === 'barrier' || n === 'structure_void') { info.ready = true; info.empty = true; return info; }
  if (n === 'water' || n === 'bubble_column') {
    info.water = true; info.cullSame = true;
    info.tile = tileOf('minecraft:block/water_still');
    info.tile.promise.then(done);
    return info;
  }
  if (n === 'lava') {
    info.lava = true; info.cullSame = true;
    info.tile = tileOf('minecraft:block/lava_still');
    info.tile.promise.then(done);
    return info;
  }
  info.cullSame = /leaves|glass$|ice$|slime|honey/.test(n);
  info.solid = !NOT_SOLID.test(n);
  info.waterlogged = st.props.waterlogged === 'true';
  if (info.waterlogged) { info.wtile = tileOf('minecraft:block/water_still'); wait.push(info.wtile.promise); }
  (async () => {
    const bs = await loadBlockstate(st.id);
    if (!bs) { info.failed = true; info.empty = true; stat.failed++; return; }
    let parts = [];
    if (bs.variants) {
      for (const k of Object.keys(bs.variants)) {
        if (matchKey(k, st.props)) { const v = bs.variants[k]; parts = [Array.isArray(v) ? v : [v]]; break; }
      }
    } else if (bs.multipart) {
      for (const p of bs.multipart) {
        if (!p.when || matchWhen(p.when, st.props)) parts.push(Array.isArray(p.apply) ? p.apply : [p.apply]);
      }
    }
    const tint = tintOf(st.id);
    let full = false;
    for (const alts of parts) {
      const baked = [];
      for (const v of alts.slice(0, 4)) {
        const model = await loadModel(v.model);
        if (alts === parts[0] && baked.length === 0 && isFullCube(model)) full = true;
        baked.push(bake(model, v.x || 0, v.y || 0, tint, wait));
      }
      info.slots.push(baked);
    }
    info.solid = info.solid && full;
    if (!info.slots.length) info.empty = true;
    await Promise.all(wait);
  })().catch(() => { info.failed = true; info.empty = true; }).then(done);
  return info;
}
function ready(idx) {
  const i = resolve(idx);
  return !i || i.ready;
}
function solid(idx) {
  const st = states[idx];
  return !!(st && st.info && st.info.solid);
}

// ---------- atlas for the GL side ----------
function takeAtlas() {
  if (!atlasDirty) return null;
  atlasDirty = false;
  return atlasCv;
}

V.Blocks = {
  init, setStates, reset, resolve, ready, solid, takeAtlas, tileOf,
  TILES, TS, ATLAS, DIRS, DIRNAME, OPPOSITE,
  state: (i) => states[i],
  info: (i) => (states[i] ? states[i].info : null),
  stat,
  get atlas() { return atlasCv; },
  get atlasVer() { return atlasVer; },
  // for tests
  _bake: bake, _parse: parseState,
};
})();
