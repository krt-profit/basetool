/** Kinds of places in the order of the filter, with their starting state. */
const KINDS = {
  landing: { one: 'Landezone', many: 'Landezonen', on: true },
  gateway: { one: 'Gateway', many: 'Gateways', on: true },
  station: { one: 'Station', many: 'Stationen', on: true },
  outpost: { one: 'Außenposten', many: 'Außenposten', on: true },
  lagrange: { one: 'Lagrange-Punkt', many: 'Lagrange-Punkte', on: true },
  asteroid: { one: 'Asteroidenbasis', many: 'Asteroidenbasen', on: false },
  installation: { one: 'Anlage', many: 'Anlagen', on: false },
  special: { one: 'Besonderer Ort', many: 'Besondere Orte', on: false },
};
const BODY_KINDS = { system: 'System', star: 'Stern', planet: 'Planet', moon: 'Mond' };
const NEVER_GROUPED = new Set(['landing', 'gateway', 'station']);

/** Tone and suggested surface type of every body. */
const PLANETS = {
  Hurston: ['#7a4a2e', 'desert'],
  Crusader: ['#c97a6a', 'gas'],
  ArcCorp: ['#b5722b', 'city'],
  microTech: ['#5a8fb8', 'ice'],
  'Pyro I': ['#b89538', 'rock'],
  Monox: ['#8a6f4a', 'desert'],
  Bloom: ['#b8503a', 'temperate'],
  'Pyro IV': ['#4a8a8a', 'rock'],
  'Pyro V': ['#8a4a8a', 'gas'],
  Terminus: ['#8a8a3a', 'ice'],
  'Nyx I': ['#5078a8', 'rock'],
};
const MOON_SURFACE = {
  Arial: 'volcanic', Aberdeen: 'desert', Magda: 'rock', Ita: 'rock', Cellin: 'volcanic', Daymar: 'desert',
  Yela: 'ice', Lyria: 'ice', Wala: 'rock', Calliope: 'ice', Clio: 'ice', Euterpe: 'ice', Ignis: 'volcanic',
  Vatra: 'rock', Adir: 'desert', Fairo: 'ice', Fuego: 'volcanic', Vuur: 'volcanic',
};
const STAR_TONE = '#f3e6c8';
const SYSTEMS = [
  { id: 'stanton', n: 'Stanton', k: 'system', at: [-0.55, -0.45] },
  { id: 'pyro', n: 'Pyro', k: 'system', at: [0.55, -0.05] },
  { id: 'nyx', n: 'Nyx', k: 'system', at: [-0.4, 0.55] },
];
const JUMPS = [['stanton', 'pyro'], ['stanton', 'nyx'], ['pyro', 'nyx']];

const objects = DATA.map((row) => ({ ...row, e: row.e || [] }));
const byId = new Map([...SYSTEMS, ...objects].map((o) => [o.id, o]));
const byName = (name) => objects.find((o) => o.n === name);

/** Applies the decided exceptions: Pyro IV counts as a moon, Wikelo's bases as stations. */
function applyDecisions() {
  const pyro4 = byName('Pyro IV');
  pyro4.k = 'moon';
  pyro4.b = byName('Pyro V').id;
  for (const o of objects) if (o.n.startsWith('Wikelo')) o.k = 'station';
}
applyDecisions();

const isBody = (o) => o.k === 'planet' || o.k === 'moon';
const isPlace = (o) => o.k in KINDS;

/** Mixes two hex colours; share is the part of the second one. */
function mix(a, b, share) {
  const part = (hex, i) => parseInt(hex.slice(1 + i * 2, 3 + i * 2), 16);
  const out = [0, 1, 2].map((i) => Math.round(part(a, i) * (1 - share) + part(b, i) * share));
  return `#${out.map((c) => c.toString(16).padStart(2, '0')).join('')}`;
}

/** Returns the tone of a body: a planet's own one, a moon's planet tone muted. */
function toneOf(o) {
  if (o.k === 'star' || o.k === 'system') return STAR_TONE;
  if (PLANETS[o.n]) return PLANETS[o.n][0];
  return mix(PLANETS[byId.get(o.b).n][0], '#5b626c', 0.5);
}

/** Returns the surface type of a body. */
function surfaceOf(o) {
  if (o.k === 'star') return 'star';
  return PLANETS[o.n] ? PLANETS[o.n][1] : MOON_SURFACE[o.n] || 'rock';
}

/** Example stock: real places, invented entries. */
const STOCK = (() => {
  const nth = (body, kind, i) => objects.filter((o) => o.b === byName(body).id && o.k === kind)[i];
  const mine = [byName('Lorville'), byName('Area18'), byName('Everus Harbor'), byName('HUR-L1 Green Glade Station'),
    byName('Grim HEX'), nth('Hurston', 'outpost', 3), nth('Hurston', 'outpost', 20), nth('Daymar', 'outpost', 5)];
  const org = [byName('Lorville'), byName('New Babbage'), byName('Port Tressler'), byName('HUR-L1 Green Glade Station'),
    byName('Checkmate'), nth('Daymar', 'outpost', 5), nth('Daymar', 'outpost', 12), nth('Hurston', 'outpost', 30)];
  return { mine: new Set(mine.map((o) => o.id)), org: new Set(org.map((o) => o.id)) };
})();

const EQUIPMENT = {
  Refinery: 'Raffinerie', Clinic: 'Klinik', Hospital: 'Krankenhaus',
  'Commodity Trading - Freight Elevator': 'Frachtaufzug', 'Commodity Trading - Loading Dock': 'Ladedock', Garage: 'Garage',
};

