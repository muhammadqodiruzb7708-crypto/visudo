(() => {
'use strict';
// A small WebGL renderer for the explored map: terrain as blocks (top and side faces from the column data the game
// sends), water, an orbit camera, picking on the ground, and a place for units (see ents.js). No libraries.
const V = window.V = window.V || {};
const NONE = -32768;

// ---------- 4x4 matrices (column-major, like WebGL wants) ----------
const M = {
  persp(fovy, aspect, n, f) {
    const t = 1 / Math.tan(fovy / 2), o = new Float32Array(16);
    o[0] = t / aspect; o[5] = t; o[10] = (f + n) / (n - f); o[11] = -1; o[14] = 2 * f * n / (n - f);
    return o;
  },
  look(ex, ey, ez, cx, cy, cz) {
    let fx = cx - ex, fy = cy - ey, fz = cz - ez;
    let l = Math.hypot(fx, fy, fz) || 1; fx /= l; fy /= l; fz /= l;
    let sx = fy * 0 - fz * 1, sy = fz * 0 - fx * 0, sz = fx * 1 - fy * 0; // f x up(0,1,0)
    l = Math.hypot(sx, sy, sz) || 1; sx /= l; sy /= l; sz /= l;
    const ux = sy * fz - sz * fy, uy = sz * fx - sx * fz, uz = sx * fy - sy * fx;
    const o = new Float32Array(16);
    o[0] = sx; o[4] = sy; o[8] = sz; o[1] = ux; o[5] = uy; o[9] = uz; o[2] = -fx; o[6] = -fy; o[10] = -fz;
    o[12] = -(sx * ex + sy * ey + sz * ez); o[13] = -(ux * ex + uy * ey + uz * ez); o[14] = fx * ex + fy * ey + fz * ez; o[15] = 1;
    return o;
  },
  mul(a, b) {
    const o = new Float32Array(16);
    for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) {
      o[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3];
    }
    return o;
  },
  inv(m) {
    const inv = new Float64Array(16);
    inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10];
    inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10];
    inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9];
    inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9];
    inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10];
    inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10];
    inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9];
    inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9];
    inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6];
    inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6];
    inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5];
    inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5];
    inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6];
    inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6];
    inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5];
    inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5];
    let det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12];
    if (!det) return null;
    det = 1 / det;
    const o = new Float32Array(16);
    for (let i = 0; i < 16; i++) o[i] = inv[i] * det;
    return o;
  },
};
V.M = M;

// ---------- shaders ----------
const VS = `
attribute vec3 aPos; attribute vec2 aUv; attribute vec3 aCol;
uniform mat4 uVP;
varying vec2 vUv; varying vec3 vCol; varying vec3 vWorld;
void main() { vUv = aUv; vCol = aCol; vWorld = aPos; gl_Position = uVP * vec4(aPos, 1.0); }`;
const FS = `
precision mediump float;
uniform sampler2D uTex;
uniform vec3 uCam; uniform vec3 uFog; uniform vec2 uFogRange; uniform float uAlpha; uniform float uUseVis;
uniform vec3 uVis[24]; uniform float uVisN;
varying vec2 vUv; varying vec3 vCol; varying vec3 vWorld;
void main() {
  vec4 t = texture2D(uTex, vUv);
  if (t.a < 0.04) discard;
  vec3 c = t.rgb * vCol;
  if (uUseVis > 0.5) {
    // fog of war: what no unit sees right now is dim and greenish, like in a strategy game
    float vis = 0.0;
    for (int i = 0; i < 24; i++) {
      if (float(i) >= uVisN) break;
      float d = length(vWorld.xz - uVis[i].xy);
      vis = max(vis, 1.0 - smoothstep(uVis[i].z - 7.0, uVis[i].z, d));
    }
    float g = dot(c, vec3(0.30, 0.59, 0.11));
    vec3 dim = mix(vec3(g), c, 0.35) * vec3(0.34, 0.50, 0.36);
    c = mix(dim, c, vis);
  }
  float dist = length(vWorld - uCam);
  float f = clamp((dist - uFogRange.x) / (uFogRange.y - uFogRange.x), 0.0, 1.0);
  c = mix(c, uFog, f);
  gl_FragColor = vec4(c, t.a * uAlpha);
}`;
const LVS = `
attribute vec3 aPos; attribute vec4 aCol;
uniform mat4 uVP; varying vec4 vCol;
void main() { vCol = aCol; gl_Position = uVP * vec4(aPos, 1.0); }`;
const LFS = `precision mediump float; varying vec4 vCol; void main() { gl_FragColor = vCol; }`;

