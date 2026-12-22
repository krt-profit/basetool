/* PROTOTYPE. Pieces of other pages that lead to the map, and the flight view that lies over it. */

/** Draws a control symbol the design system does not have yet. */
function own(name) {
  const paths = {
    ruler: 'M3 16L16 3L21 8L8 21ZM7 12L9.5 14.5M10 9L12 11M13 6L15.5 8.5',
    layers: 'M12 3L21 8L12 13L3 8ZM3 12L12 17L21 12M3 16L12 21L21 16',
    route: 'M5 19A2 2 0 1 0 5.01 19M19 5A2 2 0 1 0 19.01 5M7 19H15A3.5 3.5 0 0 0 15 12H9A3.5 3.5 0 0 1 9 5H17',
    map: 'M12 12m-8.5 0a8.5 3.6 0 1 0 17 0a8.5 3.6 0 1 0 -17 0M12 12m-2.6 0a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0M18 5.5v3M16.5 7h3',
  };
  return s('svg', { class: 'krt-icon', viewBox: '0 0 24 24', 'aria-hidden': 'true' }, s('path', { d: paths[name], fill: 'none', stroke: 'currentColor', 'stroke-width': 2, 'stroke-linejoin': 'round', 'stroke-linecap': 'round' }));
}

/** The shared jump behind a place name. */
function mapLink(name, tab = 'info') {
  const o = byName(name);
  return h('button', { type: 'button', class: 'sm-maplink', 'aria-label': `${name} auf der Sternenkarte zeigen`, title: `${name} auf der Sternenkarte zeigen`, onclick: () => { state.page = null; go(homeOf(o)); select(o); set({ tab }); } }, own('map'));
}

const placeName = (name, tab) => h('span', { class: 'sm-placename' }, name, mapLink(name, tab));

/** Shows a route's small map, one field per system in flight order. */
function mini(key) {
  const systems = [...new Set(ROUTES[key].stops.length ? [ROUTES[key].stops[0].o.s, ...legsOf(ROUTES[key]).flatMap((w) => w.systems)] : [])];
  const box = h('div', { class: `sm-mini sm-mini--${systems.length}` });
  const fill = () => box.replaceChildren(...systems.map((id) => {
    const across = Math.max(1, Math.min(systems.length, Math.floor((box.clientWidth + 8) / 308)));
    const wide = systems.length > 1 && innerWidth < 768 ? box.clientWidth * 0.84 : (box.clientWidth - 8 * (across - 1)) / across;
    const tall = systems.length > across ? 132 : 190;
    return h('button', { type: 'button', class: 'sm-mini__field', 'aria-label': `Route in ${byId.get(id).n} auf der Sternenkarte öffnen`, onclick: () => { state.page = null; openRoute(key); go(id); } }, smallMap(key, id, Math.round(wide) - 2, tall), h('span', {}, byId.get(id).n));
  }));
  requestAnimationFrame(fill);
  return box;
}

const card = (title, note, ...content) => h('section', { class: 'sm-pagecard' }, h('h2', {}, title), note ? h('p', { class: 'sm-dim' }, note) : null, h('div', { class: 'sm-pagecard__body' }, ...content));
const dataTable = (heads, rows) => h('div', { class: 'hud-scroll' }, h('table', { class: 'data-table data-table--compact' }, h('thead', {}, h('tr', {}, heads.map((t) => h('th', {}, t)))), h('tbody', {}, rows.map((r) => h('tr', {}, r.map((c) => h('td', {}, c)))))));

