/** Ships of the prototype: member data around the two real slot trees. */
const SHIP = {
  titan: { key: 'titan', name: 'Nachtfalke', type: 'Aegis Avenger Titan', unit: 'ALP', loc: 'Area18', fitted: true, ins: 'LTI', scm: 225, nav: 1115 },
  polaris: { key: 'polaris', name: 'Schwerer Kreuzer', type: 'RSI Polaris', unit: 'ALP', loc: 'Levski', fitted: false, ins: '120', scm: 115, nav: 900 },
};

/** The word of a slot per port type. */
const TYPE_WORD = { WeaponGun: 'Waffe', Turret: 'Waffenplatz', TurretBase: 'Turm', MissileLauncher: 'Raketenhalter', BombLauncher: 'Bombenschacht', Missile: 'Rakete', Bomb: 'Bombe', Shield: 'Schildgenerator', Cooler: 'Kühler', PowerPlant: 'Kraftwerk', Radar: 'Radar', QuantumDrive: 'Quantumantrieb', JumpDrive: 'Sprungmodul', LifeSupportGenerator: 'Lebenserhaltung', TractorBeam: 'Traktorstrahl', Module: 'Modul' };

/** Position words read from a port name. */
const POSITION = { nose: 'Bug', wing: 'Flügel', left: 'links', right: 'rechts', top: 'oben', bottom: 'unten', upper: 'oben', lower: 'unten', front: 'vorn', rear: 'hinten', side: 'Seite' };

/** Categories in the order of the editor. */
const CATS = [['weapons', 'Waffen'], ['missiles', 'Raketen & Torpedos'], ['defence', 'Verteidigung'], ['energy', 'Energie & Kühlung'], ['drive', 'Antrieb'], ['systems', 'Systeme']];
const CAT_OF = { WeaponGun: 'weapons', Turret: 'weapons', TurretBase: 'weapons', TractorBeam: 'weapons', MissileLauncher: 'missiles', BombLauncher: 'missiles', Shield: 'defence', Cooler: 'energy', PowerPlant: 'energy', QuantumDrive: 'drive', JumpDrive: 'drive' };

/** Acquisition values with their labels. */
const ACQ = [['unknown', 'Unbekannt'], ['purchased', 'Gekauft'], ['crafted', 'Hergestellt'], ['pledge', 'Gepledged'], ['looted', 'Erbeutet']];

/**
 * Returns the index of a part by name.
 * @param {string} name
 * @param {number} [size]
 * @returns {number}
 */
function partId(name, size) {
  return CAT.items.findIndex((i) => i.n === name && (size === undefined || i.s === size));
}

/** Loadouts per ship, as stored on the server. */
const STORE = {
  titan: [
    { id: 't1', name: 'Bounty Hunting', active: true, share: null, link: 'https://www.erkul.games/s/Xk29fQ', build: '4.10.201.48085', paint: 'Avenger IceBreak Livery', assign: {},
      entries: {
        'hardpoint_shield_generator_left': { item: 'FR-66:1', acq: 'crafted', q: [500, 830, 910] },
        'hardpoint_shield_generator_right': { item: 'FR-66:1', acq: 'purchased', q: [] },
        'hardpoint_weapon_gun_class1_left_wing/hardpoint_class_2': { item: 'CF-337 Panther Repeater:3', acq: 'crafted', q: [500, 740, 680] },
        'hardpoint_weapon_gun_class1_right_wing/hardpoint_class_2': { item: 'CF-337 Panther Repeater:3', acq: 'looted', q: [] },
        'hardpoint_weapon_missilerack_right_wing/missile_02_attach': { item: null, acq: 'unknown', q: [] },
      },
      notes: { 'hardpoint_shield_generator_left': 'Aus dem Auftrag vom Wochenende, zweites Exemplar liegt in Area18.' } },
    { id: 't2', name: 'Frachtläufe', active: false, share: 'K7M2QX9T4D', link: '', build: '4.10.201.48085', paint: null, assign: {}, entries: { 'hardpoint_quantum_drive': { item: 'Atlas:1', acq: 'purchased', q: [] } }, notes: {} },
  ],
  polaris: [
    { id: 'p1', name: 'Flottendienst', active: true, share: null, link: '', build: '4.10.201.48085', paint: null, assign: {}, entries: { 'hardpoint_turret_top_left/hardpoint_weapon_left_upper/hardpoint_class_2': { item: 'CF-447 Rhino Repeater:4', acq: 'purchased', q: [] } }, notes: {} },
  ],
};