const B = V.Blocks;
let gl = null, canvas = null;
let progT = null, progL = null, U = {}, UL = {};
let atlasTex = null, skinTex = null, atlasAt = 0;
let quadIndex = null;
const chunks = new Map();
let pal = [];
let palWater = new Uint8Array(256);
const queue = [];
let wake = false;
let vp = new Float32Array(16), vpInv = null, camPos = [0, 0, 0];
let W = 1, H = 1, dpr = 1;
const cam = { tx: 0, ty: 64, tz: 0, yaw: 0.6, pitch: 0.98, dist: 60, gx: 0, gy: 64, gz: 0, gyaw: 0.6, gpitch: 0.98, gdist: 60 };
const stat = { chunks: 0, quads: 0, drawn: 0, meshMs: 0, waiting: 0, built: 0 };
const SKY = [0.055, 0.085, 0.07];
const WATER_TOP = 0.89;

function compile(type, src) {
  const s = gl.createShader(type);
  gl.shaderSource(s, src);
  gl.compileShader(s);
  if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s));
  return s;
}
function program(vs, fs, attribs) {
  const p = gl.createProgram();
  gl.attachShader(p, compile(gl.VERTEX_SHADER, vs));
  gl.attachShader(p, compile(gl.FRAGMENT_SHADER, fs));
  attribs.forEach((a, i) => gl.bindAttribLocation(p, i, a));
  gl.linkProgram(p);
  if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
  return p;
}
function uniforms(p, names) {
  const o = {};
  names.forEach((n) => { o[n] = gl.getUniformLocation(p, n); });
  return o;
}

function init(cv) {
  canvas = cv;
  try {
    gl = cv.getContext('webgl', { antialias: true, alpha: false, powerPreference: 'high-performance', preserveDrawingBuffer: !!window.__VC_SHOT }) || cv.getContext('experimental-webgl');
  } catch (e) { gl = null; }
  if (!gl) return false;
  progT = program(VS, FS, ['aPos', 'aUv', 'aCol']);
  U = uniforms(progT, ['uVP', 'uTex', 'uCam', 'uFog', 'uFogRange', 'uAlpha', 'uUseVis', 'uVis', 'uVisN']);
  progL = program(LVS, LFS, ['aPos', 'aCol']);
  UL = uniforms(progL, ['uVP']);
  // one index pattern for any number of quads (at most 16384 per buffer)
  const idx = new Uint16Array(16384 * 6);
  for (let q = 0; q < 16384; q++) {
    const b = q * 4, o = q * 6;
    idx[o] = b; idx[o + 1] = b + 1; idx[o + 2] = b + 2; idx[o + 3] = b; idx[o + 4] = b + 2; idx[o + 5] = b + 3;
  }
  quadIndex = gl.createBuffer();
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, quadIndex);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, idx, gl.STATIC_DRAW);
  atlasTex = gl.createTexture();
  skinTex = gl.createTexture();
  const skins = V.Tex.buildSkins();
  V.skins = skins;
  gl.bindTexture(gl.TEXTURE_2D, skinTex);
  gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, skins.canvas);
  nearest();
  // an empty atlas until the first textures arrive
  gl.bindTexture(gl.TEXTURE_2D, atlasTex);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array([0, 0, 0, 0]));
  nearest();
  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);
  if (V.Ents) V.Ents.init(gl, { quadIndex, skins });
  return true;
}
function nearest() {
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
}
function uploadAtlas(cv) {
  gl.bindTexture(gl.TEXTURE_2D, atlasTex);
  gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, cv);
  nearest();
}

function resize(w, h, ratio) {
  W = Math.max(1, w); H = Math.max(1, h); dpr = ratio || 1;
  canvas.width = Math.round(W * dpr);
  canvas.height = Math.round(H * dpr);
}

