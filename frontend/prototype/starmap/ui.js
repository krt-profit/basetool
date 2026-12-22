/* PROTOTYPE. Bars, filter, place list, notices and the prototype's own switch bar. */

const VIEW_OPTIONS = {
  layout: { label: 'Aufteilung', values: { 1: '1 Eine Spalte', 2: '2 Liste links, Details rechts', 3: '3 Details unten' } },
  switches: { label: 'Ansichtsschalter', values: { open: 'Auf der Karte', menu: 'Im Menü „Ansicht“' } },
  routeTone: { label: 'Routenfarbe', values: { blue: 'Blau', white: 'Weiß', green: 'Grün' } },
  badge: { label: 'Nummern', values: { chip: 'Schild am Zeichen', disc: 'Statt des Zeichens', pin: 'Nadel' } },
  recede: { label: 'Andere Orte', values: { half: 'Blass', strong: 'Sehr blass', dot: 'Nur Punkte' } },
};

function writeHash() {
  const q = new URLSearchParams({ v: state.variant, at: state.at || 'overview' });
  if (state.selected) q.set('sel', state.selected);
  for (const k of Object.keys(VIEW_OPTIONS)) q.set(k, state[k]);
  try { history.replaceState(null, '', `#${q}`); } catch { /* a sandboxed frame may refuse */ }
}

function readHash() {
  const q = new URLSearchParams(location.hash.slice(1));
  if (q.get('v') in VARIANTS || q.get('v') === 'M') state.variant = q.get('v');
  for (const [k, o] of Object.entries(VIEW_OPTIONS)) if (q.get(k) in o.values) state[k] = q.get(k);
  if (q.get('at') === 'overview') state.at = null;
  else if (byId.has(q.get('at'))) state.at = q.get('at');
  if (byId.has(q.get('sel'))) state.selected = q.get('sel');
  if (SCENES.some((x) => x.id === q.get('scene'))) play(q.get('scene'));
}

function crumbs() {
  const path = [];
  for (let id = state.at; id; id = parentOf(id)) path.unshift(byId.get(id));
  const item = (label, id, current) => h('li', {}, h('button', { type: 'button', 'aria-current': current ? 'location' : null, onclick: () => go(id) }, label));
  return h('ol', {}, item('Überblick', null, !state.at), path.map((o) => item(o.n, o.id, o.id === state.at)));
}

const button = (label, name, onclick) => h('button', { type: 'button', class: 'btn btn-ghost btn-icon', 'aria-label': label, title: label, onclick }, icon(name));

function toggle(label, key, extra, disabled) {
  const input = h('input', { type: 'checkbox', checked: state[key], disabled, onchange: (e) => { state[key] = e.target.checked; variantC.built = variantC.built && variantC.built.replace(/\w+$/, ''); renderBars(); redraw(); } });
  return h('label', { class: `krt-switch ${disabled ? 'is-off' : ''}` }, input, h('span', {}, label, extra ? h('small', {}, extra) : null));
}

const viewSwitch = () => h('div', { class: 'krt-segmented krt-segmented--sm sm-views', role: 'group', 'aria-label': 'Darstellung' }, [['A', 'Aufsicht'], ['B', 'Schema'], ['C', '3D']].map(([k, t]) => h('button', { type: 'button', class: 'krt-segmented__item', 'aria-pressed': String(state.variant === k), onclick: () => { state.variant = k; group = null; VARIANTS[k].enter(); writeHash(); renderBars(); redraw(); } }, t)));

function layersPop() {
  return h('section', { class: 'sm-pop', 'aria-label': 'Ansicht und Ebenen' },
    state.switches === 'menu' ? [h('h2', {}, 'Darstellung'), viewSwitch()] : null,
    h('h2', {}, 'Ebenen'), toggle('Mein Bestand', 'mine'), toggle('Bestand der Einheit', 'org'),
    state.route ? toggle('Route', 'showRoute', ROUTES[state.route].name) : null,
    h('h2', {}, 'Hintergrund'), toggle('Sternenfeld', 'stars'));
}

