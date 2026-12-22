/* PROTOTYPE. The starmap and its input; the surroundings are in ui.js. */

const $ = (id) => document.getElementById(id);
const stage = $('stage');
const svg = $('map');
const canvas = $('gl');
const live = $('live');
let last = { nodes: [], seen: [], behind: [] };
let group = null;
let queued = false;
const timing = { draws: [], gaps: [], at: 0 };

const icon = (name) => s('svg', { class: 'krt-icon', 'aria-hidden': 'true' }, s('use', { href: `#krt-icon-${name}` }));
const variant = () => VARIANTS[state.variant];
const size = () => [stage.clientWidth, stage.clientHeight];

/** Requests one redraw of map and list. */
function redraw() {
  if (queued) return;
  queued = true;
  requestAnimationFrame(() => {
    queued = false;
    if (state.variant === 'M') return;
    refreshLayers();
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
  if (changed) state.bodyInfo = false;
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
  if (state.measure) { addPoint(o); return; }
  if (o.id !== state.selected) Object.assign(state, { tab: 'info', shop: null, shown: 60, terminal: 0 });
  state.bodyInfo = false;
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
  if (n.act) { n.act(); return; }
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
    if (n.box && x >= n.box[0] && x <= n.box[2] && y >= n.box[1] - 8 && y <= n.box[3] + 8) return n;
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
    const body = last.nodes.filter((n) => !isPlace(n.o) && !n.focus && n.o.k !== 'star' && !n.act)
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
  if (e.target.closest('button, label, input, select, .sm-over')) return;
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
    else if (state.selected) { state.selected = null; renderBars(); redraw(); }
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

const n0 = (n) => !!n.act;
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
  live.textContent = n0(next.n) ? o.n : next.n.items ? `Gruppe mit ${next.n.items.length} Orten` : `${o.n}, ${(KINDS[o.k] || { one: BODY_KINDS[o.k] }).one}`;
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
  else if (e.key === 'Escape') { if (state.measure) endMeasure(); else if (state.selected) { state.selected = null; renderBars(); redraw(); } else up(); } else return;
  e.preventDefault();
});

