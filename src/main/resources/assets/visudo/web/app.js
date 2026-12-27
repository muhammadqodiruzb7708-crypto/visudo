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
  const m = /[#&]t=([\w-]+)/.exec(location.hash);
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
let sel = new Set();
let selTouched = 0;
let mode = null;         // null | move | attack_move | guard | patrol | area | point
let patrol = [];
let draft = null;        // {x1,z1,x2,z2} in world coordinates while drawing an area
let connectionFails = 0;
let authFailed = false;
const canvas = $('map');
const dirty = () => { if (VC.redraw) VC.redraw(); };
const hooks = { state: [], mode: [], sel: [] };
const emit = (k, a) => { for (const f of hooks[k]) { try { f(a); } catch (e) { console.error(e); } } };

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
    emit('state', s);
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

// ---------- state handling ----------
let lastSig = '';
function applyState(s) {
  state = s;
  const ids = new Set(s.units.map((u) => u.id));
  for (const id of Array.from(sel)) if (!ids.has(id)) sel.delete(id);
  if (Date.now() - selTouched > 1500) {
    const serverSel = (s.selected || []).filter((id) => ids.has(id));
    if (serverSel.length !== sel.size || serverSel.some((id) => !sel.has(id))) sel = new Set(serverSel);
  }
  if (mKind === 'schematic') fillFiles();
  $('chipUnits').textContent = s.units.length + ' birlik';
  const running = s.missions.filter((m) => m.status === 'running').length;
  $('chipMissions').textContent = running + ' missiya';
  $('chipMap').textContent = 'xarita ' + (s.chunks || 0) + ' chunk';
  $('chipOwner').textContent = s.owner ? `${s.owner.name}  ${Math.round(s.owner.x)}, ${Math.round(s.owner.y)}, ${Math.round(s.owner.z)}` : '—';
  const sig = JSON.stringify([s.units.map((u) => [u.id, u.name, Math.round(u.hp), u.label, u.act, u.surv ? 1 : 0]), Array.from(sel), s.body]);
  if (sig !== lastSig) { lastSig = sig; renderUnits(); }
  renderHome();
  renderSeed();
  renderSurv();
  renderCard();
  renderGroups();
  renderMissions();
  renderLog();
  renderProposal();
  renderAiHint();
  syncButtons();
  dirty();
}
// ---------- sid xaritasi ----------
let seedKey = '';
function placeRow(title, x, z, nether, bad) {
  const li = el('li', bad ? 'bad' : '');
  const box = el('div');
  box.appendChild(el('b', '', title));
  const s = el('span', '', `${x}, ${z}`);
  if (nether) s.appendChild(el('i', 'net', '  Nether'));
  else if (state.owner) s.appendChild(document.createTextNode('  ·  ' + Math.round(Math.hypot(x - state.owner.x, z - state.owner.z)) + ' m'));
  box.appendChild(s);
  li.appendChild(box);
  const look = el('button', 'small', "Ko'rish");
  look.type = 'button';
  look.addEventListener('click', () => { if (VC.look) VC.look(x, z); });
  li.appendChild(look);
  if (!nether) {
    const go = el('button', 'small', 'Yuborish');
    go.type = 'button';
    go.title = 'Tanlangan (yoki hamma) botlar shu yerga boradi';
    go.addEventListener('click', () => post({ type: 'order', kind: 'move', units: sel.size ? Array.from(sel) : 'all', at: [x + 0.5, 70, z + 0.5] }));
    li.appendChild(go);
  }
  return li;
}
function renderSeed() {
  const a = state.atlas;
  if (!a) return;
  const pct = a.progress >= 0 && !a.seed ? Math.round(a.progress * 100) : a.percent;
  $('seedPct').textContent = pct + '%';
  $('seedBar').style.width = pct + '%';
  $('seedStatus').textContent = a.status + (a.biomes ? ` · ${a.biomes} biom belgisi` : '') + (a.open ? ` · ${a.open} joy tekshirilmagan` : '');
  $('seedNow').hidden = !a.seed;
  $('seedText').textContent = a.seed || '';
  const key = JSON.stringify([a.spots, a.relics, state.owner ? [Math.round(state.owner.x / 16), Math.round(state.owner.z / 16)] : 0]);
  if (key === seedKey) return;
  seedKey = key;
  const far = (p) => (state.owner && !p.n ? Math.hypot(p.x - state.owner.x, p.z - state.owner.z) : 1e6);
  const seen = {};
  const best = a.spots.slice().sort((p, q) => far(p) - far(q)).filter((p) => (seen[p.k] = (seen[p.k] || 0) + 1) <= 2);
  const first = ['strongholds', 'fortress'];
  best.sort((p, q) => (first.includes(q.k) ? 1 : 0) - (first.includes(p.k) ? 1 : 0));
  $('spotList').replaceChildren(...best.map((p) => placeRow(p.t, p.x, p.z, p.n)));
  $('spotEmpty').hidden = best.length > 0;
  $('relicList').replaceChildren(...a.relics.slice().reverse().map((r) => placeRow(r.t, r.x, r.z, r.n, r.bad)));
  $('relicEmpty').hidden = a.relics.length > 0;
}
$('seedCopy').addEventListener('click', () => {
  const done = () => toast('Sid nusxalandi');
  if (navigator.clipboard && window.isSecureContext) navigator.clipboard.writeText($('seedText').textContent).then(done);
  else { const r = document.createRange(); r.selectNodeContents($('seedText')); const g = getSelection(); g.removeAllRanges(); g.addRange(r); if (document.execCommand('copy')) done(); }
});
$('sGo').addEventListener('click', async () => {
  const v = (id, lo, hi) => clamp(parseInt($(id).value, 10) || lo, lo, hi);
  if (!await post({ type: 'spawn', role: 'worker', count: v('sCount', 1, 16), survive: $('sSurv').checked }, true)) return;
  post({ type: 'order', kind: 'scout', units: 'selected', radius: v('sRadius', 200, 6000) });
});

// ---------- mavzu: o'yindagi menyu bilan bir xil ranglar ----------
let themeKey = '';
async function theme() {
  if (!token || authFailed) return;
  try {
    const t = await getJson('/api/theme');
    const key = JSON.stringify(t);
    if (!t || key === themeKey) return;
    themeKey = key;
    const r = document.documentElement.style;
    for (const [k, v] of Object.entries(t)) if (k === 'scheme') r.colorScheme = v; else r.setProperty('--' + k, v);
    VC.accent = t.accent;
    dirty();
  } catch (e) { /* eski server: ranglar o'zgarmaydi */ }
}
setInterval(theme, 2500);
setTimeout(theme, 60);

function syncButtons() {
  $('disband').disabled = sel.size === 0;
  $('survGo').disabled = sel.size === 0;
  qa('.cmd').forEach((b) => { if (b.dataset.act || b.dataset.mode) b.disabled = sel.size === 0; });
}

// ---------- selection ----------
let syncTimer = 0;
function setSel(ids, quiet) {
  sel = new Set(ids);
  selTouched = Date.now();
  lastSig = '';
  if (state) { renderUnits(); renderSurv(); renderCard(); }
  syncButtons();
  dirty();
  emit('sel', sel);
  if (!quiet) {
    clearTimeout(syncTimer);
    syncTimer = setTimeout(() => post({ type: 'select', mode: 'set', units: Array.from(sel) }, true), 200);
  }
}

function selectBy(spec) {
  if (!state) return;
  if (spec === 'none') return setSel([]);
  if (spec === 'all') return setSel(state.units.map((u) => u.id));
  if (spec === 'idle') return setSel(state.units.filter((u) => u.label && /kutmoqda|tayyor/i.test(u.label)).map((u) => u.id));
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
    b.appendChild(el('span', 'st', (u.act || u.label) + (u.job ? ' · ' + u.job : '')));
    b.addEventListener('click', (ev) => {
      if (ev.shiftKey || ev.ctrlKey || ev.metaKey) {
        const n = new Set(sel);
        if (n.has(u.id)) n.delete(u.id); else n.add(u.id);
        setSel(n);
      } else if (sel.size === 1 && sel.has(u.id)) {
        setSel([]);
      } else {
        setSel([u.id]);
        if (VC.focus) VC.focus(u);
      }
    });
    const enter = el('button', 'small enter', state.body === u.name ? 'Qaytish' : 'Kirish');
    enter.type = 'button';
    enter.title = state.body === u.name ? "O'z tanamga qaytish" : 'Shu botning tanasiga kirib o\'ynash';
    enter.addEventListener('click', () => post({ type: 'swap', unit: state.body === u.name ? 'back' : u.id }));
    li.className = 'unit-row';
    li.appendChild(b);
    li.appendChild(enter);
    list.appendChild(li);
  }
}