// ---------- the palettes and the chunks ----------
// pal: block names with a map colour (minimap, water flag). States: full block states with properties (the mesher).
function setPalette(from, entries) {
  for (let i = 0; i < entries.length; i++) pal[from + i] = entries[i];
  for (let i = 0; i < pal.length; i++) palWater[i] = pal[i] && pal[i][0] === 'water' ? 1 : 0;
}
function setStates(from, list) {
  B.setStates(from, list);
  wake = true;
}
function resetWorld() {
  for (const ch of chunks.values()) freeMesh(ch);
  chunks.clear();
  queue.length = 0;
  pal = [];
  palWater = new Uint8Array(256);
  B.reset();
}
const key = (cx, cz) => cx + ',' + cz;
function b64(s) {
  const bin = atob(s), o = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) o[i] = bin.charCodeAt(i);
  return o;
}
function i16(s) {
  const hb = b64(s), h = new Int16Array(256);
  for (let i = 0; i < 256; i++) h[i] = (hb[i * 2] << 8 | hb[i * 2 + 1]) << 16 >> 16;
  return h;
}
async function inflate(u8) {
  const stream = new Blob([u8]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
  return new Uint8Array(await new Response(stream).arrayBuffer());
}
// the visible blocks of a chunk: for each of the 256 columns a count, then (distance down from the previous block, state) pairs
function decodeBlocks(ch, buf) {
  const h = ch.h;
  let p = 0, y0 = 1e9, y1 = -1e9;
  const rd = () => { let v = 0, s = 0, b; do { b = buf[p++]; v |= (b & 127) << s; s += 7; } while (b & 128); return v; };
  const ys = [], ss = [], cs = [], used = new Set();
  for (let c = 0; c < 256; c++) {
    const n = rd();
    let y = h[c];
    for (let k = 0; k < n; k++) {
      y -= rd();
      const s = rd();
      ys.push(y); ss.push(s); cs.push(c); used.add(s);
      if (y < y0) y0 = y;
      if (y > y1) y1 = y;
    }
  }
  if (!ys.length) { ch.dense = null; ch.used = used; return; }
  const dense = new Uint16Array((y1 - y0 + 1) * 256);
  for (let i = 0; i < ys.length; i++) dense[(ys[i] - y0) * 256 + cs[i]] = ss[i] + 1;
  ch.dense = dense; ch.y0 = y0; ch.y1 = y1; ch.used = used;
}
function addChunks(list) {
  for (const c of list) {
    const k = key(c.x, c.z);
    let ch = chunks.get(k);
    if (!ch) { ch = { cx: c.x, cz: c.z, parts: [], water: [], minY: 0, maxY: 0, dirty: true, dense: null, used: new Set(), serial: 0 }; chunks.set(k, ch); }
    ch.h = i16(c.h);
    ch.g = c.g ? i16(c.g) : ch.h;
    ch.t = b64(c.t); ch.u = b64(c.u); ch.w = b64(c.w);
    const serial = ++ch.serial;
    if (c.b) {
      inflate(b64(c.b)).then((buf) => {
        if (ch.serial !== serial) return;
        decodeBlocks(ch, buf);
        ch.dirty = true;
        enqueue(ch);
        for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
          const n = chunks.get(key(c.x + dx, c.z + dz));
          if (n) { n.dirty = true; enqueue(n); }
        }
      }).catch(() => { /* a broken chunk stays empty */ });
    }
  }
}
function enqueue(ch) { if (!ch.queued) { ch.queued = true; queue.push(ch); } }

function freeMesh(ch) {
  for (const p of ch.parts) gl.deleteBuffer(p.buf);
  for (const p of ch.water) gl.deleteBuffer(p.buf);
  ch.parts = []; ch.water = [];
}