function clearFilters() {
  state.equipment.clear();
  set({ kinds: {}, onlyStock: false, ware: null, source: null, wareFailed: false });
}

function filterPanel() {
  const pool = objects.filter((o) => isPlace(o) && (!state.at || o.s === byId.get(state.at).s || o.s === state.at));
  const ware = state.ware || { w: '', mode: 'sell' };
  return h('section', { class: 'sm-filter', 'aria-label': 'Filter' },
    h('div', { class: 'sm-filter__head' }, h('strong', {}, 'Filter'), button('Filter schließen', 'close', () => set({ filterOpen: false }))),
    h('h2', {}, 'Ware'),
    h('div', { class: 'sm-ware' }, h('select', { 'aria-label': 'Ware oder Artikel', onchange: (e) => set({ ware: e.target.value ? { ...ware, w: e.target.value } : null }) }, h('option', { value: '' }, 'Keine Ware'), WARES.map(([w]) => h('option', { value: w, selected: w === ware.w }, w))),
      h('div', { class: 'krt-segmented krt-segmented--sm', role: 'group', 'aria-label': 'Kaufen oder verkaufen' }, [['buy', 'Kaufen'], ['sell', 'Verkaufen']].map(([m, t]) => h('button', { type: 'button', class: 'krt-segmented__item', 'aria-pressed': String(!!state.ware && ware.mode === m), disabled: !state.ware, onclick: () => set({ ware: { ...ware, mode: m } }) }, t)))),
    h('h2', {}, 'Ausstattung ', h('small', {}, 'Ort hat alles Gewählte')),
    h('div', { class: 'sm-chips' }, Object.entries(EQUIPMENT).map(([k, label]) => h('button', { type: 'button', class: 'sm-chip', 'aria-pressed': String(state.equipment.has(k)), onclick: () => { if (!state.equipment.delete(k)) state.equipment.add(k); set({}); } }, label))),
    h('h2', {}, 'Bestand'),
    toggle('Mein Bestand', 'mine'), toggle('Bestand der Einheit', 'org'),
    toggle('Nur Orte mit Bestand', 'onlyStock', state.mine || state.org ? null : 'Schalte zuerst einen Bestand ein', !(state.mine || state.org)),
    h('h2', {}, 'Arten'),
    h('div', { class: 'sm-kinds' }, Object.entries(KINDS).map(([k, v]) => h('button', { type: 'button', class: 'sm-kind', 'aria-pressed': String(kindOn(k)), onclick: () => { state.kinds[k] = !kindOn(k); set({}); } }, listSymbol({ k }), h('span', {}, v.many), h('span', { class: 'count-badge count-badge--sm' }, String(pool.filter((o) => o.k === k).length))))),
    h('div', { class: 'sm-filter__foot' }, h('button', { type: 'button', class: 'btn btn-ghost', onclick: clearFilters }, 'Zurücksetzen'), h('button', { type: 'button', class: 'btn btn-outline', onclick: () => set({ filterOpen: false }) }, 'Fertig')));
}

function renderChips() {
  const out = [];
  const add = (label, off) => out.push(h('span', { class: `filter-chip ${state.flash ? 'is-flash' : ''}` }, label, h('button', { type: 'button', class: 'filter-chip__remove', 'aria-label': `Filter „${label}“ entfernen`, onclick: off }, icon('close'))));
  if (state.ware) add(`${state.ware.w} ${state.ware.mode === 'sell' ? 'verkaufen' : 'kaufen'}`, () => set({ ware: null, wareFailed: false }));
  for (const e of state.equipment) add(EQUIPMENT[e], () => { state.equipment.delete(e); set({}); });
  if (state.source) add(`Quelle: ${SOURCES[state.source]}`, () => set({ source: null }));
  if (state.onlyStock && (state.mine || state.org)) add('Nur mit Bestand', () => set({ onlyStock: false, source: null }));
  const changed = Object.keys(state.kinds).filter((k) => state.kinds[k] !== KINDS[k].on);
  if (changed.length) { const on = Object.keys(KINDS).filter(kindOn); add(on.length === 1 ? `Nur ${KINDS[on[0]].many}` : `${on.length} von 8 Arten`, () => set({ kinds: {} })); }
  if (out.length > 1) out.push(h('button', { type: 'button', class: 'sm-link', onclick: clearFilters }, 'Zurücksetzen'));
  $('chips').replaceChildren(...out);
}

