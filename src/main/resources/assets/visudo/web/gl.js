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
    float vis = 0.0;
    for (int i = 0; i < 24; i++) {
      if (float(i) >= uVisN) break;
      float d = length(vWorld.xz - uVis[i].xy);
      vis = max(vis, 1.0 - smoothstep(uVis[i].z - 7.0, uVis[i].z, d));
    }
    float g = dot(c, vec3(0.30, 0.59, 0.11));
    c = mix(vec3(g) * 0.9, c, 0.45 + 0.55 * vis) * (0.66 + 0.34 * vis);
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

let gl = null, canvas = null;
let progT = null, progL = null, U = {}, UL = {};
let atlas = null, atlasTex = null, atlasDirty = false;
let skinTex = null;
let quadIndex = null;
const chunks = new Map();
let pal = [];
let waterId = -1, stoneId = -1;
let palWater = new Uint8Array(256);
const queue = [];
let vp = new Float32Array(16), vpInv = null, camPos = [0, 0, 0];
let W = 1, H = 1, dpr = 1;
const cam = { tx: 0, ty: 64, tz: 0, yaw: 0.6, pitch: 0.95, dist: 60, gx: 0, gy: 64, gz: 0, gyaw: 0.6, gpitch: 0.95, gdist: 60 };
const stat = { chunks: 0, quads: 0, drawn: 0, meshMs: 0 };
const SKY = [0.60, 0.76, 0.95];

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
    gl = cv.getContext('webgl', { antialias: true, alpha: false, powerPreference: 'high-performance' }) || cv.getContext('experimental-webgl');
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
  atlas = V.Tex.buildAtlas([]);
  uploadAtlas();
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
function uploadAtlas() {
  gl.bindTexture(gl.TEXTURE_2D, atlasTex);
  gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, atlas.canvas);
  nearest();
  atlasDirty = false;
}

function resize(w, h, ratio) {
  W = Math.max(1, w); H = Math.max(1, h); dpr = ratio || 1;
  canvas.width = Math.round(W * dpr);
  canvas.height = Math.round(H * dpr);
}

// ---------- the palette and the chunks ----------
function setPalette(from, entries) {
  for (let i = 0; i < entries.length; i++) pal[from + i] = entries[i];
  for (let i = 0; i < pal.length; i++) {
    const n = pal[i] ? pal[i][0] : '';
    palWater[i] = n === 'water' ? 1 : 0;
    if (n === 'water') waterId = i;
    if (n === 'stone') stoneId = i;
  }
  atlas = V.Tex.buildAtlas(pal, atlas);
  atlasDirty = true;
  // columns drawn before their block names arrived are drawn again
  for (const ch of chunks.values()) ch.dirty = true;
  for (const ch of chunks.values()) if (!queue.includes(ch)) queue.push(ch);
}
function resetWorld() {
  for (const ch of chunks.values()) freeMesh(ch);
  chunks.clear();
  queue.length = 0;
  pal = [];
  palWater = new Uint8Array(256);
  atlas = V.Tex.buildAtlas([]);
  atlasDirty = true;
}
const key = (cx, cz) => cx + ',' + cz;
function b64(s) {
  const bin = atob(s), o = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) o[i] = bin.charCodeAt(i);
  return o;
}
function addChunks(list) {
  for (const c of list) {
    const hb = b64(c.h), h = new Int16Array(256);
    for (let i = 0; i < 256; i++) h[i] = (hb[i * 2] << 8 | hb[i * 2 + 1]) << 16 >> 16;
    const k = key(c.x, c.z);
    let ch = chunks.get(k);
    if (!ch) { ch = { cx: c.x, cz: c.z, parts: [], water: [], minY: 0, maxY: 0, dirty: true }; chunks.set(k, ch); }
    ch.h = h; ch.t = b64(c.t); ch.u = b64(c.u); ch.w = b64(c.w);
    ch.dirty = true;
    enqueue(ch);
    for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
      const n = chunks.get(key(c.x + dx, c.z + dz));
      if (n) { n.dirty = true; enqueue(n); }
    }
  }
}
function enqueue(ch) { if (!ch.queued) { ch.queued = true; queue.push(ch); } }