// the top of the block column at (x, z) that a walker would stand on (a tree is skipped, water counts as its surface)
function colAt(x, z) {
  const ch = chunks.get(key(x >> 4, z >> 4));
  if (!ch || !ch.h) return null;
  const i = (z & 15) * 16 + (x & 15);
  const h = ch.h[i];
  if (h === NONE) return null;
  const water = palWater[ch.t[i]] === 1;
  return { h: water ? h : ch.g[i], water, solid: water ? h - ch.w[i] : ch.g[i] };
}
// height of the surface a point can be put on: block top = y + 1
function heightAt(x, z) {
  const c = colAt(Math.floor(x), Math.floor(z));
  return c ? c.h + 1 : null;
}

function stateAt(x, y, z) {
  const ch = chunks.get(key(x >> 4, z >> 4));
  if (!ch || !ch.dense || y < ch.y0 || y > ch.y1) return -1;
  return ch.dense[(y - ch.y0) * 256 + (z & 15) * 16 + (x & 15)] - 1;
}

// ---------- meshing ----------
const TL = B.TILES, TLS = B.TS, ATL = B.ATLAS;
function build(ch) {
  const t0 = performance.now();
  freeMesh(ch);
  if (!ch.dense) { ch.dirty = false; return true; }
  // every state in this chunk and next to it must be known before it is drawn (culling needs to know what is solid)
  let need = false;
  const check = (set) => { for (const s of set) if (!B.ready(s)) need = true; };
  check(ch.used);
  for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) { const n = chunks.get(key(ch.cx + dx, ch.cz + dz)); if (n) check(n.used); }
  if (need) { ch.waiting = true; return false; }
  ch.waiting = false;
  const dense = ch.dense, y0 = ch.y0, y1 = ch.y1;
  let buf = [], quads = 0, wbuf = [], wquads = 0;
  const solidParts = [], waterParts = [];
  let minY = 1e9, maxY = -1e9;
  const flush = (arr, parts, n) => {
    if (!n) return;
    const b = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, b);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(arr), gl.STATIC_DRAW);
    parts.push({ buf: b, n });
  };
  const bx0 = ch.cx * 16, bz0 = ch.cz * 16;
  const e = 0.03;
  for (let y = y0; y <= y1; y++) {
    const row = (y - y0) * 256;
    for (let i = 0; i < 256; i++) {
      const s = dense[row + i] - 1;
      if (s < 0) continue;
      const info = B.info(s);
      if (!info || info.empty) continue;
      const x = bx0 + (i & 15), z = bz0 + (i >> 4);
      if (info.water) {
        const up = stateAt(x, y + 1, z);
        const upWater = up >= 0 && B.info(up) && B.info(up).water;
        const tl = info.tile.idx, tx = (tl % TL) * TLS, ty = Math.floor(tl / TL) * TLS;
        const u0 = (tx + 0.1) / ATL, u1 = (tx + TLS - 0.1) / ATL, v0 = (ty + 0.1) / ATL, v1 = (ty + TLS - 0.1) / ATL;
        const top = upWater ? 1 : WATER_TOP;
        const wq = (px, vv) => { for (let k = 0; k < 4; k++) { wbuf.push(px[k * 3], px[k * 3 + 1], px[k * 3 + 2], vv[k * 2], vv[k * 2 + 1], 0.25, 0.46, 0.90); } wquads++; };
        if (!upWater) wq([x, y + top, z, x, y + top, z + 1, x + 1, y + top, z + 1, x + 1, y + top, z], [u0, v0, u0, v1, u1, v1, u1, v0]);
        const sides = [[0, 0, -1, 2], [0, 0, 1, 3], [-1, 0, 0, 4], [1, 0, 0, 5]];
        for (const [dx, , dz, d] of sides) {
          const n = stateAt(x + dx, y, z + dz);
          if (n >= 0 && (B.solid(n) || (B.info(n) && B.info(n).water))) continue;
          if (n < 0 && false) continue;
          const a = d === 2 ? [x + 1, y, z, x, y, z, x, y + top, z, x + 1, y + top, z]
            : d === 3 ? [x, y, z + 1, x + 1, y, z + 1, x + 1, y + top, z + 1, x, y + top, z + 1]
            : d === 4 ? [x, y, z, x, y, z + 1, x, y + top, z + 1, x, y + top, z]
            : [x + 1, y, z + 1, x + 1, y, z, x + 1, y + top, z, x + 1, y + top, z + 1];
          wq(a, [u0, v1, u1, v1, u1, v0, u0, v0]);
        }
        if (wquads >= 15000) { flush(wbuf, waterParts, wquads); wbuf = []; wquads = 0; }
        minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        continue;
      }
      let slots = info.slots;
      if (info.lava) {
        const tl = info.tile.idx, tx = (tl % TL) * TLS, ty = Math.floor(tl / TL) * TLS;
        const u0 = (tx + 0.1) / ATL, u1 = (tx + TLS - 0.1) / ATL, v0 = (ty + 0.1) / ATL, v1 = (ty + TLS - 0.1) / ATL;
        const up = stateAt(x, y + 1, z);
        if (!(up >= 0 && B.info(up) && B.info(up).lava)) {
          const t = 0.85;
          const p = [x, y + t, z, x, y + t, z + 1, x + 1, y + t, z + 1, x + 1, y + t, z];
          const uv = [u0, v0, u0, v1, u1, v1, u1, v0];
          for (let k = 0; k < 4; k++) buf.push(p[k * 3], p[k * 3 + 1], p[k * 3 + 2], uv[k * 2], uv[k * 2 + 1], 1, 0.92, 0.8);
          quads++;
        }
        minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        continue;
      }
      const hsh = ((x * 3129871) ^ (z * 116129781) ^ (y * 4321)) >>> 0;
      for (const alts of slots) {
        const quadsOf = alts[hsh % alts.length];
        for (const q of quadsOf) {
          if (q.cull >= 0) {
            const d = B.DIRS[q.cull];
            const n = stateAt(x + d[0], y + d[1], z + d[2]);
            if (n >= 0) {
              if (B.solid(n)) continue;
              if (info.cullSame) { const ni = B.info(n); if (ni && ni.id === info.id) continue; }
            }
          }
          const tl = q.tile, tx = (tl % TL) * TLS, ty = Math.floor(tl / TL) * TLS;
          const sh = q.shade, tint = q.tint;
          const r = sh * ((tint >> 16) & 255) / 255, g = sh * ((tint >> 8) & 255) / 255, b = sh * (tint & 255) / 255;
          for (let k = 0; k < 4; k++) {
            const u = (tx + e + q.uv[k * 2] * (TLS - 2 * e)) / ATL, v = (ty + e + q.uv[k * 2 + 1] * (TLS - 2 * e)) / ATL;
            buf.push(x + q.v[k * 3], y + q.v[k * 3 + 1], z + q.v[k * 3 + 2], u, v, r, g, b);
          }
          quads++;
          if (quads >= 15000) { flush(buf, solidParts, quads); buf = []; quads = 0; }
        }
      }
      if (y < minY) minY = y;
      if (y > maxY) maxY = y;
    }
  }
  flush(buf, solidParts, quads);
  flush(wbuf, waterParts, wquads);
  ch.parts = solidParts; ch.water = waterParts;
  ch.minY = minY === 1e9 ? 0 : minY; ch.maxY = maxY === -1e9 ? 0 : maxY + 2;
  ch.dirty = false;
  stat.meshMs = performance.now() - t0;
  stat.built++;
  return true;
}