let toastTimer = 0;
function toast(text, undo) {
  clearTimeout(toastTimer);
  $('toast').replaceChildren(h('div', { class: 'sm-toast' }, h('span', {}, text), undo ? link('Rückgängig', () => { undo(); $('toast').replaceChildren(); }) : null));
  live.textContent = text;
  toastTimer = setTimeout(() => $('toast').replaceChildren(), 6000);
}

/** Notices about the map itself, on top of the drawing. */
function renderNotice() {
  const out = [];
  const say = (tone, text, act, fn) => out.push(h('div', { class: `sm-notice alert alert-${tone}` }, h('span', {}, text), act ? link(act, fn) : null));
  if (state.notice === 'missing') say('warning', 'Ort nicht gefunden. Die Karte zeigt den Überblick.', 'Verstanden', () => set({ notice: null }));
  if (state.notice === 'noroute') say('warning', 'Route nicht gefunden.', 'Verstanden', () => set({ notice: null }));
  if (state.notice === 'off') say('info', 'Der Routenplaner ist gerade abgeschaltet. Die Karte zeigt keine Route.', 'Verstanden', () => set({ notice: null }));
  for (const [id, x] of Object.entries(state.load)) if (x === 'failed') say('danger', `${byId.get(id).n} konnte nicht geladen werden.`, 'Erneut versuchen', () => { delete state.load[id]; set({}); });
  if (state.limited) say('warning', 'Zu viele Anfragen. Du siehst den letzten Stand, die Karte versucht es in 20 Sekunden wieder.');
  if (state.wareFailed) say('danger', `Handelsorte für ${state.ware?.w} konnten nicht geladen werden.`, 'Erneut versuchen', () => set({ wareFailed: false }));
  $('notice').replaceChildren(...out);
  $('pill').replaceChildren(...(state.notice === 'changed' ? [h('button', { type: 'button', class: 'sm-pill', onclick: () => { set({ notice: null }); toast('Die Kartendaten sind auf dem neuesten Stand.'); } }, icon('reset'), 'Neue Kartendaten zeigen')] : []));
}

function renderBars() {
  $('crumbs').replaceChildren(crumbs());
  const n = filterCount();
  $('tools').replaceChildren(...[
    state.layout === '3' ? h('button', { type: 'button', class: 'btn btn-ghost sm-tool sm-listtool', 'aria-expanded': String(state.listOpen), onclick: () => set({ listOpen: !state.listOpen, panel: 'half' }) }, icon('list'), h('span', {}, 'Liste')) : null,
    h('button', { type: 'button', class: `btn btn-ghost sm-tool ${state.measure ? 'is-filtered' : ''}`, 'aria-label': 'Messen', 'aria-pressed': String(!!state.measure), onclick: () => (state.measure ? endMeasure() : startMeasure()) }, own('ruler'), h('span', {}, 'Messen')),
    h('button', { type: 'button', class: `btn btn-ghost sm-tool ${n ? 'is-filtered' : ''}`, 'aria-label': n ? `Filter, ${n} aktiv` : 'Filter', 'aria-expanded': String(state.filterOpen), onclick: () => set({ filterOpen: !state.filterOpen, layersOpen: false }) }, icon('filter'), h('span', {}, 'Filter'), n ? h('b', { class: 'filter-count' }, String(n)) : null),
  ].filter(Boolean));
  $('filter').replaceChildren(...(state.filterOpen ? [filterPanel()] : []));
  $('views').replaceChildren(...[state.switches === 'open' ? viewSwitch() : null,
    h('button', { type: 'button', class: 'btn btn-ghost sm-layerbtn', 'aria-expanded': String(state.layersOpen), 'aria-label': state.switches === 'open' ? 'Ebenen' : `Ansicht: ${variant().name}`, onclick: () => set({ layersOpen: !state.layersOpen, filterOpen: false }) }, own('layers'), h('span', { class: state.switches === 'open' ? '' : 'sm-viewname' }, state.switches === 'open' ? 'Ebenen' : variant().name)),
    state.layersOpen ? layersPop() : null].filter(Boolean));
  $('controls').replaceChildren(
    button('Hineinzoomen', 'plus', () => zoomBy(1.6, size()[0] / 2, size()[1] / 2)),
    button('Herauszoomen', 'minus', () => zoomBy(1 / 1.6, size()[0] / 2, size()[1] / 2)),
    button('Ganze Ebene zeigen', 'reset', () => { variant().enter(); redraw(); }),
    button('Eine Ebene höher', 'chevron-up', up));
  Object.assign(document.body.dataset, { variant: state.variant, layout: state.layout, list: state.listOpen ? 'open' : '' });
  renderChips();
  renderNotice();
  renderDetail();
  renderPages();
  renderProto();
  writeHash();
}

