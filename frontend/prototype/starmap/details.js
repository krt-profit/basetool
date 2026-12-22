/* PROTOTYPE. The view beside the map: a place, a celestial body, a route or a measurement. */

const chip = (text, tone) => h('span', { class: `chip ${tone ? `chip--${tone}` : ''}` }, text);
const plain = (label, onclick, extra = {}) => h('button', { type: 'button', class: 'btn btn-ghost btn-sm', onclick, ...extra }, label);
const link = (label, onclick) => h('button', { type: 'button', class: 'sm-link', onclick }, label);
const pathName = (o) => { const out = []; for (let x = o.b ? byId.get(o.b) : byId.get(o.s); x; x = x.k === 'system' ? null : x.b ? byId.get(x.b) : byId.get(x.s)) out.unshift(x.n); return out.join(' › '); };
const set = (more) => { Object.assign(state, more); renderBars(); redraw(); };
const price = (n) => (n === null ? '–' : nf(n));
const ageMark = (days) => { const f = fresh(days); return h('span', { class: `sm-age sm-age--${f}` }, f === 'expired' ? `${ago(days)} · abgelaufen` : ago(days)); };

/** The way into measuring from a place; on a phone it is a symbol beside the close button. */
function measureHere(o, more = {}) {
  return h('button', { type: 'button', class: 'btn btn-ghost btn-sm sm-measurehere', 'aria-label': `Von ${o.n} messen`, title: 'Von hier messen', onclick: () => startMeasure(o), ...more }, own('ruler'), h('span', {}, 'Von hier messen'));
}

/** The head every view shares: title, one line, facts and actions. */
function headOf(symbolOf, title, line, { chips = [], sub = null, actions = [], close }) {
  return h('header', { class: 'sm-dh' },
    h('div', { class: 'sm-dh__top' }, symbolOf, h('div', { class: 'sm-dh__name' }, h('h2', {}, title), h('p', {}, line)), close ? button('Schließen', 'close', close) : null),
    chips.length ? h('div', { class: 'sm-dh__chips' }, chips.map(([t, tone]) => chip(t, tone))) : null,
    sub ? h('p', { class: 'sm-dh__sub' }, sub) : null,
    actions.length ? h('div', { class: 'sm-dh__actions' }, actions) : null);
}

function overviewTab(o) {
  const own = o.e.map((e) => [AMENITIES[e] || e, 'Quelle: Spieldaten']);
  if (linked(o) && !o.e.includes('Clinic') && !o.e.includes('Hospital') && rnd(o, 77) > 0.7) own.push(['Klinik', 'Quelle: UEX']);
  const yields = o.e.includes('Refinery') ? [['Quantanium', '+4 %', '+3 %', '+2 %'], ['Laranite', '-2 %', '0 %', '+1 %'], ['Beryl', '+7 %', '+5 %', '+5 %']] : [];
  return [
    linked(o) ? null : h('p', { class: 'sm-note' }, 'Keine Handelsdaten verknüpft.'),
    own.length ? h('section', {}, h('h3', {}, 'Ausstattung'), h('ul', { class: 'sm-equip' }, own.map(([t, from]) => h('li', { title: from }, t, from.includes('UEX') ? h('small', {}, ' UEX') : null)))) : null,
    yields.length ? h('section', {}, h('h3', {}, 'Raffinerie-Ausbeute'), h('table', { class: 'data-table data-table--compact sm-table' },
      h('thead', {}, h('tr', {}, ['Material', 'Jetzt', '7 Tage', '30 Tage'].map((t, i) => h('th', { class: i ? 'num' : '' }, t)))),
      h('tbody', {}, yields.map((r) => h('tr', {}, r.map((t, i) => h('td', { class: i ? 'num' : '' }, t))))))) : null,
    h('section', {}, h('h3', {}, 'Beschreibung'), h('p', {}, own.length ? 'Beispieltext. Hier steht die Beschreibung des Ortes aus den Spieldaten, in der Sprache der Oberfläche.' : 'Das Spiel beschreibt diesen Ort nicht.')),
  ];
}