// ---------- camera ----------
function updateCamera(dt) {
  const k = 1 - Math.exp(-dt * 12);
  cam.tx += (cam.gx - cam.tx) * k; cam.ty += (cam.gy - cam.ty) * k; cam.tz += (cam.gz - cam.tz) * k;
  cam.yaw += (cam.gyaw - cam.yaw) * k; cam.pitch += (cam.gpitch - cam.pitch) * k; cam.dist += (cam.gdist - cam.dist) * k;
  const cp = Math.cos(cam.pitch);
  camPos = [cam.tx + cam.dist * cp * Math.sin(cam.yaw), cam.ty + cam.dist * Math.sin(cam.pitch), cam.tz + cam.dist * cp * Math.cos(cam.yaw)];
  // keep the camera above the ground it looks at
  const g = heightAt(camPos[0], camPos[2]);
  if (g !== null && camPos[1] < g + 1.2) camPos[1] = g + 1.2;
  const near = Math.max(0.25, cam.dist * 0.02);
  const proj = M.persp(0.72, W / H, near, 4000);
  const view = M.look(camPos[0], camPos[1], camPos[2], cam.tx, cam.ty, cam.tz);
  vp = M.mul(proj, view);
  vpInv = M.inv(vp);
}

function planes() {
  const m = vp, p = [];
  const row = (a, s) => [m[3] + s * m[a], m[7] + s * m[a + 4], m[11] + s * m[a + 8], m[15] + s * m[a + 12]];
  for (const a of [0, 1, 2]) { p.push(row(a, 1)); p.push(row(a, -1)); }
  return p;
}
function boxVisible(pl, x0, y0, z0, x1, y1, z1) {
  for (const q of pl) {
    const px = q[0] > 0 ? x1 : x0, py = q[1] > 0 ? y1 : y0, pz = q[2] > 0 ? z1 : z0;
    if (q[0] * px + q[1] * py + q[2] * pz + q[3] < 0) return false;
  }
  return true;
}

