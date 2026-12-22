/* PROTOTYPE. A rough stand-in for the trade-route engine: flown paths, distances and times between map objects. */

/** Quantum drives: speed in m/s, seconds lost to speeding up and slowing down, size code. */
const SHIPS = {
  cutlass: { n: '„Nachtfalke“ · Cutlass Black', v: 1.65e8, ramp: 21, size: 'M', own: true },
  prospector: { n: 'MISC Prospector', v: 1.4e8, ramp: 19, size: 'S', own: true },
  arrow: { n: 'Anvil Arrow', v: 1.4e8, ramp: 17, size: 'S' },
  c2: { n: 'Crusader C2 Hercules', v: 1.9e8, ramp: 28, size: 'L' },
  hulle: { n: 'MISC Hull E', v: 2.1e8, ramp: 34, size: 'XL' },
};
const AVOIDED = ['stanton', 'nyx'];
const PER_JUMP = 14;
const TUNNEL = 75;

const dist = (a, b) => Math.hypot(a[0] - b[0], a[1] - b[1], a[2] - b[2]);
const lerp = (a, b, t) => a.map((c, i) => c + (b[i] - c) * t);
const unitVec = (v) => { const l = len(v) || 1; return v.map((c) => c / l); };
const positionOf = (o) => o.p || (o.orbit ? byId.get(o.orbit).p : null);

/** Returns waypoints around every body the straight line would cut. */
function around(a, b, system, depth = 0) {
  if (depth > 3) return [];
  const d = b.map((c, i) => c - a[i]);
  const dd = d.reduce((t, c) => t + c * c, 0) || 1;
  for (const body of objects) {
    if (body.s !== system || !(isBody(body) || body.k === 'star')) continue;
    const t = Math.max(0, Math.min(1, body.p.reduce((sum, c, i) => sum + (c - a[i]) * d[i], 0) / dd));
    const near = lerp(a, b, t);
    const own = dist(a, body.p) < body.r * 1.15 || dist(b, body.p) < body.r * 1.15;
    if (dist(near, body.p) >= body.r * (own ? 0.93 : 1.05)) continue;
    let away = near.map((c, i) => c - body.p[i]);
    if (len(away) < body.r * 0.05) away = [-d[1], d[0], 0];
    const w = unitVec(away).map((c, i) => body.p[i] + c * body.r * 1.9);
    return [...around(a, w, system, depth + 1), { p: w, body }, ...around(w, b, system, depth + 1)];
  }
  return [];
}

/** Computes one straight or bent section inside a system. */
function section(a, b, system) {
  const [pa, pb] = [positionOf(a), positionOf(b)];
  if (a.g && b.g && a.b === b.b) {
    const body = byId.get(a.b);
    const [ua, ub] = [vec(a, body), vec(b, body)].map(unitVec);
    const angle = Math.acos(Math.max(-1, Math.min(1, ua.reduce((t, c, i) => t + c * ub[i], 0))));
    return { s: system, arc: body, pts: [{ o: a }, { o: b }], d: angle * body.r, straight: dist(pa, pb), jumps: 1 };
  }
  const way = around(pa, pb, system);
  const line = [pa, ...way.map((w) => w.p), pb];
  let d = line.slice(1).reduce((t, p, i) => t + dist(line[i], p), 0);
  for (const end of [a, b]) if (isBody(end)) d -= end.r;
  return { s: system, pts: [{ o: a }, ...way, { o: b }], d: Math.max(0, d), straight: dist(pa, pb), jumps: way.length + 1 };
}

const gate = (from, to) => objects.find((o) => o.s === from && o.k === 'gateway' && o.n === `${byId.get(to).n} Gateway`);