function tradeTab(o) {
  const list = terminals(o);
  const t = list[Math.min(state.terminal, list.length - 1)];
  const rows = [...t.rows].sort((a, b) => a.w.localeCompare(b.w));
  return [
    list.length > 1 ? h('div', { class: 'krt-segmented krt-segmented--block sm-terms', role: 'group', 'aria-label': 'Terminal' }, list.map((x, i) => h('button', { type: 'button', class: 'krt-segmented__item', 'aria-pressed': String(x === t), onclick: () => set({ terminal: i }) }, x.n.split(' – ')[1]))) : h('h3', {}, t.n),
    h('p', { class: 'sm-dim' }, `${t.modes} · bis ${t.box}-SCU-Kisten`),
    o.s === 'pyro' ? h('p', { class: 'sm-warnline' }, icon('warning'), 'Als gestört gemeldet, vor 2 Tagen', plain('Melden', () => {})) : null,
    h('table', { class: 'data-table data-table--compact sm-table' },
      h('thead', {}, h('tr', {}, h('th', {}, 'Ware'), h('th', { class: 'num' }, 'Kauf'), h('th', { class: 'num' }, 'Verkauf'), h('th', { class: 'num' }, 'SCU'))),
      h('tbody', {}, rows.map((r) => {
        const bumped = state.bump && r.i !== undefined && r.i % 5 === state.bump % 5;
        return h('tr', { class: `${fresh(r.days) === 'expired' ? 'is-expired' : ''} ${bumped ? 'is-bumped' : ''}` }, h('td', {}, link(r.w, () => toast(`Öffnet die Materialseite „${r.w}“.`)), h('br'), ageMark(bumped ? 0 : r.days)),
          h('td', { class: 'num' }, price(r.buy && bumped ? r.buy + 12 * state.bump : r.buy)), h('td', { class: 'num' }, price(r.sell && bumped ? r.sell + 9 * state.bump : r.sell)), h('td', { class: 'num' }, nf(r.scu)));
      }))),
    h('p', { class: 'sm-dim' }, 'Preise in aUEC je SCU. SCU: gemeldeter Vorrat oder Bedarf.'),
  ];
}

function shopTab(o) {
  const list = shops(o);
  const shop = list.find((x) => x.id === state.shop);
  if (!shop) {
    return [h('ul', { class: 'sm-lines' }, list.map((x) => h('li', {}, x.count === null
      ? h('div', { class: 'sm-line' }, h('span', { class: 'sm-line__main' }, x.n, h('small', {}, `${x.kind} · keine Preise bekannt`)))
      : h('button', { type: 'button', class: 'sm-line', onclick: () => set({ shop: x.id, itemQuery: '', shown: 60 }) }, h('span', { class: 'sm-line__main' }, x.n, h('small', {}, x.kind)), h('span', {}, `${nf(x.count)} Artikel`), icon('chevron-right')))))];
  }
  const holder = h('div', {});
  const fill = () => {
    const hits = items(shop).filter((x) => fold(x.n).includes(fold(state.itemQuery)));
    holder.replaceChildren(h('p', { class: 'sm-dim', role: 'status' }, state.itemQuery ? `${nf(hits.length)} von ${nf(shop.count)} Artikeln` : `${nf(shop.count)} Artikel`),
      h('ul', { class: 'sm-lines sm-lines--items' }, hits.slice(0, state.shown).map((x) => h('li', {}, h('div', { class: 'sm-line' }, h('span', { class: 'sm-line__main' }, x.n, h('small', { class: x.days > 30 ? 'sm-age--expired' : '' }, x.price === null ? 'Preis unbekannt' : `${ago(x.days)}${x.days > 30 ? ' · alt' : ''}`)), h('span', { class: x.days > 30 ? 'sm-age--expired' : '' }, x.price === null ? '–' : `${nf(x.price)} aUEC`))))),
      hits.length > state.shown ? h('button', { type: 'button', class: 'btn btn-ghost sm-more', onclick: () => { state.shown += 60; fill(); } }, `Weitere 60 von ${nf(hits.length - state.shown)} zeigen`) : null);
  };
  fill();
  return [
    h('div', { class: 'sm-shophead' }, button('Zurück zu allen Läden', 'arrow-left', () => set({ shop: null })), h('h3', {}, shop.n)),
    h('input', { type: 'search', class: 'sm-itemsearch', placeholder: 'Artikel suchen …', 'aria-label': `Artikel bei ${shop.n} suchen`, value: state.itemQuery, oninput: (e) => { state.itemQuery = e.target.value; state.shown = 60; fill(); } }), holder];
}

