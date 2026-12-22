/* PROTOTYPE. Three variants of the starmap page, switchable in the bar at the top (#v=A|B|C|M&at=…). */

const $ = (id) => document.getElementById(id);
const stage = $('stage');
const svg = $('map');
const canvas = $('gl');
const live = $('live');
let last = { nodes: [], seen: [], behind: 0 };
let group = null;
let queued = false;
const timing = { draws: [], gaps: [], at: 0 };

const icon = (name) => s('svg', { class: 'krt-icon', 'aria-hidden': 'true' }, s('use', { href: `#krt-icon-${name}` }));
const variant = () => VARIANTS[state.variant];
const size = () => [stage.clientWidth, stage.clientHeight];

function writeHash() {
  try {
    history.replaceState(null, '', `#v=${state.variant}&at=${state.at || 'overview'}${state.selected ? `&sel=${state.selected}` : ''}`);
  } catch { /* a sandboxed frame may refuse */ }
}

function readHash() {
  const q = new URLSearchParams(location.hash.slice(1));
  if (q.get('v') in VARIANTS || q.get('v') === 'M') state.variant = q.get('v');
  if (q.get('at') === 'overview') state.at = null;
  else if (byId.has(q.get('at'))) state.at = q.get('at');
  if (byId.has(q.get('sel'))) state.selected = q.get('sel');
}

/** Requests one redraw of map and list. */
function redraw() {
  if (queued) return;
  queued = true;
  requestAnimationFrame(() => {
    queued = false;
    if (state.variant === 'M') return;
    const [w, ht] = size();
    if (!w || !ht) return;
    const start = performance.now();
    if (state.variant === 'C') variantC.start(canvas, redraw);
    last = drawFrame(svg, variant().frame(w, ht), w, ht);
    const end = performance.now();
    timing.draws.push(end - start);
    if (start - timing.at < 100) timing.gaps.push(start - timing.at);
    timing.at = start;
    for (const l of [timing.draws, timing.gaps]) if (l.length > 90) l.shift();
    scheduleList();
  });
}

let listTimer = 0;
function scheduleList() {
  clearTimeout(listTimer);
  listTimer = setTimeout(renderPanel, 90);
}

const median = (l) => [...l].sort((a, b) => a - b)[Math.floor(l.length / 2)] || 0;

/** Moves to a level with a short fade; reduced motion skips it. */
function go(id, selected = null) {
  const changed = id !== state.at;
  state.at = id;
  state.selected = selected;
  state.cursor = null;
  group = null;
  if (changed) {
    crossed = performance.now();
    for (const v of Object.values(VARIANTS)) v.enter(id);
    if (!matchMedia('(prefers-reduced-motion: reduce)').matches) {
      stage.animate([{ opacity: 0.15, transform: 'scale(0.94)' }, { opacity: 1, transform: 'none' }], { duration: 220, easing: 'ease-out' });
    }
    live.textContent = id ? `${byId.get(id).n}, ${BODY_KINDS[levelOf(id)]}` : 'Überblick';
  }
  writeHash();
  renderBars();
  redraw();
}

function select(o, centre = true) {
  if (!isPlace(o)) { go(o.k === 'star' ? o.s : o.id); return; }
  const home = homeOf(o);
  if (home !== state.at) go(home, o.id);
  state.selected = o.id;
  group = null;
  if (centre) variant().centre(o, ...size());
  if (state.panel === 'peek') state.panel = 'half';
  live.textContent = `${o.n}, ${KINDS[o.k].one}`;
  writeHash();
  renderBars();
  redraw();
}

function up() {
  if (state.at) go(parentOf(state.at));
}

/** Reacts to a tap or Enter on a marker. */
function activate(n) {
  if (!n.items) {
    if (n.focus || n.o.k === 'star') return;
    select(n.o, false);
    return;
  }
  const [w, ht] = size();
  const deep = state.variant === 'A' ? variantA.view.k > 11 : variantC.camera.position.length() < variantC.controls.minDistance * 1.25;
  if (deep) {
    group = n.items;
    state.panel = state.panel === 'peek' ? 'half' : state.panel;
    renderPanel();
  } else if (state.variant === 'A') {
    variantA.zoom(2.4, n.x, n.y, w, ht);
    variantA.pan((w / 2 - n.x) * 0.6, (ht / 2 - n.y) * 0.6, w, ht);
  } else {
    variantC.centre(n.items[0], w, ht);
    variantC.zoom(1.5);
  }
  redraw();
}

/* Pointer, wheel and keyboard */

