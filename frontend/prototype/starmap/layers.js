/* PROTOTYPE. The layer system: a layer hands over paths, badges and what must stay; drawing knows nothing of routes. */

let keepSet = new Set();
let layerList = [];

const letter = (i) => String.fromCharCode(65 + i);

/** Gathers the numbers per object into badges. */
function badgesOf(points, text, stateOf) {
  const out = new Map();
  points.forEach((p, i) => {
    const b = out.get(p.o.id) || { o: p.o, nums: [], states: [], lost: p.lost };
    b.nums.push(text(i));
    b.states.push(stateOf(i));
    out.set(p.o.id, b);
  });
  return out;
}

const badgeText = (nums) => (nums.length > 3 ? `${nums.slice(0, 2).join(' · ')} · +${nums.length - 2}` : nums.join(' · '));

function routeLayer(route, flight, back) {
  const legs = legsOf(route);
  const stateOf = (i) => (!flight ? 'plain' : flight.ended || i < flight.at || (i === flight.at && flight.under) ? 'done' : i === flight.at && !flight.under ? 'now' : 'plain');
  const legState = (i) => (!flight ? 'plain' : flight.ended || i < flight.at ? 'done' : i === flight.at && flight.under ? 'now' : 'plain');
  return {
    id: 'route', back, recede: !back,
    paths: legs.map((w, i) => ({ way: w, state: legState(i), to: `Stopp ${i + 2}`, from: `Stopp ${i + 1}`, warn: !!w.detour, label: w.time ? `${fmtT(w.time)} · ${fmtD(w.d)}` : null })),
    badges: badgesOf(route.stops, (i) => String(i + 1), stateOf),
    warns: new Set(route.stops.filter((x) => x.danger || x.mark).map((x) => x.o.id)),
    ship: flight && !flight.ended ? (flight.under ? { leg: flight.at } : { stop: route.stops[flight.at].o }) : null,
    keep: [...route.stops.map((x) => x.o.id), ...legs.flatMap((w) => w.sections.flatMap((x) => x.pts.filter((p) => p.o).map((p) => p.o.id)))],
  };
}

function measureLayer() {
  const points = state.measure.points.map((id) => ({ o: byId.get(id), lost: !byId.get(id).p }));
  return {
    id: 'measure', recede: false,
    paths: measured().map((w, i) => ({ way: w, state: 'plain', to: letter(i + 1), from: letter(i), warn: !!w.detour, label: w.d === undefined ? null : `≈ ${fmtD(w.d)}`, always: true })),
    badges: badgesOf(points, letter, () => 'plain'), warns: new Set(), ship: null,
    keep: points.map((p) => p.o.id),
  };
}

/** Returns the ways of the running measurement. */
function measured() {
  const { points, ship } = state.measure;
  return points.slice(1).map((id, i) => way(byId.get(points[i]), byId.get(id), { ship: SHIPS[ship] || null, avoid: state.avoid }));
}

/** Rebuilds the active layers and the set of objects no filter or group may take away. */
function refreshLayers() {
  layerList = [];
  if (state.route && state.showRoute) layerList.push(routeLayer(ROUTES[state.route], state.flight, !!state.measure));
  if (state.measure) layerList.push(measureLayer());
  keepSet = new Set(layerList.flatMap((l) => l.keep));
}

/** Maps a position in metres to the unit space of a level. */
function unitAt(p, id) {
  if (levelOf(id) === 'system') {
    const dmax = Math.max(...objects.filter((o) => o.s === id && !o.b).map((o) => len(o.p)));
    const d = len(p) || 1;
    return p.map((c) => (c * (d / dmax) ** state.exponent) / d);
  }
  const focus = byId.get(id);
  const all = objects.filter((o) => o.b === id);
  const R = layoutLevel(id)[0].R;
  const dmax = Math.max(focus.r * 1.5, ...all.filter((o) => !o.g).map((o) => len(vec(o, focus))));
  const v = p.map((c, i) => c - focus.p[i]);
  const d = len(v);
  const radius = R * 1.14 + (1 - R * 1.14) * Math.min(1, Math.max(0, (d - focus.r) / (dmax - focus.r)) ** state.exponent);
  return v.map((c) => (c / d) * radius);
}

const slerp = (a, b, t) => {
  const w = Math.acos(Math.max(-1, Math.min(1, a.reduce((sum, c, i) => sum + c * b[i], 0)))) || 1e-6;
  return a.map((c, i) => (Math.sin((1 - t) * w) * c + Math.sin(t * w) * b[i]) / Math.sin(w));
};