// ---------- bosh sahifa ----------
const FARM_TEXT = { 'ferma-shakarqamish.schem': 'Shakarqamish fermasi', 'ferma-dala.schem': "Bug'doy, sabzi, kartoshka", 'ferma-tajriba.schem': 'Tajriba (level) fermasi' };
let homeFilesKey = null;
function renderHome() {
  const by = (role) => state.units.filter((u) => u.role === role).length;
  $('nSoldier').textContent = by('soldier');
  $('nArcher').textContent = by('archer');
  $('nWorker').textContent = by('worker');
  const max = state.units.reduce((n, u) => n + u.max, 0);
  $('nHealth').textContent = max ? Math.round(state.units.reduce((n, u) => n + u.hp, 0) / max * 100) + '%' : '–';
  $('bodyCard').hidden = !state.body;
  $('bodyName').textContent = state.body || '';
  $('guardSwitch').setAttribute('aria-checked', state.guards ? 'true' : 'false');
  const files = state.schematics || [];
  if (files.join('\n') !== homeFilesKey) {
    homeFilesKey = files.join('\n');
    const nice = (f) => FARM_TEXT[f] || f.replace(/\.[^.]+$/, '');
    $('homeFiles').replaceChildren(...files.slice(0, 12).map((f) => {
      const b = el('button', 'thumb' + (FARM_TEXT[f] ? ' farm' : ''), nice(f));
      b.type = 'button';
      b.addEventListener('click', () => {
        showTab('mission');
        setKind('schematic');
        $('mFile').value = f;
        if (state.owner && num('px') === null) {
          $('px').value = Math.floor(state.owner.x) + 3;
          $('py').value = Math.floor(state.owner.y);
          $('pz').value = Math.floor(state.owner.z) + 3;
        }
        $('startMission').scrollIntoView({ block: 'nearest' });
      });
      return b;
    }));
  }
  $('homeProgress').replaceChildren(...state.missions.filter((m) => m.status === 'running').map((m) => {
    const box = el('div', 'progress');
    box.appendChild(el('span', '', m.title));
    box.appendChild(el('b', '', m.progress + '%'));
    const bar = el('div', 'bar');
    const i = el('i');
    i.style.width = m.progress + '%';
    bar.appendChild(i);
    box.appendChild(bar);
    return box;
  }));
}
function guard(on) {
  const v = (id, lo, hi) => clamp(parseInt($(id).value, 10) || 0, lo, hi);
  return post({ type: 'squad', on, soldiers: v('gSoldiers', 0, 16), archers: v('gArchers', 0, 16), radius: v('gRadius', 6, 32) });
}
$('guardSwitch').addEventListener('click', () => guard($('guardSwitch').getAttribute('aria-checked') !== 'true'));
['gSoldiers', 'gArchers', 'gRadius'].forEach((id) => $(id).addEventListener('change', () => { if (state && state.guards) guard(true); }));
$('bodyNext').addEventListener('click', () => post({ type: 'swap', unit: 'next' }));
$('bodyBack').addEventListener('click', () => post({ type: 'swap', unit: 'back' }));
qa('[data-all]').forEach((b) => b.addEventListener('click', () => {
  if (!state || !state.units.length) return toast('Avval bot yarating (Botlar bo\'limi)', true);
  const kind = b.dataset.all;
  const cmd = { type: 'order', kind, units: kind === 'farm' || kind === 'fish' ? 'role:worker' : 'all' };
  if (kind === 'farm' || kind === 'fish') { cmd.at = [state.owner.x, state.owner.y, state.owner.z]; cmd.radius = 12; }
  if (kind === 'survive') cmd.goal = 'auto';
  post(cmd);
}));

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
  emit('mode', m);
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
  dirty();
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
  if (b.dataset.act === 'survive') return survive();
  setMode(mode === b.dataset.mode ? null : b.dataset.mode);
}));
qa('[data-select]').forEach((b) => b.addEventListener('click', () => selectBy(b.dataset.select)));
qa('[data-spawn]').forEach((b) => b.addEventListener('click', () => {
  post({ type: 'spawn', role: b.dataset.spawn, count: clamp(parseInt($('spawnCount').value, 10) || 1, 1, 16), survive: $('spawnSurv').checked });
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
  $('pointLabel').textContent = k === 'schematic' ? 'Chizmaning past burchagi (x, y, z)' : 'Nuqta (x, y, z)';
  $('fileGroup').hidden = k !== 'schematic';
  $('blockGroup').hidden = k !== 'build';
  $('wallGroup').hidden = k !== 'house';
  $('armyGroup').hidden = box || k === 'schematic';
  $('secField').hidden = k !== 'guard';
  $('workerGroup').hidden = !box && k !== 'schematic';
  if (k === 'schematic') fillFiles();
}
let filesKey = null;
/** Papkadagi chizmalar ro'yxati; ro'yxat o'zgarmagan bo'lsa tanlov joyida qoladi. */
function fillFiles() {
  const files = (state && state.schematics) || [];
  const key = files.join('\n');
  if (key === filesKey) return;
  filesKey = key;
  const pick = $('mFile'), old = pick.value;
  pick.replaceChildren(...files.map((f) => new Option(f, f)));
  if (files.includes(old)) pick.value = old;
  pick.disabled = !files.length;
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
['bx1', 'by1', 'bz1', 'bx2', 'by2', 'bz2'].forEach((id) => $(id).addEventListener('input', () => { updateAreaInfo(); dirty(); }));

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
    if (mKind === 'schematic') {
      if (!$('mFile').value) return toast('Avval visudo/schematics papkasiga chizma soling', true);
      cmd = { type: 'mission', preset: 'schematic', file: $('mFile').value, at: [x, y, z], workers, clear: $('fClear').checked, rotate: Number($('mRotate').value) };
    } else cmd = { type: 'mission', preset: mKind, at: [x, y, z], soldiers, archers };
    if (mKind === 'guard') cmd.seconds = clamp(parseInt($('mSeconds').value, 10) || 120, 5, 1800);
  }
  const r = await post(cmd);
  if (r) showTab('mission');
});
setKind('build');