function freeMesh(ch) {
  for (const p of ch.parts) gl.deleteBuffer(p.buf);
  for (const p of ch.water) gl.deleteBuffer(p.buf);
  ch.parts = []; ch.water = [];
}

// the top of the block column at (x, z) that a walker would stand on (water counts as floor level only for sides)
function colAt(x, z) {
  const ch = chunks.get(key(x >> 4, z >> 4));
  if (!ch) return null;
  const i = (z & 15) * 16 + (x & 15);
  const h = ch.h[i];
  if (h === NONE) return null;
  const water = palWater[ch.t[i]] === 1;
  return { h, water, solid: water ? h - ch.w[i] : h };
}
// height of the visible surface (water surface for lakes) as a point: block top = y + 1
function heightAt(x, z) {
  const c = colAt(Math.floor(x), Math.floor(z));
  return c ? c.h + 1 : null;
}

// ---------- meshing ----------
function tileUv(tile) {
  const cols = 16, rows = 48, tx = tile % cols, ty = Math.floor(tile / cols);
  const e = 0.002;
  return [(tx + e) / cols, (ty + e) / rows, (tx + 1 - e) / cols, (ty + 1 - e) / rows];
}
const SHADE = { top: 1.0, px: 0.72, nx: 0.72, pz: 0.86, nz: 0.62 };