function project(x, y, z) {
  const m = vp;
  const cx = m[0] * x + m[4] * y + m[8] * z + m[12], cy = m[1] * x + m[5] * y + m[9] * z + m[13];
  const cw = m[3] * x + m[7] * y + m[11] * z + m[15];
  if (cw <= 0.01) return null;
  return [(cx / cw * 0.5 + 0.5) * W, (1 - (cy / cw * 0.5 + 0.5)) * H, cw];
}

function ray(sx, sy) {
  if (!vpInv) return null;
  const nx = sx / W * 2 - 1, ny = 1 - sy / H * 2;
  const un = (z) => {
    const m = vpInv;
    const x = m[0] * nx + m[4] * ny + m[8] * z + m[12], y = m[1] * nx + m[5] * ny + m[9] * z + m[13];
    const zz = m[2] * nx + m[6] * ny + m[10] * z + m[14], w = m[3] * nx + m[7] * ny + m[11] * z + m[15];
    return [x / w, y / w, zz / w];
  };
  const a = un(-1), b = un(1);
  const d = [b[0] - a[0], b[1] - a[1], b[2] - a[2]], l = Math.hypot(d[0], d[1], d[2]) || 1;
  return { o: a, d: [d[0] / l, d[1] / l, d[2] / l] };
}

// the first point where the ray from the screen position meets the ground
function pickGround(sx, sy) {
  const r = ray(sx, sy);
  if (!r) return null;
  const maxT = cam.dist * 4 + 300;
  let t = 0, prevT = 0, hit = false;
  const above = (tt) => {
    const x = r.o[0] + r.d[0] * tt, y = r.o[1] + r.d[1] * tt, z = r.o[2] + r.d[2] * tt;
    const h = heightAt(x, z);
    return h === null ? true : y > h;
  };
  while (t < maxT) {
    if (!above(t)) { hit = true; break; }
    prevT = t;
    t += Math.max(0.3, t * 0.012);
  }
  if (!hit) return null;
  let lo = prevT, hi = t;
  for (let i = 0; i < 12; i++) {
    const mid = (lo + hi) / 2;
    if (above(mid)) lo = mid; else hi = mid;
  }
  const x = r.o[0] + r.d[0] * hi, z = r.o[2] + r.d[2] * hi;
  const h = heightAt(x, z);
  return h === null ? null : { x, y: h, z };
}