// ---------- survival ----------
const GOAL_TEXT = { auto: 'Avto', wood: "Yog'och", stone: 'Tosh', iron: 'Temir', explore: 'Kashfiyot' };
const STAGE_TEXT = {
  wood: "Yog'och yig'moqda", craft: 'Asbob yasamoqda', stone: 'Tosh qazimoqda', furnace: "O'choq qurmoqda", iron: 'Temir qidirmoqda',
  smelt: 'Temir eritmoqda', gear: 'Zirh kiymoqda', explore: 'Dunyoni kezmoqda', fight: 'Jang qilmoqda', eat: 'Ovqatlanmoqda', rest: 'Dam olmoqda',
};
const MILESTONES = [
  ['wood', "Yog'och"], ['table', 'Ish stoli'], ['wood_tools', "Yog'och asboblar"], ['stone', 'Tosh'], ['stone_tools', 'Tosh asboblar'],
  ['furnace', "O'choq"], ['iron', 'Temir rudasi'], ['iron_tools', 'Temir asboblar'], ['armor', 'Temir zirh'],
];
const INV_TEXT = { log: "Yog'och", plank: 'Taxta', stick: 'Tayoq', cobble: 'Bruschatka', coal: "Ko'mir", raw_iron: 'Xom temir', iron: 'Temir', food: 'Ovqat', sapling: 'Ko‘chat' };
let goal = 'auto';
function setGoal(g) {
  goal = g;
  qa('#goalSeg button').forEach((b) => b.setAttribute('aria-checked', b.dataset.goal === g ? 'true' : 'false'));
}
qa('#goalSeg button').forEach((b) => b.addEventListener('click', () => setGoal(b.dataset.goal)));
function survive(g) {
  if (!sel.size) return toast('Avval birlik tanlang', true);
  return order('survive', undefined, undefined, { goal: g || goal });
}
$('survGo').addEventListener('click', () => survive());
$('teamGo').addEventListener('click', async () => {
  const want = [['worker', 'tWorkers'], ['soldier', 'tSoldiers'], ['archer', 'tArchers']];
  let total = 0;
  for (const [role, id] of want) {
    const n = clamp(parseInt($(id).value, 10) || 0, 0, 16);
    if (!n) continue;
    total += n;
    const r = await post({ type: 'spawn', role, count: n, survive: true, goal }, true);
    if (!r) return;
  }
  if (!total) return toast('Birlik sonini kiriting', true);
  toast(total + " ta survival birlik yaratildi");
});