for (const list of Object.values(STORE)) {
  for (const lo of list) {
    for (const [path, e] of Object.entries(lo.entries)) {
      if (e.item === null) continue;
      const [n, s] = e.item.split(':');
      const id = partId(n, Number(s));
      if (id < 0) { console.warn('unknown part', e.item); delete lo.entries[path]; } else e.item = id;
    }
  }
}

/** The read-only stand-in of the factory state. */
const DEFAULT = { id: 'default', name: 'Standard-Loadout', active: false, share: null, link: '', build: CAT.build.version, paint: null, assign: {}, entries: {}, notes: {} };

/**
 * Returns the German name of a slot from its type and the position words of its port name.
 * @param {any} port
 * @param {boolean} nested
 * @returns {string}
 */
function slotName(port, nested) {
  const raw = port.p.toLowerCase();
  if (port.t === 'Missile' || port.t === 'Bomb') return `${port.s >= 9 ? 'Torpedo' : TYPE_WORD[port.t]} ${Number((raw.match(/\d+/) || ['1'])[0])}`;
  if (raw.includes('pdc')) return `Nahverteidigung (PDC) ${raw.includes('top') ? 'oben' : 'unten'} ${Number((raw.match(/\d+/) || ['1'])[0])}`;
  if (raw.startsWith('hardpoint_class')) return 'Waffe';
  let word = TYPE_WORD[port.t] || port.t;
  if (raw.includes('torpedo')) word = 'Torpedoschacht';
  if (port.t === 'Turret' && !nested && raw.includes('turret')) word = 'Turm (ferngesteuert)';
  const words = raw.replace(/class\d+/g, '').split('_').filter((w) => POSITION[w]).map((w) => POSITION[w]);
  const where = [...words.filter((w) => /^[A-ZÄÖÜ]/.test(w)), ...words.filter((w) => !/^[A-ZÄÖÜ]/.test(w))].join(' ');
  return where ? `${word} ${where}` : word;
}

/**
 * Resolves a loadout from the top down: every slot with the part that counts there.
 * @param {string} shipKey
 * @param {any} lo
 * @returns {{roots: any[], byPath: Map<string, any>}}
 */
function resolve(shipKey, lo) {
  const byPath = new Map();
  /** @param {any} port @param {string} path @param {any} parent */
  const build = (port, path, parent) => {
    const std = port.i === undefined ? null : port.i;
    const entry = lo.entries[path];
    const item = entry && !entry.stale ? entry.item : std;
    const node = { path, port, parent, std, entry, item, name: slotName(port, Boolean(parent)), editable: Boolean(port.e), source: entry ? (entry.stale ? 'stale' : 'entry') : 'default', kids: [] };
    byPath.set(path, node);
    const ports = item === null ? [] : item === port.i ? port.c || [] : CAT.items[item].c2 || [];
    node.kids = ports.map((c) => build(c, `${path}/${c.p.toLowerCase()}`, node));
    return node;
  };
  const roots = CAT.ships[shipKey].ports.filter((p) => p.t !== 'Paints').map((p) => build(p, p.p.toLowerCase(), null));
  return { roots, byPath };
}

/**
 * Tells whether a slot or one below it can be set.
 * @param {any} node
 * @returns {boolean}
 */
function hasEditable(node) {
  return node.editable || node.kids.some(hasEditable);
}