function stockTab(o) {
  const block = (id, title, note) => {
    const list = stockAt(o).filter((x) => x.block === id);
    if (!list.length) return null;
    return h('section', { class: 'sm-block' }, h('h3', {}, title, note ? h('small', {}, note) : null), list.map((sec) => h('details', { open: true }, h('summary', {}, sec.title, h('span', { class: 'count-badge count-badge--sm' }, String(sec.rows.length))),
      h('ul', { class: 'sm-lines' }, sec.rows.map(([n, v, own], i) => h('li', {}, h('div', { class: `sm-line ${state.bump && i === 0 && sec.id === 'my' ? 'is-bumped' : ''}` }, h('span', { class: 'sm-line__main' }, n, own ? h('small', {}, own) : null), h('span', {}, state.bump && i === 0 && sec.id === 'my' ? `${100 + state.bump * 8} SCU` : v))))),
      h('p', {}, link(`${sec.link} für diesen Ort öffnen`, () => toast(`Öffnet „${sec.link}“, gefiltert auf ${o.n}.`))))));
  };
  return [block('mine', 'Meins'), block('org', 'Einheit', 'Staffel Alpha')];
}

function placeView(o) {
  const f = facts(o);
  const tabs = [['info', 'Überblick', null]];
  const only = o.gone || o.ref;
  if (!only && terminals(o).length) tabs.push(['trade', 'Handel', terminals(o).reduce((t, x) => t + x.rows.length, 0)]);
  if (!only && shops(o).length) tabs.push(['shops', 'Läden', shops(o).length]);
  if (stockCount(o)) tabs.push(['stock', 'Bestand', stockCount(o)]);
  const current = tabs.some(([k]) => k === state.tab) ? state.tab : tabs[0][0];
  const body = only && current === 'info' ? [h('p', { class: 'sm-note' }, o.gone ? 'Das Spiel kennt diesen Ort nicht mehr. Buche deinen Bestand an einen anderen Ort um.' : 'Von diesem Ort ist nur der Name bekannt.')]
    : { info: overviewTab, trade: tradeTab, shops: shopTab, stock: stockTab }[current](o);
  const actions = [measureHere(o, { disabled: !positionOf(o) })];
  if (state.route) actions.unshift(plain('Zurück zur Route', () => set({ selected: null })));
  else if (group) actions.unshift(plain('Zurück zur Liste', () => set({ selected: null })));
  return [
    headOf(listSymbol(o), o.n, `${KINDS[o.k].one} · ${pathName(o)}`, { chips: [...(o.mark ? [[o.mark, 'warning']] : []), ...f.chips], sub: f.line, actions, close: () => set({ selected: null }) }),
    h('div', { class: 'tab-nav sm-tabs', role: 'tablist' }, tabs.map(([k, t, n]) => h('button', { type: 'button', role: 'tab', class: `tab ${k === current ? 'active' : ''}`, 'aria-selected': String(k === current), onclick: () => set({ tab: k, shop: null }) }, t, n === null ? null : h('span', { class: 'tab-count' }, nf(n))))),
    h('div', { class: 'sm-dbody' }, body)];
}

/** Sets a filter from a body's count and says so on the map. */
function filterFrom(change, label) {
  const before = { kinds: { ...state.kinds }, equipment: new Set(state.equipment), onlyStock: state.onlyStock, source: state.source, ware: state.ware, mine: state.mine, org: state.org };
  change();
  state.flash = true;
  set({ bodyInfo: false });
  toast(`Filter gesetzt: ${label}`, () => set(before));
  setTimeout(() => { state.flash = false; renderChips(); }, 1800);
}