function chipRow(parent, pairs) {
  const row = el('div', 'tags');
  for (const [k, v] of pairs) row.appendChild(el('span', 'tag', v === undefined ? k : k + ' ×' + v));
  parent.appendChild(row);
}
function selUnits() { return state ? state.units.filter((u) => sel.has(u.id)) : []; }

let survSig = '';
function renderSurv() {
  const us = selUnits();
  const sig = JSON.stringify(us.map((u) => [u.id, Math.round(u.hp), u.food, u.held, u.armor, u.tier, u.stage, u.goal, u.inv, u.ms]));
  if (sig === survSig) return;
  survSig = sig;
  const box = $('survInfo');
  box.textContent = '';
  if (!us.length) { box.appendChild(el('p', 'empty', 'Birlik tanlang.')); return; }
  if (us.length > 1) {
    const stages = {};
    for (const u of us) { const k = u.surv ? (STAGE_TEXT[u.stage] || u.act || 'Survival') : 'Buyruqda'; stages[k] = (stages[k] || 0) + 1; }
    box.appendChild(el('p', 'muted', us.length + ' ta birlik tanlandi'));
    chipRow(box, Object.entries(stages));
    return;
  }
  const u = us[0];
  const head = el('div', 'ucard-head');
  head.appendChild(shapeEl(u.role));
  head.appendChild(el('b', null, u.name));
  head.appendChild(el('span', 'muted', ROLE[u.role] ? ROLE[u.role].title : u.role));
  box.appendChild(head);
  box.appendChild(el('p', 'muted', (u.act || u.label) + (u.goal ? ' · maqsad: ' + (GOAL_TEXT[u.goal] || u.goal) : '')));
  const stats = el('div', 'tags');
  stats.appendChild(el('span', 'tag', '♥ ' + Math.round(u.hp) + '/' + Math.round(u.max)));
  if (u.food != null) stats.appendChild(el('span', 'tag', 'Och-sizlik ' + u.food + '/20'));
  if (u.held) stats.appendChild(el('span', 'tag', 'Qo‘lida: ' + itemName(u.held)));
  if (u.armor) stats.appendChild(el('span', 'tag', 'Zirh: ' + u.armor));
  box.appendChild(stats);
  if (u.surv && u.ms) {
    const ul = el('ul', 'steps');
    const done = new Set(u.ms);
    for (const [k, t] of MILESTONES) {
      const li = el('li', done.has(k) ? 'on' : '', t);
      ul.appendChild(li);
    }
    box.appendChild(ul);
  }
  if (u.inv) {
    const pairs = Object.entries(u.inv).filter(([, n]) => n > 0).map(([k, n]) => [INV_TEXT[k] || k, n]);
    box.appendChild(el('div', 'label', 'Sumka'));
    if (pairs.length) chipRow(box, pairs); else box.appendChild(el('p', 'muted', "Bo'sh"));
  }
  if (!u.surv) {
    const b = el('button', 'small', 'Survivalga o‘tkazish');
    b.type = 'button';
    b.addEventListener('click', () => survive());
    box.appendChild(b);
  }
}
function itemName(k) { return String(k).replace(/_/g, ' '); }

