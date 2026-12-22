/* PROTOTYPE. Turns a variant's frame into markers, groups, labels and one SVG layer. */

const MARKER = 17;
const shortName = (n) => /^([A-Z]{3}-L\d)\b/.exec(n)?.[1] || n.replace(/^Wikelo Emporium (\w+) Station$/, 'Wikelo $1');

/** Joins overlapping markers of the kinds that may be grouped. */
function groupNodes(nodes, reach) {
  const groups = [];
  const out = [];
  for (const n of nodes) {
    const free = isPlace(n.o) && !NEVER_GROUPED.has(n.o.k) && n.o.id !== state.selected && !keepSet.has(n.o.id);
    if (!free) { out.push(n); continue; }
    const g = groups.find((m) => Math.hypot(m.x - n.x, m.y - n.y) < reach);
    if (g) g.items.push(n.o);
    else groups.push({ ...n, items: [n.o] });
  }
  return [...out, ...groups.map((g) => (g.items.length > 1 ? g : { ...g, items: undefined }))];
}

/** Pushes markers apart that may not be grouped; a displaced one keeps a line to its true spot. */
function spread(nodes, gap) {
  const movable = nodes.filter((n) => isPlace(n.o));
  const bodies = nodes.filter((n) => !isPlace(n.o) && !n.focus);
  for (const n of movable) [n.tx, n.ty] = [n.x, n.y];
  for (const n of bodies) n.pad = signsOf(n).some(Boolean) ? 10 : 2;
  for (let round = 0; round < 14; round++) {
    let moved = false;
    for (let i = 0; i < movable.length; i++) {
      const a = movable[i];
      const push = (b, min, share) => {
        let [dx, dy] = [a.x - b.x, a.y - b.y];
        const d = Math.hypot(dx, dy);
        if (d >= min) return;
        if (d < 0.01) { dx = Math.cos(i * 2.4); dy = Math.sin(i * 2.4); } else { dx /= d; dy /= d; }
        const step = (min - d) * share;
        a.x += dx * step; a.y += dy * step;
        if (share < 1) { b.x -= dx * step; b.y -= dy * step; }
        moved = true;
      };
      for (let j = i + 1; j < movable.length; j++) push(movable[j], gap, 0.5);
      for (const b of bodies) push(b, b.r + gap / 2 + b.pad, 1);
    }
    if (!moved) break;
  }
}

/** Places labels where there is room; the kinds that always show a name fall back to a short one. */
function placeLabels(nodes, w, ht, fixed, taken = [], mini = false) {
  const boxes = nodes.filter((n) => !n.focus).map((n) => { const r = n.r || MARKER / 2 + 1; return [n.x - r, n.y - r, n.x + r, n.y + r]; });
  boxes.push(...taken);
  const recede = layerList.some((l) => l.recede);
  const cross = (a, b) => Math.max(0, Math.min(a[2], b[2]) - Math.max(a[0], b[0])) * Math.max(0, Math.min(a[3], b[3]) - Math.max(a[1], b[1]));
  const rank = (n) => (n.o.id === state.selected ? 0 : !isPlace(n.o) || keepSet.has(n.o.id) ? 1 : NEVER_GROUPED.has(n.o.k) ? 2 : 3);
  const labels = [];
  for (const n of [...nodes].sort((a, b) => rank(a) - rank(b))) {
    if (n.focus || n.items || n.planets || (mini && !mini.has(n.o.id))) continue;
    if (recede && !fixed && isPlace(n.o) && !keepSet.has(n.o.id) && n.o.id !== state.selected) continue;
    if (touch() && state.measure?.points.length > 1 && isPlace(n.o) && !keepSet.has(n.o.id) && n.o.id !== state.selected) continue;
    const body = !isPlace(n.o);
    const count = body && !mini && n.o.k !== 'star' ? placesUnder(n.o).length : null;
    const size = body ? 13 : 11.5;
    const r = (n.r || MARKER / 2) + 5 + (hasStock(n.o) ? 8 : 0);
    const spots = (text) => {
      const tw = text.length * size * 0.56 + (count === null ? 0 : 22);
      return [[n.x + r, n.y, 'start'], [n.x - r, n.y, 'end'], [n.x, n.y + r + size * 0.6, 'middle'], [n.x, n.y - r - size * 0.4, 'middle']]
        .map(([x, y, anchor]) => {
          const left = anchor === 'start' ? x : anchor === 'end' ? x - tw : x - tw / 2;
          return { x, y, anchor, text, box: [left, y - size * 0.62, left + tw, y + size * 0.62] };
        });
    };
    if (fixed) { const at = spots(n.o.n)[0]; labels.push({ ...at, y: at.y - (n.trunk ? 12 : 0), n, count, size, cut: n.row }); continue; }
    const off = (b) => b[0] < 2 || b[2] > w - 2 || b[1] < 2 || b[3] > ht - 2;
    const cost = (c) => boxes.reduce((t, b) => t + cross(c.box, b), 0) + (off(c.box) ? 5000 : 0);
    const full = spots(n.o.n).find((c) => cost(c) < 1);
    let pick = full;
    if (!pick && rank(n) < 3) {
      const short = spots(shortName(n.o.n));
      pick = short.find((c) => cost(c) < 1) || short.reduce((a, b) => (cost(b) < cost(a) ? b : a));
    }
    if (!pick) continue;
    boxes.push(pick.box);
    labels.push({ ...pick, n, count, size });
  }
  return labels;
}

