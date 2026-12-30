(() => {
'use strict';
// The 3D map: loads explored chunks, draws units as little Minecraft players, handles camera, picking, box select,
// right-click orders, the minimap and the name labels. The page logic (lists, tabs, orders) lives in app.js (window.VC).
const V = window.V, VC = window.VC, E = V && V.Engine;
const $ = (id) => document.getElementById(id);
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const canvas = $('map'), labels = $('labels'), lctx = labels.getContext('2d');
const mini = $('mini'), mctx = mini.getContext('2d');
const wrap = $('mapWrap');

if (V.Blocks) V.Blocks.init({ getRes: (p) => VCBytes('/api/res?p=' + encodeURIComponent(p)).catch(() => null) });
const ok = !!(E && E.init(canvas));
if (!ok) $('nogl').hidden = false;

// ---------- size ----------
let W = 1, H = 1, dpr = 1;
function resize() {
  const r = wrap.getBoundingClientRect();
  W = Math.max(1, Math.round(r.width));
  H = Math.max(1, Math.round(r.height));
  dpr = Math.min(2, window.devicePixelRatio || 1);
  if (ok) E.resize(W, H, dpr);
  labels.width = Math.round(W * dpr);
  labels.height = Math.round(H * dpr);
}
new ResizeObserver(resize).observe(wrap);
window.addEventListener('resize', resize);
resize();

// ---------- explored map ----------
let mapVer = 0, palN = 0, stN = 0, epoch = -1, loading = false;
const tiles = new Map();        // "cx,cz" -> 16x16 canvas for the minimap
let palRgb = [];
let chunkCount = 0;

function tileFor(c) {
  const cv = document.createElement('canvas');
  cv.width = cv.height = 16;
  const g = cv.getContext('2d');
  const img = g.createImageData(16, 16);
  const hb = atob(c.h), tb = atob(c.t), wb = atob(c.w);
  const hAt = (i) => ((hb.charCodeAt(i * 2) << 8 | hb.charCodeAt(i * 2 + 1)) << 16) >> 16;
  for (let i = 0; i < 256; i++) {
    const t = tb.charCodeAt(i);
    const rgb = palRgb[t] != null ? palRgb[t] : 0x808080;
    let k = 1;
    const x = i & 15;
    if (x > 0) k = clamp(1 + (hAt(i) - hAt(i - 1)) * 0.06, 0.72, 1.25);
    const water = wb.charCodeAt(i);
    if (water) k *= clamp(1 - water / 24, 0.55, 1);
    img.data[i * 4] = clamp(((rgb >> 16) & 255) * k, 0, 255);
    img.data[i * 4 + 1] = clamp(((rgb >> 8) & 255) * k, 0, 255);
    img.data[i * 4 + 2] = clamp((rgb & 255) * k, 0, 255);
    img.data[i * 4 + 3] = 255;
  }
  g.putImageData(img, 0, 0);
  return cv;
}

function resetMap() {
  if (ok) E.resetWorld();
  tiles.clear();
  palRgb = [];
  mapVer = 0; palN = 0; stN = 0;
}

async function syncMap(s) {
  if (loading) return;
  if (s.mapEpoch !== undefined && s.mapEpoch !== epoch) { epoch = s.mapEpoch; resetMap(); }
  chunkCount = s.chunks || chunkCount;
  if (!s.mapVer || s.mapVer === mapVer) return;
  loading = true;
  try {
    for (let i = 0; i < 60; i++) {
      const m = await VC.getJson('/api/map?v=' + mapVer + '&p=' + palN + '&s=' + stN + '&e=' + epoch);
      if (!m) break;
      if (m.epoch !== epoch) { epoch = m.epoch; resetMap(); continue; }
      if (m.pal && m.pal.length) {
        if (ok) E.setPalette(m.palFrom, m.pal);
        for (let k = 0; k < m.pal.length; k++) palRgb[m.palFrom + k] = m.pal[k][1];
        palN = m.palFrom + m.pal.length;
      }
      if (m.spal && m.spal.length) {
        if (ok) E.setStates(m.sFrom, m.spal);
        stN = m.sFrom + m.spal.length;
      }
      if (m.chunks && m.chunks.length) {
        if (ok) E.addChunks(m.chunks);
        for (const c of m.chunks) tiles.set(c.x + ',' + c.z, tileFor(c));
        miniDirty = true;
      }
      mapVer = m.ver;
      if (!m.more) break;
    }
  } catch (e) { /* the next poll tries again */ }
  loading = false;
}

// ---------- entities (smooth movement, walk animation) ----------
const ents = new Map();      // id -> display state for units, owner and enemies
const BLEND = 9;

function touch(id, kind, x, y, z, now) {
  let e = ents.get(id);
  if (!e) {
    e = { id, kind, x, y, z, tx: x, ty: y, tz: z, yaw: 0, tyaw: null, phase: Math.random() * 6, amp: 0, speed: 0, seen: now, px: x, pz: z, swing: 0 };
    ents.set(id, e);
  }
  e.kind = kind;
  e.tx = x; e.ty = y; e.tz = z;
  e.seen = now;
  return e;
}
function angDiff(a, b) { let d = (b - a) % 360; if (d > 180) d -= 360; if (d < -180) d += 360; return d; }

let owner = null, ownerEnt = null;
let stateTime = 0;
function onState(s) {
  const now = performance.now();
  stateTime = now;
  owner = s.owner || null;
  if (owner) {
    ownerEnt = touch('@owner', 'owner', owner.x, owner.y, owner.z, now);
    if (owner.yaw != null) ownerEnt.tyaw = owner.yaw;
    if (!camInit) { camInit = true; if (ok) { E.cam.gx = E.cam.tx = owner.x; E.cam.gz = E.cam.tz = owner.z; E.cam.gy = E.cam.ty = owner.y; } }
  }
  for (const u of s.units) {
    const e = touch(u.id, 'unit', u.x, u.y, u.z, now);
    e.u = u;
    e.tyaw = u.yaw != null ? u.yaw : null;
  }
  for (const u of s.enemies || []) {
    const e = touch('e' + u.id, 'enemy', u.x, u.y, u.z, now);
    e.u = u;
  }
  for (const [id, e] of ents) if (now - e.seen > 1500 && id !== '@owner') ents.delete(id);
  syncMap(s);
  miniDirty = true;
}
VC.on('state', onState);

let camInit = false;
function stepEnts(dt) {
  const k = 1 - Math.exp(-dt * BLEND);
  for (const e of ents.values()) {
    const ox = e.x, oz = e.z;
    // a teleport (respawn, a big jump) is not walked
    if (Math.hypot(e.tx - e.x, e.tz - e.z) > 24) { e.x = e.tx; e.z = e.tz; e.y = e.ty; }
    e.x += (e.tx - e.x) * k; e.z += (e.tz - e.z) * k; e.y += (e.ty - e.y) * Math.min(1, k * 1.5);
    const mv = Math.hypot(e.x - ox, e.z - oz);
    const sp = dt > 0 ? mv / dt : 0;
    e.speed += (sp - e.speed) * Math.min(1, dt * 8);
    e.amp = clamp(e.speed / 3.2, 0, 1);
    e.phase += e.speed * dt * 2.1;
    let want = null;
    if (e.tyaw != null) want = e.tyaw;
    else if (e.speed > 0.35) want = Math.atan2(-(e.tx - e.x), e.tz - e.z) * 180 / Math.PI;
    if (want != null) e.yaw += angDiff(e.yaw, want) * Math.min(1, dt * 10);
    if (e.u && e.u.act && /kes|qaz|yasa|urish|jang|hujum/i.test(e.u.act) && e.speed < 0.4) e.swing = (e.swing + dt * 1.6) % 1; else e.swing = 0;
  }
}

// ---------- camera ----------
const cam = ok ? E.cam : {};
let followId = null;
const PITCHES = [1.25, 0.95, 0.5];
function clampCam() {
  cam.gdist = clamp(cam.gdist, 5, 420);
  cam.gpitch = clamp(cam.gpitch, 0.12, 1.5);
}
function focusUnit(u) {
  followId = u.id;
  cam.gx = u.x; cam.gz = u.z;
  if (cam.gdist > 90) cam.gdist = 50;
}
VC.focus = focusUnit;
VC.look = (x, z) => { followId = null; if (ok) { cam.gx = x; cam.gz = z; } };

// Sid xaritasidagi joylar: botlar ko'rgani to'liq, hisoblangani bo'sh belgi
function places() {
  const a = VC.state && VC.state.atlas;
  if (!a) return [];
  const hell = VC.state.dim === 'the_nether';
  const out = [];
  for (const r of a.relics) if (r.n === hell && !r.bad) out.push({ x: r.x, z: r.z, t: r.t, seen: true });
  for (const p of a.spots) if (p.n === hell && !out.some((o) => Math.abs(o.x - p.x) < 24 && Math.abs(o.z - p.z) < 24)) out.push({ x: p.x, z: p.z, t: p.t, seen: false, big: p.k === 'strongholds' || p.k === 'fortress' });
  return out;
}
function centerNow() {
  const us = VC.state ? VC.state.units.filter((u) => VC.sel.has(u.id)) : [];
  if (us.length === 1) { followId = us[0].id; cam.gx = us[0].x; cam.gz = us[0].z; return; }
  followId = null;
  if (us.length > 1) {
    cam.gx = us.reduce((a, u) => a + u.x, 0) / us.length;
    cam.gz = us.reduce((a, u) => a + u.z, 0) / us.length;
  } else if (owner) { cam.gx = owner.x; cam.gz = owner.z; }
}
function pan(dx, dz) {   // dx: to the right of the screen, dz: forward (both in blocks)
  followId = null;
  const s = Math.sin(cam.gyaw), c = Math.cos(cam.gyaw);
  cam.gx += c * dx - s * dz;
  cam.gz += -s * dx - c * dz;
}
function zoom(f) { cam.gdist *= f; clampCam(); }
function rotate(d) { cam.gyaw += d; }
function tiltCycle() {
  let i = 0, best = 1e9;
  PITCHES.forEach((p, n) => { const d = Math.abs(p - cam.gpitch); if (d < best) { best = d; i = n; } });
  cam.gpitch = PITCHES[(i + 1) % PITCHES.length];
}
$('zoomIn').addEventListener('click', () => zoom(1 / 1.3));
$('zoomOut').addEventListener('click', () => zoom(1.3));
$('rotL').addEventListener('click', () => rotate(-0.4));
$('rotR').addEventListener('click', () => rotate(0.4));
$('tilt').addEventListener('click', tiltCycle);
$('center').addEventListener('click', centerNow);
let showNames = true, showFog = true;
$('togNames').addEventListener('click', () => { showNames = !showNames; $('togNames').setAttribute('aria-pressed', String(showNames)); });
$('togFog').addEventListener('click', () => { showFog = !showFog; $('togFog').setAttribute('aria-pressed', String(showFog)); });

const keys = new Set();
document.addEventListener('keydown', (e) => {
  const t = e.target;
  if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT')) return;
  if (e.ctrlKey || e.metaKey || e.altKey) return;
  if (e.code === 'Space') { e.preventDefault(); spaceDown = true; return; }
  if (e.key.startsWith('Arrow')) { e.preventDefault(); keys.add(e.key); return; }
  const k = e.key.toLowerCase();
  if (k === 'q') rotate(-0.25);
  else if (k === 'e') rotate(0.25);
  else if (k === 't') tiltCycle();
  else if (k === 'c') centerNow();
  else if (k === 'n') $('togNames').click();
  else if (k === 'h') $('togFog').click();
  else if (k === '+' || k === '=') zoom(1 / 1.25);
  else if (k === '-' || k === '_') zoom(1.25);
});
document.addEventListener('keyup', (e) => {
  if (e.code === 'Space') { spaceDown = false; if (!dragging && spaceTap) { spaceTap = false; centerNow(); } }
  keys.delete(e.key);
});
window.addEventListener('blur', () => { keys.clear(); spaceDown = false; });
let spaceDown = false, spaceTap = true;
document.addEventListener('keydown', (e) => { if (e.code === 'Space' && !e.repeat) spaceTap = true; });

function stepCamera(dt) {
  if (followId) {
    const e = ents.get(followId);
    if (e) { cam.gx = e.x; cam.gz = e.z; } else followId = null;
  }
  const sp = (cam.gdist * 0.9 + 8) * dt;
  let dx = 0, dz = 0;
  if (keys.has('ArrowLeft')) dx -= 1;
  if (keys.has('ArrowRight')) dx += 1;
  if (keys.has('ArrowUp')) dz += 1;
  if (keys.has('ArrowDown')) dz -= 1;
  if (dx || dz) pan(dx * sp, dz * sp);
  const h = ok ? E.heightAt(cam.gx, cam.gz) : null;
  if (h !== null) cam.gy = h;
  clampCam();
}

// ---------- picking ----------
function unitHeight(e) { return e.kind === 'enemy' ? 1.7 : 1.9; }
function screenOf(e) {
  const a = E.project(e.x, e.y, e.z), b = E.project(e.x, e.y + unitHeight(e), e.z);
  if (!a || !b) return null;
  return { fx: a[0], fy: a[1], hx: b[0], hy: b[1], d: a[2] };
}
function segDist(px, py, ax, ay, bx, by) {
  const vx = bx - ax, vy = by - ay, l2 = vx * vx + vy * vy;
  const t = l2 ? clamp(((px - ax) * vx + (py - ay) * vy) / l2, 0, 1) : 0;
  return Math.hypot(px - (ax + vx * t), py - (ay + vy * t));
}
function entityAt(sx, sy, kinds) {
  if (!ok) return null;
  let best = null, bd = 1e9;
  for (const e of ents.values()) {
    if (!kinds.includes(e.kind)) continue;
    const s = screenOf(e);
    if (!s) continue;
    const tol = Math.max(11, Math.abs(s.fy - s.hy) * 0.32);
    const d = segDist(sx, sy, s.fx, s.fy - 2, s.hx, s.hy);
    if (d <= tol && s.d < bd) { bd = s.d; best = e; }
  }
  return best;
}

// ---------- input ----------
const pointers = new Map();
let dragging = null;     // {type:'box'|'orbit'|'pan'|'area', x0,y0, moved, button}
let hoverEnt = null;
let mouse = [0, 0];
let pinch = null;
let lastTap = 0;
let longTimer = 0;

function localPos(e) {
  const r = canvas.getBoundingClientRect();
  return [e.clientX - r.left, e.clientY - r.top];
}
function ground(sx, sy) { return ok ? E.pickGround(sx, sy) : null; }

canvas.addEventListener('pointerdown', (e) => {
  canvas.focus({ preventScroll: true });
  const [sx, sy] = localPos(e);
  pointers.set(e.pointerId, { x: sx, y: sy, type: e.pointerType });
  try { canvas.setPointerCapture(e.pointerId); } catch (err) { /* ignore */ }
  if (pointers.size === 2) {
    clearTimeout(longTimer);
    const [a, b] = Array.from(pointers.values());
    pinch = { d: Math.hypot(a.x - b.x, a.y - b.y), ang: Math.atan2(b.y - a.y, b.x - a.x) };
    dragging = null;
    return;
  }
  if (pointers.size > 2) return;
  const touchLike = e.pointerType === 'touch' || e.pointerType === 'pen';
  if (e.button === 1 || (e.button === 0 && spaceDown)) { dragging = { type: 'pan', x0: sx, y0: sy, lx: sx, ly: sy, moved: false, button: e.button }; spaceTap = false; return; }
  if (e.button === 2) { dragging = { type: 'orbit', x0: sx, y0: sy, lx: sx, ly: sy, moved: false, button: 2, shift: e.shiftKey }; return; }
  if (e.button !== 0) return;
  const mode = VC.mode;
  if (mode === 'area') {
    const g = ground(sx, sy);
    if (g) { dragging = { type: 'area', x0: sx, y0: sy, moved: false, button: 0 }; VC.draft = { x1: g.x, z1: g.z, x2: g.x, z2: g.z }; }
    return;
  }
  if (touchLike) {
    dragging = { type: 'pan', x0: sx, y0: sy, lx: sx, ly: sy, moved: false, button: 0, touch: true };
    clearTimeout(longTimer);
    longTimer = setTimeout(() => {
      if (dragging && !dragging.moved && dragging.touch) {
        dragging.long = true;
        const g = ground(sx, sy);
        if (g && VC.sel.size && !mode) VC.commandWorld(g.x, g.z, null, true);
      }
    }, 520);
    return;
  }
  dragging = { type: 'box', x0: sx, y0: sy, lx: sx, ly: sy, moved: false, button: 0, shift: e.shiftKey };
});

canvas.addEventListener('pointermove', (e) => {
  const [sx, sy] = localPos(e);
  mouse = [sx, sy];
  const p = pointers.get(e.pointerId);
  if (p) { p.x = sx; p.y = sy; }
  if (pinch && pointers.size === 2) {
    const [a, b] = Array.from(pointers.values());
    const d = Math.hypot(a.x - b.x, a.y - b.y), ang = Math.atan2(b.y - a.y, b.x - a.x);
    if (pinch.d > 0 && d > 0) { cam.gdist /= d / pinch.d; clampCam(); }
    let da = ang - pinch.ang;
    if (da > Math.PI) da -= Math.PI * 2; if (da < -Math.PI) da += Math.PI * 2;
    cam.gyaw -= da;
    pinch.d = d; pinch.ang = ang;
    return;
  }
  if (!dragging) return;
  const dx = sx - dragging.x0, dy = sy - dragging.y0;
  if (!dragging.moved && Math.hypot(dx, dy) > (dragging.touch ? 9 : 5)) { dragging.moved = true; clearTimeout(longTimer); }
  if (!dragging.moved) return;
  if (dragging.type === 'pan') {
    const k = cam.gdist / Math.max(300, H) * 1.25;
    pan(-(sx - dragging.lx) * k, (sy - dragging.ly) * k * (cam.gpitch > 0.9 ? 1 : 1.5));
    dragging.lx = sx; dragging.ly = sy;
  } else if (dragging.type === 'orbit') {
    cam.gyaw -= (sx - dragging.lx) * 0.006;
    cam.gpitch = clamp(cam.gpitch + (sy - dragging.ly) * 0.005, 0.12, 1.5);
    dragging.lx = sx; dragging.ly = sy;
  } else if (dragging.type === 'area') {
    const g = ground(sx, sy);
    if (g && VC.draft) { VC.draft.x2 = g.x; VC.draft.z2 = g.z; }
  } else if (dragging.type === 'box') {
    dragging.lx = sx; dragging.ly = sy;
  }
});

function endPointer(e, cancelled) {
  const [sx, sy] = localPos(e);
  pointers.delete(e.pointerId);
  clearTimeout(longTimer);
  if (pinch) { if (pointers.size < 2) pinch = null; dragging = null; return; }
  const d = dragging;
  dragging = null;
  if (!d || cancelled) { if (d && d.type === 'area') VC.draft = null; return; }
  const shift = e.shiftKey;
  if (d.type === 'orbit') {
    if (!d.moved) {    // a plain right click is an order
      const en = entityAt(sx, sy, ['enemy']);
      const g = ground(sx, sy);
      if (!VC.sel.size) return;
      if (en && !shift) VC.commandWorld(0, 0, en.u, false);
      else if (g) VC.commandWorld(g.x, g.z, null, shift);
    }
    return;
  }
  if (d.type === 'pan') {
    if (d.touch && !d.moved && !d.long) tap(sx, sy);
    return;
  }
  if (d.type === 'area') {
    const a = VC.draft;
    VC.draft = null;
    if (a && Math.hypot(a.x2 - a.x1, a.z2 - a.z1) > 0.5) { VC.fillArea(a.x1, a.z1, a.x2, a.z2); VC.setMode(null); VC.showTab('mission'); }
    return;
  }
  if (d.type === 'box') {
    if (d.moved) boxSelect(d.x0, d.y0, sx, sy, d.shift || shift);
    else tap(sx, sy, shift);
  }
}
canvas.addEventListener('pointerup', (e) => endPointer(e, false));
canvas.addEventListener('pointercancel', (e) => endPointer(e, true));
canvas.addEventListener('contextmenu', (e) => e.preventDefault());

// a click or tap without dragging
function tap(sx, sy, shift) {
  const mode = VC.mode;
  if (mode && mode !== 'area') {
    const g = ground(sx, sy);
    if (g) VC.modeClick(g.x, g.z, shift);
    return;
  }
  const u = entityAt(sx, sy, ['unit']);
  if (u) {
    const now = performance.now();
    if (shift) {
      const n = new Set(VC.sel);
      if (n.has(u.id)) n.delete(u.id); else n.add(u.id);
      VC.setSel(n);
    } else if (now - lastTap < 350 && VC.sel.has(u.id)) {
      // double click: everybody of the same role that is on screen
      const role = u.u && u.u.role;
      VC.setSel(Array.from(ents.values()).filter((o) => o.kind === 'unit' && o.u && o.u.role === role && screenOf(o)).map((o) => o.id));
    } else VC.setSel([u.id]);
    lastTap = now;
    return;
  }
  const en = entityAt(sx, sy, ['enemy']);
  if (VC.sel.size && en) { VC.commandWorld(0, 0, en.u, false); return; }
  if (VC.sel.size && pointers.size === 0 && lastPointerType === 'touch') {
    const g = ground(sx, sy);
    if (g) VC.commandWorld(g.x, g.z, null, false);
    return;
  }
  if (!shift) VC.setSel([]);
}
let lastPointerType = 'mouse';
canvas.addEventListener('pointerdown', (e) => { lastPointerType = e.pointerType; }, true);

function boxSelect(x0, y0, x1, y1, add) {
  const l = Math.min(x0, x1), r = Math.max(x0, x1), t = Math.min(y0, y1), b = Math.max(y0, y1);
  const picked = [];
  for (const e of ents.values()) {
    if (e.kind !== 'unit') continue;
    const s = screenOf(e);
    if (!s) continue;
    const cx = (s.fx + s.hx) / 2, cy = (s.fy + s.hy) / 2;
    if (cx >= l && cx <= r && cy >= t && cy <= b) picked.push(e.id);
  }
  if (add) { const n = new Set(VC.sel); picked.forEach((id) => n.add(id)); VC.setSel(n); } else VC.setSel(picked);
}

canvas.addEventListener('wheel', (e) => {
  e.preventDefault();
  const f = Math.exp(clamp(e.deltaY, -240, 240) * 0.0016);
  if (e.shiftKey) rotate(e.deltaY * 0.004); else zoom(f);
}, { passive: false });

// ---------- scene ----------
const ROLE_SKIN = { soldier: 'soldier', archer: 'archer', worker: 'worker' };
const ROLE_RGB = { soldier: [1, 0.54, 0.36], archer: [0.3, 0.82, 0.88], worker: [1, 0.84, 0.31] };
const ROLE_CSS = { soldier: '#ff8a5c', archer: '#4dd0e1', worker: '#ffd54f' };
function tierName(a) { return a || ''; }

function buildScene() {
  const ents3 = [], rings = [], lines = [], boxes = [];
  const sel = VC.sel;
  const vision = [];
  const hy = (e) => e.y;
  for (const e of ents.values()) {
    if (e.kind === 'owner') {
      ents3.push({ skin: 'owner', x: e.x, y: e.y, z: e.z, yaw: e.yaw, walk: e.phase, amp: e.amp });
      vision.push([e.x, e.z, 70]);
    } else if (e.kind === 'unit') {
      const u = e.u || {};
      ents3.push({ skin: ROLE_SKIN[u.role] || 'survivor', x: e.x, y: e.y, z: e.z, yaw: e.yaw, walk: e.phase, amp: e.amp, swing: e.swing, armor: tierName(u.armor), held: u.held || '' });
      if (vision.length < 23) vision.push([e.x, e.z, 48]);
      if (sel.has(e.id)) {
        const c = ROLE_RGB[u.role] || [1, 1, 1];
        rings.push({ x: e.x, y: hy(e), z: e.z, r: 0.85, color: [c[0], c[1], c[2], 0.95] });
        if (u.tx != null && u.tz != null) {
          const gy = E.heightAt(u.tx, u.tz);
          lines.push({ pts: [[e.x, hy(e) + 0.15, e.z], [u.tx, (gy === null ? hy(e) : gy) + 0.15, u.tz]], color: [c[0], c[1], c[2], 0.75] });
          rings.push({ x: u.tx, y: gy === null ? hy(e) : gy, z: u.tz, r: 0.5, color: [c[0], c[1], c[2], 0.7] });
        }
      } else if (hoverEnt === e) rings.push({ x: e.x, y: hy(e), z: e.z, r: 0.75, color: [1, 1, 1, 0.5] });
      if (/jang|attack/i.test(String(u.label || u.act || '')) || u.order === 'attack') {
        let best = null, bd = 14 * 14;
        for (const en of ents.values()) {
          if (en.kind !== 'enemy') continue;
          const d = (en.x - e.x) * (en.x - e.x) + (en.y - e.y) * (en.y - e.y) + (en.z - e.z) * (en.z - e.z);
          if (d < bd) { bd = d; best = en; }
        }
        if (best) lines.push({ pts: [[e.x, e.y + 1.0, e.z], [best.x, best.y + 0.9, best.z]], color: [1, 0.25, 0.3, 0.9] });
      }
    } else if (e.kind === 'enemy') {
      ents3.push({ mob: (e.u && e.u.type) || 'zombie', x: e.x, y: e.y, z: e.z, yaw: e.yaw, walk: e.phase, amp: e.amp });
      if (hoverEnt === e) rings.push({ x: e.x, y: e.y, z: e.z, r: 0.8, color: [1, 0.36, 0.42, 0.95] });
    }
  }
  // patrol path being drawn
  const pp = VC.patrol;
  if (pp && pp.length) {
    const pts = pp.map((p) => { const g = E.heightAt(p[0], p[1]); return [p[0], (g === null ? 64 : g) + 0.2, p[1]]; });
    lines.push({ pts, color: [0.45, 0.82, 1, 0.9] });
    for (const q of pts) rings.push({ x: q[0], y: q[1] - 0.2, z: q[2], r: 0.45, color: [0.45, 0.82, 1, 0.9] });
  }
  // an area being drawn or typed into the mission form
  const dr = VC.draft;
  const gy = VC.state && VC.state.owner ? Math.floor(VC.state.owner.y) - 1 : 64;
  if (dr) {
    const x1 = Math.floor(Math.min(dr.x1, dr.x2)), x2 = Math.floor(Math.max(dr.x1, dr.x2)) + 1, z1 = Math.floor(Math.min(dr.z1, dr.z2)), z2 = Math.floor(Math.max(dr.z1, dr.z2)) + 1;
    boxes.push({ x1, y1: gy, z1, x2, y2: gy + 1, z2, color: [0.6, 0.55, 1, 1] });
  } else if ($('pane-mission') && !$('pane-mission').hidden) {
    const v = ['bx1', 'by1', 'bz1', 'bx2', 'by2', 'bz2'].map((id) => parseFloat($(id).value));
    if (v.every(Number.isFinite)) {
      boxes.push({ x1: Math.min(v[0], v[3]), y1: Math.min(v[1], v[4]), z1: Math.min(v[2], v[5]), x2: Math.max(v[0], v[3]) + 1, y2: Math.max(v[1], v[4]) + 1, z2: Math.max(v[2], v[5]) + 1, color: [0.6, 0.55, 1, 1] });
    }
  }
  return { entities: ents3, rings, lines, boxes, vision, fog: showFog };
}

// ---------- labels ----------
function drawLabels() {
  lctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  lctx.clearRect(0, 0, W, H);
  if (!ok) return;
  const sel = VC.sel;
  const far = cam.dist > 150;
  lctx.textAlign = 'center';
  lctx.textBaseline = 'middle';
  const list = Array.from(ents.values()).filter((e) => e.kind !== 'owner' || true);
  for (const e of list) {
    const top = E.project(e.x, e.y + unitHeight(e) + 0.45, e.z);
    if (!top || top[0] < -40 || top[0] > W + 40 || top[1] < -40 || top[1] > H + 40) continue;
    const feet = E.project(e.x, e.y, e.z);
    const px = feet ? Math.abs(feet[1] - top[1]) : 20;   // body height on screen, a stand-in for the distance
    if (e.kind === 'unit') {
      const u = e.u || {};
      const col = ROLE_CSS[u.role] || '#fff';
      const isSel = sel.has(e.id);
      if (px >= 26 && !far) capsule(e, px, isSel);
      if (isSel && u.tx != null && u.tz != null) footprints(e, u);
      if (px < 26 || far) {       // too small to read: an RTS style marker
        lctx.fillStyle = 'rgba(8,8,14,.8)';
        lctx.beginPath(); lctx.arc(top[0], top[1] - 4, 6.5, 0, Math.PI * 2); lctx.fill();
        lctx.fillStyle = col;
        lctx.beginPath(); lctx.arc(top[0], top[1] - 4, isSel ? 5.2 : 4.2, 0, Math.PI * 2); lctx.fill();
        if (isSel) { lctx.strokeStyle = '#fff'; lctx.lineWidth = 1.5; lctx.beginPath(); lctx.arc(top[0], top[1] - 4, 7.5, 0, Math.PI * 2); lctx.stroke(); }
        continue;
      }
      if (showNames) {
        lctx.font = (isSel ? '700 ' : '600 ') + clamp(px * 0.2, 11, 15) + 'px system-ui, sans-serif';
        const name = u.name || e.id;
        const tw = lctx.measureText(name).width + 12;
        const y = top[1] - 14;
        lctx.fillStyle = isSel ? 'rgba(10,10,18,.9)' : 'rgba(10,10,18,.72)';
        roundRect(lctx, top[0] - tw / 2, y - 9, tw, 18, 9); lctx.fill();
        if (isSel) { lctx.strokeStyle = col; lctx.lineWidth = 1.2; roundRect(lctx, top[0] - tw / 2, y - 9, tw, 18, 9); lctx.stroke(); }
        lctx.fillStyle = '#f2f2f7';
        lctx.fillText(name, top[0], y + 0.5);
        hpBar(top[0], y + 14, clamp(px * 0.9, 34, 64), u.hp, u.max);
        if (px > 70 && (u.act || u.label)) {
          lctx.font = '500 11px system-ui, sans-serif';
          lctx.fillStyle = 'rgba(235,235,245,.85)';
          lctx.fillText(u.act || u.label, top[0], y + 27);
        }
      } else hpBar(top[0], top[1] - 6, 34, u.hp, u.max);
    } else if (e.kind === 'enemy') {
      const u = e.u || {};
      if (px < 18 || far) {
        lctx.fillStyle = 'rgba(255,93,108,.95)';
        lctx.beginPath(); lctx.arc(top[0], top[1] - 3, 3.4, 0, Math.PI * 2); lctx.fill();
        continue;
      }
      if (showNames && px > 34) {
        lctx.font = '600 11px system-ui, sans-serif';
        lctx.fillStyle = 'rgba(255,200,205,.95)';
        lctx.fillText(String(u.type || '').replace(/_/g, ' '), top[0], top[1] - 9);
      }
      hpBar(top[0], top[1] - 2, 28, u.hp, Math.max(u.hp, 20), true);
    } else if (e.kind === 'owner' && showNames && px > 24 && owner) {
      lctx.font = '700 12px system-ui, sans-serif';
      const tw = lctx.measureText(owner.name).width + 12;
      lctx.fillStyle = VC.accent;
      roundRect(lctx, top[0] - tw / 2, top[1] - 20, tw, 18, 9); lctx.fill();
      lctx.fillStyle = '#fff';
      lctx.fillText(owner.name, top[0], top[1] - 10.5);
    }
  }
  for (const p of places()) {
    const g = E.heightAt(p.x, p.z);
    const s = E.project(p.x, (g === null ? 66 : g) + 6, p.z);
    if (!s || s[0] < -60 || s[0] > W + 60 || s[1] < -20 || s[1] > H + 20) continue;
    lctx.font = '600 11.5px system-ui, sans-serif';
    const tw = lctx.measureText(p.t).width + 22;
    lctx.fillStyle = p.big ? VC.accent : 'rgba(10,10,18,.78)';
    roundRect(lctx, s[0] - tw / 2, s[1] - 9, tw, 18, 9); lctx.fill();
    lctx.fillStyle = lctx.strokeStyle = p.big ? '#fff' : VC.accent; lctx.lineWidth = 1.6;
    lctx.beginPath(); lctx.arc(s[0] - tw / 2 + 10, s[1], 3.2, 0, Math.PI * 2);
    if (p.seen) lctx.fill(); else lctx.stroke();
    lctx.fillStyle = '#f2f2f7';
    lctx.fillText(p.t, s[0] + 6, s[1] + 0.5);
  }
  // patrol numbers
  const pp = VC.patrol;
  if (pp) pp.forEach((p, i) => {
    const g = E.heightAt(p[0], p[1]);
    const s = E.project(p[0], (g === null ? 64 : g) + 1.2, p[1]);
    if (!s) return;
    lctx.font = '700 12px system-ui, sans-serif';
    lctx.fillStyle = 'rgba(8,8,14,.85)'; lctx.beginPath(); lctx.arc(s[0], s[1], 10, 0, Math.PI * 2); lctx.fill();
    lctx.fillStyle = '#9fd8ff'; lctx.fillText(String(i + 1), s[0], s[1] + 0.5);
  });
  // area size while drawing
  const dr = VC.draft;
  if (dr) {
    const g = E.heightAt(dr.x2, dr.z2);
    const s = E.project(dr.x2, (g === null ? 64 : g) + 2, dr.z2);
    if (s) {
      const t = (Math.floor(Math.abs(dr.x2 - dr.x1)) + 1) + ' × ' + (Math.floor(Math.abs(dr.z2 - dr.z1)) + 1);
      lctx.font = '700 12px system-ui, sans-serif';
      const tw = lctx.measureText(t).width + 14;
      lctx.fillStyle = 'rgba(10,10,18,.9)'; roundRect(lctx, s[0] - tw / 2, s[1] - 10, tw, 20, 10); lctx.fill();
      lctx.fillStyle = '#fff'; lctx.fillText(t, s[0], s[1] + 0.5);
    }
  }
  // the selection rectangle
  if (dragging && dragging.type === 'box' && dragging.moved) {
    const l = Math.min(dragging.x0, dragging.lx), t = Math.min(dragging.y0, dragging.ly), w = Math.abs(dragging.lx - dragging.x0), h = Math.abs(dragging.ly - dragging.y0);
    lctx.fillStyle = VC.accent + '29'; lctx.fillRect(l, t, w, h);
    lctx.strokeStyle = 'rgba(160,150,255,.95)'; lctx.lineWidth = 1.2; lctx.strokeRect(l + 0.5, t + 0.5, w, h);
  }
}
// A capsule outline around a unit, as in an RTS: bright green when selected, faint otherwise.
function capsule(e, px, isSel) {
  const head = E.project(e.x, e.y + unitHeight(e), e.z), foot = E.project(e.x, e.y, e.z);
  if (!head || !foot) return;
  const h = Math.abs(foot[1] - head[1]);
  const w = Math.max(5, h * 0.3), x = head[0], y0 = head[1] - w * 0.35, y1 = foot[1] + w * 0.2;
  if (y1 - y0 < w * 2) return;
  lctx.beginPath();
  lctx.moveTo(x - w, y0 + w);
  lctx.arc(x, y0 + w, w, Math.PI, 0);
  lctx.lineTo(x + w, y1 - w);
  lctx.arc(x, y1 - w, w, 0, Math.PI);
  lctx.closePath();
  lctx.strokeStyle = isSel ? 'rgba(88,240,124,.95)' : 'rgba(150,255,180,.38)';
  lctx.lineWidth = isSel ? 2 : 1.2;
  lctx.stroke();
  if (isSel) { lctx.fillStyle = 'rgba(88,240,124,.10)'; lctx.fill(); }
}
// Green diamonds along the way to the place a selected unit is going to.
function footprints(e, u) {
  const dx = u.tx - e.x, dz = u.tz - e.z, d = Math.hypot(dx, dz);
  if (d < 2.5) return;
  const n = Math.min(40, Math.floor(d / 1.6));
  for (let i = 1; i <= n; i++) {
    const k = (i * 1.6) / d, wx = e.x + dx * k, wz = e.z + dz * k;
    const g = E.heightAt(wx, wz);
    const s = E.project(wx, (g === null ? e.y : g) + 0.1, wz);
    if (!s || s[0] < -10 || s[0] > W + 10 || s[1] < -10 || s[1] > H + 10) continue;
    const r = 4.2;
    lctx.fillStyle = 'rgba(88,240,124,' + (0.9 - 0.5 * i / n).toFixed(2) + ')';
    lctx.beginPath(); lctx.moveTo(s[0], s[1] - r); lctx.lineTo(s[0] + r * 1.3, s[1]); lctx.lineTo(s[0], s[1] + r); lctx.lineTo(s[0] - r * 1.3, s[1]); lctx.closePath(); lctx.fill();
  }
}
function hpBar(x, y, w, hp, max, enemy) {
  const f = clamp(hp / Math.max(1, max), 0, 1);
  lctx.fillStyle = 'rgba(0,0,0,.6)';
  lctx.fillRect(x - w / 2 - 1, y - 1.5, w + 2, 6);
  lctx.fillStyle = enemy ? '#ff5d6c' : f < 0.3 ? '#ff7b86' : f < 0.6 ? '#ffcf5c' : '#7be495';
  lctx.fillRect(x - w / 2, y - 0.5, w * f, 4);
}
function roundRect(g, x, y, w, h, r) {
  g.beginPath();
  g.moveTo(x + r, y); g.arcTo(x + w, y, x + w, y + h, r); g.arcTo(x + w, y + h, x, y + h, r); g.arcTo(x, y + h, x, y, r); g.arcTo(x, y, x + w, y, r);
  g.closePath();
}

// ---------- minimap ----------
let miniDirty = true, miniScale = 0.7, miniLast = 0, miniDrag = false;
function drawMini(now) {
  if (!miniDirty && now - miniLast < 250) return;
  miniDirty = false; miniLast = now;
  const S = mini.width;
  mctx.setTransform(1, 0, 0, 1, 0, 0);
  mctx.fillStyle = '#0a0a10';
  mctx.fillRect(0, 0, S, S);
  const cx = ok ? cam.tx : 0, cz = ok ? cam.tz : 0;
  const half = S / 2 / miniScale;
  mctx.imageSmoothingEnabled = false;
  const c0 = Math.floor((cx - half) / 16), c1 = Math.floor((cx + half) / 16), d0 = Math.floor((cz - half) / 16), d1 = Math.floor((cz + half) / 16);
  for (let a = c0; a <= c1; a++) {
    for (let b = d0; b <= d1; b++) {
      const t = tiles.get(a + ',' + b);
      if (!t) continue;
      mctx.drawImage(t, Math.round((a * 16 - cx) * miniScale + S / 2), Math.round((b * 16 - cz) * miniScale + S / 2), Math.ceil(16 * miniScale), Math.ceil(16 * miniScale));
    }
  }
  const sx = (x) => (x - cx) * miniScale + S / 2, sz = (z) => (z - cz) * miniScale + S / 2;
  // what the camera sees
  if (ok) {
    const pts = [[0, H * 0.3], [W, H * 0.3], [W, H], [0, H]].map(([x, y]) => ground(x, y)).filter(Boolean);
    if (pts.length === 4) {
      mctx.strokeStyle = 'rgba(255,255,255,.75)'; mctx.lineWidth = 1;
      mctx.beginPath(); pts.forEach((p, i) => { const X = sx(p.x), Z = sz(p.z); if (i) mctx.lineTo(X, Z); else mctx.moveTo(X, Z); }); mctx.closePath(); mctx.stroke();
    }
  }
  for (const p of places()) {
    const X = clamp(sx(p.x), 4, S - 4), Z = clamp(sz(p.z), 4, S - 4);
    if (!p.big && (X !== sx(p.x) || Z !== sz(p.z))) continue; // chetga faqat muhimlari chiqadi
    mctx.fillStyle = mctx.strokeStyle = VC.accent; mctx.lineWidth = 1.5;
    mctx.beginPath(); mctx.moveTo(X, Z - 4); mctx.lineTo(X + 4, Z); mctx.lineTo(X, Z + 4); mctx.lineTo(X - 4, Z); mctx.closePath();
    if (p.seen || p.big) mctx.fill(); else mctx.stroke();
  }
  for (const e of ents.values()) {
    const X = sx(e.x), Z = sz(e.z);
    if (X < -4 || Z < -4 || X > S + 4 || Z > S + 4) continue;
    if (e.kind === 'enemy') { mctx.fillStyle = '#ff5d6c'; mctx.fillRect(X - 1.5, Z - 1.5, 3, 3); }
    else if (e.kind === 'owner') { mctx.fillStyle = '#fff'; mctx.beginPath(); mctx.arc(X, Z, 3.2, 0, Math.PI * 2); mctx.fill(); }
    else {
      const sel = VC.sel.has(e.id);
      mctx.fillStyle = ROLE_CSS[e.u && e.u.role] || '#fff';
      mctx.fillRect(X - (sel ? 3 : 2), Z - (sel ? 3 : 2), sel ? 6 : 4, sel ? 6 : 4);
      if (sel) { mctx.strokeStyle = '#fff'; mctx.lineWidth = 1; mctx.strokeRect(X - 3.5, Z - 3.5, 7, 7); }
    }
  }
  $('miniCap').textContent = chunkCount + ' chunk';
}
function miniJump(e) {
  const r = mini.getBoundingClientRect();
  const S = mini.width;
  const px = (e.clientX - r.left) / r.width * S, pz = (e.clientY - r.top) / r.height * S;
  followId = null;
  cam.gx = cam.tx + (px - S / 2) / miniScale;
  cam.gz = cam.tz + (pz - S / 2) / miniScale;
}
mini.addEventListener('pointerdown', (e) => { miniDrag = true; try { mini.setPointerCapture(e.pointerId); } catch (err) { /* ignore */ } miniJump(e); });
mini.addEventListener('pointermove', (e) => { if (miniDrag) miniJump(e); });
mini.addEventListener('pointerup', () => { miniDrag = false; });
mini.addEventListener('wheel', (e) => { e.preventDefault(); miniScale = clamp(miniScale * (e.deltaY < 0 ? 1.2 : 1 / 1.2), 0.25, 3); miniDirty = true; }, { passive: false });

// ---------- loop ----------
VC.redraw = () => { miniDirty = true; };
let last = performance.now();
function frame(now) {
  const dt = clamp((now - last) / 1000, 0.001, 0.1);
  last = now;
  stepEnts(dt);
  if (ok) {
    stepCamera(dt);
    hoverEnt = !dragging && !pinch && pointers.size === 0 ? entityAt(mouse[0], mouse[1], VC.sel.size ? ['unit', 'enemy'] : ['unit']) : null;
    canvas.style.cursor = VC.mode ? 'crosshair' : hoverEnt ? (hoverEnt.kind === 'enemy' ? 'crosshair' : 'pointer') : dragging && dragging.type !== 'box' ? 'grabbing' : '';
    E.frame(dt, buildScene());
  }
  drawLabels();
  drawMini(now);
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);

// exposed for the page's own tests
window.VCmap = { ents, cam, E, tiles, syncMap, onState };
})();