function row(o, more = {}) {
  const count = isPlace(o) || o.k === 'star' || state.load[o.id] ? null : placesUnder(o).length;
  const signs = state.mine || state.org ? s('svg', { width: 30, height: 24, viewBox: '-9 -13 30 24', 'aria-hidden': 'true' }, stockSign(state.mine && STOCK.mine.has(o.id), state.org && STOCK.org.has(o.id), 4)) : null;
  const kind = (KINDS[o.k] || { one: BODY_KINDS[o.k] }).one;
  const where = (state.query || state.ware) && o.k !== 'system' ? ` · ${o.b ? byId.get(o.b).n : byId.get(o.s).n}` : '';
  const stock = [state.mine && STOCK.mine.has(o.id) && 'eigener Bestand', state.org && STOCK.org.has(o.id) && 'Bestand der Einheit'].filter(Boolean).join(', ');
  const r = state.ware && isPlace(o) ? offer(o, state.ware) : null;
  const old = r && (r.days === null || fresh(r.days) === 'expired');
  return h('li', {}, h('button', { type: 'button', class: `sm-row ${old ? 'is-expired' : ''}`, 'aria-current': o.id === state.selected ? 'true' : null, onclick: () => { state.query = ''; $('search').value = ''; state.listOpen = false; select(o); } },
    listSymbol(o), h('span', { class: 'sm-row__text' }, h('span', { class: 'sm-row__name' }, o.n), h('span', { class: 'sm-row__kind' }, more.sub || kind + where), o.mark ? h('span', { class: 'sm-row__kind sm-warntext' }, o.mark) : null, more.behind ? h('span', { class: 'sm-row__kind sm-notetext' }, 'auf der Rückseite') : null),
    stock ? h('span', { class: 'visually-hidden' }, stock) : null, signs,
    r ? h('span', { class: 'sm-row__price' }, r.days === null ? 'Preis unbekannt' : nf(state.ware.mode === 'sell' ? r.sell : r.buy), r.days === null ? null : ageMark(r.days)) : null,
    state.measure ? h('span', { class: 'sm-row__add' }, icon('plus')) : null,
    count === null ? null : h('span', { class: 'sm-row__count' }, String(count))));
}

/** Searches places, terminals and shops; tells how many hits the filter leaves out. */
function findAll(query) {
  const q = fold(query);
  const here = new Set(membersOf(state.at).map((o) => o.id));
  const all = [...SYSTEMS, ...objects, ...EXTRA.filter((x) => !x.ref)].filter((o) => !state.load[o.s] && !state.load[o.id]).flatMap((o) => {
    if (fold(o.n).includes(q)) return [{ o }];
    if (!isPlace(o)) return [];
    const t = terminals(o).find((x) => fold(x.n).includes(q));
    if (t) return [{ o, sub: `Terminal: ${t.n.split(' – ')[1]}` }];
    const shop = shops(o).find((x) => fold(x.n).includes(q));
    return shop ? [{ o, sub: `Laden: ${shop.n}` }] : [];
  });
  const inside = all.filter(({ o }) => !isPlace(o) || !filtering() || matches(o)).sort((a, b) => here.has(b.o.id) - here.has(a.o.id) || a.o.n.localeCompare(b.o.n, 'de'));
  return { inside, outside: all.length - inside.length };
}