/** Turns the layers' paths into screen lines for the current level. */
function traceLayer(layer, frame, at) {
  const level = levelOf(state.at);
  const focus = state.at && byId.get(state.at);
  const system = level === 'overview' ? null : level === 'system' ? state.at : focus.s;
  const lines = [];
  const anchor = (o) => { let x = o; while (x && !at.has(x.id)) x = x.b ? byId.get(x.b) : x.k === 'system' ? null : byId.get(x.s); return x ? at.get(x.id) : null; };
  const spot = (n) => ({ x: n.x, y: n.y, behind: n.behind, node: n, id: n.o.id });
  layer.paths.forEach((path, index) => {
    const w = path.way;
    if (level === 'overview') {
      (w.systems || []).slice(1).forEach((id, i) => lines.push({ path, index, pts: [spot(at.get(w.systems[i])), spot(at.get(id))] }));
      return;
    }
    w.sections.forEach((x, si) => {
      if (x.s !== system) return;
      const leaves = si < w.sections.length - 1;
      const enters = si > 0;
      const ends = [x.pts[0], x.pts.at(-1)].map((p) => anchor(p.o));
      if (x.arc && ends[0] && ends[1] && ends[0] !== ends[1]) {
        if (!frame.project) { lines.push({ path, index, pts: ends.map(spot) }); return; }
        const R = layoutLevel(state.at)[0].R;
        const [ua, ub] = x.pts.map((p) => unitVec(vec(p.o, x.arc)));
        const pts = Array.from({ length: 25 }, (_, i) => frame.project(slerp(ua, ub, i / 24).map((c) => c * R * 1.01), true, R));
        lines.push({ path, index, pts: [spot(ends[0]), ...pts.slice(1, -1), spot(ends[1])] });
        return;
      }
      if (!ends[0] && !ends[1]) return;
      if (ends[0] === ends[1] && !leaves && !enters) return;
      const pts = [];
      x.pts.forEach((p, i) => {
        if (p.o) {
          const n = anchor(p.o);
          if (n) { pts.push(spot(n)); return; }
          const target = i ? path.to : path.from;
          const other = i ? w.b : w.a;
          const place = i && leaves ? `${byId.get(w.systems[si + 1]).n}` : !i && enters ? byId.get(w.systems[si - 1]).n : byId.get(homeOf(p.o)).n;
          const far = frame.project ? frame.project(unitVec(positionOf(p.o).map((c, j) => c - focus.p[j])).map((c) => c * 0.98), false) : { x: at.get(focus.id).x, y: at.get(focus.id).y + at.get(focus.id).r };
          pts.push({ ...far, id: `exit-${place}`, exit: { text: i ? `weiter nach ${place} · ${target}` : `von ${place} · ${target}`, out: !!i, go: other } });
          return;
        }
        if (!frame.project) return;
        if (level !== 'system' && p.body !== focus) return;
        const spotted = frame.project(unitAt(p.p, state.at), false);
        if (pts.length && Math.hypot(pts.at(-1).x - spotted.x, pts.at(-1).y - spotted.y) < 16) return;
        pts.push({ ...spotted, dot: true });
      });
      if (level === 'system') {
        const last = pts.at(-1);
        if (pts.length > 2 && pts.at(-2).dot && Math.hypot(pts.at(-2).x - last.x, pts.at(-2).y - last.y) < 16) pts.splice(-2, 1);
        if (leaves) last.exit = { text: `weiter nach ${byId.get(w.systems[si + 1]).n} · ${path.to}`, out: true, go: w.b, gate: true };
        else if (enters) pts[0].exit = { text: `von ${byId.get(w.systems[si - 1]).n} · ${path.from}`, out: false, go: w.a, gate: true };
      }
      if (pts.length > 1 && pts[0].id === pts.at(-1).id && pts.length === 2) { if (pts[0].exit) lines.push({ path, index, pts, bare: true }); return; }
      lines.push({ path, index, pts });
    });
  });
  return lines;
}