const pointers = new Map();
let travel = 0;
let pinch = 0;
let pull = 0;
let crossed = 0;

const local = (e) => { const b = stage.getBoundingClientRect(); return [e.clientX - b.left, e.clientY - b.top]; };

function hit(x, y) {
  const reach = touch() ? 24 : 15;
  let best = null;
  let bestD = Infinity;
  for (const n of last.nodes) {
    if (n.focus) continue;
    const d = Math.max(0, Math.hypot(n.x - x, n.y - y) - (n.r || 0));
    const inRow = n.row && Math.abs(n.y - y) < 13 && x > n.x - 12 && x < n.x + n.row;
    if (inRow || (d < reach && d < bestD)) { best = n; bestD = inRow ? 0 : d; if (inRow) break; }
  }
  return best;
}

/** Enters the body under the pointer when zooming in, leaves the level when zooming out at its edge. */
function crossLevel(factor, x, y) {
  if (performance.now() - crossed < 600) return true;
  if (factor > 1) {
    const body = last.nodes.filter((n) => !isPlace(n.o) && !n.focus && n.o.k !== 'star')
      .map((n) => ({ n, d: Math.hypot(n.x - x, n.y - y) })).sort((a, b) => a.d - b.d)[0];
    const ready = state.variant === 'A' ? variantA.view.k > 4 || !state.at : true;
    if (body && body.d < 60 + body.n.r && ready) { go(body.n.o.id); return true; }
    return false;
  }
  if (!state.at) return false;
  up();
  return true;
}

function zoomBy(factor, x, y) {
  const [w, ht] = size();
  if (state.variant === 'A' && factor > 1 && variantA.view.k > 4 && crossLevel(factor, x, y)) return;
  const moved = variant().zoom(factor, x, y, w, ht);
  if (moved) { pull = 0; redraw(); return; }
  pull += Math.abs(Math.log(factor));
  if (pull > 0.7) { pull = 0; crossLevel(factor, x, y); }
}

stage.addEventListener('pointerdown', (e) => {
  if (e.target.closest('button')) return;
  stage.focus({ preventScroll: true });
  pointers.set(e.pointerId, local(e));
  if (pointers.size === 1) travel = 0;
  if (pointers.size === 2) { travel = 99; const [a, b] = [...pointers.values()]; pinch = Math.hypot(a[0] - b[0], a[1] - b[1]); }
  if (state.variant !== 'C') { try { stage.setPointerCapture(e.pointerId); } catch { /* synthetic event */ } }
});
addEventListener('pointermove', (e) => {
  const from = pointers.get(e.pointerId);
  if (!from) return;
  const to = local(e);
  pointers.set(e.pointerId, to);
  travel += Math.hypot(to[0] - from[0], to[1] - from[1]);
  if (state.variant === 'C') return;
  if (pointers.size === 2) {
    const [a, b] = [...pointers.values()];
    const d = Math.hypot(a[0] - b[0], a[1] - b[1]);
    if (pinch) zoomBy(d / pinch, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2);
    pinch = d;
  } else if (travel > 5) {
    variant().pan(to[0] - from[0], to[1] - from[1], ...size());
    redraw();
  }
});
const release = (e) => {
  if (!pointers.delete(e.pointerId)) return;
  if (e.type === 'pointerup' && pointers.size === 0 && travel < 8) {
    const n = hit(...local(e));
    if (n) activate(n);
    else if (state.selected) { state.selected = null; writeHash(); redraw(); }
  }
};
addEventListener('pointerup', release);
addEventListener('pointercancel', release);
stage.addEventListener('wheel', (e) => {
  e.preventDefault();
  if (state.variant === 'B' && !e.ctrlKey) { variantB.pan(-e.deltaX, -e.deltaY, ...size()); redraw(); return; }
  if (state.variant === 'C') {
    const d = variantC.camera.position.length();
    const atLimit = e.deltaY > 0 ? d >= variantC.controls.maxDistance * 0.995 : d <= variantC.controls.minDistance * 1.005;
    if (!atLimit) { pull = 0; return; }
    pull += Math.abs(e.deltaY) / 400;
    if (pull > 1) { pull = 0; crossLevel(e.deltaY > 0 ? 0.8 : 1.25, ...local(e)); }
    return;
  }
  zoomBy(Math.exp(-e.deltaY * 0.0016), ...local(e));
}, { passive: false });