// the card on the map for the current selection
let cardSig = '';
function renderCard() {
  const c = $('selCard');
  const us = selUnits();
  const sig = JSON.stringify(us.map((u) => [u.id, Math.round(u.hp), u.act || u.label, u.held, u.food]));
  if (sig === cardSig) return;
  cardSig = sig;
  c.textContent = '';
  c.hidden = us.length === 0;
  if (!us.length) return;
  if (us.length === 1) {
    const u = us[0];
    const top = el('div', 'sc-top');
    top.appendChild(shapeEl(u.role));
    top.appendChild(el('b', null, u.name));
    const hp = el('span', 'hp' + (u.hp / u.max < 0.3 ? ' crit' : u.hp / u.max < 0.6 ? ' low' : ''));
    const bar = el('i');
    bar.style.width = clamp(u.hp / u.max * 100, 0, 100) + '%';
    hp.appendChild(bar);
    top.appendChild(hp);
    c.appendChild(top);
    c.appendChild(el('div', 'sc-line', u.act || u.label));
    const bits = [];
    if (u.held) bits.push(itemName(u.held));
    if (u.food != null) bits.push('och ' + u.food + '/20');
    if (bits.length) c.appendChild(el('div', 'sc-line dim', bits.join(' · ')));
  } else {
    const roles = {};
    let hp = 0, max = 0;
    for (const u of us) { roles[u.role] = (roles[u.role] || 0) + 1; hp += u.hp; max += u.max; }
    c.appendChild(el('div', 'sc-top', us.length + ' ta birlik'));
    c.appendChild(el('div', 'sc-line dim', Object.entries(roles).map(([r, n]) => (ROLE[r] ? ROLE[r].title : r) + ' ' + n).join(' · ') + ' · jon ' + Math.round(hp / Math.max(1, max) * 100) + '%'));
  }
}

