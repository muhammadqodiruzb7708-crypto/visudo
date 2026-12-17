(() => {
'use strict';

// ---------- helpers ----------
const $ = (id) => document.getElementById(id);
const qa = (sel, root) => Array.from((root || document).querySelectorAll(sel));
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const ROLE = {
  soldier: { title: 'Askar', color: '#ff8a5c' },
  archer: { title: "O'qchi", color: '#4dd0e1' },
  worker: { title: 'Ishchi', color: '#ffd54f' },
};
const KIND_TEXT = { mine: 'Qazish', build: 'Qurish', move: 'Borish', attack_move: 'Hujum bilan borish', guard: "Qo'riqlash" };
const STATUS_TEXT = { pending: 'kutmoqda', running: 'ishlamoqda', done: 'tayyor', failed: 'xato', skipped: "o'tkazildi", cancelled: 'bekor', partial: 'qisman' };

function el(tag, cls, text) {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text != null) e.textContent = text;
  return e;
}

// ---------- token ----------
let token = '';
try {
  const m = /[#&]t=([A-Za-z0-9_-]+)/.exec(location.hash);
  if (m) {
    token = m[1];
    sessionStorage.setItem('visudo-token', token);
    history.replaceState(null, '', location.pathname);
  } else {
    token = sessionStorage.getItem('visudo-token') || '';
  }
} catch (e) { /* storage may be blocked: the token then lives only in this page */ }

// ---------- state ----------
let state = null;
let mapInfo = null;      // {ver, x0, z0, w, canvas}
let sel = new Set();
let selTouched = 0;
let mode = null;         // null | move | attack_move | guard | patrol | area | point
let patrol = [];
let draft = null;        // {x1,z1,x2,z2} in world coordinates while drawing an area
let view = { cx: 0, cz: 0, scale: 5, follow: true };
let connectionFails = 0;
let authFailed = false;
let dirty = true;

const canvas = $('map');
const ctx = canvas.getContext('2d');
let W = 0, H = 0, dpr = 1;

function resize() {
  dpr = window.devicePixelRatio || 1;
  const r = canvas.getBoundingClientRect();
  W = Math.max(1, Math.round(r.width));
  H = Math.max(1, Math.round(r.height));
  canvas.width = Math.round(W * dpr);
  canvas.height = Math.round(H * dpr);
  dirty = true;
}
new ResizeObserver(resize).observe(canvas);
window.addEventListener('resize', resize);

const toScreen = (x, z) => [(x - view.cx) * view.scale + W / 2, (z - view.cz) * view.scale + H / 2];
const toWorld = (sx, sy) => [(sx - W / 2) / view.scale + view.cx, (sy - H / 2) / view.scale + view.cz];

// ---------- toasts ----------
function toast(text, bad) {
  const t = el('div', 'toast' + (bad ? ' err' : ''), text);
  $('toasts').appendChild(t);
  setTimeout(() => t.remove(), bad ? 5200 : 3000);
}

// ---------- network ----------
async function getJson(path) {
  const r = await fetch(path, { headers: { 'X-Token': token }, cache: 'no-store' });
  if (r.status === 401) { authFailed = true; throw new Error('auth'); }
  if (r.status === 204) return null;
  if (!r.ok) throw new Error('http ' + r.status);
  return r.json();
}

async function post(cmd, quiet) {
  try {
    const r = await fetch('/api/command', {
      method: 'POST',
      headers: { 'X-Token': token, 'Content-Type': 'application/json' },
      body: JSON.stringify(cmd),
    });
    let j = {};
    try { j = await r.json(); } catch (e) { /* no body */ }
    if (r.status === 401) { authFailed = true; showBanner(); return null; }
    if (!r.ok || !j.ok) { toast(j.error || 'Xato ' + r.status, true); return null; }
    if (!quiet && j.msg) toast(j.msg);
    poll();
    return j;
  } catch (e) {
    toast("Ulanib bo'lmadi", true);
    return null;
  }
}

let polling = false;
async function poll() {
  if (polling) return;
  polling = true;
  try {
    const s = await getJson('/api/state');
    connectionFails = 0;
    authFailed = false;
    applyState(s);
    if (s.mapVer !== (mapInfo ? mapInfo.ver : -1) && s.mapVer > 0) await loadMap(s.mapVer);
  } catch (e) {
    if (e.message !== 'auth') connectionFails++;
  } finally {
    polling = false;
    showBanner();
  }
}

function showBanner() {
  const b = $('banner');
  const conn = $('chipConn');
  let text = '';
  if (!token) text = "Havolada kalit yo'q. O'yinda /visudo army web buyrug'ini yozing va chiqqan havolani oching.";
  else if (authFailed) text = "Kalit noto'g'ri yoki eskirgan. O'yinda /visudo army web orqali yangi havolani oling.";
  else if (connectionFails >= 3) text = "O'yin bilan aloqa uzildi. O'yin ochiqmi va Armiya moduli yoqilganmi?";
  b.hidden = !text;
  b.textContent = text;
  const ok = !text && state;
  conn.classList.toggle('ok', !!ok);
  conn.classList.toggle('bad', !!text);
  $('connText').textContent = ok ? 'ulangan' : text ? 'uzilgan' : 'ulanmoqda';
}

async function loadMap(ver) {
  const m = await getJson('/api/map?v=' + (mapInfo ? mapInfo.ver : -1));
  if (!m) return;
  const bin = atob(m.data);
  const img = new ImageData(m.w, m.w);
  const pal = m.pal;
  for (let i = 0; i < m.w * m.w; i++) {
    const c = pal[bin.charCodeAt(i)] | 0;
    img.data[i * 4] = (c >> 16) & 255;
    img.data[i * 4 + 1] = (c >> 8) & 255;
    img.data[i * 4 + 2] = c & 255;
    img.data[i * 4 + 3] = 255;
  }
  const off = document.createElement('canvas');
  off.width = off.height = m.w;
  off.getContext('2d').putImageData(img, 0, 0);
  mapInfo = { ver: m.ver, x0: m.x0, z0: m.z0, w: m.w, canvas: off };
  dirty = true;
}

// ---------- state handling ----------
let lastSig = '';
function applyState(s) {
  const first = !state;
  state = s;
  const ids = new Set(s.units.map((u) => u.id));
  for (const id of Array.from(sel)) if (!ids.has(id)) sel.delete(id);
  if (Date.now() - selTouched > 1500) {
    const serverSel = (s.selected || []).filter((id) => ids.has(id));
    if (serverSel.length !== sel.size || serverSel.some((id) => !sel.has(id))) sel = new Set(serverSel);
  }
  if (first || view.follow) {
    if (s.owner) { view.cx = s.owner.x; view.cz = s.owner.z; }
  }
  $('chipUnits').textContent = s.units.length + ' birlik';
  const running = s.missions.filter((m) => m.status === 'running').length;
  $('chipMissions').textContent = running + ' missiya';
  $('chipOwner').textContent = s.owner ? `${s.owner.name}  ${Math.round(s.owner.x)}, ${Math.round(s.owner.y)}, ${Math.round(s.owner.z)}` : '—';
  const sig = JSON.stringify([s.units.map((u) => [u.id, u.name, Math.round(u.hp), u.label]), Array.from(sel)]);
  if (sig !== lastSig) { lastSig = sig; renderUnits(); }
  renderMissions();
  renderLog();
  renderProposal();
  renderAiHint();
  $('disband').disabled = sel.size === 0;
  qa('.cmd').forEach((b) => { if (b.dataset.act || b.dataset.mode) b.disabled = sel.size === 0; });
  dirty = true;
}

// ---------- selection ----------
let syncTimer = 0;
function setSel(ids, quiet) {
  sel = new Set(ids);
  selTouched = Date.now();
  lastSig = '';
  if (state) renderUnits();
  $('disband').disabled = sel.size === 0;
  qa('.cmd').forEach((b) => { if (b.dataset.act || b.dataset.mode) b.disabled = sel.size === 0; });
  dirty = true;
  if (!quiet) {
    clearTimeout(syncTimer);
    syncTimer = setTimeout(() => post({ type: 'select', mode: 'set', units: Array.from(sel) }, true), 200);
  }
}

function selectBy(spec) {
  if (!state) return;
  if (spec === 'none') return setSel([]);
  if (spec === 'all') return setSel(state.units.map((u) => u.id));
  if (spec.startsWith('role:')) {
    const role = spec.slice(5);
    setSel(state.units.filter((u) => u.role === role).map((u) => u.id));
  }
}

// ---------- unit list ----------
function shapeEl(role) {
  const i = el('i', 'sh ' + (role === 'soldier' ? 'sq' : role === 'archer' ? 'tri' : 'dia'));
  i.style.color = ROLE[role] ? ROLE[role].color : '#fff';
  return i;
}

function renderUnits() {
  const list = $('unitList');
  list.textContent = '';
  const units = state ? state.units : [];
  $('unitsEmpty').hidden = units.length > 0;
  for (const u of units) {
    const li = el('li');
    const b = el('button', 'unit');
    b.type = 'button';
    b.setAttribute('aria-pressed', sel.has(u.id) ? 'true' : 'false');
    b.appendChild(shapeEl(u.role));
    b.appendChild(el('span', 'nm', u.name));
    const hp = el('span', 'hp' + (u.hp / u.max < 0.3 ? ' crit' : u.hp / u.max < 0.6 ? ' low' : ''));
    hp.setAttribute('role', 'img');
    hp.setAttribute('aria-label', `Jon ${Math.round(u.hp)} / ${Math.round(u.max)}`);
    const bar = el('i');
    bar.style.width = clamp(u.hp / u.max * 100, 0, 100) + '%';
    hp.appendChild(bar);
    b.appendChild(hp);
    b.appendChild(el('span', 'st', u.label + (u.job ? ' · ' + u.job : '')));
    b.addEventListener('click', (ev) => {
      if (ev.shiftKey || ev.ctrlKey || ev.metaKey) {
        const n = new Set(sel);
        if (n.has(u.id)) n.delete(u.id); else n.add(u.id);
        setSel(n);
      } else if (sel.size === 1 && sel.has(u.id)) {
        setSel([]);
      } else {
        setSel([u.id]);
        view.follow = false;
        view.cx = u.x;
        view.cz = u.z;
      }
    });
    li.appendChild(b);
    list.appendChild(li);
  }
}

// ---------- missions ----------
let missionSig = '';
function renderMissions() {
  const ms = state.missions;
  const sig = JSON.stringify(ms);
  if (sig === missionSig) return;
  missionSig = sig;
  const box = $('missionList');
  box.textContent = '';
  $('missionsEmpty').hidden = ms.length > 0;
  for (const m of ms.slice().reverse()) {
    const card = el('article', 'mission');
    const head = el('header');
    head.appendChild(el('h4', null, '#' + m.id + ' ' + m.title));
    head.appendChild(el('span', 'badge ' + m.status, STATUS_TEXT[m.status] || m.status));
    card.appendChild(head);
    const bar = el('div', 'bar');
    const fill = el('i');
    fill.style.width = clamp(m.progress, 0, 100) + '%';
    bar.appendChild(fill);
    card.appendChild(bar);
    const ul = el('ul', 'jobs');
    for (const j of m.jobs) {
      const li = el('li', 'job');
      li.appendChild(el('span', null, j.id + ' · ' + (j.title || KIND_TEXT[j.kind] || j.kind)));
      li.appendChild(el('span', 'badge ' + j.status, STATUS_TEXT[j.status] || j.status));
      const meta = el('span', 'meta');
      const bits = [];
      if (j.unit) bits.push(j.unit);
      if (j.total) bits.push(`${j.done}/${j.total}`);
      if (j.attempts > 1) bits.push(j.attempts + '-urinish');
      if (j.note) bits.push(j.note);
      meta.textContent = bits.join(' · ');
      if (j.deps && j.deps.length) {
        const a = el('span', 'after', (bits.length ? ' · ' : '') + 'keyin: ' + j.deps.join(', '));
        meta.appendChild(a);
      }
      if (bits.length || (j.deps && j.deps.length)) li.appendChild(meta);
      ul.appendChild(li);
    }
    card.appendChild(ul);
    if (m.status === 'running') {
      const row = el('div', 'row');
      const c = el('button', 'small bad', 'Bekor qilish');
      c.type = 'button';
      c.addEventListener('click', () => post({ type: 'cancel', mission: m.id }));
      row.appendChild(c);
      card.appendChild(row);
    }
    box.appendChild(card);
  }
}

let logSig = '';
function renderLog() {
  const log = state.log || [];
  const sig = log.length ? String(log[log.length - 1].seq) : '';
  if (sig === logSig) return;
  logSig = sig;
  const ul = $('logList');
  ul.textContent = '';
  $('logEmpty').hidden = log.length > 0;
  for (const e of log.slice().reverse()) {
    const li = el('li', e.type);
    li.appendChild(el('time', null, fmtTick(e.tick)));
    li.appendChild(document.createTextNode(e.text));
    ul.appendChild(li);
  }
}
function fmtTick(t) {
  const s = Math.floor(t / 20);
  return String(Math.floor(s / 60)).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0');
}

// ---------- AI ----------
function renderAiHint() {
  const ai = state.ai || {};
  $('aiHint').textContent = ai.enabled
    ? "AI reja tuzadi, siz ko'rib chiqib tasdiqlaysiz. Tasdiqlamaguncha hech narsa bajarilmaydi."
    : "AI sozlanmagan. Sozlash uchun visudo/army.json faylida \"ai\" bo'limiga agent qo'shing (README'da misol bor).";
  $('aiSend').disabled = !ai.enabled || (state.proposal && state.proposal.status === 'thinking');
}

let proposalSig = '';
function renderProposal() {
  const p = state.proposal;
  const sig = JSON.stringify(p);
  if (sig === proposalSig) return;
  proposalSig = sig;
  const box = $('proposal');
  box.textContent = '';
  if (!p) return;
  const card = el('div', 'proposal');
  if (p.status === 'thinking') {
    card.appendChild(el('p', 'muted', "AI o'ylayapti…"));
  } else if (p.status === 'error') {
    card.appendChild(el('p', 'warn', p.error || 'Xato'));
    (p.tried || []).forEach((t) => card.appendChild(el('p', 'muted', t)));
    const r = el('button', 'small', 'Yopish');
    r.type = 'button';
    r.addEventListener('click', () => post({ type: 'reject' }, true));
    card.appendChild(r);
  } else {
    card.appendChild(el('h4', null, p.title + (p.agent ? '  ·  ' + p.agent : '')));
    const ul = el('ul', 'jobs');
    for (const j of p.jobs) {
      const li = el('li', 'job');
      li.appendChild(el('span', null, j.id + ' · ' + (j.title || KIND_TEXT[j.kind])));
      li.appendChild(el('span', 'badge', KIND_TEXT[j.kind] || j.kind));
      if (j.deps && j.deps.length) li.appendChild(el('span', 'meta after', 'keyin: ' + j.deps.join(', ')));
      ul.appendChild(li);
    }
    card.appendChild(ul);
    (p.warnings || []).forEach((w) => card.appendChild(el('p', 'warn', w)));
    const row = el('div', 'row');
    const ok = el('button', 'primary', 'Tasdiqlash');
    ok.type = 'button';
    ok.addEventListener('click', () => post({ type: 'confirm' }));
    const no = el('button', 'danger', 'Rad etish');
    no.type = 'button';
    no.addEventListener('click', () => post({ type: 'reject' }, true));
    row.appendChild(ok);
    row.appendChild(no);
    card.appendChild(row);
  }
  box.appendChild(card);
}

$('aiSend').addEventListener('click', async () => {
  const t = $('aiText').value.trim();
  if (!t) return toast('Avval buyruqni yozing', true);
  await post({ type: 'ai', prompt: t });
});

// ---------- tabs ----------
function showTab(name) {
  qa('.tabs button').forEach((b) => {
    const on = b.dataset.tab === name;
    b.setAttribute('aria-selected', on ? 'true' : 'false');
    b.tabIndex = on ? 0 : -1;
    $('pane-' + b.dataset.tab).hidden = !on;
  });
}
qa('.tabs button').forEach((b, i, all) => {
  b.addEventListener('click', () => showTab(b.dataset.tab));
  b.addEventListener('keydown', (e) => {
    if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
    const n = all[(i + (e.key === 'ArrowRight' ? 1 : all.length - 1)) % all.length];
    n.focus();
    showTab(n.dataset.tab);
  });
});

// ---------- commands ----------
const MODE_HINT = {
  move: 'Borish joyini bosing',
  attack_move: 'Hujum bilan boriladigan joyni bosing',
  guard: "Qo'riqlanadigan joyni bosing",
  patrol: "Patrul nuqtalarini ketma-ket bosing, so'ng Enter (yoki «Tayyor»)",
  area: 'Maydonni xaritada sudrab chizing',
  point: 'Nuqtani bosing',
};

function setMode(m) {
  mode = m;
  patrol = [];
  draft = null;
  qa('.cmd[data-mode]').forEach((b) => b.setAttribute('aria-pressed', b.dataset.mode === m ? 'true' : 'false'));
  $('pickArea').setAttribute('aria-pressed', m === 'area' ? 'true' : 'false');
  canvas.style.cursor = m ? 'crosshair' : '';
  const h = $('hint');
  h.textContent = '';
  if (m) {
    h.appendChild(document.createTextNode(MODE_HINT[m]));
    if (m === 'patrol') {
      const done = el('button', 'small', 'Tayyor');
      done.type = 'button';
      done.style.marginLeft = '10px';
      done.addEventListener('click', finishPatrol);
      h.appendChild(done);
    }
    const cancel = el('button', 'small', 'Bekor');
    cancel.type = 'button';
    cancel.style.marginLeft = '8px';
    cancel.addEventListener('click', () => setMode(null));
    h.appendChild(cancel);
  }
  h.hidden = !m;
  dirty = true;
}

function ids() { return Array.from(sel); }
const r1 = (v) => Math.round(v * 10) / 10;

function order(kind, wx, wz, extra) {
  if (!sel.size) return toast('Avval birlik tanlang', true);
  const cmd = Object.assign({ type: 'order', kind, units: ids() }, extra || {});
  if (wx !== undefined) cmd.at = [r1(wx), r1(wz)];
  return post(cmd);
}
function finishPatrol() {
  if (patrol.length < 2) return toast('Kamida 2 nuqta kerak', true);
  order('patrol', undefined, undefined, { points: patrol.map((p) => [r1(p[0]), r1(p[1])]) });
  setMode(null);
}

qa('.cmd').forEach((b) => b.addEventListener('click', () => {
  if (b.dataset.act === 'stop') return order('stop');
  if (b.dataset.act === 'follow') return order('follow');
  setMode(mode === b.dataset.mode ? null : b.dataset.mode);
}));
qa('[data-select]').forEach((b) => b.addEventListener('click', () => selectBy(b.dataset.select)));
qa('[data-spawn]').forEach((b) => b.addEventListener('click', () => {
  post({ type: 'spawn', role: b.dataset.spawn, count: clamp(parseInt($('spawnCount').value, 10) || 1, 1, 16) });
}));
let disbandArmed = 0;
$('disband').addEventListener('click', () => {
  if (!sel.size) return;
  if (Date.now() - disbandArmed < 3000) { disbandArmed = 0; $('disband').textContent = 'Tanlanganlarni tarqatish'; post({ type: 'disband', units: ids() }); return; }
  disbandArmed = Date.now();
  $('disband').textContent = 'Aniqmi? Yana bosing';
  setTimeout(() => { if (Date.now() - disbandArmed >= 2900) { disbandArmed = 0; $('disband').textContent = 'Tanlanganlarni tarqatish'; } }, 3100);
});

// ---------- mission form ----------
let mKind = 'build';
function setKind(k) {
  mKind = k;
  qa('#mKind button').forEach((b) => b.setAttribute('aria-checked', b.dataset.kind === k ? 'true' : 'false'));
  const box = k === 'build' || k === 'clear' || k === 'house';
  $('areaGroup').hidden = !box;
  $('pointGroup').hidden = box;
  $('blockGroup').hidden = k !== 'build';
  $('wallGroup').hidden = k !== 'house';
  $('armyGroup').hidden = box;
  $('secField').hidden = k !== 'guard';
  $('workerGroup').hidden = !box;
}
qa('#mKind button').forEach((b) => b.addEventListener('click', () => setKind(b.dataset.kind)));

const num = (id) => { const v = parseFloat($(id).value); return Number.isFinite(v) ? v : null; };
function areaFromInputs() {
  const v = ['bx1', 'by1', 'bz1', 'bx2', 'by2', 'bz2'].map(num);
  return v.some((x) => x === null) ? null : v.map(Math.floor);
}
function updateAreaInfo() {
  const a = areaFromInputs();
  const info = $('areaInfo');
  if (!a) { info.textContent = ''; return; }
  const dx = Math.abs(a[3] - a[0]) + 1, dy = Math.abs(a[4] - a[1]) + 1, dz = Math.abs(a[5] - a[2]) + 1;
  const vol = dx * dy * dz;
  const max = state && state.limits ? state.limits.maxVolume : 20000;
  info.textContent = `${dx}×${dy}×${dz} = ${vol} blok` + (vol > max ? ` (eng ko'pi ${max})` : '');
}
['bx1', 'by1', 'bz1', 'bx2', 'by2', 'bz2'].forEach((id) => $(id).addEventListener('input', () => { updateAreaInfo(); dirty = true; }));

function groundY() { return state && state.owner ? Math.floor(state.owner.y) - 1 : 64; }
function fillArea(x1, z1, x2, z2) {
  const y1 = groundY();
  const h = mKind === 'house' ? 4 : mKind === 'clear' ? 1 : 0;
  $('bx1').value = Math.floor(Math.min(x1, x2));
  $('bz1').value = Math.floor(Math.min(z1, z2));
  $('bx2').value = Math.floor(Math.max(x1, x2));
  $('bz2').value = Math.floor(Math.max(z1, z2));
  $('by1').value = y1;
  $('by2').value = y1 + h;
  updateAreaInfo();
}
$('pickArea').addEventListener('click', () => { setMode(mode === 'area' ? null : 'area'); });
$('pickPoint').addEventListener('click', () => { setMode(mode === 'point' ? null : 'point'); });
$('nearMe').addEventListener('click', () => {
  if (!state || !state.owner) return;
  const o = state.owner;
  fillArea(Math.floor(o.x) + 2, Math.floor(o.z) + 2, Math.floor(o.x) + 8, Math.floor(o.z) + 8);
});

$('startMission').addEventListener('click', async () => {
  let cmd;
  const workers = clamp(parseInt($('mWorkers').value, 10) || 1, 1, 8);
  if (mKind === 'build' || mKind === 'clear' || mKind === 'house') {
    const a = areaFromInputs();
    if (!a) return toast('Maydonni to‘ldiring yoki xaritadan chizing', true);
    if (mKind === 'clear') cmd = { type: 'mission', preset: 'clear', box: a, workers };
    else if (mKind === 'build') cmd = { type: 'mission', preset: 'build', box: a, block: $('mBlock').value.trim(), shape: $('mShape').value, workers, clear: $('mClear').checked };
    else cmd = { type: 'mission', preset: 'house', box: a, wall: $('hWall').value.trim(), floor: $('hFloor').value.trim(), roof: $('hRoof').value.trim(), workers };
  } else {
    const x = num('px'), z = num('pz');
    if (x === null || z === null) return toast('Nuqtani kiriting yoki xaritadan tanlang', true);
    const y = num('py') === null ? (state && state.owner ? state.owner.y : 64) : num('py');
    const soldiers = clamp(parseInt($('mSoldiers').value, 10) || 0, 0, 16), archers = clamp(parseInt($('mArchers').value, 10) || 0, 0, 16);
    cmd = { type: 'mission', preset: mKind, at: [x, y, z], soldiers, archers };
    if (mKind === 'guard') cmd.seconds = clamp(parseInt($('mSeconds').value, 10) || 120, 5, 1800);
  }
  const r = await post(cmd);
  if (r) showTab('mission');
});
setKind('build');

// ---------- map input ----------
const pointers = new Map();
let drag = null;         // {mode:'select'|'pan'|'area', sx, sy, moved}
let pinch = null;
let spaceDown = false;

function localPos(e) {
  const r = canvas.getBoundingClientRect();
  return [e.clientX - r.left, e.clientY - r.top];
}

function unitAt(sx, sy, maxPx) {
  if (!state) return null;
  let best = null, bd = (maxPx || 12) ** 2;
  for (const u of state.units) {
    const [ux, uy] = toScreen(u.x, u.z);
    const d = (ux - sx) ** 2 + (uy - sy) ** 2;
    if (d <= bd) { bd = d; best = u; }
  }
  return best;
}
function enemyAt(sx, sy) {
  if (!state) return null;
  let best = null, bd = 14 ** 2;
  for (const u of state.enemies || []) {
    const [ux, uy] = toScreen(u.x, u.z);
    const d = (ux - sx) ** 2 + (uy - sy) ** 2;
    if (d <= bd) { bd = d; best = u; }
  }
  return best;
}

function commandAt(sx, sy, shift) {
  const [wx, wz] = toWorld(sx, sy);
  const en = enemyAt(sx, sy);
  if (en && !shift) return order('attack', undefined, undefined, { target: en.id });
  order(shift ? 'attack_move' : 'move', wx, wz);
}

function applyModeClick(sx, sy, e) {
  const [wx, wz] = toWorld(sx, sy);
  const keep = e && e.shiftKey;
  if (mode === 'move' || mode === 'attack_move') { order(mode, wx, wz); if (!keep) setMode(null); }
  else if (mode === 'guard') { order('guard', wx, wz, { radius: 8 }); if (!keep) setMode(null); }
  else if (mode === 'patrol') { patrol.push([wx, wz]); dirty = true; }
  else if (mode === 'point') {
    $('px').value = Math.floor(wx);
    $('pz').value = Math.floor(wz);
    $('py').value = state && state.owner ? Math.floor(state.owner.y) : 64;
    setMode(null);
    showTab('mission');
  }
}

canvas.addEventListener('pointerdown', (e) => {
  canvas.focus({ preventScroll: true });
  canvas.setPointerCapture(e.pointerId);
  const [sx, sy] = localPos(e);
  pointers.set(e.pointerId, [sx, sy]);
  if (pointers.size === 2) {
    const [a, b] = Array.from(pointers.values());
    pinch = { d: Math.hypot(a[0] - b[0], a[1] - b[1]), scale: view.scale };
    drag = null;
    return;
  }
  if (e.button === 2) return;
  const panning = e.button === 1 || spaceDown || (e.pointerType === 'touch' && mode !== 'area');
  drag = { mode: panning ? 'pan' : mode === 'area' ? 'area' : 'select', sx, sy, lx: sx, ly: sy, moved: false, shift: e.shiftKey, touch: e.pointerType === 'touch' };
  if (drag.mode === 'area') { const [wx, wz] = toWorld(sx, sy); draft = { x1: wx, z1: wz, x2: wx, z2: wz }; }
});

canvas.addEventListener('pointermove', (e) => {
  const [sx, sy] = localPos(e);
  if (pointers.has(e.pointerId)) pointers.set(e.pointerId, [sx, sy]);
  if (pinch && pointers.size === 2) {
    const [a, b] = Array.from(pointers.values());
    const d = Math.hypot(a[0] - b[0], a[1] - b[1]);
    view.scale = clamp(pinch.scale * d / Math.max(1, pinch.d), 1.2, 28);
    view.follow = false;
    dirty = true;
    return;
  }
  if (!drag) return;
  if (Math.hypot(sx - drag.sx, sy - drag.sy) > 5) drag.moved = true;
  if (drag.mode === 'pan') {
    view.cx -= (sx - drag.lx) / view.scale;
    view.cz -= (sy - drag.ly) / view.scale;
    view.follow = false;
  } else if (drag.mode === 'area' && draft) {
    const [wx, wz] = toWorld(sx, sy);
    draft.x2 = wx;
    draft.z2 = wz;
  }
  drag.lx = sx;
  drag.ly = sy;
  drag.cx = sx;
  drag.cy = sy;
  dirty = true;
});

function endPointer(e, cancelled) {
  const [sx, sy] = localPos(e);
  pointers.delete(e.pointerId);
  if (pinch) { if (pointers.size < 2) pinch = null; drag = null; return; }
  const d = drag;
  drag = null;
  if (!d || cancelled) { draft = mode === 'area' ? null : draft; dirty = true; return; }
  if (d.mode === 'area') {
    if (draft && d.moved) {
      fillArea(draft.x1, draft.z1, draft.x2, draft.z2);
      showTab('mission');
      const keep = draft;
      setMode(null);
      draft = keep;
    } else {
      draft = null;
    }
  } else if (d.mode === 'select') {
    if (d.moved) {
      const x1 = Math.min(d.sx, sx), x2 = Math.max(d.sx, sx), y1 = Math.min(d.sy, sy), y2 = Math.max(d.sy, sy);
      const hit = state ? state.units.filter((u) => { const [ux, uy] = toScreen(u.x, u.z); return ux >= x1 && ux <= x2 && uy >= y1 && uy <= y2; }).map((u) => u.id) : [];
      setSel(d.shift ? Array.from(new Set([...sel, ...hit])) : hit);
    } else if (mode) {
      applyModeClick(sx, sy, e);
    } else {
      const u = unitAt(sx, sy, d.touch ? 20 : 12);
      if (u) {
        if (d.shift) { const n = new Set(sel); if (n.has(u.id)) n.delete(u.id); else n.add(u.id); setSel(n); } else setSel([u.id]);
      } else if (d.touch && sel.size) {
        commandAt(sx, sy, false);
      } else if (!d.shift) {
        setSel([]);
      }
    }
  } else if (d.mode === 'pan' && !d.moved && d.touch) {
    const u = unitAt(sx, sy, 20);
    if (mode) applyModeClick(sx, sy, e);
    else if (u) setSel([u.id]);
    else if (sel.size) commandAt(sx, sy, false);
  }
  dirty = true;
}
canvas.addEventListener('pointerup', (e) => endPointer(e, false));
canvas.addEventListener('pointercancel', (e) => endPointer(e, true));
canvas.addEventListener('contextmenu', (e) => {
  e.preventDefault();
  if (mode) { setMode(null); return; }
  const [sx, sy] = localPos(e);
  if (!sel.size) return toast('Avval birlik tanlang', true);
  commandAt(sx, sy, e.shiftKey);
});
canvas.addEventListener('wheel', (e) => {
  e.preventDefault();
  const [sx, sy] = localPos(e);
  const [wx, wz] = toWorld(sx, sy);
  view.scale = clamp(view.scale * (e.deltaY < 0 ? 1.15 : 1 / 1.15), 1.2, 28);
  view.cx = wx - (sx - W / 2) / view.scale;
  view.cz = wz - (sy - H / 2) / view.scale;
  view.follow = false;
  dirty = true;
}, { passive: false });

function zoom(f) { view.scale = clamp(view.scale * f, 1.2, 28); dirty = true; }
$('zoomIn').addEventListener('click', () => zoom(1.3));
$('zoomOut').addEventListener('click', () => zoom(1 / 1.3));
function centerOnMe() { view.follow = true; if (state && state.owner) { view.cx = state.owner.x; view.cz = state.owner.z; } dirty = true; }
$('center').addEventListener('click', centerOnMe);

// ---------- keyboard ----------
document.addEventListener('keydown', (e) => {
  const t = e.target;
  if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT')) return;
  if (e.code === 'Space') { spaceDown = true; if (t === canvas) e.preventDefault(); return; }
  if (e.ctrlKey || e.metaKey || e.altKey) {
    if ((e.key === 'a' || e.key === 'A') && !e.altKey) { e.preventDefault(); selectBy('all'); }
    return;
  }
  const k = e.key.toLowerCase();
  if (k === 'escape') { if (mode) setMode(null); else setSel([]); }
  else if (k === 'enter' && mode === 'patrol') finishPatrol();
  else if (k === 'a') setMode(mode === 'attack_move' ? null : 'attack_move');
  else if (k === 'm') setMode(mode === 'move' ? null : 'move');
  else if (k === 'g') setMode(mode === 'guard' ? null : 'guard');
  else if (k === 'p') setMode(mode === 'patrol' ? null : 'patrol');
  else if (k === 'f') order('follow');
  else if (k === 's') order('stop');
  else if (k === 'c') centerOnMe();
  else if (k === '+' || k === '=') zoom(1.3);
  else if (k === '-') zoom(1 / 1.3);
  else if (k === '1') selectBy('role:soldier');
  else if (k === '2') selectBy('role:archer');
  else if (k === '3') selectBy('role:worker');
});
document.addEventListener('keyup', (e) => { if (e.code === 'Space') spaceDown = false; });

// ---------- drawing ----------
function drawMap() {
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.fillStyle = '#0a0a10';
  ctx.fillRect(0, 0, W, H);
  if (mapInfo) {
    ctx.imageSmoothingEnabled = false;
    const [mx, my] = toScreen(mapInfo.x0, mapInfo.z0);
    ctx.drawImage(mapInfo.canvas, mx, my, mapInfo.w * view.scale, mapInfo.w * view.scale);
  }
  if (view.scale >= 3) {
    ctx.strokeStyle = 'rgba(255,255,255,.07)';
    ctx.lineWidth = 1;
    ctx.beginPath();
    const [wx1, wz1] = toWorld(0, 0), [wx2, wz2] = toWorld(W, H);
    for (let x = Math.floor(wx1 / 16) * 16; x <= wx2; x += 16) { const [sx] = toScreen(x, 0); ctx.moveTo(Math.round(sx) + .5, 0); ctx.lineTo(Math.round(sx) + .5, H); }
    for (let z = Math.floor(wz1 / 16) * 16; z <= wz2; z += 16) { const [, sy] = toScreen(0, z); ctx.moveTo(0, Math.round(sy) + .5); ctx.lineTo(W, Math.round(sy) + .5); }
    ctx.stroke();
  }
  if (!state) return;

  // mission and draft boxes
  ctx.lineWidth = 1.5;
  ctx.setLineDash([6, 4]);
  for (const m of state.missions) {
    if (m.status !== 'running') continue;
    for (const j of m.jobs) {
      if (!j.box) continue;
      ctx.strokeStyle = j.status === 'done' ? 'rgba(123,228,149,.7)' : j.status === 'running' ? 'rgba(255,207,92,.95)' : 'rgba(116,104,255,.9)';
      const [a, b] = toScreen(j.box[0], j.box[2]), [c, d] = toScreen(j.box[3] + 1, j.box[5] + 1);
      ctx.strokeRect(a, b, c - a, d - b);
    }
  }
  const a = areaFromInputs();
  if (a && !$('pane-mission').hidden && !$('areaGroup').hidden) {
    ctx.strokeStyle = 'rgba(255,255,255,.85)';
    const [p, q] = toScreen(Math.min(a[0], a[3]), Math.min(a[2], a[5])), [r, s] = toScreen(Math.max(a[0], a[3]) + 1, Math.max(a[2], a[5]) + 1);
    ctx.strokeRect(p, q, r - p, s - q);
  }
  if (draft) {
    ctx.strokeStyle = '#fff';
    ctx.fillStyle = 'rgba(255,255,255,.12)';
    const [p, q] = toScreen(Math.min(draft.x1, draft.x2), Math.min(draft.z1, draft.z2)), [r, s] = toScreen(Math.max(draft.x1, draft.x2), Math.max(draft.z1, draft.z2));
    ctx.fillRect(p, q, r - p, s - q);
    ctx.strokeRect(p, q, r - p, s - q);
  }
  ctx.setLineDash([]);

  // order lines
  ctx.lineWidth = 1;
  ctx.strokeStyle = 'rgba(255,255,255,.28)';
  for (const u of state.units) {
    if (!sel.has(u.id) || u.tx === undefined) continue;
    const [ux, uy] = toScreen(u.x, u.z), [tx, ty] = toScreen(u.tx, u.tz);
    ctx.beginPath();
    ctx.moveTo(ux, uy);
    ctx.lineTo(tx, ty);
    ctx.stroke();
    ctx.beginPath();
    ctx.arc(tx, ty, 3, 0, 7);
    ctx.stroke();
  }
  if (patrol.length) {
    ctx.strokeStyle = '#fff';
    ctx.setLineDash([4, 4]);
    ctx.beginPath();
    patrol.forEach((p, i) => { const [x, y] = toScreen(p[0], p[1]); if (i) ctx.lineTo(x, y); else ctx.moveTo(x, y); });
    ctx.stroke();
    ctx.setLineDash([]);
    patrol.forEach((p) => { const [x, y] = toScreen(p[0], p[1]); ctx.beginPath(); ctx.arc(x, y, 4, 0, 7); ctx.fillStyle = '#fff'; ctx.fill(); });
  }

  // enemies
  for (const e of state.enemies || []) {
    const [x, y] = toScreen(e.x, e.z);
    const r = Math.max(4, view.scale * 0.5);
    ctx.fillStyle = '#ff5d6c';
    ctx.strokeStyle = '#2a0a10';
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.moveTo(x - r, y - r); ctx.lineTo(x + r, y + r); ctx.moveTo(x + r, y - r); ctx.lineTo(x - r, y + r);
    ctx.strokeStyle = '#ff5d6c';
    ctx.lineWidth = 2.5;
    ctx.stroke();
  }

  // units
  for (const u of state.units) {
    const [x, y] = toScreen(u.x, u.z);
    if (x < -20 || y < -20 || x > W + 20 || y > H + 20) continue;
    const r = Math.max(4.5, view.scale * 0.55);
    const color = ROLE[u.role] ? ROLE[u.role].color : '#fff';
    const on = sel.has(u.id);
    if (on) { ctx.shadowColor = 'rgba(255,255,255,.9)'; ctx.shadowBlur = 10; }
    ctx.beginPath();
    if (u.role === 'soldier') ctx.rect(x - r, y - r, r * 2, r * 2);
    else if (u.role === 'archer') { ctx.moveTo(x, y - r * 1.2); ctx.lineTo(x + r * 1.1, y + r * .9); ctx.lineTo(x - r * 1.1, y + r * .9); ctx.closePath(); }
    else { ctx.moveTo(x, y - r * 1.2); ctx.lineTo(x + r * 1.2, y); ctx.lineTo(x, y + r * 1.2); ctx.lineTo(x - r * 1.2, y); ctx.closePath(); }
    ctx.fillStyle = color;
    ctx.fill();
    ctx.lineWidth = on ? 2.5 : 1.5;
    ctx.strokeStyle = on ? '#fff' : 'rgba(10,10,16,.9)';
    ctx.stroke();
    ctx.shadowBlur = 0;
    if (u.hp < u.max) {
      ctx.fillStyle = 'rgba(0,0,0,.6)';
      ctx.fillRect(x - r, y - r * 1.6 - 4, r * 2, 3);
      ctx.fillStyle = u.hp / u.max < .35 ? '#ff7b86' : '#7be495';
      ctx.fillRect(x - r, y - r * 1.6 - 4, r * 2 * clamp(u.hp / u.max, 0, 1), 3);
    }
    if (view.scale >= 9) {
      ctx.fillStyle = 'rgba(232,232,236,.9)';
      ctx.font = '11px system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(u.name, x, y + r * 1.2 + 12);
    }
  }

  // you
  if (state.owner) {
    const [x, y] = toScreen(state.owner.x, state.owner.z);
    ctx.fillStyle = '#fff';
    ctx.strokeStyle = '#7468ff';
    ctx.lineWidth = 2.5;
    ctx.beginPath();
    ctx.arc(x, y, 6, 0, 7);
    ctx.fill();
    ctx.beginPath();
    ctx.arc(x, y, 10, 0, 7);
    ctx.stroke();
  }

  // box select rectangle
  if (drag && drag.mode === 'select' && drag.moved && drag.cx !== undefined) {
    ctx.fillStyle = 'rgba(116,104,255,.18)';
    ctx.strokeStyle = '#7468ff';
    ctx.lineWidth = 1.5;
    const x = Math.min(drag.sx, drag.cx), y = Math.min(drag.sy, drag.cy), w = Math.abs(drag.cx - drag.sx), h = Math.abs(drag.cy - drag.sy);
    ctx.fillRect(x, y, w, h);
    ctx.strokeRect(x, y, w, h);
  }

  // scale bar
  const blocks = view.scale >= 8 ? 5 : view.scale >= 3 ? 10 : 32;
  ctx.fillStyle = 'rgba(232,232,236,.9)';
  ctx.fillRect(14, 30, blocks * view.scale, 2);
  ctx.font = '11px system-ui, sans-serif';
  ctx.textAlign = 'left';
  ctx.fillText(blocks + ' blok', 14, 24);
}

function frame() {
  if (dirty) { dirty = false; drawMap(); }
  requestAnimationFrame(frame);
}

// ---------- start ----------
setMode(null);
resize();
showBanner();
setInterval(poll, 400);
poll();
requestAnimationFrame(frame);
})();