/** Moves the cursor to the nearest marker in an arrow's direction. */
function step(dx, dy) {
  const nodes = last.nodes.filter((n) => !n.focus);
  const from = nodes.find((n) => n.o.id === state.cursor) || { x: size()[0] / 2, y: size()[1] / 2 };
  const next = nodes.filter((n) => n !== from).map((n) => {
    const [x, y] = [n.x - from.x, n.y - from.y];
    const along = x * dx + y * dy;
    return { n, cost: along > 2 ? along + 2.5 * Math.abs(x * dy - y * dx) : Infinity };
  }).sort((a, b) => a.cost - b.cost)[0];
  if (!next || next.cost === Infinity) return;
  state.cursor = next.n.o.id;
  const o = next.n.o;
  live.textContent = next.n.items ? `Gruppe mit ${next.n.items.length} Orten` : `${o.n}, ${(KINDS[o.k] || { one: BODY_KINDS[o.k] }).one}`;
  redraw();
}

stage.addEventListener('keydown', (e) => {
  const arrows = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] };
  const [w, ht] = size();
  if (arrows[e.key]) {
    if (e.shiftKey && state.variant === 'C') variantC.turn(-arrows[e.key][0] * 0.2, arrows[e.key][1] * 0.2);
    else if (e.shiftKey) { variant().pan(-arrows[e.key][0] * 60, -arrows[e.key][1] * 60, w, ht); redraw(); } else step(...arrows[e.key]);
  } else if (e.key === 'Enter' && state.cursor) {
    const n = last.nodes.find((m) => m.o.id === state.cursor);
    if (n) activate(n);
  } else if (e.key === '+') zoomBy(1.5, w / 2, ht / 2);
  else if (e.key === '-') zoomBy(1 / 1.5, w / 2, ht / 2);
  else if (e.key === 'Escape') { if (state.selected) { state.selected = null; writeHash(); redraw(); } else up(); } else return;
  e.preventDefault();
});

/* Surroundings of the map */

function crumbs() {
  const path = [];
  for (let id = state.at; id; id = parentOf(id)) path.unshift(byId.get(id));
  const item = (label, id, current) => h('li', {}, h('button', { type: 'button', 'aria-current': current ? 'location' : null, onclick: () => go(id) }, label));
  return h('ol', {}, item('Überblick', null, !state.at), path.map((o) => item(o.n, o.id, o.id === state.at)));
}

const button = (label, name, onclick) => h('button', { type: 'button', class: 'btn btn-ghost btn-icon', 'aria-label': label, title: label, onclick }, icon(name));

function toggle(label, key, extra) {
  const input = h('input', { type: 'checkbox', checked: state[key], onchange: (e) => { state[key] = e.target.checked; variantC.built = variantC.built && variantC.built.replace(/\w+$/, ''); renderBars(); redraw(); } });
  return h('label', { class: 'krt-switch' }, input, label, extra);
}

function filterPanel() {
  const pool = objects.filter((o) => isPlace(o) && (!state.at || o.s === byId.get(state.at).s || o.s === state.at));
  return h('section', { class: 'sm-filter', 'aria-label': 'Filter und Ebenen' },
    h('h2', {}, 'Arten'),
    h('div', { class: 'sm-kinds' }, Object.entries(KINDS).map(([k, v]) => h('button', {
      type: 'button', class: 'sm-kind', 'aria-pressed': String(kindOn(k)), onclick: () => { state.kinds[k] = !kindOn(k); renderBars(); redraw(); },
    }, listSymbol({ k }), h('span', {}, v.many), h('span', { class: 'count-badge count-badge--sm' }, String(pool.filter((o) => o.k === k).length))))),
    h('h2', {}, 'Ausstattung'),
    h('div', { class: 'sm-chips' }, Object.entries(EQUIPMENT).map(([k, label]) => h('button', {
      type: 'button', class: 'sm-chip', 'aria-pressed': String(state.equipment.has(k)),
      onclick: () => { if (!state.equipment.delete(k)) state.equipment.add(k); renderBars(); redraw(); },
    }, label))),
    h('h2', {}, 'Bestand (Beispieldaten)'),
    toggle('Mein Bestand', 'mine'), toggle('Bestand der Einheit', 'org'), toggle('Nur Orte mit Bestand', 'onlyStock'),
    h('h2', {}, 'Darstellung'), toggle('Sternenfeld', 'stars'),
    h('div', { class: 'sm-filter__foot' },
      h('button', { type: 'button', class: 'btn btn-ghost', onclick: () => { Object.assign(state, { kinds: {}, onlyStock: false }); state.equipment.clear(); renderBars(); redraw(); } }, 'Zurücksetzen'),
      h('button', { type: 'button', class: 'btn btn-outline', onclick: () => { state.filterOpen = false; renderBars(); } }, 'Fertig')));
}

