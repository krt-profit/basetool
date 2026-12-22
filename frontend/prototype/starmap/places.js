/* PROTOTYPE. Invented trade, shop and stock data on the real places; the amenities are the archive's. */

const rnd = (o, salt) => hash3(seedOf(o.id) % 1e6, salt, o.n.length, 31);
const nf = (n, digits = 0) => n.toLocaleString('de-DE', { minimumFractionDigits: digits, maximumFractionDigits: digits });

/** Storage places and stops the map cannot draw. All names are invented. */
const EXTRA = [
  { id: 'x-hidden', n: 'HDMS-Lathan', s: 'stanton', k: 'outpost', b: byName('Hurston').id, mark: 'von der Administration ausgeblendet' },
  { id: 'x-nopos', n: 'Frachthof Teasa', s: 'stanton', k: 'station', mark: 'Position unbekannt' },
  { id: 'x-gone', n: 'Altes Orbitallager', s: 'stanton', k: 'station', mark: 'nicht mehr im Spiel', gone: true },
  { id: 'x-ref', n: 'Versteck Kaltwasser', s: 'stanton', k: 'outpost', mark: 'nur als Lagerangabe bekannt', ref: true },
  { id: 'x-orbit', n: 'Ruhepunkt Bloom', s: 'pyro', k: 'outpost', b: byName('Bloom').id, orbit: byName('Bloom').id, mark: 'genaue Position unbekannt' },
].map((o) => ({ ...o, e: [] }));
for (const o of EXTRA) byId.set(o.id, o);
STOCK.mine.add('x-hidden').add('x-gone').add('x-ref');
STOCK.org.add('x-nopos').add('x-hidden');

const AMENITIES = {
  Refinery: 'Raffinerie', Clinic: 'Klinik', Hospital: 'Krankenhaus', Docking: 'Andocken', 'Food Court': 'Verpflegung',
  'Commodity Trading - Freight Elevator': 'Frachtaufzug', 'Commodity Trading - Loading Dock': 'Ladedock',
  'Vehicle Services': 'Tanken und Reparatur', Garage: 'Garage', 'Rent Vehicles': 'Schiffsverleih', 'Buy Vehicles': 'Schiffskauf',
  'Buy and Rent Vehicles': 'Schiffskauf und -verleih', 'Buy Armor': 'Rüstungen', 'Buy Clothing': 'Kleidung',
  'Buy Ship Items and Weapons': 'Schiffsteile und -waffen', 'Buy Weapons': 'Handwaffen',
  'Hangar L': 'Hangar L', 'Hangar XL': 'Hangar XL', 'Landing Pad S': 'Landefeld S', 'Landing Pad M': 'Landefeld M',
  'Landing Pad L': 'Landefeld L', 'Landing Pad XL': 'Landefeld XL',
};
Object.assign(EQUIPMENT, { 'Vehicle Services': 'Tanken und Reparatur' });

const OWNERS = { Hurston: 'Hurston Dynamics', Crusader: 'Crusader Industries', ArcCorp: 'ArcCorp', microTech: 'microTech' };

/** Returns the planet a map object belongs to, or null. */
function planetOf(o) {
  let x = o;
  while (x && x.k !== 'planet') x = x.b ? byId.get(x.b) : null;
  return x;
}

const linked = (o) => !o.gone && !o.ref && (NEVER_GROUPED.has(o.k) || o.e.length > 4) && !(o.n.startsWith('QV') || o.n.includes('Gundo'));

/** Returns the facts of a place's head. */
function facts(o) {
  if (o.gone || o.ref) return { chips: [], line: '' };
  const owner = o.s === 'stanton' ? OWNERS[planetOf(o)?.n] || 'UEE' : o.s === 'nyx' ? "People's Alliance" : 'Ohne Gerichtsbarkeit';
  const chips = [];
  if (linked(o)) chips.push(o.s === 'pyro' ? ['Keine Waffenruhe', 'warning'] : ['Waffenruhe', 'success']);
  if (o.s === 'stanton' && linked(o)) chips.push(['Überwacht', 'info']);
  if (o.s === 'pyro') chips.push(['Gefahr 4 von 5', 'danger']);
  return { chips, line: o.s === 'pyro' ? `Fraktion: ${rnd(o, 1) > 0.5 ? 'Rough & Ready' : 'Citizens for Prosperity'} · ${owner}` : `Fraktion: ${owner} · Recht: ${owner}` };
}