function build(ch) {
  const t0 = performance.now();
  freeMesh(ch);
  let buf = [], quads = 0, wbuf = [], wquads = 0;
  let minY = 1e9, maxY = -1e9;
  const solidParts = [], waterParts = [];
  const flush = (arr, parts, n) => {
    if (!n) return;
    const b = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, b);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(arr), gl.STATIC_DRAW);
    parts.push({ buf: b, n });
  };
  const quad = (arr, tile, k, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3) => {
    const [u0, v0, u1, v1] = tileUv(tile);
    arr.push(x0, y0, z0, u0, v0, k, k, k, x1, y1, z1, u1, v0, k, k, k, x2, y2, z2, u1, v1, k, k, k, x3, y3, z3, u0, v1, k, k, k);
  };
  const dirs = [[1, 0, 'px'], [-1, 0, 'nx'], [0, 1, 'pz'], [0, -1, 'nz']];
  const tileOf = (id, kind) => id * 3 + kind;
  for (let dz = 0; dz < 16; dz++) for (let dx = 0; dx < 16; dx++) {
    const i = dz * 16 + dx, h = ch.h[i];
    if (h === NONE) continue;
    const x = ch.cx * 16 + dx, z = ch.cz * 16 + dz;
    const t = ch.t[i], u = ch.u[i], w = ch.w[i];
    const water = palWater[t] === 1;
    const top = water ? h - w : h;
    const topId = water ? u : t;
    const jitter = 1 + (V.Tex.hash(x, z, 3) - 0.5) * 0.07;
    if (top < minY) minY = top;
    if (h > maxY) maxY = h;
    // top face
    quad(buf, tileOf(topId, 0), SHADE.top * jitter, x, top + 1, z, x + 1, top + 1, z, x + 1, top + 1, z + 1, x, top + 1, z + 1);
    quads++;
    for (const [ox, oz, name] of dirs) {
      const n = colAt(x + ox, z + oz);
      const low = n ? n.solid : top - 3;
      if (low >= top) continue;
      const count = Math.min(top - low, 24);
      const k = SHADE[name];
      for (let d = 0; d < count; d++) {
        const y = top - d;
        const id = d === 0 ? topId : d < 4 ? u : (stoneId >= 0 ? stoneId : u);
        const tile = tileOf(id, 1);
        if (name === 'px') quad(buf, tile, k, x + 1, y + 1, z + 1, x + 1, y + 1, z, x + 1, y, z, x + 1, y, z + 1);
        else if (name === 'nx') quad(buf, tile, k, x, y + 1, z, x, y + 1, z + 1, x, y, z + 1, x, y, z);
        else if (name === 'pz') quad(buf, tile, k, x, y + 1, z + 1, x + 1, y + 1, z + 1, x + 1, y, z + 1, x, y, z + 1);
        else quad(buf, tile, k, x + 1, y + 1, z, x, y + 1, z, x, y, z, x + 1, y, z);
        quads++;
      }
    }
    if (water) {
      const depth = Math.min(1, w / 14);
      const k = 1 - depth * 0.5;
      quad(wbuf, tileOf(t, 0), k, x, h + 0.88, z, x + 1, h + 0.88, z, x + 1, h + 0.88, z + 1, x, h + 0.88, z + 1);
      wquads++;
    }
    if (quads > 16000) { flush(buf, solidParts, quads); buf = []; quads = 0; }
    if (wquads > 16000) { flush(wbuf, waterParts, wquads); wbuf = []; wquads = 0; }
  }
  flush(buf, solidParts, quads);
  flush(wbuf, waterParts, wquads);
  ch.parts = solidParts; ch.water = waterParts;
  ch.minY = minY === 1e9 ? 0 : minY; ch.maxY = maxY === -1e9 ? 0 : maxY + 2;
  ch.dirty = false;
  stat.meshMs = performance.now() - t0;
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
  const proj = M.persp(0.9, W / H, near, 4000);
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
  // meshes are built a little at a time so that a big arrival never freezes the page
  const t0 = performance.now();
  while (queue.length && performance.now() - t0 < 6) {
    const ch = queue.shift();
    ch.queued = false;
    if (ch.dirty && chunks.get(key(ch.cx, ch.cz)) === ch) build(ch);
  }
  if (atlasDirty) uploadAtlas();
  gl.viewport(0, 0, canvas.width, canvas.height);
  gl.clearColor(SKY[0], SKY[1], SKY[2], 1);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
  gl.disable(gl.BLEND);
  gl.useProgram(progT);
  gl.uniformMatrix4fv(U.uVP, false, vp);
  gl.uniform3f(U.uCam, camPos[0], camPos[1], camPos[2]);
  gl.uniform3f(U.uFog, SKY[0], SKY[1], SKY[2]);
  const fn = Math.max(140, cam.dist * 2.2);
  gl.uniform2f(U.uFogRange, fn, fn * 2.4);
  const vis = (scene && scene.vision) || [];
  const n = Math.min(24, vis.length);
  for (let i = 0; i < n; i++) { visBuf[i * 3] = vis[i][0]; visBuf[i * 3 + 1] = vis[i][1]; visBuf[i * 3 + 2] = vis[i][2]; }
  gl.uniform3fv(U.uVis, visBuf);
  gl.uniform1f(U.uVisN, n);
  gl.uniform1f(U.uUseVis, scene && scene.fog === false ? 0 : 1);
  gl.uniform1f(U.uAlpha, 1);
  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, atlasTex);
  gl.uniform1i(U.uTex, 0);
  gl.enableVertexAttribArray(0); gl.enableVertexAttribArray(1); gl.enableVertexAttribArray(2);
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, quadIndex);
  const pl = planes();
  const far = fn * 2.4 + 40;
  let drawn = 0, quads = 0;
  const vis2 = [];
  for (const ch of chunks.values()) {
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
  gl.uniform1f(U.uAlpha, 0.78);
  for (const ch of vis2) for (const p of ch.water) drawPart(p);
  gl.depthMask(true);
  gl.disable(gl.BLEND);
  if (V.Ents && scene) V.Ents.lines(vp, scene, { progL, UL });
  stat.chunks = chunks.size; stat.quads = quads; stat.drawn = drawn;
}
function drawPart(p) {
  gl.bindBuffer(gl.ARRAY_BUFFER, p.buf);
  gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 32, 0);
  gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 32, 12);
  gl.vertexAttribPointer(2, 3, gl.FLOAT, false, 32, 20);
  gl.drawElements(gl.TRIANGLES, p.n * 6, gl.UNSIGNED_SHORT, 0);
}

V.Engine = {
  init, resize, setPalette, addChunks, resetWorld, heightAt, colAt, pickGround, project, frame, cam, stat,
  get paletteSize() { return pal.length; },
  get camPos() { return camPos; },
  get size() { return [W, H]; },
  palette: () => pal,
  hasGl: () => !!gl,
};
})();