// ---------- drawing ----------
const visBuf = new Float32Array(72);
function frame(dt, scene) {
  if (!gl) return;
  updateCamera(dt);
  // a state or a texture that arrived late lets the chunks that waited for it try again
  if (wake || B.stat.ready !== frame.ready) {
    frame.ready = B.stat.ready; wake = false;
    for (const ch of chunks.values()) if (ch.waiting) { ch.waiting = false; enqueue(ch); }
  }
  // meshes are built a little at a time so that a big arrival never freezes the page
  const t0 = performance.now();
  let n = 0;
  while (queue.length && performance.now() - t0 < 7 && n++ < 400) {
    const ch = queue.shift();
    ch.queued = false;
    if (ch.dirty && chunks.get(key(ch.cx, ch.cz)) === ch) build(ch);
  }
  const now = performance.now();
  if (now - atlasAt > 120) {
    const cv = B.takeAtlas();
    if (cv) { uploadAtlas(cv); atlasAt = now; }
  }
  gl.viewport(0, 0, canvas.width, canvas.height);
  gl.clearColor(SKY[0], SKY[1], SKY[2], 1);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
  gl.disable(gl.BLEND);
  gl.useProgram(progT);
  gl.uniformMatrix4fv(U.uVP, false, vp);
  gl.uniform3f(U.uCam, camPos[0], camPos[1], camPos[2]);
  gl.uniform3f(U.uFog, SKY[0], SKY[1], SKY[2]);
  const fn = Math.max(160, cam.dist * 2.4);
  gl.uniform2f(U.uFogRange, fn, fn * 2.2);
  const vis = (scene && scene.vision) || [];
  const nv = Math.min(24, vis.length);
  for (let i = 0; i < nv; i++) { visBuf[i * 3] = vis[i][0]; visBuf[i * 3 + 1] = vis[i][1]; visBuf[i * 3 + 2] = vis[i][2]; }
  gl.uniform3fv(U.uVis, visBuf);
  gl.uniform1f(U.uVisN, nv);
  gl.uniform1f(U.uUseVis, scene && scene.fog === false ? 0 : 1);
  gl.uniform1f(U.uAlpha, 1);
  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, atlasTex);
  gl.uniform1i(U.uTex, 0);
  gl.enableVertexAttribArray(0); gl.enableVertexAttribArray(1); gl.enableVertexAttribArray(2);
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, quadIndex);
  const pl = planes();
  const far = fn * 2.2 + 60;
  let drawn = 0, quads = 0, waiting = 0;
  const vis2 = [];
  for (const ch of chunks.values()) {
    if (ch.waiting) waiting++;
    if (!ch.parts.length && !ch.water.length) continue;
    const dx = ch.cx * 16 + 8 - camPos[0], dz = ch.cz * 16 + 8 - camPos[2];
    if (dx * dx + dz * dz > far * far) continue;
    if (!boxVisible(pl, ch.cx * 16, ch.minY, ch.cz * 16, ch.cx * 16 + 16, ch.maxY + 1, ch.cz * 16 + 16)) continue;
    vis2.push(ch);
    for (const p of ch.parts) { drawPart(p); quads += p.n; }
    drawn++;
  }
  // entities and lines sit between the ground and the water so that water tints what is under it
  if (V.Ents && scene) V.Ents.draw(vp, camPos, scene, { U, progT, atlasTex, skinTex });
  gl.useProgram(progT);
  gl.uniform1f(U.uUseVis, scene && scene.fog === false ? 0 : 1);
  gl.bindTexture(gl.TEXTURE_2D, atlasTex);
  gl.enableVertexAttribArray(0); gl.enableVertexAttribArray(1); gl.enableVertexAttribArray(2);
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, quadIndex);
  gl.enable(gl.BLEND);
  gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
  gl.depthMask(false);
  gl.uniform1f(U.uAlpha, 0.72);
  for (const ch of vis2) for (const p of ch.water) drawPart(p);
  gl.depthMask(true);
  gl.disable(gl.BLEND);
  if (V.Ents && scene) V.Ents.lines(vp, scene, { progL, UL });
  stat.chunks = chunks.size; stat.quads = quads; stat.drawn = drawn; stat.waiting = waiting;
}
function drawPart(p) {
  gl.bindBuffer(gl.ARRAY_BUFFER, p.buf);
  gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 32, 0);
  gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 32, 12);
  gl.vertexAttribPointer(2, 3, gl.FLOAT, false, 32, 20);
  gl.drawElements(gl.TRIANGLES, p.n * 6, gl.UNSIGNED_SHORT, 0);
}

V.Engine = {
  init, resize, setPalette, setStates, addChunks, resetWorld, heightAt, colAt, pickGround, project, frame, cam, stat,
  get paletteSize() { return pal.length; },
  get camPos() { return camPos; },
  get size() { return [W, H]; },
  palette: () => pal,
  hasGl: () => !!gl,
};
})();