const WARES = [
  ['Agricium', 2700], ['Agricultural Supplies', 120], ['Aluminium', 290], ['Astatine', 870], ['Beryl', 2480], ['Chlorine', 170],
  ['Copper', 360], ['Corundum', 310], ['Diamond', 730], ['Distilled Spirits', 540], ['Fluorine', 290], ['Gold', 6400],
  ['Hephaestanite', 1480], ['Hydrogen', 110], ['Iodine', 420], ['Iron', 390], ['Laranite', 2900], ['Medical Supplies', 1860],
  ['Processed Food', 150], ['Quantanium', 21400], ['Quartz', 350], ['Scrap', 170], ['Stims', 370], ['Taranite', 3300],
  ['Titanium', 440], ['Tungsten', 610], ['Waste', 10],
];
const cache = new Map();
const once = (key, make) => { if (!cache.has(key)) cache.set(key, make()); return cache.get(key); };

const fresh = (days) => (days === null ? 'none' : days <= 2 ? 'fresh' : days <= 7 ? 'stale' : 'expired');
const ago = (days) => (days === null ? 'unbekannt' : days < 1 ? 'vor 5 Std.' : days < 2 ? 'gestern' : `vor ${Math.floor(days)} Tagen`);

/** Returns the commodity terminals of a place with their rows. */
function terminals(o) {
  return once(`t${o.id}`, () => {
    if (!linked(o)) return [];
    const crowded = o.k === 'landing';
    const names = crowded ? [`${o.n} – Zentrales Handelsbüro`, `${o.n} – Frachtdeck`] : [`${shortName(o.n)} – Handelsterminal`];
    return names.map((n, t) => ({
      n,
      modes: crowded && t === 0 ? 'Frachtaufzug, manuell' : 'Ladedock, automatisch',
      box: crowded ? 32 : 16,
      rows: WARES.map(([w, base], i) => ({ w, i, base })).filter(({ i }) => rnd(o, 100 + i + t * 40) < (crowded ? 0.85 : 0.5)).map(({ w, i, base }) => {
        const age = rnd(o, 200 + i + t * 40);
        const days = age > 0.97 ? null : age > 0.9 ? 9 + age * 20 : age * 7.5;
        const buy = rnd(o, 300 + i) > 0.55;
        return {
          w, days, buy: buy ? Math.round(base * (0.88 + 0.08 * rnd(o, 400 + i))) : null,
          sell: buy && rnd(o, 500 + i) > 0.2 ? null : Math.round(base * (0.98 + 0.14 * rnd(o, 600 + i))),
          scu: Math.round(20 + 900 * rnd(o, 700 + i)),
        };
      }),
    }));
  });
}

const SHOP_KINDS = [['Buy Armor', 'Rüstungen', 'Rüstkammer'], ['Buy Clothing', 'Kleidung', 'Ausstatter'], ['Buy Weapons', 'Handwaffen', 'Waffenladen'],
  ['Buy Ship Items and Weapons', 'Schiffsteile', 'Werfthandel'], ['Food Court', 'Verpflegung', 'Kantine'], ['Rent Vehicles', 'Verleih', 'Schiffsverleih'], ['Buy Vehicles', 'Schiffe', 'Schiffshändler']];

/** Returns the shops of a place; dealers carry a name only. */
function shops(o) {
  return once(`s${o.id}`, () => {
    const out = SHOP_KINDS.filter(([e]) => o.e.includes(e)).map(([e, kind, n], i) => ({
      id: `${o.id}-${i}`, n: `${n} ${shortName(o.n)}`, kind, count: /Vehicles/.test(e) ? null : Math.round(20 + 220 * rnd(o, 900 + i)),
    }));
    if (o.n === 'Lorville') Object.assign(out[0], { n: 'Tammany and Sons', kind: 'Gemischtwaren', count: 988 });
    return out;
  });
}

const PARTS = [['Morozov', 'ORC', 'Citadel', 'Pembroke', 'Novikov', 'Inquisitor', 'Artimex', 'TrueDef', 'Macflex', 'Overlord'],
  ['Helm', 'Torso', 'Arme', 'Beine', 'Rucksack', 'Unteranzug', 'Handschuhe', 'Magazin', 'Visier', 'Gurt'],
  ['Schwarz', 'Rot', 'Sandgrau', 'Tarn', 'Nachtblau', 'Weiß', 'Oliv', 'Kupfer', 'Stahl', 'Gelb']];