function renderBars() {
  $('crumbs').replaceChildren(crumbs());
  const n = filterCount();
  $('tools').replaceChildren(h('button', {
    type: 'button', class: 'btn btn-ghost sm-filter-btn', 'aria-expanded': String(state.filterOpen), onclick: () => { state.filterOpen = !state.filterOpen; renderBars(); },
  }, icon('filter'), h('span', {}, 'Filter'), n ? h('span', { class: 'count-badge count-badge--sm' }, String(n)) : null));
  $('filter').replaceChildren(...(state.filterOpen ? [filterPanel()] : []));
  $('controls').replaceChildren(
    button('Hineinzoomen', 'plus', () => zoomBy(1.6, size()[0] / 2, size()[1] / 2)),
    button('Herauszoomen', 'minus', () => zoomBy(1 / 1.6, size()[0] / 2, size()[1] / 2)),
    button('Ganze Ebene zeigen', 'reset', () => { variant().enter(); redraw(); }),
    button('Eine Ebene höher', 'chevron-up', up));
  document.body.dataset.variant = state.variant;
  renderProto();
}

function row(o) {
  const count = isPlace(o) || o.k === 'star' ? null : placesUnder(o).length;
  const signs = s('svg', { width: 30, height: 24, viewBox: '-9 -13 30 24', 'aria-hidden': 'true' }, stockSign(state.mine && STOCK.mine.has(o.id), state.org && STOCK.org.has(o.id), 4));
  const kind = (KINDS[o.k] || { one: BODY_KINDS[o.k] }).one;
  const where = state.query && o.k !== 'system' ? ` · ${o.b ? byId.get(o.b).n : byId.get(o.s).n}` : '';
  const stock = [state.mine && STOCK.mine.has(o.id) && 'eigener Bestand', state.org && STOCK.org.has(o.id) && 'Bestand der Einheit'].filter(Boolean).join(', ');
  return h('li', {}, h('button', { type: 'button', class: 'sm-row', 'aria-current': o.id === state.selected ? 'true' : null, onclick: () => { state.query = ''; $('search').value = ''; select(o); } },
    listSymbol(o), h('span', { class: 'sm-row__text' }, h('span', { class: 'sm-row__name' }, o.n), h('span', { class: 'sm-row__kind' }, kind + where)),
    stock ? h('span', { class: 'visually-hidden' }, stock) : null, signs,
    count === null ? null : h('span', { class: 'sm-row__count' }, String(count))));
}

function detail(o) {
  return h('section', { class: 'sm-detail' },
    h('div', { class: 'sm-detail__head' }, listSymbol(o), h('h2', {}, o.n), button('Auswahl aufheben', 'close', () => { state.selected = null; writeHash(); redraw(); })),
    h('p', {}, `${KINDS[o.k].one} · ${o.b ? byId.get(o.b).n : byId.get(o.s).n}`),
    h('p', { class: 'text-muted' }, 'Die Ortsdetails kommen im nächsten Prototyp.'));
}

/** Renders the one place list: a search's hits, a group, or what is in view. */
function renderPanel() {
  const body = $('list');
  const scroll = body.scrollTop;
  const parts = [];
  let title;
  const chosen = state.selected && byId.get(state.selected);
  if (chosen && isPlace(chosen) && !state.query) parts.push(detail(chosen));
  const section = (name, items) => h('section', {}, h('h3', {}, name, h('span', { class: 'count-badge count-badge--sm' }, String(items.length))), h('ul', {}, items.map(row)));
  if (state.query.length > 1) {
    const hits = searchHits(state.query);
    title = `${hits.length} Treffer in allen Systemen`;
    parts.push(hits.length ? h('ul', {}, hits.map(row)) : h('p', { class: 'empty-state' }, 'Kein Signal: keine Treffer.'));
  } else if (group) {
    title = `Gruppe mit ${group.length} Orten`;
    parts.push(h('button', { type: 'button', class: 'btn btn-ghost sm-back', onclick: () => { group = null; renderPanel(); } }, 'Zurück zum Ausschnitt'), h('ul', {}, group.map(row)));
  } else {
    const seen = last.seen;
    const places = seen.filter(isPlace);
    title = state.at ? `${places.length} ${places.length === 1 ? 'Ort' : 'Orte'} im Ausschnitt` : '3 Systeme';
    const bodies = seen.filter((o) => !isPlace(o) && o.id !== state.at && o.k !== 'star');
    if (bodies.length) parts.push(section(state.at ? 'Himmelskörper' : 'Systeme', bodies));
    for (const k of Object.keys(KINDS)) {
      const items = places.filter((o) => o.k === k).sort((a, b) => a.n.localeCompare(b.n, 'de'));
      if (items.length) parts.push(section(KINDS[k].many, items));
    }
    if (last.behind) parts.push(h('p', { class: 'sm-note' }, `${last.behind} weitere auf der Rückseite. Drehe den Globus oder nutze die Suche.`));
  }
  $('list-title').textContent = title;
  $('sheet-title').textContent = title;
  $('panel').dataset.size = state.panel;
  $('sheet').setAttribute('aria-expanded', String(state.panel !== 'peek'));
  body.replaceChildren(...parts);
  body.scrollTop = scroll;
  $('timing').textContent = `Zeichnen ${median(timing.draws).toFixed(1).replace('.', ',')} ms · ${timing.gaps.length > 5 ? Math.round(1000 / median(timing.gaps)) : '–'} B/s`;
}