/** Tells which stock signs a node carries, for a group or body from everything under it. */
function signsOf(n) {
  const pool = n.items || (isPlace(n.o) ? [n.o] : n.focus || n.o.k === 'star' ? [] : placesUnder(n.o));
  return [state.mine && pool.some((o) => STOCK.mine.has(o.id)), state.org && pool.some((o) => STOCK.org.has(o.id))];
}

function drawBody(n) {
  const tone = toneOf(n.o);
  const g = s('g');
  if (n.mesh) return s('circle', { cx: n.x, cy: n.y, r: n.r + 1.5, class: 'sm-ring', stroke: tone });
  if (n.planets) {
    g.append(s('circle', { cx: n.x, cy: n.y, r: n.r, class: 'sm-system' }), s('circle', { cx: n.x, cy: n.y, r: n.r * 0.16, fill: STAR_TONE }));
    n.planets.forEach((p, i) => {
      const r = n.r * (0.34 + (0.58 * (i + 1)) / n.planets.length);
      const a = Math.atan2(-p.p[1], p.p[0]);
      g.append(s('circle', { cx: n.x, cy: n.y, r, class: 'sm-orbit' }), s('circle', { cx: n.x + r * Math.cos(a), cy: n.y + r * Math.sin(a), r: Math.max(3.5, n.r * 0.07), fill: toneOf(p), class: 'sm-edge' }));
    });
    const places = placesUnder(n.o).length;
    g.append(s('text', { x: n.x, y: n.y + n.r + 18, class: 'sm-label sm-label--body', 'text-anchor': 'middle' }, n.o.n),
      s('text', { x: n.x, y: n.y + n.r + 34, class: 'sm-label sm-label--count', 'text-anchor': 'middle' }, `${places} ${places === 1 ? 'Ort' : 'Orte'}`));
    return g;
  }
  if (n.r >= SURFACE_FROM) {
    g.append(s('image', { x: n.x - n.r, y: n.y - n.r, width: n.r * 2, height: n.r * 2, href: discUrl(n.o.id, surfaceOf(n.o), !!n.whole, n.r > 200 ? 512 : 256) }));
    if (n.o.k !== 'star') g.append(s('circle', { cx: n.x, cy: n.y, r: n.r + 1.5, class: 'sm-ring', stroke: tone }));
    g.append(s('circle', { cx: n.x, cy: n.y, r: n.r + 3.5, class: 'sm-edge sm-edge--ring' }));
    return g;
  }
  g.append(s('circle', { cx: n.x, cy: n.y, r: n.r, fill: tone, class: n.o.k === 'star' ? 'sm-star' : 'sm-edge' }));
  return g;
}