/** Computes the way between two map objects like the engine will: distance, time, gateways, detour and gaps. */
function way(a, b, { ship = null, avoid = false } = {}) {
  for (const o of [a, b]) if (!positionOf(o)) return { a, b, unknown: `Für ${o.n} ist keine Position bekannt.`, sections: [], gates: [] };
  const est = !a.p || !b.p;
  const systems = [a.s];
  let detour = null;
  if (a.s !== b.s) {
    if (ship?.size === 'XL') return { a, b, unreachable: `${ship.n} ist zu groß für den Sprungtunnel.`, sections: [], gates: [] };
    const blocked = avoid && AVOIDED.includes(a.s) && AVOIDED.includes(b.s);
    if (blocked) {
      systems.push(['stanton', 'pyro', 'nyx'].find((id) => !AVOIDED.includes(id)));
      detour = `Nicht ${byId.get(a.s).n} – ${byId.get(b.s).n} nehmen, über ${byId.get(systems[1]).n} fliegen`;
    }
    systems.push(b.s);
  }
  const sections = systems.map((id, i) => section(i ? gate(id, systems[i - 1]) : a, i < systems.length - 1 ? gate(id, systems[i + 1]) : b, id));
  const d = sections.reduce((t, x) => t + x.d, 0);
  const jumps = sections.reduce((t, x) => t + x.jumps, 0);
  const fly = (x) => x.d / ship.v + x.jumps * (ship.ramp + PER_JUMP);
  const time = ship ? sections.reduce((t, x) => t + fly(x), 0) + (systems.length - 1) * TUNNEL : null;
  const out = { a, b, est: est || sections.some((x) => x.arc), sections, systems, d, straight: systems.length === 1 ? sections[0].straight : null, jumps, time, detour, arc: sections[0].arc && systems.length === 1,
    gates: systems.slice(1).map((id, i) => `${byId.get(systems[i]).n} → ${byId.get(id).n}`) };
  if (detour && ship) out.extra = time - way(a, b, { ship }).time;
  else if (detour) out.extraD = d - way(a, b).d;
  return out;
}

const fmtD = (d) => (d >= 1e8 ? `${nf(d / 1e9, d >= 1e10 ? 1 : 2)} Gm` : `${nf(d / 1000)} km`);
const fmtT = (t) => { const m = Math.round(t / 60); return t < 90 ? `${Math.round(t)} Sek.` : m >= 60 ? `${Math.floor(m / 60)} Std. ${m % 60} Min.` : `${m} Min.`; };

/** Sums the ways of a chain; one gap leaves the total open. */
function total(ways) {
  const gap = ways.find((w) => w.unknown || w.unreachable);
  if (gap) return { gap: gap.unreachable ? 'nicht erreichbar' : 'unbekannt' };
  return { d: ways.reduce((t, w) => t + w.d, 0), time: ways.every((w) => w.time !== null) ? ways.reduce((t, w) => t + w.time, 0) : null, est: ways.some((w) => w.est) };
}

/* Routes */

const stop = (name, jobs, more = {}) => ({ o: byName(name) || EXTRA.find((x) => x.n === name), jobs, ...more });
const inSystem = (name, system) => objects.find((o) => o.n === name && o.s === system);

const ROUTES = {
  near: {
    kind: 'Gespeicherte Route', name: 'Hurston-Runde mit Gold', ship: 'cutlass', age: 'Gespeichert am 20.12. · Preise von damals',
    stops: [stop('Lorville', 'Kauf: 46 SCU Agricium'), stop("Maker's Point", 'Verkauf: 20 SCU Agricium · Kauf: 20 SCU Laranite'), stop('Area18', 'Verkauf: 26 SCU Agricium, 20 SCU Laranite · Kauf: 46 SCU Stims', { mark: 'Terminal gestört gemeldet' }),
      stop('Seraphim Station', 'Verkauf: 46 SCU Stims · Kauf: 46 SCU Gold'), stop('Lorville', 'Verkauf: 46 SCU Gold')],
  },
  far: {
    kind: 'Berechnetes Ergebnis', name: 'Vorschlag 1 · Stanton, Nyx, Pyro', ship: 'cutlass', avoid: true, alternatives: 3,
    stops: [stop('Area18', 'Kauf: 46 SCU Medical Supplies'), stop('Levski', 'Verkauf: 46 SCU Medical Supplies · Kauf: 46 SCU Beryl'), stop('Checkmate', 'Verkauf: 46 SCU Beryl · Kauf: 40 SCU Stims', { danger: 'Hohe Gefahr' }),
      stop('Ruhepunkt Bloom', 'Verkauf: 10 SCU Stims', { lost: true, danger: 'Hohe Gefahr' }), stop('Orbituary', 'Verkauf: 30 SCU Stims · Kauf: 46 SCU Gold'), stop('Area18', 'Verkauf: 46 SCU Gold')],
  },
};
ROUTES.alt2 = { ...ROUTES.far, name: 'Vorschlag 2 · nur Stanton', stops: ROUTES.near.stops.slice(0, 4) };
ROUTES.mission = { ...ROUTES.far, kind: 'Einsatzroute', name: 'Konvoi Nachtschicht · Plan 2', alternatives: 0, age: 'Verbindlicher Plan · Stand 21.12.' };

/** Returns a route's legs. */
const legsOf = (route) => once(`legs${route.name}${route.kind}`, () => route.stops.slice(1).map((to, i) => way(route.stops[i].o, to.o, { ship: SHIPS[route.ship], avoid: route.avoid })));