/**
 * Judges a part against a slot.
 * @param {any} port
 * @param {number} item
 * @returns {'fits'|'unverified'|'no'}
 */
function fit(port, item) {
  if (item === port.i) return 'fits';
  const hit = CAT.fits[port.k].find((f) => f[0] === item);
  return !hit ? 'no' : hit[1] ? 'unverified' : 'fits';
}

/**
 * Returns the factor or summand one recipe effect gives at a quality.
 * @param {any[]} effect
 * @param {number} quality
 * @returns {number}
 */
function effectAt(effect, quality) {
  const range = effect[2].find((r) => quality >= r[0] && quality <= r[1]) || effect[2][effect[2].length - 1];
  const [q0, q1, a0, a1] = range;
  return q1 === q0 ? a1 : a0 + ((a1 - a0) * (quality - q0)) / (q1 - q0);
}

const QUALITY_KEY = { GPP_Weapon_Damage: 'damage', GPP_Shield_MaxHealth: 'shield', GPP_ItemResource_PowerGeneration: 'genPower_seg', GPP_ItemResource_CoolantGeneration: 'genCoolant_std', GPP_Quantum_Speed: 'qspeed' };

/**
 * Returns the values of a part, with crafting quality applied.
 * @param {number} item
 * @param {number[]|null} q qualities per recipe position, null for a part that is not crafted
 * @returns {Record<string, any>}
 */
function partValues(item, q) {
  const it = CAT.items[item];
  const v = { ...it.v };
  if (!q || !it.r) return v;
  it.r.forEach((slot, i) => {
    for (const e of slot.e) {
      const key = QUALITY_KEY[e[0]];
      const x = effectAt(e, q[i] ?? 500);
      if (key === 'damage') for (const k of ['alpha', 'dps']) { if (v[k]) v[k] = Object.fromEntries(Object.entries(v[k]).map(([t, d]) => [t, d * x])); }
      else if (key && v[key] !== undefined) v[key] = e[1] === 'additive' ? v[key] + x : v[key] * x;
    }
  });
  return v;
}

/**
 * Sums damage types.
 * @param {Record<string, number>|undefined} d
 * @returns {number}
 */
function total(d) {
  return d ? Object.values(d).reduce((a, b) => a + b, 0) : 0;
}

/**
 * Tells whether a slot is a top mount: the topmost slot that holds a weapon or a weapon mount.
 * @param {any} node
 * @returns {boolean}
 */
function isTopMount(node) {
  return !node.parent && ['WeaponGun', 'Turret', 'TurretBase'].includes(node.port.t) && hasGun(node);
}

/** @param {any} node @returns {boolean} */
function hasGun(node) {
  return node.port.t === 'WeaponGun' || (node.item !== null && CAT.items[node.item].t === 'WeaponGun') || node.kids.some(hasGun);
}

/** @param {any} node @returns {boolean} */
function isPdc(node) {
  return node.path.includes('pdc');
}

/**
 * Returns the preset weapon group of a top mount.
 * @param {string} shipKey
 * @param {any} node
 * @returns {'pilot'|'own'}
 */
function presetGroup(shipKey, node) {
  if (isPdc(node)) return 'own';
  if (CAT.ships[shipKey].crew === 1) return 'pilot';
  const holdsMounts = node.kids.some((k) => k.port.t === 'Turret');
  return node.port.t === 'TurretBase' || holdsMounts ? 'own' : 'pilot';
}

/**
 * Computes the ship values of a loadout.
 * @param {string} shipKey
 * @param {any} lo
 * @param {{assign?: Record<string, string>, noQuality?: boolean}} [o]
 * @returns {any}
 */