/** Draws one frame into the SVG and returns the hit targets and what is in view. */
function drawFrame(svg, frame, w, ht, mini = false) {
  const inView = (n) => n.x > -20 && n.x < w + 20 && n.y > -20 && n.y < ht + 20;
  const behind = frame.nodes.filter((n) => n.behind);
  const front = frame.nodes.filter((n) => !n.behind);
  const seen = front.filter((n) => n.focus || inView(n));
  const nodes = frame.fixed ? seen : groupNodes(seen, touch() ? 27 : 23);
  if (!frame.fixed) spread(nodes, touch() ? 24 : 20);
  const layer = s('g');
  if (state.stars && state.variant !== 'C') {
    layer.append(s('g', { class: 'sm-stars', 'aria-hidden': 'true' }, starDots(Math.round((w * ht) / 5200)).map((d) => s('circle', { cx: d.x * w, cy: d.y * ht, r: d.r, opacity: d.a }))));
  }
  layer.append(...frame.rings.map((r) => s('circle', { cx: r.x, cy: r.y, r: r.r, class: r.cls === 'sm-equator' ? 'sm-orbit' : 'sm-orbit' })));
  layer.append(...frame.lines.map((l) => s('line', { x1: l.from[0], y1: l.from[1], x2: l.to[0], y2: l.to[1], class: l.cls })));
  for (const n of nodes.filter((m) => !isPlace(m.o))) layer.append(drawBody(n));
  const drawn = drawLayers(frame, nodes, w, ht, mini);
  const recede = layerList.some((l) => l.recede);
  layer.append(...frame.rings.filter((r) => r.cls).map((r) => s('circle', { cx: r.x, cy: r.y, r: r.r, class: r.cls })));
  layer.append(...drawn.under);
  for (const n of nodes) {
    if (!isPlace(n.o)) continue;
    if (n.tx !== undefined && Math.hypot(n.x - n.tx, n.y - n.ty) > 6) {
      layer.append(s('line', { x1: n.tx, y1: n.ty, x2: n.x, y2: n.y, class: 'sm-leader' }), s('circle', { cx: n.tx, cy: n.ty, r: 1.6, class: 'sm-leader-dot' }));
    }
    const chosen = n.o.id === state.selected;
    const back = recede && !keepSet.has(n.o.id) && !chosen && !n.items?.some((o) => o.id === state.selected);
    const g = s('g', { transform: `translate(${n.x} ${n.y})`, class: back ? `is-back is-back--${state.recede}` : '' });
    if (n.items) {
      g.append(s('circle', { r: 12.5, class: 'sm-group' }), s('text', { y: 4, 'text-anchor': 'middle', class: 'sm-group-count' }, n.items.length));
    } else {
      if (chosen) g.append(s('circle', { r: 14, class: 'sm-chosen' }));
      g.append(symbol(n.o.k, MARKER, chosen ? 'is-chosen' : ''));
    }
    layer.append(g);
  }
  for (const n of nodes) {
    const [mine, org] = signsOf(n);
    const r = n.items ? 12.5 : n.r || MARKER / 2;
    if (mine || org) layer.append(s('g', { transform: `translate(${n.x} ${n.y})` }, stockSign(mine, org, r)));
  }
  for (const l of placeLabels(nodes, w, ht, frame.fixed, drawn.boxes, mini)) {
    const text = l.cut && l.text.length * l.size * 0.53 > l.cut ? `${l.text.slice(0, Math.floor(l.cut / (l.size * 0.55)))}…` : l.text;
    const el = s('text', { x: l.x, y: l.y + 4, 'text-anchor': l.anchor, 'font-size': l.size, class: `sm-label ${isPlace(l.n.o) ? '' : 'sm-label--body'} ${l.n.o.id === state.selected ? 'is-chosen' : ''}` }, text);
    if (l.count !== null) el.append(s('tspan', { class: 'sm-label--count', dx: 5 }, l.count));
    layer.append(el);
  }
  layer.append(...drawn.over);
  layer.append(...frame.texts.map((t) => s('text', { x: t.x, y: t.y, class: t.cls }, t.text)));
  const cursor = nodes.find((n) => n.o.id === state.cursor);
  if (cursor) layer.append(s('circle', { cx: cursor.x, cy: cursor.y, r: (cursor.r || 12) + 6, class: 'sm-cursor' }));
  svg.setAttribute('viewBox', `0 0 ${w} ${ht}`);
  svg.replaceChildren(layer);
  return { nodes: [...nodes, ...drawn.marks], seen: seen.filter(inView).map((n) => n.o), behind: behind.map((n) => n.o) };
}