/** Renders the one place list: a search's hits, a group, the matches, or what is in view. */
function renderPanel() {
  const body = $('list');
  const scroll = body.scrollTop;
  const parts = [];
  let title;
  const section0 = (name, list) => h('section', {}, h('h3', {}, name, h('span', { class: 'count-badge count-badge--sm' }, String(list.length))), h('ul', {}, list));
  const loading = Object.entries(state.load).filter(([, x]) => x === 'loading').map(([id]) => byId.get(id).n);
  const waiting = loading.map((n) => h('p', { class: 'sm-loading', role: 'status' }, h('span', { class: 'krt-spinner', 'aria-hidden': 'true' }), `${n} wird noch geladen`));
  const behind = new Set(last.behind.map((o) => o.id));
  const here = state.at && byId.get(state.at);
  if (here && state.query.length < 2 && !group && !state.measure) parts.push(h('button', { type: 'button', class: 'sm-about', onclick: () => set({ bodyInfo: true, selected: null, panel: 'half' }) }, listSymbol(here), h('span', {}, `Über ${here.n}`), icon('chevron-right')));
  if (state.query.length > 1) {
    const { inside, outside } = findAll(state.query);
    title = `${inside.length} ${inside.length === 1 ? 'Treffer' : 'Treffer'} in allen Systemen`;
    parts.push(...waiting);
    if (inside.length) parts.push(h('ul', {}, inside.slice(0, 60).map((x) => row(x.o, x))));
    else if (!loading.length) parts.push(h('p', { class: 'empty-state' }, 'Kein Signal: keine Treffer.'));
    if (outside) parts.push(h('p', { class: 'sm-note' }, `${outside} weitere ${outside === 1 ? 'Fundstelle' : 'Fundstellen'} außerhalb des Filters: `, link('Filter aufheben', clearFilters)));
  } else if (group) {
    title = `Gruppe mit ${group.length} Orten`;
    parts.push(h('button', { type: 'button', class: 'btn btn-ghost sm-back', onclick: () => { group = null; renderPanel(); } }, 'Zurück zum Ausschnitt'), h('ul', {}, group.map((o) => row(o))));
  } else {
    const off = filtering() ? objects.filter((o) => isPlace(o) && matches(o) && !shown(o) && !state.load[o.s]) : [];
    const offKinds = [...new Set(off.map((o) => o.k))];
    parts.push(...waiting);
    if (state.wareFailed) { title = 'Handelsorte nicht geladen'; } else if (state.ware) {
      const hits = objects.filter((o) => isPlace(o) && matches(o) && shown(o)).sort((a, b) => { const [p, q] = [offerRank(a), offerRank(b)]; return p[0] - q[0] || p[1] - q[1]; });
      title = `${hits.length} Orte ${state.ware.mode === 'sell' ? 'kaufen' : 'verkaufen'} ${state.ware.w}`;
      if (hits.length) parts.push(h('p', { class: 'sm-dim' }, `${state.ware.mode === 'sell' ? 'Höchster' : 'Niedrigster'} Preis zuerst, aUEC je SCU, alle Systeme.`), h('ul', {}, hits.map((o) => row(o))));
      else if (!loading.length) parts.push(h('p', { class: 'empty-state' }, 'Kein Signal: kein Ort passt zu allen Filtern.'));
    } else {
      const places = [...last.seen, ...last.behind].filter((o) => isPlace(o) && (!filtering() || matches(o)));
      const extras = EXTRA.filter((x) => !x.ref && here && (x.s === here.id || x.b === here.id) && (!filtering() || matches(x)));
      title = state.at ? `${places.length} ${places.length === 1 ? 'Ort' : 'Orte'} im Ausschnitt` : '3 Systeme';
      const bodies = last.seen.filter((o) => !isPlace(o) && o.id !== state.at && o.k !== 'star');
      if (bodies.length) parts.push(section0(state.at ? 'Himmelskörper' : 'Systeme', bodies.map((o) => row(o))));
      for (const k of Object.keys(KINDS)) {
        const list = places.filter((o) => o.k === k).sort((a, b) => behind.has(a.id) - behind.has(b.id) || a.n.localeCompare(b.n, 'de'));
        if (list.length) parts.push(section0(KINDS[k].many, list.map((o) => row(o, { behind: behind.has(o.id) }))));
      }
      if (extras.length) parts.push(section0('Ohne Marker auf der Karte', extras.map((o) => row(o))));
      if (filtering() && !places.length && !extras.length && !bodies.some((b) => placesUnder(b).length)) parts.push(h('p', { class: 'empty-state' }, 'Kein Signal: hier passt kein Ort zu allen Filtern.'));
    }
    if (off.length) parts.push(h('p', { class: 'sm-note' }, `${off.length} weitere Treffer in ausgeschalteten Arten: `, link('Einblenden', () => { for (const k of offKinds) state.kinds[k] = true; set({}); })));
  }
  $('list-title').textContent = title;
  $('sheet-title').textContent = title;
  $('panel').dataset.size = state.panel;
  $('sheet').setAttribute('aria-expanded', String(state.panel !== 'peek'));
  body.replaceChildren(...parts);
  body.scrollTop = scroll;
}