function linksPage() {
  return [
    card('Mein Lager', 'Ein Lager-Baum: das Zeichen steht hinter dem Ortsnamen und öffnet „Bestand“.',
      h('ul', { class: 'sm-tree' },
        h('li', { class: 'sm-tree__group' }, h('span', {}, '▾ Gold'), h('strong', {}, '100 SCU')),
        h('li', {}, placeName('Lorville', 'stock'), h('strong', {}, '100 SCU')),
        h('li', { class: 'sm-tree__group' }, h('span', {}, '▾ Laranite'), h('strong', {}, '96 SCU')),
        h('li', {}, placeName('Area18', 'stock'), h('strong', {}, '32 SCU')),
        h('li', {}, h('span', { class: 'sm-placename' }, 'Freitext-Lager Alpha', h('small', { class: 'sm-dim' }, ' ohne Kartenobjekt, kein Zeichen')), h('strong', {}, '64 SCU')))),
    card('Raffinerieaufträge', 'Liste, öffnet „Bestand“.', dataTable(['Auftrag', 'Raffinerie', 'Status'], [['Quantanium, Beryl', placeName('Lorville', 'stock'), chip('läuft', 'info')], ['Laranite', placeName('HUR-L1 Green Glade Station', 'stock'), chip('abholbereit', 'success')]])),
    card('Materialseite: Laranite', 'Zwei Links über den Terminals, jede Terminalzeile öffnet „Handel“.',
      h('p', { class: 'sm-matlinks' }, h('button', { type: 'button', class: 'btn btn-ghost btn-sm', onclick: () => jumpWare('sell') }, own('map'), 'Verkaufsorte auf der Karte'), h('button', { type: 'button', class: 'btn btn-ghost btn-sm', onclick: () => jumpWare('buy') }, own('map'), 'Kauforte auf der Karte')),
      dataTable(['Terminal', 'Verkauf', 'Alter'], [[placeName('Lorville', 'trade'), '2.940', 'gestern'], [placeName('Area18', 'trade'), '2.915', 'vor 5 Std.'], [placeName('Grim HEX', 'trade'), '2.870', 'vor 3 Tagen']])),
    card('Schnellzugriff (Strg+K)', 'Neuer Typ „Ort“, auch mit „ort:“.', h('ul', { class: 'sm-lines sm-quick' }, [['Lorville', 'Landezone · Stanton › Hurston'], ['Everus Harbor', 'Station · Stanton › Hurston'], ['Area18', 'Terminal: Zentrales Handelsbüro']].map(([n, t]) => h('li', {}, h('button', { type: 'button', class: 'sm-line', onclick: () => { state.page = null; select(byName(n)); } }, listSymbol(byName(n)), h('span', { class: 'sm-line__main' }, n, h('small', {}, t)), chip('Ort')))))),
  ];
}

function jumpWare(mode) { Object.assign(state, { page: null, ware: { w: 'Laranite', mode }, selected: null }); go('stanton'); }

const openBig = (key, more) => plain('Auf der Sternenkarte', () => { state.page = null; openRoute(key, more); });

function minisPage() {
  return [
    card('Routenplaner: Ergebnis', 'Ein System, ein Feld.', h('p', {}, h('strong', {}, 'Vorschlag 1 · 214.000 aUEC'), ' · 5 Stopps · 38 Min.'), mini('near'), openBig('near')),
    card('Seite einer gespeicherten Route', 'Drei Systeme, ein Feld je System in Flugreihenfolge.', mini('far'), openBig('far')),
    card('Einsatzplan: Route des Konvois', 'Im aufgeklappten Plan.', h('details', { open: true }, h('summary', {}, 'Konvoi Nachtschicht · Plan 2 · verbindlich'), mini('mission')), openBig('mission')),
  ];
}

/** The flight view over the map: its small map and the loading jobs. */
function flightPage() {
  const route = ROUTES[state.route] || ROUTES.near;
  const f = state.flight || { at: 0, open: 3 };
  const x = route.stops[f.at];
  return [card(`Flug · ${route.name}`, 'Die Flugansicht liegt über der Karte. Schließen führt zur Karte zurück.', mini(state.route || 'near'),
    h('h3', {}, `Stopp ${f.at + 1} von ${route.stops.length}: ${x.o.n}`),
    h('ul', { class: 'sm-jobs' }, [1, 2, 3].map((i) => h('li', {}, h('label', {}, h('input', { type: 'checkbox', checked: i > f.open, onchange: (e) => { f.open += e.target.checked ? -1 : 1; } }), h('span', {}, i === 1 ? 'Verkauf: 20 SCU Agricium à 2.780' : i === 2 ? 'Kauf: 12 SCU Laranite à 2.610' : 'Kauf: 8 SCU Laranite à 2.640'))))),
    h('button', { type: 'button', class: 'btn btn--cta', onclick: () => { state.page = null; if (state.flight) { f.open = 0; stepFlight(1); } renderBars(); } }, 'Stopp erledigt'))];
}

function renderPages() {
  const box = $('pages');
  document.body.dataset.page = state.page || '';
  if (!state.page) { box.replaceChildren(); return; }
  box.replaceChildren(h('div', { class: 'sm-pagehead' }, h('strong', {}, { links: 'Ausschnitte anderer Seiten', minis: 'Kleine Karte in den Routenseiten', flight: 'Flugansicht' }[state.page]), button('Schließen', 'close', () => set({ page: null }))), h('div', { class: 'sm-pagegrid' }, { links: linksPage, minis: minisPage, flight: flightPage }[state.page]()));
}