function bodyView(o) {
  const pool = objects.filter((x) => isPlace(x) && (o.k === 'system' ? x.s === o.id : x.b === o.id || (x.b && byId.get(x.b).b === o.id)));
  const counted = (rows, act) => h('ul', { class: 'sm-counts' }, rows.filter(([, , n]) => n).map(([k, t, n]) => h('li', {}, h('button', { type: 'button', class: 'sm-count', onclick: () => act(k, t) }, h('span', {}, t), h('strong', {}, String(n))))));
  const sums = Object.entries(SOURCES).map(([id, t]) => { const at = pool.filter((x) => stockAt(x).some((y) => y.id === id)); return [id, t, at.length, at.reduce((s0, x) => s0 + stockAt(x).find((y) => y.id === id).rows.length, 0)]; }).filter((x) => x[2]);
  const best = (mode) => pool.map((x) => [x, offer(x, { w: 'Gold', mode })]).filter(([, r]) => r && r.days !== null && fresh(r.days) !== 'expired').sort((a, b) => (mode === 'sell' ? b[1].sell - a[1].sell : a[1].buy - b[1].buy))[0];
  return [
    headOf(listSymbol(o), o.n, `${BODY_KINDS[o.k]}${o.k === 'system' ? '' : ` · ${pathName(o)}`} · ${pool.length} Orte`, { actions: o.k === 'system' ? [] : [measureHere(o)], close: () => set({ bodyInfo: false }) }),
    h('div', { class: 'sm-dbody' },
      h('p', { class: 'sm-dim' }, 'Eine Zahl antippen filtert die Karte.'),
      h('section', {}, h('h3', {}, 'Arten'), counted(Object.entries(KINDS).map(([k, v]) => [k, v.many, pool.filter((x) => x.k === k).length]), (k, t) => filterFrom(() => { state.kinds = Object.fromEntries(Object.keys(KINDS).map((x) => [x, x === k])); }, `nur ${t}`))),
      h('section', {}, h('h3', {}, 'Ausstattung'), counted(Object.entries(EQUIPMENT).map(([k, t]) => [k, t, pool.filter((x) => x.e.includes(k)).length]), (k, t) => filterFrom(() => state.equipment.add(k), t))),
      sums.length ? h('section', {}, h('h3', {}, 'Bestand'), h('ul', { class: 'sm-lines' }, sums.map(([id, t, places, n]) => h('li', {}, h('button', { type: 'button', class: 'sm-line', onclick: () => filterFrom(() => Object.assign(state, { source: id, onlyStock: true, [id.startsWith('unit') ? 'org' : 'mine']: true }), t) }, h('span', { class: 'sm-line__main' }, t, h('small', {}, `${n} ${n === 1 ? 'Eintrag' : 'Einträge'} an ${places} ${places === 1 ? 'Ort' : 'Orten'}`)), icon('filter')))))) : null,
      best('sell') ? h('section', {}, h('h3', {}, 'Beste Preise für Gold'), h('dl', { class: 'kv-list' }, [['Kauf', best('buy'), 'buy'], ['Verkauf', best('sell'), 'sell']].flatMap(([t, b, m]) => (b ? [h('dt', {}, t), h('dd', {}, `${nf(b[1][m])} aUEC · `, link(b[0].n, () => select(b[0])), h('br'), ageMark(b[1].days))] : [])))) : null)];
}

/* Measuring */

function startMeasure(o) { set({ measure: { points: o ? [o.id] : [], ship: state.lastShip || null }, selected: null, bodyInfo: false, notice: null, panel: innerWidth < 768 ? 'peek' : state.panel }); }
function endMeasure() { set({ measure: null, calcFailed: false }); }
function addPoint(o) {
  const { points } = state.measure;
  if (points.at(-1) === o.id) return;
  if (points.length >= 10) { toast('Höchstens zehn Messpunkte.'); return; }
  if (!isPlace(o) && points.length && byId.get(points.at(-1)).b === o.id && byId.get(points.at(-1)).g) { toast(`${byId.get(points.at(-1)).n} liegt selbst auf ${o.n}.`); return; }
  points.push(o.id);
  live.textContent = `Messpunkt ${letter(points.length - 1)}: ${o.n}`;
  set({});
}