$('sheet').addEventListener('click', () => { state.panel = { peek: 'half', half: 'full', full: 'peek' }[state.panel]; renderPanel(); });
$('search').addEventListener('input', (e) => { state.query = e.target.value.trim(); if (state.query.length > 1 && state.panel === 'peek') state.panel = 'half'; renderPanel(); });

/* The prototype's own bar */

const id = (name) => byName(name).id;
const scene = (group0, sceneId, name, more) => ({ group: group0, id: sceneId, name, more });
const SCENES = [
  scene('Ortsdetails', 'lorville', 'Voller Ort: Lorville', { sel: id('Lorville') }),
  scene('Ortsdetails', 'amenities', '14 Ausstattungen: Checkmate (Pyro)', { sel: id('Checkmate') }),
  scene('Ortsdetails', 'trade', 'Handel: zwei Terminals', { sel: id('Lorville'), tab: 'trade' }),
  scene('Ortsdetails', 'shop', 'Laden mit 988 Artikeln', { sel: id('Lorville'), tab: 'shops', shop: `${id('Lorville')}-0` }),
  scene('Ortsdetails', 'stock', 'Bestand: sechs Abschnitte', { sel: id('Lorville'), tab: 'stock', mine: true, org: true }),
  scene('Ortsdetails', 'empty', 'Leerer Ort: The Grove', { sel: id('The Grove') }),
  scene('Ortsdetails', 'planet', 'Planet: Hurston', { at: id('Hurston'), bodyInfo: true }),
  scene('Ortsdetails', 'hidden', 'Lagerort ohne Marker', { sel: 'x-hidden', tab: 'stock' }),
  scene('Ortsdetails', 'gone', 'Ort nicht mehr im Spiel', { sel: 'x-gone' }),
  scene('Ortsdetails', 'live', 'Preise ändern sich beim Lesen', { sel: id('Lorville'), tab: 'trade', live: true }),
  scene('Suche und Filter', 'search', 'Suche: „hur“', { at: 'stanton', query: 'hur' }),
  scene('Suche und Filter', 'outside', 'Suche: Treffer außerhalb des Filters', { at: 'stanton', query: 'hur-l', equipment: ['Refinery'] }),
  scene('Suche und Filter', 'ware', 'Ware: Gold verkaufen', { at: 'stanton', ware: { w: 'Gold', mode: 'sell' } }),
  scene('Suche und Filter', 'warefail', 'Ware: Anfrage fehlgeschlagen', { at: 'stanton', ware: { w: 'Gold', mode: 'sell' }, wareFailed: true }),
  scene('Suche und Filter', 'offkinds', 'Treffer in ausgeschalteten Arten', { at: 'stanton', equipment: ['Commodity Trading - Freight Elevator'], kinds: { station: false, asteroid: false } }),
  scene('Suche und Filter', 'nomatch', 'Kein Treffer', { at: 'nyx', equipment: ['Refinery', 'Hospital', 'Garage', 'Commodity Trading - Loading Dock'] }),
  scene('Suche und Filter', 'panel', 'Filter offen, Bestand aus', { at: 'stanton', filterOpen: true }),
  scene('Suche und Filter', 'source', 'Nur Mein Lager, vom Planeten aus', { at: id('Hurston'), mine: true, onlyStock: true, source: 'my' }),
  scene('Messen', 'm2', 'Zwei Punkte, kein Schiff', { at: 'stanton', measure: ['Lorville', 'Area18'] }),
  scene('Messen', 'marc', 'Bogen auf Hurston', { at: id('Hurston'), measure: ['Lorville', "Maker's Point"], ship: 'cutlass' }),
  scene('Messen', 'm10', 'Kette mit zehn Punkten', { at: 'stanton', measure: ['Lorville', 'Everus Harbor', 'HUR-L1 Green Glade Station', 'Seraphim Station', 'Orison', 'Grim HEX', 'Baijini Point', 'Area18', 'Port Tressler', 'New Babbage'], ship: 'cutlass' }),
  scene('Messen', 'mgate', 'Über Systeme', { at: null, measure: ['Area18', 'Levski'], ship: 'cutlass' }),
  scene('Messen', 'mavoid', 'Umweg: Gemiedenes beachten an', { at: null, measure: ['Area18', 'Levski'], ship: 'cutlass', avoid: true }),
  scene('Messen', 'mbig', 'Nicht erreichbar: Hull E', { at: 'stanton', measure: ['Area18', 'Levski'], ship: 'hulle' }),
  scene('Messen', 'mest', 'Geschätzt', { at: 'pyro', measure: ['Checkmate', 'x-orbit'], ship: 'cutlass' }),
  scene('Messen', 'munk', 'Unbekannt', { at: 'stanton', measure: ['Lorville', 'Area18', 'x-nopos'], ship: 'cutlass' }),
  scene('Messen', 'mfail', 'Berechnung fehlgeschlagen', { at: 'stanton', measure: ['Lorville', 'Area18'], ship: 'cutlass', calcFailed: true }),
  scene('Messen', 'mfilter', 'Punkt, den der Filter nähme', { at: 'stanton', measure: ['HUR-L1 Green Glade Station', 'Wikelo Emporium Dasi Station'], ship: 'cutlass', equipment: ['Refinery'] }),
  scene('Route', 'rnear', 'Ein System, „1 · 5“ an einem Ort', { route: 'near' }),
  scene('Route', 'rarc', 'Bogen und Rückweg an Hurston', { route: 'near', at: id('Hurston') }),
  scene('Route', 'rfar', 'Drei Systeme: Überblick', { route: 'far' }),
  scene('Route', 'rgate', 'Drei Systeme: Stanton', { route: 'far', at: 'stanton' }),
  scene('Route', 'rpyro', 'Stopp ohne Position: Pyro', { route: 'far', at: 'pyro' }),
  scene('Route', 'flight', 'Flug: unterwegs', { route: 'near', flight: { at: 2, under: true, open: 0 } }),
  scene('Route', 'flightstop', 'Flug: am Stopp, 3 Ladeaufträge', { route: 'near', flight: { at: 2, under: false, open: 3 } }),
  scene('Route', 'reader', 'Flug: nur ansehen', { route: 'near', flight: { at: 2, under: true, open: 0 }, reader: true }),
  scene('Route', 'ended', 'Flug beendet', { route: 'near', flight: { at: 4, under: false, ended: true } }),
  scene('Route', 'rmeasure', 'Messen, Route tritt zurück', { route: 'near', measure: ['Area18', 'Port Tressler'], ship: 'cutlass' }),
  scene('Route', 'rchanged', 'Route geändert', { route: 'mission', routeState: 'changed' }),
  scene('Route', 'rmissing', 'Route nicht gefunden', { at: 'stanton', notice: 'noroute' }),
  scene('Route', 'roff', 'Routenplaner abgeschaltet', { at: 'stanton', notice: 'off' }),
  scene('Zustände', 'loading', 'Suche, Pyro lädt noch', { at: 'stanton', query: 'station', load: { pyro: 'loading' } }),
  scene('Zustände', 'failed', 'Pyro nicht geladen', { at: null, load: { pyro: 'failed' } }),
  scene('Zustände', 'changed', 'Neue Kartendaten', { sel: id('Lorville'), notice: 'changed' }),
  scene('Zustände', 'limited', 'Zu viele Anfragen', { sel: id('Lorville'), tab: 'stock', mine: true, limited: true }),
  scene('Zustände', 'missing', 'Ort nicht gefunden', { at: null, notice: 'missing' }),
  scene('Andere Seiten', 'links', 'Kartenzeichen auf anderen Seiten', { at: 'stanton', page: 'links' }),
  scene('Andere Seiten', 'minis', 'Kleine Karte in den Routenseiten', { at: 'stanton', page: 'minis' }),
  scene('Andere Seiten', 'flightpage', 'Kleine Karte in der Flugansicht', { route: 'near', flight: { at: 1, under: false, open: 3 }, page: 'flight' }),
];