/** Shortens a line at the markers and shifts it to the right of its direction. */
function shape(line, shift) {
  const pts = line.pts.map((p) => ({ ...p }));
  const cut = (a, b) => {
    if (!a.node) return;
    const r = a.node.focus ? a.node.r : (a.node.r || 9) + 3;
    const d = Math.hypot(b.x - a.x, b.y - a.y);
    if (d > r + 4) { a.x += ((b.x - a.x) / d) * r; a.y += ((b.y - a.y) / d) * r; }
  };
  cut(pts[0], pts[1]);
  cut(pts.at(-1), pts.at(-2));
  if (state.variant === 'B' && pts.length === 2 && levelOf(state.at) !== 'overview') {
    const [a, b] = pts;
    const d = Math.hypot(b.x - a.x, b.y - a.y) || 1;
    const bulge = Math.min(74, d * 0.2) + shift;
    const upright = Math.abs(a.x - b.x) < 4;
    const c = { x: upright ? a.x + 2 * Math.min(250, 130 + d * 0.16 + shift * 2) : (a.x + b.x) / 2 - ((b.y - a.y) / d) * bulge * 2, y: (a.y + b.y) / 2 + ((b.x - a.x) / d) * bulge * 2 };
    return Array.from({ length: 21 }, (_, i) => { const t = i / 20; const q = (k) => (1 - t) ** 2 * a[k] + 2 * t * (1 - t) * c[k] + t * t * b[k]; return { ...(i === 0 ? a : i === 20 ? b : {}), x: q('x'), y: q('y') }; });
  }
  if (shift) {
    const [a, b] = [pts[0], pts.at(-1)];
    const d = Math.hypot(b.x - a.x, b.y - a.y) || 1;
    for (const p of pts) { p.x += (-(b.y - a.y) / d) * shift; p.y += ((b.x - a.x) / d) * shift; }
  }
  return pts;
}

/** Returns the point halfway along a line with its direction. */
function middle(pts) {
  const parts = pts.slice(1).map((p, i) => Math.hypot(p.x - pts[i].x, p.y - pts[i].y));
  let rest = parts.reduce((a, b) => a + b, 0) / 2;
  for (let i = 0; i < parts.length; i++) {
    if (rest <= parts[i] && parts[i] > 0) {
      const t = rest / parts[i];
      return { x: pts[i].x + (pts[i + 1].x - pts[i].x) * t, y: pts[i].y + (pts[i + 1].y - pts[i].y) * t, a: (Math.atan2(pts[i + 1].y - pts[i].y, pts[i + 1].x - pts[i].x) * 180) / Math.PI, size: parts.reduce((a, b) => a + b, 0) };
    }
    rest -= parts[i];
  }
  return { ...pts[0], a: 0, size: 0 };
}

function numberBadge(b, n, layer, taken) {
  const text = badgeText(b.nums);
  const width = Math.max(17, text.length * 6.4 + 9);
  const now = b.states.includes('now');
  const done = b.states.every((x) => x === 'done');
  const cls = `sm-num ${b.lost ? 'is-lost' : ''} ${done ? 'is-done' : ''} ${now ? 'is-now' : ''} ${n.behind ? 'is-through' : ''}`;
  const r = n.focus || n.planets ? n.r * 0.7 : n.r || 9;
  const style = isPlace(n.o) && !b.lost ? state.badge : 'chip';
  let [x, y, rx] = [n.x - r - width + 3, n.y - r - 11, 4];
  const free = (bx, by) => !taken.some((t) => bx < t[2] && bx + width > t[0] && by < t[3] && by + 17 > t[1]);
  if (style === 'chip' && !(free(x, y) && x > 2)) [x, y] = [[x, y], [n.x + r - 3, n.y - r - 11], [n.x - r - width + 3, n.y + r - 5], [n.x + r - 3, n.y + r - 5], [n.x - width / 2, n.y - r - 28]].find(([bx, by]) => bx > 2 && free(bx, by)) || [Math.max(2, x), y];
  if (style === 'disc') [x, y, rx] = [n.x - Math.max(11, width / 2), n.y - 9.5, 10];
  if (style === 'pin') [x, y, rx] = [n.x - width / 2, n.y - r - 26, 8];
  const wide = style === 'disc' ? Math.max(22, width) : width;
  const g = s('g', { class: cls });
  if (style === 'pin') g.append(s('path', { d: `M${n.x - 4.5} ${y + 16}H${n.x + 4.5}L${n.x} ${n.y - r - 1}Z`, class: 'sm-num__box' }));
  g.append(s('rect', { x, y, width: wide, height: style === 'disc' ? 19 : 17, rx, class: 'sm-num__box' }), s('text', { x: x + wide / 2, y: y + (style === 'disc' ? 13.6 : 12.6), 'text-anchor': 'middle', class: 'sm-num__text' }, text));
  if (layer.warns.has(b.o.id)) g.append(s('path', { d: `M${x - 9} ${y + 1}l7.5 13h-15z`, class: 'sm-warn' }), s('path', { d: `M${x - 9} ${y + 5.5}v4M${x - 9} ${y + 11.6}v.4`, class: 'sm-warn-mark' }));
  return { g, box: [x - (layer.warns.has(b.o.id) ? 18 : 0), y, x + wide, y + 18] };
}

