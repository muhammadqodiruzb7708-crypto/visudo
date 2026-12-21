(() => {
'use strict';
// Units, mobs and ground markers for the 3D map. Everything is boxes: players use the usual 64x64 skin layout
// (drawn by tex.js), mobs are coloured boxes. Walking animation, armour and the held tool are drawn from plain values.
const V = window.V = window.V || {};
let gl = null, ctx = null;
let dyn = null, lineBuf = null;
const MAXV = 60000;
const arr = new Float32Array(MAXV * 8);
let n = 0, nv = 0;
const larr = new Float32Array(40000 * 7);
let ln = 0;

const PX = 1.8 / 32;
const TIER = {
  leather: [0.55, 0.35, 0.17], chainmail: [0.6, 0.6, 0.64], iron: [0.86, 0.86, 0.88], golden: [0.95, 0.82, 0.22], gold: [0.95, 0.82, 0.22],
  diamond: [0.3, 0.88, 0.85], netherite: [0.27, 0.24, 0.26], turtle: [0.3, 0.7, 0.3],
};
const MAT = { wooden: [0.65, 0.49, 0.29], stone: [0.55, 0.55, 0.57], iron: [0.85, 0.85, 0.87], golden: [0.95, 0.82, 0.22], diamond: [0.3, 0.88, 0.85], netherite: [0.27, 0.24, 0.26] };
const MOBS = {
  creeper: { kind: 'creeper', color: [0.29, 0.7, 0.29] },
  spider: { kind: 'box', w: 1.4, h: 0.9, color: [0.22, 0.16, 0.16] }, cave_spider: { kind: 'box', w: 0.8, h: 0.5, color: [0.1, 0.25, 0.3] },
  zombie: { kind: 'human', skin: 'zombie', arms: 1 }, husk: { kind: 'human', skin: 'zombie', arms: 1 }, drowned: { kind: 'human', skin: 'zombie', arms: 1 },
  zombie_villager: { kind: 'human', skin: 'zombie', arms: 1 },
  skeleton: { kind: 'human', skin: 'skeleton', thin: 1 }, stray: { kind: 'human', skin: 'skeleton', thin: 1 }, bogged: { kind: 'human', skin: 'skeleton', thin: 1 },
  wither_skeleton: { kind: 'human', skin: 'skeleton', thin: 1, scale: 1.2 },
  witch: { kind: 'human', skin: 'generic' }, pillager: { kind: 'human', skin: 'generic' }, vindicator: { kind: 'human', skin: 'generic' },
  slime: { kind: 'box', w: 1.0, h: 1.0, color: [0.35, 0.8, 0.35] }, phantom: { kind: 'box', w: 1.0, h: 0.35, color: [0.3, 0.35, 0.6] },
  enderman: { kind: 'human', skin: 'generic', tall: 1.5 },
  blaze: { kind: 'box', w: 0.6, h: 1.6, color: [0.95, 0.7, 0.2] },
};
function mobColor(type) {
  let h = 0;
  for (let i = 0; i < type.length; i++) h = (h * 31 + type.charCodeAt(i)) | 0;
  const r = ((h >> 16) & 255) / 255, g = ((h >> 8) & 255) / 255, b = (h & 255) / 255;
  return [0.35 + r * 0.5, 0.35 + g * 0.5, 0.35 + b * 0.5];
}

function init(g, c) {
  gl = g; ctx = c;
  dyn = gl.createBuffer();
  lineBuf = gl.createBuffer();
}

function vtx(x, y, z, u, v, r, g, b) {
  if (nv >= MAXV) return;
  arr[n++] = x; arr[n++] = y; arr[n++] = z; arr[n++] = u; arr[n++] = v; arr[n++] = r; arr[n++] = g; arr[n++] = b;
  nv++;
}

const FACE = { // corners (signs of the half sizes) and which uv corner each one takes (0..3 = u0v0,u1v0,u1v1,u0v1)
  front: [[-1, 1, 1], [1, 1, 1], [1, -1, 1], [-1, -1, 1]],
  back: [[1, 1, -1], [-1, 1, -1], [-1, -1, -1], [1, -1, -1]],
  right: [[-1, 1, -1], [-1, 1, 1], [-1, -1, 1], [-1, -1, -1]],
  left: [[1, 1, 1], [1, 1, -1], [1, -1, -1], [1, -1, 1]],
  top: [[-1, 1, -1], [1, 1, -1], [1, 1, 1], [-1, 1, 1]],
  bottom: [[-1, -1, 1], [1, -1, 1], [1, -1, -1], [-1, -1, -1]],
};
const FSHADE = { front: 0.88, back: 0.7, right: 0.78, left: 0.78, top: 1.0, bottom: 0.55 };

// Emits one box. part: {c:[x,y,z] centre in model pixels, h:[a,b,d] half sizes, piv:[x,y,z], rot, faces|color, tint}
function box(e, part, tx) {
  const c = part.c, h = part.h, piv = part.piv || c;
  const rot = part.rot || 0, cr = Math.cos(rot), sr = Math.sin(rot);
  const cy = Math.cos(tx.yaw), sy = Math.sin(tx.yaw);
  const white = V.skins.white;
  for (const name in FACE) {
    let u0, v0, u1, v1, col;
    if (part.faces) {
      const f = part.faces[name], ox = (e.slot % 4) * 64, oy = Math.floor(e.slot / 4) * 64;
      u0 = (ox + f[0] + 0.02) / 256; v0 = (oy + f[1] + 0.02) / 256; u1 = (ox + f[0] + f[2] - 0.02) / 256; v1 = (oy + f[1] + f[3] - 0.02) / 256;
      const k = FSHADE[name] * tx.lit;
      col = [k, k, k];
    } else {
      u0 = u1 = white[0]; v0 = v1 = white[1];
      const k = FSHADE[name] * tx.lit, t = part.color;
      col = [t[0] * k, t[1] * k, t[2] * k];
    }
    const uv = [[u0, v0], [u1, v0], [u1, v1], [u0, v1]];
    for (let i = 0; i < 4; i++) {
      const s = FACE[name][i];
      let x = c[0] + s[0] * h[0], y = c[1] + s[1] * h[1], z = c[2] + s[2] * h[2];
      if (rot) { // swing about the x axis through the pivot
        const dy = y - piv[1], dz = z - piv[2];
        y = piv[1] + dy * cr - dz * sr;
        z = piv[2] + dy * sr + dz * cr;
      }
      x *= PX * tx.scale; y *= PX * tx.scale; z *= PX * tx.scale;
      const wx = x * cy + z * sy, wz = -x * sy + z * cy;
      vtx(tx.x + wx, tx.y + y, tx.z + wz, uv[i][0], uv[i][1], col[0], col[1], col[2]);
    }
  }
}

const F = V.Tex.faces;
const HEAD = F(0, 0, 8, 8, 8), BODY = F(16, 16, 8, 12, 4), RARM = F(40, 16, 4, 12, 4), LARM = F(32, 48, 4, 12, 4), RLEG = F(0, 16, 4, 12, 4), LLEG = F(16, 48, 4, 12, 4);

function tierOf(name) {
  if (!name) return null;
  const t = name.split('_')[0];
  return TIER[t] || null;
}

function human(e, tx, cfg) {
  const sw = Math.sin(e.walk || 0) * 0.95 * (e.amp || 0);
  const act = e.swing ? Math.sin((e.swing || 0) * Math.PI * 2) : 0;
  const arms = cfg.arms ? -1.45 : 0;
  const th = cfg.thin ? 0.6 : 1;
  const parts = [
    { c: [0, 28, 0], h: [4, 4, 4], faces: HEAD },
    { c: [0, 18, 0], h: [4, 6, 2], faces: BODY },
    { c: [-6 * (cfg.thin ? 0.85 : 1), 18, 0], h: [2 * th + (th < 1 ? 0.4 : 0), 6, 2 * th + (th < 1 ? 0.4 : 0)], piv: [-6, 22, 0], rot: arms || -sw * 0.85 - (act ? 0.9 + act * 0.8 : 0), faces: RARM },
    { c: [6 * (cfg.thin ? 0.85 : 1), 18, 0], h: [2 * th + (th < 1 ? 0.4 : 0), 6, 2 * th + (th < 1 ? 0.4 : 0)], piv: [6, 22, 0], rot: arms || sw * 0.85, faces: LARM },
    { c: [-2, 6, 0], h: [2 * th + (th < 1 ? 0.3 : 0), 6, 2 * th + (th < 1 ? 0.3 : 0)], piv: [-2, 12, 0], rot: sw, faces: RLEG },
    { c: [2, 6, 0], h: [2 * th + (th < 1 ? 0.3 : 0), 6, 2 * th + (th < 1 ? 0.3 : 0)], piv: [2, 12, 0], rot: -sw, faces: LLEG },
  ];
  for (const p of parts) box(e, p, tx);
  const arm = parts[2];
  // armour: slightly larger flat boxes over the same parts
  const a = tierOf(e.armor);
  if (a) {
    box(e, { c: [0, 28, 0], h: [4.6, 4.6, 4.6], color: a }, tx);
    box(e, { c: [0, 18, 0], h: [4.6, 6.4, 2.6], color: a }, tx);
    box(e, { c: [-6, 20, 0], h: [2.6, 3.8, 2.6], piv: arm.piv, rot: arm.rot, color: a }, tx);
    box(e, { c: [6, 20, 0], h: [2.6, 3.8, 2.6], piv: parts[3].piv, rot: parts[3].rot, color: a }, tx);
    const al = [a[0] * 0.9, a[1] * 0.9, a[2] * 0.9];
    box(e, { c: [-2, 8, 0], h: [2.5, 4.4, 2.5], piv: parts[4].piv, rot: parts[4].rot, color: al }, tx);
    box(e, { c: [2, 8, 0], h: [2.5, 4.4, 2.5], piv: parts[5].piv, rot: parts[5].rot, color: al }, tx);
    const ab = [a[0] * 0.75, a[1] * 0.75, a[2] * 0.75];
    box(e, { c: [-2, 1.6, 0], h: [2.6, 1.8, 2.7], piv: parts[4].piv, rot: parts[4].rot, color: ab }, tx);
    box(e, { c: [2, 1.6, 0], h: [2.6, 1.8, 2.7], piv: parts[5].piv, rot: parts[5].rot, color: ab }, tx);
  }
  if (e.held) held(e, tx, arm);
}

function held(e, tx, arm) {
  const parts = e.held.split('_'), type = parts[parts.length - 1], mat = MAT[parts[0]] || [0.7, 0.55, 0.35];
  const wood = [0.45, 0.32, 0.17], r = arm.rot, piv = arm.piv;
  const add = (c, h, col) => box(e, { c, h, piv, rot: r, color: col }, tx);
  if (type === 'sword') {
    add([-6, 11, 3], [0.5, 0.5, 2], wood);
    add([-6, 11, 5.4], [1.8, 0.5, 0.5], mat);
    add([-6, 11, 10], [0.5, 0.9, 4.6], mat);
  } else if (type === 'pickaxe') {
    add([-6, 11, 5], [0.5, 0.5, 5.5], wood);
    add([-6, 11, 10], [4.2, 0.9, 0.9], mat);
  } else if (type === 'axe') {
    add([-6, 11, 5], [0.5, 0.5, 5], wood);
    add([-6, 11.4, 9.6], [0.8, 2.2, 1.6], mat);
  } else if (type === 'shovel') {
    add([-6, 11, 5], [0.5, 0.5, 5], wood);
    add([-6, 11, 10.2], [1.3, 0.8, 1.8], mat);
  } else if (type === 'bow') {
    add([-6, 11, 5], [0.5, 3.6, 0.5], wood);
  } else {
    add([-6, 11, 3.5], [1.2, 1.2, 1.2], e.held.indexOf('log') >= 0 || e.held.indexOf('planks') >= 0 ? [0.6, 0.45, 0.25] : [0.72, 0.72, 0.74]);
  }
}

function creeper(e, tx, color) {
  const sw = Math.sin(e.walk || 0) * 0.7 * (e.amp || 0);
  box(e, { c: [0, 16, 0], h: [4, 6, 2.5], color }, tx);
  box(e, { c: [0, 26, 0], h: [4, 4, 4], color: [color[0] * 0.9, color[1] * 1.05, color[2] * 0.9] }, tx);
  box(e, { c: [0, 27, 4.05], h: [2.6, 2.2, 0.1], color: [0.05, 0.1, 0.05] }, tx);
  box(e, { c: [-2, 3, 2], h: [2, 3, 2], piv: [-2, 6, 2], rot: sw, color: [color[0] * 0.8, color[1] * 0.8, color[2] * 0.8] }, tx);
  box(e, { c: [2, 3, 2], h: [2, 3, 2], piv: [2, 6, 2], rot: -sw, color: [color[0] * 0.8, color[1] * 0.8, color[2] * 0.8] }, tx);
  box(e, { c: [-2, 3, -2], h: [2, 3, 2], piv: [-2, 6, -2], rot: -sw, color: [color[0] * 0.8, color[1] * 0.8, color[2] * 0.8] }, tx);
  box(e, { c: [2, 3, -2], h: [2, 3, 2], piv: [2, 6, -2], rot: sw, color: [color[0] * 0.8, color[1] * 0.8, color[2] * 0.8] }, tx);
}

function drawEntity(e, litBase) {
  const tx = { x: e.x, y: e.y, z: e.z, yaw: -(e.yaw || 0) * Math.PI / 180, scale: e.scale || 1, lit: litBase };
  if (e.mob) {
    const m = MOBS[e.mob] || null;
    if (m && m.kind === 'human') {
      e.slot = V.skins.slot[m.skin];
      tx.scale *= (m.scale || 1) * (m.tall || 1);
      human(e, tx, m);
      return;
    }
    if (m && m.kind === 'creeper') { creeper(e, tx, m.color); return; }
    const color = m ? m.color : mobColor(e.mob);
    const w = m && m.w ? m.w : (e.w || 0.7), h = m && m.h ? m.h : (e.h || 0.9);
    const hw = w * 16 / 1.8 / 2, hh = h * 16 / 1.8 / 2;
    box(e, { c: [0, hh * 0.5 + 0.6, 0], h: [hw, hh * 0.5, hw * 1.15], color }, tx);
    box(e, { c: [0, hh + 0.6, hw * 0.9], h: [hw * 0.55, hh * 0.35, hw * 0.45], color: [color[0] * 0.8, color[1] * 0.8, color[2] * 0.8] }, tx);
    return;
  }
  e.slot = V.skins.slot[e.skin] != null ? V.skins.slot[e.skin] : 0;
  human(e, tx, {});
}

function draw(vp, camPos, scene, c) {
  n = 0; nv = 0;
  const gl = ctx ? gl_() : null;
  if (!gl) return;
  for (const e of scene.entities || []) drawEntity(e, e.lit != null ? e.lit : 1);
  if (!nv) return;
  gl.useProgram(c.progT);
  gl.uniform1f(c.U.uUseVis, 0);
  gl.uniform1f(c.U.uAlpha, 1);
  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, c.skinTex);
  gl.bindBuffer(gl.ARRAY_BUFFER, dyn);
  gl.bufferData(gl.ARRAY_BUFFER, arr.subarray(0, n), gl.DYNAMIC_DRAW);
  gl.enableVertexAttribArray(0); gl.enableVertexAttribArray(1); gl.enableVertexAttribArray(2);
  gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 32, 0);
  gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 32, 12);
  gl.vertexAttribPointer(2, 3, gl.FLOAT, false, 32, 20);
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ctx.quadIndex);
  const quads = Math.min(16384, nv >> 2);
  gl.drawElements(gl.TRIANGLES, quads * 6, gl.UNSIGNED_SHORT, 0);
}
function gl_() { return gl; }