// ---------- control groups ----------
let groups = {};
try { groups = JSON.parse(sessionStorage.getItem('visudo-groups') || '{}') || {}; } catch (e) { groups = {}; }
function saveGroups() { try { sessionStorage.setItem('visudo-groups', JSON.stringify(groups)); } catch (e) { /* ignore */ } }
function groupIds(n) {
  const live = new Set(state ? state.units.map((u) => u.id) : []);
  return (groups[n] || []).filter((id) => live.has(id));
}
function setGroup(n) {
  if (!sel.size) return;
  groups[n] = Array.from(sel);
  saveGroups();
  renderGroups(true);
  toast(n + '-guruh: ' + sel.size + ' ta birlik');
}
function recallGroup(n) {
  const g = groupIds(n);
  if (!g.length) return false;
  setSel(g);
  return true;
}
let groupSig = '';
function renderGroups(force) {
  const box = $('groups');
  const parts = [];
  for (let n = 1; n <= 9; n++) { const c = groupIds(n).length; if (c) parts.push([n, c]); }
  const sig = JSON.stringify(parts) + Array.from(sel).join(',');
  if (!force && sig === groupSig) return;
  groupSig = sig;
  box.textContent = '';
  for (const [n, c] of parts) {
    const b = el('button', 'grp', n + ' · ' + c);
    b.type = 'button';
    b.title = n + '-guruhni tanlash (' + n + ')';
    const ids = groupIds(n);
    b.setAttribute('aria-pressed', ids.length === sel.size && ids.every((id) => sel.has(id)) ? 'true' : 'false');
    b.addEventListener('click', () => recallGroup(n));
    box.appendChild(b);
  }
}

// ---------- map commands (called by the 3D view with world coordinates) ----------
function commandWorld(wx, wz, enemy, shift) {
  if (enemy && !shift) return order('attack', undefined, undefined, { target: enemy.id });
  return order(shift ? 'attack_move' : 'move', wx, wz);
}
// a click while a mode is armed; returns true when the click was used up by the mode
function modeClick(wx, wz, shift) {
  if (mode === 'move' || mode === 'attack_move') { order(mode, wx, wz); if (!shift) setMode(null); return true; }
  if (mode === 'guard') { order('guard', wx, wz, { radius: 8 }); if (!shift) setMode(null); return true; }
  if (mode === 'patrol') { patrol.push([wx, wz]); dirty(); return true; }
  if (mode === 'point') {
    $('px').value = Math.floor(wx);
    $('pz').value = Math.floor(wz);
    $('py').value = state && state.owner ? Math.floor(state.owner.y) : 64;
    setMode(null);
    showTab('mission');
    return true;
  }
  return false;
}

// ---------- keyboard (commands; the camera keys live in map3d.js) ----------
document.addEventListener('keydown', (e) => {
  const t = e.target;
  if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT')) return;
  const dm = /^Digit([1-9])$/.exec(e.code);
  if (dm && (e.ctrlKey || e.metaKey)) { e.preventDefault(); setGroup(+dm[1]); return; }
  if (e.ctrlKey || e.metaKey || e.altKey) {
    if ((e.key === 'a' || e.key === 'A') && !e.altKey) { e.preventDefault(); selectBy('all'); }
    return;
  }
  if (dm) {
    const n = +dm[1];
    if (e.shiftKey && n <= 3) { selectBy(['role:soldier', 'role:archer', 'role:worker'][n - 1]); return; }
    if (!recallGroup(n) && n <= 3) selectBy(['role:soldier', 'role:archer', 'role:worker'][n - 1]);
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
  else if (k === 'v') survive();
  else if (k === 's') order('stop');
});

// ---------- the small API the 3D view uses ----------
const VC = window.VC = {
  get state() { return state; },
  get sel() { return sel; },
  get mode() { return mode; },
  get patrol() { return patrol; },
  get draft() { return draft; },
  set draft(v) { draft = v; },
  get token() { return token; },
  ROLE, r1,
  setSel, selectBy, order, post, toast, setMode, finishPatrol, fillArea, showTab, getJson,
  commandWorld, modeClick, survive, el, clamp,
  on(k, f) { hooks[k].push(f); },
  redraw: null,   // set by map3d.js
  focus: null,    // set by map3d.js: (unit) => move the camera there
  look: null,     // set by map3d.js: (x, z) => move the camera there
  accent: '#7468ff',
};

// ---------- start ----------
setMode(null);
syncButtons();
setGoal('auto');
showBanner();
setInterval(poll, 400);
poll();
})();