let liveTimer = 0;
/** Puts the page into one of the prepared states. */
function play(sceneId) {
  const { more: m } = SCENES.find((x) => x.id === sceneId);
  clearInterval(liveTimer);
  group = null;
  const o = m.sel && byId.get(m.sel);
  Object.assign(state, {
    scenario: sceneId, kinds: { ...m.kinds }, equipment: new Set(m.equipment || []), mine: !!m.mine, org: !!m.org, onlyStock: !!m.onlyStock, source: m.source || null, ware: m.ware || null,
    query: m.query || '', filterOpen: !!m.filterOpen, layersOpen: false, listOpen: !!m.query || !!m.ware, bodyInfo: !!m.bodyInfo, tab: m.tab || 'info', shop: m.shop || null, itemQuery: '', shown: 60, terminal: 0, bump: 0,
    measure: m.measure ? { points: m.measure.map((n) => byName(n)?.id || n), ship: m.ship || null } : null, avoid: !!m.avoid, calcFailed: !!m.calcFailed,
    route: m.route || null, showRoute: true, flight: m.flight ? { ...m.flight } : null, reader: !!m.reader, routeState: m.routeState || null,
    load: { ...m.load }, notice: m.notice || null, limited: !!m.limited, wareFailed: !!m.wareFailed, page: m.page || null, panel: innerWidth < 768 && (m.measure || m.route) ? 'peek' : 'half',
  });
  $('search').value = state.query;
  const at = 'at' in m ? m.at : o ? homeOf(o) : m.route && new Set(ROUTES[m.route].stops.map((x) => x.o.s)).size > 1 ? null : 'stanton';
  state.at = undefined;
  go(at, m.sel || null);
  state.bodyInfo = !!m.bodyInfo;
  if (m.live) liveTimer = setInterval(() => { state.bump += 1; renderDetail(); }, 4000);
  renderBars();
}

function renderProto() {
  const groups = [...new Set(SCENES.map((x) => x.group))];
  $('proto').replaceChildren(
    h('strong', {}, 'PROTOTYP'),
    h('select', { 'aria-label': 'Szene', onchange: (e) => play(e.target.value) }, h('option', { value: '', disabled: true, selected: !state.scenario }, 'Szene wählen …'), groups.map((g) => h('optgroup', { label: g }, SCENES.filter((x) => x.group === g).map((x) => h('option', { value: x.id, selected: x.id === state.scenario }, x.name))))),
    ...Object.entries(VIEW_OPTIONS).map(([k, o]) => h('label', {}, `${o.label} `, h('select', { onchange: (e) => { state[k] = e.target.value; renderBars(); redraw(); } }, Object.entries(o.values).map(([v, t]) => h('option', { value: v, selected: v === state[k] }, t))))));
}

addEventListener('resize', () => { redraw(); if (state.page) renderPages(); });
addEventListener('hashchange', () => { readHash(); renderBars(); redraw(); });
new ResizeObserver(redraw).observe(stage);
state.panel = 'half';
for (const v of Object.values(VARIANTS)) v.enter();
readHash();
renderBars();
if (state.variant === 'M') renderSpecimen();
redraw();