/** Returns every item of a shop. */
function items(shop) {
  return once(`i${shop.id}`, () => Array.from({ length: shop.count }, (_, i) => {
    const r = (salt) => hash3(i, salt, shop.count, 5);
    const days = i % 41 === 7 ? null : r(2) * 60;
    return { n: `${PARTS[0][Math.floor(i / 100) % 10]} ${PARTS[1][Math.floor(i / 10) % 10]} ${PARTS[2][i % 10]}`, days, price: days === null ? null : Math.round(80 + 9000 * r(1)) };
  }).sort((a, b) => (a.price === null) - (b.price === null) || a.n.localeCompare(b.n, 'de')));
}

/** Returns what lies at a place, per source; Lorville carries every section. */
function stockAt(o) {
  return once(`b${o.id}`, () => {
    const all = o.n === 'Lorville';
    const out = [];
    const add = (block, id, title, link, rows) => out.push({ block, id, title, link, rows });
    const ware = (i) => WARES[Math.floor(rnd(o, 40 + i) * WARES.length)][0];
    if (STOCK.mine.has(o.id)) {
      add('mine', 'my', 'Mein Lager', 'Mein Lager', [['Gold', '100 SCU'], [ware(1), '32 SCU'], ...(all ? [['Quantanium', '18 SCU'], ['Laranite', '64 SCU'], ['MedPen', '12 Stück'], ['Titanium', '210 SCU'], ['Agricium', '8 SCU']] : [])]);
      if (all || rnd(o, 5) > 0.6) add('mine', 'inv', 'Inventar', 'Inventar', [['Pembroke Torso', '1 Stück'], ['Multi-Tool', '3 Stück']]);
      if (all || rnd(o, 6) > 0.5) add('mine', 'ships', 'Meine Schiffe', 'Hangar', [['„Nachtfalke“', 'Cutlass Black'], ['Prospector', 'MISC Prospector']]);
      if (all) add('mine', 'ref', 'Meine Raffinerieaufträge', 'Raffinerie', [['Quantanium, Beryl', 'läuft · noch 3 Std. 12 Min.'], ['Laranite', 'abholbereit']]);
    }
    if (STOCK.org.has(o.id)) {
      add('org', 'unit', 'Einheitslager', 'Einheitslager', [['Gold', '150 SCU', STOCK.mine.has(o.id) ? 'davon 100 von dir' : null], [ware(2), '96 SCU'], ...(all ? [['Titanium', '480 SCU', 'davon 210 von dir'], ['Medical Supplies', '40 SCU'], ['Corundum', '33 SCU']] : [])]);
      if (all) add('org', 'unitref', 'Raffinerieaufträge der Einheit', 'Raffinerie', [['Quantanium, Beryl', 'läuft · noch 3 Std. 12 Min.', 'von dir'], ['Agricium', 'offen'], ['Taranite', 'läuft · noch 41 Min.']]);
    }
    return out;
  });
}

const SOURCES = { my: 'Mein Lager', inv: 'Inventar', ships: 'Meine Schiffe', ref: 'Meine Raffinerieaufträge', unit: 'Einheitslager', unitref: 'Raffinerieaufträge der Einheit' };
/** Counts entries once, although an own shared one stands in both blocks. */
const stockCount = (o) => stockAt(o).reduce((t, sec) => t + sec.rows.filter((r) => !(sec.block === 'org' && r[2] === 'von dir')).length, 0);

/** Returns the best row of a place for the ware filter, or null. */
function offer(o, ware) {
  if (!ware) return null;
  const rows = terminals(o).flatMap((t) => t.rows).filter((r) => r.w === ware.w && r[ware.mode] !== null);
  const usable = (r) => (fresh(r.days) === 'fresh' || fresh(r.days) === 'stale' ? 0 : r.days === null ? 2 : 1);
  return rows.sort((a, b) => usable(a) - usable(b) || (ware.mode === 'sell' ? b.sell - a.sell : a.buy - b.buy))[0] || null;
}
const offerRank = (o) => { const r = offer(o, state.ware); return [r.days === null ? 2 : fresh(r.days) === 'expired' ? 1 : 0, state.ware.mode === 'sell' ? -r.sell : r.buy]; };