const state = {
  variant: 'A', at: 'stanton', selected: null, cursor: null, kinds: {}, equipment: new Set(), mine: false, org: false,
  onlyStock: false, stars: true, sign: 'crate', exponent: 0.6, query: '', panel: 'peek', filterOpen: false,
  layout: '2', switches: 'menu', routeTone: 'blue', badge: 'chip', recede: 'half', layersOpen: false, listOpen: false,
  ware: null, source: null, tab: 'info', bodyInfo: false, shop: null, itemQuery: '', shown: 60, terminal: 0,
  route: null, showRoute: true, flight: null, reader: false, routeState: null, measure: null, avoid: false, calcFailed: false,
  load: {}, notice: null, limited: false, wareFailed: false, scenario: '', flash: false, page: null, bump: 0,
};

const kindOn = (k) => state.kinds[k] ?? KINDS[k].on;
const hasStock = (o) => (state.mine && STOCK.mine.has(o.id)) || (state.org && STOCK.org.has(o.id));

/** Tells whether the filters other than the kind let a place through. */
function matches(o) {
  for (const e of state.equipment) if (!o.e.includes(e)) return false;
  if (state.ware && !offer(o, state.ware)) return false;
  if (state.source && !stockAt(o).some((x) => x.id === state.source)) return false;
  return !(state.onlyStock && (state.mine || state.org) && !hasStock(o));
}

/** Tells whether a place is drawn; gateways and the chosen object always are. */
function shown(o) {
  if (!isPlace(o) || o.k === 'gateway' || o.id === state.selected || keepSet.has(o.id)) return true;
  if (state.load[o.s]) return false;
  const startingException = !(o.k in state.kinds) && (STOCK.mine.has(o.id) || STOCK.org.has(o.id));
  return (kindOn(o.k) || startingException) && matches(o);
}

const filterCount = () => state.equipment.size + Object.keys(state.kinds).filter((k) => state.kinds[k] !== KINDS[k].on).length + (state.onlyStock ? 1 : 0) + (state.ware ? 1 : 0) + (state.source ? 1 : 0);
/** Tells whether a filter other than the kinds is set. */
const filtering = () => state.equipment.size > 0 || !!state.ware || !!state.source || (state.onlyStock && (state.mine || state.org));

/** Returns the level name of a focus id: overview, system, planet or moon. */
function levelOf(id) {
  if (!id) return 'overview';
  const o = byId.get(id);
  return o.k;
}

/** Returns the objects a level holds, its own body or star first. */
function membersOf(id) {
  const level = levelOf(id);
  if (level === 'overview') return SYSTEMS;
  if (level === 'system') return objects.filter((o) => o.s === id && !o.b && shown(o));
  const focus = byId.get(id);
  return [focus, ...objects.filter((o) => o.b === id && shown(o))];
}

/** Counts the matching places on a body or in a system, those of its moons included. */
function placesUnder(o) {
  if (o.k === 'system') return objects.filter((x) => x.s === o.id && isPlace(x) && shown(x) && matches(x));
  const own = objects.filter((x) => x.b === o.id);
  return own.flatMap((x) => (isBody(x) ? placesUnder(x) : isPlace(x) && shown(x) ? [x] : []));
}

/** Returns the level one step up, or null for the overview. */
function parentOf(id) {
  if (!id || levelOf(id) === 'system') return null;
  const o = byId.get(id);
  return o.b || o.s;
}

/** Returns the level that shows an object. */
function homeOf(o) {
  if (o.k === 'system' || isBody(o)) return o.id;
  return o.b || o.s;
}

const vec = (o, origin) => o.p.map((c, i) => c - origin.p[i]);
const len = (v) => Math.hypot(...v);

/**
 * Lays a level out in unit space: the level's own body in the middle, everything else within radius 1.
 * Directions are true, distances follow (d / dmax) ^ exponent.
 */
function layoutLevel(id) {
  const level = levelOf(id);
  const members = membersOf(id);
  if (level === 'system') {
    const dmax = Math.max(...objects.filter((o) => o.s === id && !o.b).map((o) => len(o.p)));
    return members.map((o) => {
      const d = len(o.p);
      const scale = d ? (d / dmax) ** state.exponent / d : 0;
      return { o, u: o.p.map((c) => c * scale), R: 0 };
    });
  }
  const focus = byId.get(id);
  const all = objects.filter((o) => o.b === id);
  const R = level === 'moon' ? 0.72 : all.some(isBody) ? 0.36 : 0.62;
  const dmax = Math.max(focus.r * 1.5, ...all.filter((o) => !o.g).map((o) => len(vec(o, focus))));
  return members.map((o) => {
    if (o === focus) return { o, u: [0, 0, 0], R };
    const v = vec(o, focus);
    const d = len(v);
    const radius = o.g ? R : R * 1.14 + (1 - R * 1.14) * ((d - focus.r) / (dmax - focus.r)) ** state.exponent;
    return { o, u: v.map((c) => (c / d) * radius), R: 0, surface: !!o.g };
  });
}

const fold = (s) => s.toLowerCase().replace(/ß/g, 'ss').normalize('NFD').replace(/[\u0300-\u036f]/g, '');

/** Searches names in all systems; hits on the current level come first. */
function searchHits(query) {
  const q = fold(query);
  const here = new Set(membersOf(state.at).map((o) => o.id));
  return [...SYSTEMS, ...objects].filter((o) => fold(o.n).includes(q) && (!isPlace(o) || matches(o)))
    .sort((a, b) => here.has(b.id) - here.has(a.id) || a.n.localeCompare(b.n, 'de')).slice(0, 60);
}