function measureSummary() {
  const { points } = state.measure;
  if (state.calcFailed) return 'Berechnung fehlgeschlagen';
  if (points.length < 2) return points.length ? 'Zweiten Punkt wählen' : 'Ersten Punkt wählen';
  const t = total(measured());
  if (t.gap) return `Gesamt ${t.gap}`;
  return `≈ ${fmtD(t.d)}${t.time ? ` · ${fmtT(t.time)}` : ''}${t.est ? ' · geschätzt' : ''}`;
}

function wayLine(w) {
  if (state.calcFailed) return h('div', { class: 'sm-leg is-bad' }, 'Berechnung fehlgeschlagen');
  if (w.unknown) return h('div', { class: 'sm-leg is-bad' }, h('strong', {}, 'unbekannt'), h('small', {}, w.unknown));
  if (w.unreachable) return h('div', { class: 'sm-leg is-bad' }, h('strong', {}, 'nicht erreichbar'), h('small', {}, w.unreachable));
  const extra = w.extra ? `${fmtT(w.extra)} länger` : w.extraD ? `${fmtD(w.extraD)} länger` : '';
  return h('div', { class: 'sm-leg' }, h('strong', {}, `≈ ${fmtD(w.d)}${w.time ? ` · ${fmtT(w.time)}` : ''}`),
    h('small', {}, [w.arc ? 'Bogen über die Oberfläche' : `${w.jumps} ${w.jumps === 1 ? 'Sprung' : 'Sprünge'}`, w.straight && !w.arc && w.straight < w.d * 0.995 ? `Luftlinie ${fmtD(w.straight)}` : null, w.est ? 'geschätzt' : null].filter(Boolean).join(' · ')),
    w.gates.length ? h('small', {}, w.gates.join(', ')) : null,
    w.detour ? h('p', { class: 'sm-warnline' }, icon('warning'), `${w.detour}. ${extra}`) : null);
}

function measureView() {
  const { points, ship } = state.measure;
  const ways = measured();
  const focus = state.at && byId.get(state.at);
  return [
    headOf(h('span', { class: 'sm-headicon' }, own('ruler')), 'Messung', measureSummary(), { actions: [h('button', { type: 'button', class: 'btn btn-outline btn-sm', onclick: endMeasure }, 'Beenden'), plain('Letzten Punkt entfernen', () => { points.pop(); set({}); }, { disabled: !points.length })] }),
    h('div', { class: 'sm-dbody' },
      state.calcFailed ? h('div', { class: 'alert alert-danger' }, 'Der Weg konnte nicht berechnet werden. ', link('Erneut versuchen', () => set({ calcFailed: false }))) : null,
      h('div', { class: 'sm-shipline' }, h('label', { for: 'ship' }, 'Schiff'), h('select', { id: 'ship', onchange: (e) => { state.measure.ship = e.target.value || null; state.lastShip = state.measure.ship; set({}); } },
        h('option', { value: '' }, 'Schiff wählen …'), h('optgroup', { label: 'Mein Hangar' }, Object.entries(SHIPS).filter(([, x]) => x.own).map(([k, x]) => h('option', { value: k, selected: k === ship }, x.n))), h('optgroup', { label: 'Alle Schiffe' }, Object.entries(SHIPS).filter(([, x]) => !x.own).map(([k, x]) => h('option', { value: k, selected: k === ship }, x.n))))),
      ship ? h('p', { class: 'sm-dim' }, 'Flugzeit ohne Start und Landung.') : h('p', { class: 'sm-dim' }, 'Mit einem Schiff zeigt die Messung auch die Flugzeit.'),
      h('label', { class: `krt-switch sm-avoid ${state.avoid ? 'is-on' : ''}` }, h('input', { type: 'checkbox', checked: state.avoid, onchange: (e) => set({ avoid: e.target.checked }) }), h('span', {}, 'Gemiedenes beachten', h('small', {}, state.avoid ? 'An: meidet Stanton – Nyx' : 'Aus: schnellster Weg'))),
      h('ol', { class: 'sm-chain' }, points.map((id, i) => h('li', {}, h('div', { class: 'sm-chain__point' }, h('span', { class: 'sm-tag sm-tag--measure' }, letter(i)), h('span', {}, byId.get(id).n), h('small', {}, pathName(byId.get(id)))), ways[i] ? wayLine(ways[i]) : null))),
      points.length < 10 ? h('p', { class: 'sm-note' }, 'Wähle den nächsten Ort auf der Karte, in der Liste oder mit der Suche.') : h('p', { class: 'sm-note' }, 'Zehn Punkte sind das Höchste.'),
      focus && isBody(focus) && points.length < 10 ? plain(`${focus.n} selbst messen`, () => addPoint(focus)) : null,
      plain('Orte zum Anhängen zeigen', () => set({ listOpen: true, panel: 'half' }), { class: 'btn btn-ghost btn-sm sm-listbtn' }))];
}