// ---------- ground markers: rings, lines, wire boxes ----------
function line(a, b, c) {
  if (ln + 14 > larr.length) return;
  larr[ln++] = a[0]; larr[ln++] = a[1]; larr[ln++] = a[2]; larr[ln++] = c[0]; larr[ln++] = c[1]; larr[ln++] = c[2]; larr[ln++] = c[3];
  larr[ln++] = b[0]; larr[ln++] = b[1]; larr[ln++] = b[2]; larr[ln++] = c[0]; larr[ln++] = c[1]; larr[ln++] = c[2]; larr[ln++] = c[3];
}
function lines(vp, scene, c) {
  ln = 0;
  for (const r of scene.rings || []) {
    const seg = 28;
    for (let k = 0; k < 2; k++) {
      const rr = r.r + k * 0.06;
      for (let i = 0; i < seg; i++) {
        const a0 = i / seg * Math.PI * 2, a1 = (i + 1) / seg * Math.PI * 2;
        line([r.x + Math.cos(a0) * rr, r.y + 0.06, r.z + Math.sin(a0) * rr], [r.x + Math.cos(a1) * rr, r.y + 0.06, r.z + Math.sin(a1) * rr], r.color);
      }
    }
  }
  for (const l of scene.lines || []) for (let i = 0; i + 1 < l.pts.length; i++) line(l.pts[i], l.pts[i + 1], l.color);
  for (const b of scene.boxes || []) {
    const x1 = b.x1, y1 = b.y1, z1 = b.z1, x2 = b.x2, y2 = b.y2, z2 = b.z2, col = b.color;
    const P = [[x1, y1, z1], [x2, y1, z1], [x2, y1, z2], [x1, y1, z2], [x1, y2, z1], [x2, y2, z1], [x2, y2, z2], [x1, y2, z2]];
    for (const [i, j] of [[0, 1], [1, 2], [2, 3], [3, 0], [4, 5], [5, 6], [6, 7], [7, 4], [0, 4], [1, 5], [2, 6], [3, 7]]) line(P[i], P[j], col);
  }
  if (!ln) return;
  const g = gl;
  g.useProgram(c.progL);
  g.uniformMatrix4fv(c.UL.uVP, false, vp);
  g.bindBuffer(g.ARRAY_BUFFER, lineBuf);
  g.bufferData(g.ARRAY_BUFFER, larr.subarray(0, ln), g.DYNAMIC_DRAW);
  g.enableVertexAttribArray(0); g.enableVertexAttribArray(1); g.disableVertexAttribArray(2);
  g.vertexAttribPointer(0, 3, g.FLOAT, false, 28, 0);
  g.vertexAttribPointer(1, 4, g.FLOAT, false, 28, 12);
  g.enable(g.BLEND);
  g.blendFunc(g.SRC_ALPHA, g.ONE_MINUS_SRC_ALPHA);
  g.drawArrays(g.LINES, 0, ln / 7);
  g.disable(g.BLEND);
}

V.Ents = { init, draw, lines, MOBS };
})();