$('sheet').addEventListener('click', () => { state.panel = { peek: 'half', half: 'full', full: 'peek' }[state.panel]; renderPanel(); });
$('search').addEventListener('input', (e) => { state.query = e.target.value.trim(); if (state.query.length > 1 && state.panel === 'peek') state.panel = 'half'; renderPanel(); });

/* The prototype's own bar */

const SCENES = {
  'Überblick': { at: null }, Stanton: { at: 'stanton' }, Pyro: { at: 'pyro' }, Nyx: { at: 'nyx' },
  'Hurston (72)': { at: byName('Hurston').id }, 'microTech (64)': { at: byName('microTech').id }, 'Daymar (39)': { at: byName('Daymar').id },
  'Pyro V': { at: byName('Pyro V').id }, 'Bloom': { at: byName('Bloom').id },
  'Filter: 1 Treffer': { at: 'stanton', equipment: ['Refinery', 'Hospital'] }, 'Filter: viele': { at: 'stanton', equipment: ['Refinery'] },
  'Bestand: meiner': { at: 'stanton', mine: true }, 'Bestand: beide': { at: byName('Hurston').id, mine: true, org: true },
};

function renderProto() {
  const segment = (key, label) => h('button', {
    type: 'button', class: 'krt-segmented__item', 'aria-pressed': String(state.variant === key),
    onclick: () => { state.variant = key; group = null; Object.assign(timing, { draws: [], gaps: [] }); if (VARIANTS[key]) VARIANTS[key].enter(); writeHash(); renderBars(); if (key === 'M') renderSpecimen(); redraw(); },
  }, label);
  $('proto').replaceChildren(
    h('strong', {}, 'PROTOTYP'),
    h('div', { class: 'krt-segmented krt-segmented--sm', role: 'group', 'aria-label': 'Variante' }, segment('A', 'A Aufsicht'), segment('B', 'B Schema'), segment('C', 'C 3D'), segment('M', 'Muster')),
    h('select', { 'aria-label': 'Szene', onchange: (e) => {
      const scene = SCENES[e.target.value];
      if (!scene) return;
      Object.assign(state, { mine: !!scene.mine, org: !!scene.org, onlyStock: false, kinds: {}, equipment: new Set(scene.equipment || []) });
      go(scene.at);
    } }, h('option', {}, 'Szene wählen …'), Object.keys(SCENES).map((k) => h('option', {}, k))),
    h('select', { 'aria-label': 'Bestandszeichen', onchange: (e) => { state.sign = e.target.value; state.mine = state.org = true; redraw(); if (state.variant === 'M') renderSpecimen(); } },
      Object.entries(SIGNS).map(([v, t]) => h('option', { value: v, selected: v === state.sign }, `Bestand: ${t}`))),
    h('select', { 'aria-label': 'Abstände', onchange: (e) => { state.exponent = Number(e.target.value); variantC.built = null; redraw(); } },
      [[1, 'Abstände: echt'], [0.6, 'Abstände: gestaucht (0,6)'], [0.4, 'Abstände: stark gestaucht (0,4)']].map(([v, t]) => h('option', { value: v, selected: v === state.exponent }, t))),
    h('span', { id: 'timing' }));
}

addEventListener('resize', redraw);
addEventListener('hashchange', () => { readHash(); renderBars(); redraw(); });
new ResizeObserver(redraw).observe(stage);
readHash();
for (const v of Object.values(VARIANTS)) v.enter();
renderBars();
if (state.variant === 'M') renderSpecimen();
redraw();