/* Route and flight */

function openRoute(key, more = {}) {
  set({ route: key, showRoute: true, measure: null, selected: null, flight: null, routeState: null, reader: false, bodyInfo: false, ...more });
  const systems = new Set(ROUTES[key].stops.map((x) => x.o.s));
  go(systems.size > 1 ? null : [...systems][0]);
}

function stepFlight(by) {
  const f = state.flight;
  const last0 = ROUTES[state.route].stops.length - 1;
  if (by > 0) { if (f.under) Object.assign(f, { at: f.at + 1, under: false, open: 3 }); else if (f.at === last0) f.ended = true; else { f.under = true; } } else if (f.under) Object.assign(f, { under: false, open: 0 }); else if (f.at) Object.assign(f, { at: f.at - 1, under: true });
  set({});
}

function flightBar() {
  const f = state.flight;
  const route = ROUTES[state.route];
  if (f.ended) return h('div', { class: 'sm-flight' }, h('p', {}, h('strong', {}, 'Flug beendet'), h('small', {}, 'Die Route bleibt stehen, bis du sie schließt.')));
  const here = f.under ? route.stops[f.at + 1] : route.stops[f.at];
  const w = f.under ? legsOf(route)[f.at] : null;
  return h('div', { class: 'sm-flight' },
    h('p', {}, h('strong', {}, f.under ? `Fliege zu ${here.o.n}` : `Stopp ${f.at + 1} von ${route.stops.length}: ${here.o.n}`), h('small', {}, f.under ? `${fmtT(w.time)} · ${fmtD(w.d)}` : here.jobs)),
    state.reader ? h('p', { class: 'sm-note' }, 'Live · nur ansehen') : h('div', { class: 'sm-flight__do' }, h('button', { type: 'button', class: 'btn btn-ghost', disabled: !f.under && !f.at, onclick: () => stepFlight(-1) }, 'Zurück'),
      f.under ? h('button', { type: 'button', class: 'btn btn--cta', onclick: () => stepFlight(1) }, 'Angekommen')
        : f.open ? h('button', { type: 'button', class: 'btn btn--cta', onclick: () => set({ page: 'flight' }) }, `Ladeaufträge abhaken (${f.open})`) : h('button', { type: 'button', class: 'btn btn--cta', onclick: () => stepFlight(1) }, 'Stopp erledigt')));
}