function calculate(shipKey, lo, o = {}) {
  const { roots } = resolve(shipKey, lo);
  const assign = o.assign || lo.assign;
  const out = { groups: new Map(), alpha: 0, dps: 0, types: {}, missiles: 0, missileDmg: 0, shield: 0, shields: 0, genPower: 0, usePowerSeg: 0, usePowerStd: 0, genCoolant: 0, qspeed: null, spool: null, cooldown: null, stale: [], missing: [], crafted: false };
  /** @param {any} n @param {string} group */
  const visit = (n, group) => {
    if (n.source === 'stale') out.stale.push(n);
    if (n.item !== null) {
      const q = !o.noQuality && n.source === 'entry' && n.entry.acq === 'crafted' ? n.entry.q : null;
      const v = partValues(n.item, q);
      const it = CAT.items[n.item];
      if (q && it.r?.length) out.crafted = true;
      if (it.t === 'WeaponGun') {
        const g = out.groups.get(group) || { alpha: 0, dps: 0, guns: 0 };
        g.guns += 1;
        if (v.alpha) {
          g.alpha += total(v.alpha); g.dps += total(v.dps); out.alpha += total(v.alpha); out.dps += total(v.dps);
          for (const [t, d] of Object.entries(v.dps)) out.types[t] = (out.types[t] || 0) + d;
        } else out.missing.push(n);
        out.groups.set(group, g);
      }
      if (it.t === 'Missile' || it.t === 'Bomb') { out.missiles += 1; out.missileDmg += v.mdmg || 0; }
      if (v.shield) { out.shield += v.shield; out.shields += 1; }
      out.genPower += v.genPower_seg || 0; out.usePowerSeg += v.usePower_seg || 0; out.usePowerStd += v.usePower_std || 0; out.genCoolant += v.genCoolant_std || 0;
      if (v.qspeed) { out.qspeed = v.qspeed; out.spool = v.spool; out.cooldown = v.cooldown; }
    }
    n.kids.forEach((k) => visit(k, group));
  };
  for (const r of roots) visit(r, isTopMount(r) ? ((isPdc(r) ? 'own' : assign[r.path] || presetGroup(shipKey, r)) === 'pilot' ? 'pilot' : r.path) : 'pilot');
  return out;
}

/**
 * Puts a part into a slot: parts below it move along where the new part has a slot of that name
 * they fit, and every other slot below stays empty.
 * @param {string} shipKey
 * @param {any} lo
 * @param {string} path
 * @param {number|null} item
 * @returns {{kept: number, dropped: number}}
 */
function putPart(shipKey, lo, path, item) {
  const node = resolve(shipKey, lo).byPath.get(path);
  const before = [];
  /** @param {any} n @param {string} rel */
  const collect = (n, rel) => n.kids.forEach((k) => { const r = `${rel}/${k.port.p.toLowerCase()}`; before.push({ rel: r, item: k.item, entry: k.entry }); collect(k, r); });
  collect(node, '');
  for (const p of Object.keys(lo.entries)) if (p.startsWith(`${path}/`)) delete lo.entries[p];
  if (item === node.std && !node.entry) delete lo.entries[path];
  else lo.entries[path] = { item, acq: 'unknown', q: [] };
  let kept = 0; let dropped = 0;
  for (const b of before) {
    if (b.item === null) continue;
    const target = resolve(shipKey, lo).byPath.get(path + b.rel);
    if (target && fit(target.port, b.item) !== 'no') {
      kept += 1;
      if (target.item !== b.item) lo.entries[path + b.rel] = b.entry && !b.entry.stale ? b.entry : { item: b.item, acq: 'unknown', q: [] };
      else if (b.entry) lo.entries[path + b.rel] = b.entry;
    } else dropped += 1;
  }
  return { kept, dropped };
}

/**
 * Returns the entries and notes whose slot the resolved loadout does not have.
 * @param {string} shipKey
 * @param {any} lo
 * @returns {{entries: string[], notes: string[]}}
 */
function orphans(shipKey, lo) {
  const { byPath } = resolve(shipKey, lo);
  return { entries: Object.keys(lo.entries).filter((p) => !byPath.has(p)), notes: Object.keys(lo.notes).filter((p) => !byPath.has(p)) };
}