/** Draws the active layers; under goes below the markers, over above them. */
function drawLayers(frame, nodes, w, ht, mini = false) {
  const out = { under: [], over: [], boxes: [], marks: [] };
  const at = new Map(frame.nodes.map((n) => [n.o.id, n]));
  for (const n of nodes) { if (n.items) for (const o of n.items) at.set(o.id, n); else at.set(n.o.id, n); }
  for (const layer of layerList) {
    const cls = `sm-layer sm-layer--${layer.id} ${layer.id === 'route' ? `is-${state.routeTone}` : ''} ${layer.back ? 'is-behind' : ''}`;
    const under = s('g', { class: cls });
    const over = s('g', { class: cls });
    const lines = traceLayer(layer, frame, at);
    const keyOf = (l) => [l.pts[0].id, l.pts.at(-1).id].sort().join('|');
    const used = {};
    const all = {};
    for (const l of lines) all[keyOf(l)] = (all[keyOf(l)] || 0) + 1;
    const exits = new Map();
    let ship = null;
    for (const l of lines) {
      for (const p of l.pts) if (p.exit) { const old = exits.get(p.id); if (!old || (!old.exit.out && p.exit.out)) exits.set(p.id, p); }
      if (l.bare) continue;
      const way0 = `${keyOf(l)}${l.pts[0].id}`;
      used[way0] = (used[way0] || 0) + 1;
      const pts = shape(l, all[keyOf(l)] > 1 ? 4 + (used[way0] - 1) * 7 : 0);
      const d = (list) => list.map((p, i) => `${i ? 'L' : 'M'}${p.x.toFixed(1)} ${p.y.toFixed(1)}`).join('');
      const lost = l.pts.some((p) => p.node && layer.badges.get(l.path.way.a.id)?.lost && p === l.pts[0]) || (layer.badges.get(l.path.way.b.id)?.lost && !l.pts.at(-1).exit) || (layer.badges.get(l.path.way.a.id)?.lost && !l.pts[0].exit);
      const lc = `sm-path is-${l.path.state} ${lost ? 'is-lost' : ''}`;
      under.append(s('path', { d: d(pts), class: 'sm-path-halo' }));
      let run = [pts[0]];
      for (let i = 1; i < pts.length; i++) {
        run.push(pts[i]);
        const hiddenNow = !!(pts[i - 1].behind || pts[i].behind);
        const next = pts[i + 1] && !!(pts[i].behind || pts[i + 1].behind);
        if (!pts[i + 1] || next !== hiddenNow) { under.append(s('path', { d: d(run), class: `${lc} ${hiddenNow ? 'is-through' : ''}` })); run = [pts[i]]; }
      }
      for (const p of pts) if (p.dot) under.append(s('circle', { cx: p.x, cy: p.y, r: 3, class: `sm-way ${p.behind ? 'is-through' : ''}` }));
      const m = middle(pts);
      if (m.size > 26) under.append(s('path', { d: 'M-5 -5L5 0L-5 5', class: `sm-arrow is-${l.path.state}`, transform: `translate(${m.x} ${m.y}) rotate(${m.a})` }));
      if (l.path.warn && m.size > 60) over.append(s('path', { d: `M${m.x} ${m.y - 21}l8 13h-16z`, class: 'sm-warn' }), s('path', { d: `M${m.x} ${m.y - 16.5}v4M${m.x} ${m.y - 10.4}v.4`, class: 'sm-warn-mark' }));
      if (l.path.label && (l.path.always || state.variant === 'B') && m.size > 90 && !(l.path.way.sections.length > 1 && !l.path.always)) {
        const text = l.path.label + (state.variant === 'B' && l.path.way.jumps > 1 ? ` · ${l.path.way.jumps} Sprünge` : '');
        const tw = text.length * 6;
        over.append(s('text', { x: m.x, y: m.y + 17, 'text-anchor': 'middle', class: 'sm-path-label' }, text));
        out.boxes.push([m.x - tw / 2, m.y + 6, m.x + tw / 2, m.y + 20]);
      }
      if (layer.ship?.leg === l.index && (!ship || m.size > ship.size)) ship = m;
    }
    const spots = new Map();
    for (const b of layer.badges.values()) {
      let x = b.o;
      while (x && !at.has(x.id)) x = x.b ? byId.get(x.b) : x.k === 'system' ? null : byId.get(x.s);
      if (!x) continue;
      const n = at.get(x.id);
      const old = spots.get(x.id);
      if (old) { old.b.nums.push(...b.nums); old.b.states.push(...b.states); old.b.lost = old.b.lost && b.lost; } else spots.set(x.id, { n, b: { ...b, nums: [...b.nums], states: [...b.states] } });
    }
    for (const { n, b } of spots.values()) {
      b.nums.sort((p, q) => p.localeCompare(q, 'de', { numeric: true }));
      const { g, box } = numberBadge(b, n, layer, out.boxes);
      over.append(g);
      out.boxes.push(box);
      if (layer.ship?.stop && b.o === layer.ship.stop) ship = { x: n.x + (n.r || 9) + 11, y: n.y + 1, a: 0 };
    }
    if (ship) over.append(s('path', { d: 'M11 0L-8 -7.5L-4 0L-8 7.5Z', class: 'sm-ship', transform: `translate(${ship.x} ${ship.y}) rotate(${ship.a})` }));
    let stacked = 0;
    for (const p of mini ? [] : exits.values()) {
      const text = `${p.exit.out ? '' : ''}${p.exit.text} ›`;
      const tw = text.length * 5.9 + 14;
      const x = Math.max(6, Math.min(w - tw - (p.y > ht - 220 ? 64 : 6), p.x - tw / 2));
      const want = Math.max(52, Math.min(ht - 30, p.y + (p.exit.gate ? 15 : -10) - (state.variant === 'B' && !p.exit.gate ? 26 * (1 + stacked++) : 0)));
      const y = [0, -24, 24, -48, 48, -72, 72].map((off) => want + off).find((v) => v > 50 && v < ht - 28 && !out.boxes.some((t) => x < t[2] && x + tw > t[0] && v < t[3] && v + 22 > t[1])) ?? want;
      over.append(s('g', { class: 'sm-exit' }, s('rect', { x, y, width: tw, height: 22, rx: 4 }), s('text', { x: x + tw / 2, y: y + 15, 'text-anchor': 'middle' }, text)));
      out.boxes.push([x, y, x + tw, y + 22]);
      out.marks.push({ o: { id: `mark-${p.id}`, n: p.exit.text, k: 'mark' }, x: x + tw / 2, y: y + 11, r: 10, box: [x, y, x + tw, y + 22], act: () => go(levelOf(state.at) === 'system' && p.exit.gate ? p.exit.go.s : homeOf(p.exit.go)) });
    }
    out.under.push(under);
    out.over.push(over);
  }
  return out;
}