function routeView() {
  const route = ROUTES[state.route];
  const legs = legsOf(route);
  const f = state.flight;
  const time = legs.reduce((t, w) => t + (w.time || 0), 0);
  const detours = legs.filter((w) => w.detour).length;
  const status = f ? (state.reader ? ['Einsatzflug', 'info'] : ['Flug läuft', 'success']) : null;
  return [
    headOf(h('span', { class: 'sm-headicon' }, own('route')), route.name, `${f ? 'Flug' : route.kind} · ${route.stops.length} Stopps · ${fmtT(time)}`, {
      chips: [...(status ? [status] : []), ...(detours ? [[`${detours} ${detours === 1 ? 'Umweg' : 'Umwege'}`, 'warning']] : [])], sub: !f && route.age ? route.age : null,
      actions: [plain(f ? 'Zur Flugansicht' : 'Zur Route', () => (f ? set({ page: 'flight' }) : toast('Öffnet die Seite dieser Route.'))), plain('Route schließen', () => set({ route: null, flight: null, routeState: null }))] }),
    f ? flightBar() : null,
    h('div', { class: 'sm-dbody' },
      state.routeState === 'changed' ? h('div', { class: 'alert alert-info' }, 'Route geändert. ', link('Neuen Stand zeigen', () => set({ routeState: null }))) : null,
      route.alternatives && !f ? h('div', { class: 'krt-segmented krt-segmented--block', role: 'group', 'aria-label': 'Vorschläge' }, ['far', 'alt2'].map((k, i) => h('button', { type: 'button', class: 'krt-segmented__item', 'aria-pressed': String(state.route === k), onclick: () => openRoute(k) }, `Vorschlag ${i + 1}`))) : null,
      h('ol', { class: 'sm-chain sm-chain--route' }, route.stops.map((x, i) => h('li', { class: f && !f.ended && i === f.at && !f.under ? 'is-now' : f && (f.ended || i < f.at || (i === f.at && f.under)) ? 'is-done' : '' },
        h('button', { type: 'button', class: 'sm-chain__point', onclick: () => showStop(x.o) }, h('span', { class: `sm-tag sm-tag--${state.routeTone} ${x.lost ? 'is-lost' : ''}` }, String(i + 1)), h('span', {}, x.o.n), h('small', {}, x.jobs), x.lost ? h('small', { class: 'sm-warntext' }, 'genaue Position unbekannt') : null, x.danger || x.mark ? h('small', { class: 'sm-warntext' }, [x.danger, x.mark].filter(Boolean).join(' · ')) : null),
        legs[i] ? h('div', { class: `sm-leg ${f && f.under && i === f.at ? 'is-now' : ''}` }, h('strong', {}, `${fmtT(legs[i].time)} · ${fmtD(legs[i].d)}`), legs[i].est && !legs[i].arc ? h('small', {}, 'geschätzt') : null, legs[i].gates.length ? h('small', {}, legs[i].gates.join(', ')) : null,
          legs[i].detour ? h('p', { class: 'sm-warnline' }, icon('warning'), `${legs[i].detour}. ${legs[i].extra ? `${fmtT(legs[i].extra)} länger` : ''}`) : null) : null))))];
}

/** Brings a stop into view without leaving the route. */
function showStop(o) {
  const home = homeOf(o);
  if (home !== state.at) go(home);
  state.cursor = o.id;
  requestAnimationFrame(() => { variant().centre(o, ...size()); redraw(); });
}

/** Fills the detail view: a measurement first, then a chosen place, then the route, then the body. */
function renderDetail() {
  const box = $('detail');
  const chosen = state.selected && byId.get(state.selected);
  const mode = state.measure ? 'measure' : chosen && isPlace(chosen) ? 'place' : state.route && state.showRoute ? 'route' : state.bodyInfo && state.at ? 'body' : '';
  const key = `${mode}|${state.selected}|${state.tab}|${state.shop}|${state.route}`;
  const old = box.querySelector('.sm-dbody')?.scrollTop || 0;
  document.body.dataset.detail = mode;
  box.dataset.size = state.panel;
  const inner = { measure: measureView, place: () => placeView(chosen), route: routeView, body: () => bodyView(byId.get(state.at)) }[mode]?.() || [];
  box.replaceChildren(...(mode ? [h('button', { type: 'button', class: 'sm-grip', 'aria-label': state.panel === 'full' ? 'Kleiner' : 'Größer', onclick: () => { state.panel = { peek: 'half', half: 'full', full: 'peek' }[state.panel]; renderDetail(); renderPanel(); } })] : []), ...inner.flat().filter(Boolean));
  if (box.dataset.key === key) { const b = box.querySelector('.sm-dbody'); if (b) b.scrollTop = old; }
  box.dataset.key = key;
}