/** Draws a route on a small, control-free top view of one system. */
function smallMap(key, system, w, ht) {
  const saved = { ...state };
  const view = variantA.view;
  const layers = [layerList, keepSet];
  const box = s('svg', { class: 'sm-mini__map', viewBox: `0 0 ${w} ${ht}`, 'aria-hidden': 'true' });
  try {
    Object.assign(state, { variant: 'A', at: system, selected: null, cursor: null, kinds: Object.fromEntries(Object.keys(KINDS).map((k) => [k, false])), equipment: new Set(), ware: null, source: null, mine: false, org: false, onlyStock: false, badge: state.badge, route: key, showRoute: true, measure: null });
    refreshLayers();
    const onRoute = layoutLevel(system).filter(({ o }) => ROUTES[key].stops.some((x) => { let y = x.o; while (y) { if (y === o) return true; y = y.b ? byId.get(y.b) : null; } return false; }) || (keepSet.has(o.id) && o.k === 'gateway'));
    const spots = onRoute.map(({ u }) => u);
    const [xs, ys] = [spots.map((u) => u[0]), spots.map((u) => -u[1])];
    const span = Math.max(0.28, (Math.max(...xs) - Math.min(...xs)) / (w / Math.min(w, ht)), Math.max(...ys) - Math.min(...ys));
    variantA.view = { x: (Math.max(...xs) + Math.min(...xs)) / 2, y: (Math.max(...ys) + Math.min(...ys)) / 2, k: Math.max(1, Math.min(6, 1.45 / span)) };
    drawFrame(box, variantA.frame(w, ht), w, ht, new Set(onRoute.map(({ o }) => o.id)));
  } finally {
    Object.assign(state, saved);
    variantA.view = view;
    [layerList, keepSet] = layers;
  }
  return box;
}
