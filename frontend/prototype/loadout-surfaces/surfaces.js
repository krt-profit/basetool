/** The surfaces around the read view: share page, mission, unit tab, member hangar and the admins' reports. */

/** @param {string} name @param {number} size @param {string} [acq] @param {number[]} [q] @returns {any} */
function entry(name, size, acq = 'purchased', q = []) { return { item: partId(name, size), acq, q }; }

/** @param {string} id @param {string} name @param {Record<string, any>} entries @param {object} [more] @returns {any} */
function foreign(id, name, entries, more = {}) { return { ...structuredClone(DEFAULT), id, name, entries, ...more }; }

const PANTHER = 'CF-337 Panther Repeater';
/** Loadouts of other members. */
const OTHERS = {
  titan: foreign('o1', 'Leise und schnell', {
    'hardpoint_shield_generator_left': entry('FR-66', 1, 'crafted', [500, 700, 760]),
    'hardpoint_shield_generator_right': entry('FR-66', 1),
    'hardpoint_quantum_drive': entry('Atlas', 1),
    'hardpoint_weapon_gun_class1_left_wing/hardpoint_class_2': entry(PANTHER, 3),
    'hardpoint_weapon_gun_class1_right_wing/hardpoint_class_2': entry(PANTHER, 3),
  }, { active: true, paint: 'Avenger Nightbreak Livery' }),
  polaris: foreign('o2', 'Wall of Fire', {
    'hardpoint_turret_top_left/hardpoint_weapon_left_upper/hardpoint_class_2': entry('CF-447 Rhino Repeater', 4, 'crafted', [500, 820, 790]),
  }, { active: true }),
};

/** Units of the mission. */
const UNITS_M = [
  { id: 'falke', name: 'Falke', ship: 'titan', owner: 'Vantage', mine: true, crew: ['Vantage|Pilot'] },
  { id: 'hammer', name: 'Hammer', ship: 'polaris', owner: 'Rook', lo: OTHERS.polaris, crew: ['Rook|Pilot', 'Juno|Gunner', 'Brandt|Gunner', 'Sable|Engineer'] },
  { id: 'distel', name: 'Distel', ship: 'titan', owner: 'Kestrel', lo: null, crew: ['Kestrel|Pilot'] },
  { id: 'lotse', name: 'Lotse', typeOnly: 'Drake Cutlass Black', crew: ['Moth|Pilot'] },
];
const MINE = { choice: '' };

/** Ship types of the unit tab with their owners. */
const TREE = [
  { ship: 'titan', maker: 'Aegis Dynamics', type: 'Avenger Titan', owners: [{ n: 'Kestrel', fit: false, loc: 'Orison', lo: null }, { n: 'Moth', fit: true, loc: 'Area18', lo: OTHERS.titan }, { n: 'Vantage', fit: true, loc: 'Area18', lo: STORE.titan[0] }] },
  { ship: 'polaris', maker: 'Roberts Space Industries', type: 'Polaris', owners: [{ n: 'Rook', fit: true, loc: 'Levski', lo: OTHERS.polaris }] },
];
const UNFOLDED = new Set(['titan', 'polaris']);

/** The member an admin looks at. */
const MEMBER = { name: 'Moth', banned: false, ships: [
  { ship: 'titan', name: 'Stiller Gast', los: [{ ...structuredClone(OTHERS.titan), share: 'R7KQ2M9XPD', link: 'https://www.erkul.games/s/Pq7LmZ' }, foreign('o3', 'Nur für den Transport', { 'hardpoint_weapon_missilerack_right_wing/missile_02_attach': { item: null, acq: 'unknown', q: [] } })] },
  { ship: 'polaris', name: 'RSI Polaris', los: [] },
] };

/** Reports of shared loadouts. */
const REPORTS = [
  { id: 1, name: 'Staffel ALP ist unfähig', now: 'Leise und schnell', type: 'Avenger Titan', owner: 'Moth', by: 'Juno', at: 'heute, 13:20', text: 'Beleidigt eine ganze Staffel.', running: true, more: 2 },
  { id: 2, name: 'Test 123', now: null, type: 'Polaris', owner: 'Rook', by: 'Brandt', at: 'gestern, 21:04', text: '', running: false, more: 0 },
];
const BANS = [{ n: 'Sable', by: 'Vantage', at: '14.12.2026' }];

/** @param {string} code @returns {string} the code in groups of four */
function groups(code) { return code.replace(/(.{4})(?=.)/g, '$1-'); }

/** @returns {boolean} whether the viewer may read loadouts in this mission */
function inCircle() { return ['participant', 'manager'].includes(param('role', 'participant')) && param('state', 'normal') !== 'finished'; }

/** @returns {any} the loadout shown for the viewer's own assigned ship */
function mineLoadout() { return STORE.titan.find((l) => l.id === MINE.choice) || STORE.titan.find((l) => l.active) || null; }

/** @param {any} u @returns {any} */
function unitLoadout(u) { return u.mine ? mineLoadout() : u.lo; }

/**
 * Finds what an open read view shows.
 * @param {string} key
 * @returns {{ship: string, lo: any, audience: 'owner'|'circle'|'share'|'admin', title: string, sub: string, back: string, member?: any}|null}
 */
function contextOf(key) {
  const [kind, a, b] = key.split(':');
  if (kind === 'm') {
    const u = UNITS_M.find((x) => x.id === a);
    if (!u?.ship) return null;
    return { ship: u.ship, lo: unitLoadout(u), audience: 'circle', title: `${u.name} · ${SHIP[u.ship].type}`, sub: `Schiff von ${u.owner}, Einsatz „Konvoischutz Pyro“`, back: 'Konvoischutz Pyro' };
  }
  if (kind === 'u') {
    const o = TREE.find((t) => t.ship === a).owners[Number(b)];
    return { ship: a, lo: o.lo, audience: 'circle', title: `${SHIP[a].type} von ${o.n}`, sub: 'Aktives Loadout', back: 'Org-Einheit ALP' };
  }
  const s = MEMBER.ships.find((x) => x.ship === a);
  const lo = s.los.find((l) => l.id === R.lo) || s.los.find((l) => l.active) || s.los[0] || null;
  return { ship: a, lo, audience: 'admin', title: `${s.name} · Loadouts`, sub: `${SHIP[a].type} von ${MEMBER.name}`, back: `Hangar von ${MEMBER.name}`, member: s };
}

/** @param {any} ctx @returns {string} the admin's switcher and actions above the read view */
function adminHead(ctx) {
  if (!ctx.member) return '';
  if (!ctx.lo) return '<p class="alert alert-info">Dieses Schiff hat keine Loadouts.</p>';
  const lo = ctx.lo;
  return `<div class="lo-tabs" role="group" aria-label="Loadouts dieses Schiffs">${ctx.member.los.map((l) => `<button type="button" class="lo-tab${l.id === lo.id ? ' is-active' : ''}" data-act="admin-lo" data-id="${l.id}"><span>${esc(l.name)}</span>${l.active ? '<span class="chip chip--success">Aktiv</span>' : ''}${l.share ? '<span class="chip chip--info">Geteilt</span>' : ''}</button>`).join('')}</div>
    <div class="lr-admin"><span class="lo-facts">Gespeichert mit Build ${lo.build}.${lo.link ? ` <a href="${esc(lo.link)}" target="_blank" rel="noopener noreferrer">Erkul-Build ${ic('external-link')}</a>` : ''} Private Notizen siehst du nicht.</span><span class="lo-actions">${lo.share ? '<button type="button" class="btn btn-ghost btn-xs" data-act="admin-unshare">Freigabe beenden</button>' : ''}<button type="button" class="btn btn-quiet-danger btn-xs" data-act="admin-delete">${ic('trash')} <span>Loadout löschen</span></button></span></div>`;
}

/** @param {string} key @returns {string} the read view with what stands above it */
function readBody(key) { const ctx = contextOf(key); return ctx ? `${adminHead(ctx)}${ctx.member && !ctx.lo ? '' : readView(ctx)}` : ''; }

/** @param {string} key @returns {string} the read view as a page of its own */
function readPage(key) {
  const ctx = contextOf(key);
  return `${pageHead({ eyebrow: ctx.back, back: true, title: ctx.title })}<p class="lo-subtitle">${esc(ctx.sub)}</p>${readBody(key)}`;
}

/**
 * Returns the line that leads to a loadout.
 * @param {string} key
 * @param {string} ship
 * @param {any} lo
 * @returns {string}
 */
function loadoutLine(key, ship, lo) {
  const { v, stale } = sums(ship, lo, 'circle');
  const open = param('variant', 'D') === 'B';
  const isOpen = R.key === key;
  const text = lo ? 'Loadout' : 'Kein aktives Loadout';
  return `<button type="button" class="ls-line" data-act="read" data-key="${key}"${open ? ` aria-expanded="${isOpen}"` : ''}>${ic(open ? (isOpen ? 'chevron-down' : 'chevron-right') : 'gear')}<span class="ls-line__t">${text}</span><span class="ls-line__v">DPS <strong>${num(v.dps)}</strong></span><span class="ls-line__v">Schild <strong>${num(v.shield)}</strong></span>${stale ? '<span class="chip chip--warning">Teile veraltet</span>' : ''}</button>`;
}

/** @param {string} key @returns {string} the read view unfolded in place, for variant B */
function inline(key) { return param('variant', 'D') === 'B' && R.key === key ? `<div class="ls-inline">${readBody(key)}</div>` : ''; }

/** @returns {string} the owner's choice for this mission */
function choiceField() {
  const act = STORE.titan.find((l) => l.active);
  return `<div class="ls-choice"><label for="choice">Mein Loadout für diesen Einsatz</label><select id="choice" data-input="choice"><option value="">Das aktive${act ? ` (${esc(act.name)})` : ''}</option>${STORE.titan.map((l) => `<option value="${l.id}"${l.id === MINE.choice ? ' selected' : ''}>${esc(l.name)}</option>`).join('')}</select><span class="form-hint">Leitung und Teilnehmer sehen Teile, Qualitäten und Werte. Name, Notizen und Herkunft sehen sie nicht.</span></div>`;
}

/** @returns {string} the mission with its crew board */
function missionPage() {
  const manager = param('role', 'participant') === 'manager';
  const circle = inCircle();
  const finished = param('state', 'normal') === 'finished';
  const v = param('variant', 'D');
  const table = circle && (v === 'C' || v === 'D');
  const tab = table ? param('mtab', v === 'C' ? 'loadouts' : 'crew') : 'crew';
  const tabs = `<nav class="tab-nav" aria-label="Einsatz"><a href="#" class="tab">Übersicht</a><a href="#" class="tab${tab === 'crew' ? ' active' : ''}" data-act="mtab" data-tab="crew">Teilnehmer &amp; Einheiten</a>${table ? `<a href="#" class="tab${tab === 'loadouts' ? ' active' : ''}" data-act="mtab" data-tab="loadouts">Loadouts <span class="tab-count">3</span></a>` : ''}<a href="#" class="tab">Finanzen &amp; Auszahlung</a></nav>`;
  const person = (c) => { const [n, job] = c.split('|'); return `<div class="person-row"><span class="status-dot status-dot--on"></span><div class="row-main"><div class="row-line1"><span class="person-name">${n}</span>${unitBadge('ALP')}</div></div><span class="crew-jobs-static">${job}</span></div>`; };
  const unit = (u, i) => {
    const key = `m:${u.id}`;
    const body = u.ship && circle && v !== 'C' ? `<div class="ls-unit">${loadoutLine(key, u.ship, unitLoadout(u))}${u.mine ? choiceField() : ''}${inline(key)}</div>` : '';
    return `<div class="kpanel unit-panel mission-unit-box unit-color-${i}${R.key === key && v === 'B' ? ' ls-wide' : ''}"><div class="kpanel-head"><span class="uname"><span>${u.name}</span> <small>— ${u.typeOnly ? `${u.typeOnly} <span class="chip chip--muted chip-xs">nur Typ</span>` : SHIP[u.ship].type}${u.owner ? ` · ${u.owner}` : ''}</small></span><span class="unit-head-actions"><span class="ucount">${u.crew.length} an Bord</span>${manager ? `<button type="button" class="btn btn-ghost btn-icon" title="Bearbeiten" aria-label="Bearbeiten">${ic('edit')}</button><button type="button" class="btn btn-quiet-danger btn-icon" title="Löschen" aria-label="Löschen">${ic('trash')}</button>` : ''}</span></div>${body}<div class="drop-zone">${u.crew.map(person).join('')}</div></div>`;
  };
  const fleet = () => `<section class="list-panel"><p class="form-hint">Die Loadouts der zugeteilten Schiffe. Sichtbar für Leitung und Teilnehmer, bis der Einsatz endet.</p><div class="card card--flush"><div class="table-responsive"><table class="data-table data-table--stack"><thead><tr><th>Einheit</th><th class="num">DPS</th><th class="num">Schild</th><th class="num">Raketenschaden</th><th class="num">Quantumtempo</th><th class="num">Fracht</th></tr></thead><tbody>${UNITS_M.filter((u) => u.ship).map((u) => {
    const lo = unitLoadout(u); const { v: x, stale } = sums(u.ship, lo, 'circle');
    return `<tr><td><button type="button" class="ln-linkbtn" data-act="read" data-key="m:${u.id}">${u.name}</button> ${lo ? '' : '<span class="chip chip--muted">Kein aktives Loadout</span>'}${stale ? '<span class="chip chip--warning">Teile veraltet</span>' : ''}<span class="cell-sub">${SHIP[u.ship].type} · ${u.owner}</span></td><td class="num" data-label="DPS">${num(x.dps)}</td><td class="num" data-label="Schild">${num(x.shield)}</td><td class="num" data-label="Raketenschaden">${num(x.missileDmg)}</td><td class="num" data-label="Quantumtempo">${num(x.qspeed || 0)} <small>km/s</small></td><td class="num" data-label="Fracht">${num(CAT.ships[u.ship].scu)} <small>SCU</small></td></tr>`;
  }).join('')}</tbody></table></div></div>${v === 'C' ? `<div class="card ls-choicecard">${choiceField()}</div>` : ''}</section>`;
  return `${pageHead({ eyebrow: 'Einsätze', back: true, title: 'Konvoischutz Pyro', actions: `<span class="status-pill ${finished ? 'status-completed' : 'status-active'}">${finished ? 'Abgeschlossen' : 'Läuft'}</span>` })}${tabs}
    ${tab === 'loadouts' ? fleet() : `<div class="sec-h"><h2>Crew-Planung</h2></div><div class="board"><div class="kpanel pool-panel"><div class="kpanel-head"><span>Ohne Einheit</span> <span class="ucount">1</span></div><div class="drop-zone">${person('Tarn|')}</div></div><div class="board-units">${UNITS_M.map(unit).join('')}</div></div>`}`;
}

/** @returns {string} the unit tab with its owner rows */
function unitPage() {
  const officer = param('role', 'officer') === 'officer';
  const rows = TREE.map((t) => {
    const open = officer && UNFOLDED.has(t.ship);
    const ready = t.owners.filter((o) => o.fit).length;
    const owners = open ? `<tbody class="hangar-tree__owners">${t.owners.map((o, i) => { const key = `u:${t.ship}:${i}`; const unfolded = inline(key); return `<tr class="hangar-tree__owner"><td><span class="hangar-tree__owner-name">${o.n}</span></td><td class="num hangar-tree__owner-gap"></td><td><div class="hangar-tree__owner-meta">${fitBadge(o.fit)}<span class="hangar-tree__owner-loc">${o.loc}</span>${loadoutLine(key, t.ship, o.lo)}</div></td></tr>${unfolded ? `<tr class="ls-inline-row"><td colspan="3">${unfolded}</td></tr>` : ''}`; }).join('')}</tbody>` : '';
    return `<tbody class="hangar-tree__group"><tr class="hangar-tree__row${open ? ' is-open' : ''}"><td><div class="hangar-tree__type"><span class="hangar-tree__toggle-slot">${officer ? `<button type="button" class="btn-icon hangar-tree__toggle" data-act="unfold" data-ship="${t.ship}" aria-expanded="${open}" aria-label="Besitzer zeigen">${ic('chevron-right')}</button>` : ''}</span><span class="hangar-tree__name"><span class="cell-title">${t.type}</span><span class="cell-sub">${t.maker}</span></span></div></td><td class="num hangar-tree__count">${t.owners.length}</td><td class="hangar-tree__fit"><div class="hangar-tree__fit-inner"><div class="meter hangar-tree__meter"><i class="meter__fill--success" style="width:${(ready * 100) / t.owners.length}%"></i></div><span class="hangar-tree__fit-text">${ready} von ${t.owners.length}</span></div></td></tr></tbody>${owners}`;
  }).join('');
  return `${pageHead({ eyebrow: 'Einsatz & Flotte', title: 'Hangar' })}<nav class="tab-nav hangar-tabs" aria-label="Hangar"><a href="#" class="tab" data-act="page" data-page="hangar"><span>Meine Schiffe</span></a><a href="#" class="tab active"><span>Org-Einheit ALP</span><span class="tab-count">4</span></a></nav>
    <section class="list-panel"><div class="card card--flush"><div class="table-responsive"><table class="data-table data-table--stack hangar-tree"><thead><tr><th>Schiffstyp</th><th class="num">Anzahl</th><th>Einsatzbereit</th></tr></thead>${rows}</table></div></div></section>`;
}

/** @returns {string} the member's hangar an admin sees */
function memberPage() {
  const v = param('variant', 'D');
  const rows = MEMBER.ships.map((s) => {
    const key = `a:${s.ship}`;
    const act = s.los.find((l) => l.active);
    const line = s.los.length ? `<span class="lo-entry"><button type="button" class="ln-linkbtn" data-act="read" data-key="${key}"${v === 'B' ? ` aria-expanded="${R.key === key}"` : ''}>${s.los.length} ${s.los.length === 1 ? 'Loadout' : 'Loadouts'}</button><span class="cell-sub">${act ? `aktiv: ${esc(act.name)}` : 'keines aktiv'}</span>${s.los.some((l) => l.share) ? '<span class="chip chip--info">Geteilt</span>' : ''}</span>` : '<span class="cell-sub">Keine Loadouts</span>';
    const unfolded = inline(key);
    return `<tr><td><div class="hangar-row__ship"><label class="hangar-row__pick"><input type="checkbox" aria-label="Auswählen"></label><span class="hangar-row__name"><span class="cell-title">${s.name}</span><span class="cell-sub">${SHIP[s.ship].type}</span>${line}</span></div></td><td class="hangar-cell-loc">Area18</td><td class="hangar-cell-ins"><span class="chip chip--primary">LTI</span></td><td class="cell-status">${fitBadge(true)}</td><td class="hangar-cell-unit">${unitBadge('ALP')}</td><td class="cell-actions"><button type="button" class="btn btn-ghost btn-icon" title="Bearbeiten" aria-label="Bearbeiten">${ic('edit')}</button></td></tr>${unfolded ? `<tr class="ls-inline-row"><td colspan="6">${unfolded}</td></tr>` : ''}`;
  }).join('');
  const ban = MEMBER.banned ? `<div class="alert alert-warning lo-share"><span><strong>Teilen gesperrt.</strong> ${MEMBER.name} kann weder Loadouts noch Handelsrouten per Code teilen.</span><button type="button" class="btn btn-outline btn-xs" data-act="unban">Sperre aufheben</button></div>` : '';
  return `${pageHead({ eyebrow: 'Mitglieder', back: true, title: `Hangar von ${MEMBER.name}`, actions: `${MEMBER.banned ? '' : `<button type="button" class="btn btn-quiet-danger" data-act="ban" data-name="${MEMBER.name}">${ic('shield')} <span>Teilen sperren</span></button>`}<button type="button" class="btn btn--cta">${ic('plus')} <span>Schiff hinzufügen</span></button>` })}
    <nav class="tab-nav" aria-label="Mitglied"><a href="#" class="tab">Stammdaten</a><a href="#" class="tab active">Hangar</a><a href="#" class="tab">Inventar</a><a href="#" class="tab">Blueprints</a></nav>
    <div class="alert alert-info">Jede Änderung wird dem Mitglied mitgeteilt.</div>${ban}
    <section class="list-panel"><div class="card card--flush"><div class="table-responsive"><table class="data-table data-table--stack hangar-table"><thead><tr><th>Schiff</th><th>Standort</th><th>Versicherung</th><th class="cell-status">Status</th><th>Einheit</th><th class="cell-actions"><span class="visually-hidden">Aktion</span></th></tr></thead><tbody>${rows}</tbody></table></div></div></section>`;
}

/** @returns {string} the member's own hangar with the way to a code */
function hangarPage() {
  const row = (s) => { const a = STORE[s.key].find((l) => l.active); const n = STORE[s.key].length; return `<tr><td><div class="hangar-row__ship"><label class="hangar-row__pick"><input type="checkbox" aria-label="Auswählen"></label><span class="hangar-row__name"><span class="cell-title">${s.name}</span><span class="cell-sub">${s.type}</span><span class="lo-entry">${ic('gear')} <button type="button" class="ln-linkbtn">${esc(a?.name || 'Standard-Loadout')}</button>${n > 1 ? `<span class="cell-sub">+${n - 1} weitere</span>` : ''}</span></span></div></td><td class="hangar-cell-loc">${s.loc}</td><td class="cell-status">${fitBadge(s.fitted)}</td><td class="hangar-cell-unit">${unitBadge(s.unit)}</td></tr>`; };
  return `${pageHead({ eyebrow: 'Einsatz & Flotte', title: 'Hangar', actions: `<button type="button" class="btn btn-ghost" data-act="code">${ic('login')} <span>Code öffnen</span></button><button type="button" class="btn btn-ghost">${ic('upload')} <span>Schiffsliste importieren</span></button><button type="button" class="btn btn--cta">${ic('plus')} <span>Schiff hinzufügen</span></button>` })}
    <nav class="tab-nav hangar-tabs" aria-label="Hangar"><a href="#" class="tab active"><span>Meine Schiffe</span><span class="tab-count">2</span></a><a href="#" class="tab" data-act="page" data-page="unit"><span>Org-Einheit ALP</span></a></nav>
    <section class="list-panel"><div class="card card--flush"><div class="table-responsive"><table class="data-table data-table--stack hangar-table"><thead><tr><th>Schiff</th><th>Standort</th><th class="cell-status">Status</th><th>Einheit</th></tr></thead><tbody>${Object.values(SHIP).map(row).join('')}</tbody></table></div></div></section>`;
}

/** @param {string} title @param {string} text @returns {string} a page without a loadout */
function lostPage(title, text) {
  return `${pageHead({ eyebrow: 'Hangar', back: true, title: 'Code öffnen' })}<section class="hud-box ls-lost"><h2>${title}</h2><p>${text}</p><div class="form-group"><label for="code-in">Anderen Code öffnen</label><input id="code-in" maxlength="14" autocomplete="off" placeholder="R7KQ-2M9X-PD"></div><div class="lo-actions"><button type="button" class="btn btn--cta" data-act="code-go">Öffnen</button><button type="button" class="btn btn-ghost" data-act="page" data-page="hangar">Zum Hangar</button></div></section>`;
}

/** @returns {string} the page behind a share code */
function sharePage() {
  const st = param('state', 'normal');
  if (st === 'ended') return lostPage('Signal verloren', 'Dieser Code wurde beendet oder ist unbekannt.');
  if (st === 'dormant') return lostPage('Derzeit nicht verfügbar', 'Dieses Loadout ruht, weil sein Schiffstyp gerade nicht flugbereit ist oder Slot-Daten fehlen. Der Code bleibt gültig.');
  const admin = param('role', 'member') === 'admin';
  const ship = param('ship', 'titan');
  const lo = OTHERS[ship];
  const why = st === 'stale' ? 'Übernehmen geht erst wieder, wenn der Besitzer die veralteten Teile ersetzt hat.' : st === 'noship' ? `Du hast keinen ${SHIP[ship].type}. Du kannst das Loadout ansehen, aber nicht übernehmen.` : st === 'full' ? `${SHIP[ship].name} hat schon zehn Loadouts. Lösche eines, um dieses zu übernehmen.` : '';
  return `${pageHead({ eyebrow: 'Hangar', back: true, title: lo.name, actions: `<button type="button" class="btn btn-ghost" data-act="report">${ic('warning')} <span>Melden</span></button><button type="button" class="btn btn--cta" data-act="take"${why ? ' disabled aria-describedby="why"' : ''}>${ic('download')} <span>Übernehmen</span></button>` })}
    <p class="lo-subtitle">${SHIP[ship].type} · geteiltes Loadout, immer im aktuellen Stand</p>
    ${why ? `<p class="alert alert-${st === 'noship' ? 'info' : 'warning'}" id="why">${why}</p>` : ''}
    ${admin ? `<div class="alert alert-info lo-share"><span><strong>Nur für Admins:</strong> geteilt von <a href="#" data-act="page" data-page="member">Moth</a>, 2 offene Meldungen.</span><span class="lo-actions"><button type="button" class="btn btn-ghost btn-xs" data-act="end-share">Freigabe beenden</button><button type="button" class="btn btn-quiet-danger btn-xs" data-act="ban" data-name="Moth">Teilen sperren</button></span></div>` : ''}
    ${readView({ ship, lo, audience: 'share' })}`;
}

/** @returns {string} the admins' list of reports and sharing bans */
function reportsPage() {
  const tab = param('rtab', 'shares');
  const t = (k, l, n) => `<a href="#" class="tab${k === tab ? ' active' : ''}" data-act="rtab" data-tab="${k}">${l} <span class="tab-count">${n}</span></a>`;
  const shares = `<table class="data-table data-table--stack"><thead><tr><th>Gemeldeter Name</th><th>Besitzer</th><th>Meldung</th><th>Freigabe</th><th class="cell-actions"><span class="visually-hidden">Aktion</span></th></tr></thead><tbody>${REPORTS.map((r) => `<tr><td><span class="cell-title">${esc(r.name)}</span><span class="cell-sub">${r.type}${r.now && r.now !== r.name ? ` · heißt jetzt „${esc(r.now)}“` : ''}</span></td><td data-label="Besitzer"><a href="#" data-act="page" data-page="member">${r.owner}</a></td><td data-label="Meldung">${r.text ? esc(r.text) : '<span class="muted">Ohne Begründung</span>'}<span class="cell-sub">${r.by}, ${r.at}${r.more ? ` · ${r.more} weitere Meldungen` : ''}</span></td><td data-label="Freigabe">${r.running ? '<span class="chip chip--info">Läuft</span>' : '<span class="chip chip--muted">Beendet</span>'}</td><td class="cell-actions"><span class="lo-actions">${r.running ? `<button type="button" class="btn btn-ghost btn-xs" data-act="view-share">Ansehen</button><button type="button" class="btn btn-ghost btn-xs" data-act="end-share" data-id="${r.id}">Freigabe beenden</button>` : ''}<button type="button" class="btn btn-quiet-danger btn-xs" data-act="ban" data-name="${r.owner}">Teilen sperren</button><button type="button" class="btn btn-outline btn-xs" data-act="close-report" data-id="${r.id}">${ic('check')} <span>Erledigt</span></button></span></td></tr>`).join('') || '<tr><td colspan="5">Keine offenen Meldungen.</td></tr>'}</tbody></table>`;
  const bans = `<table class="data-table data-table--stack"><thead><tr><th>Mitglied</th><th>Gesperrt von</th><th>Seit</th><th class="cell-actions"><span class="visually-hidden">Aktion</span></th></tr></thead><tbody>${BANS.map((b, i) => `<tr><td><span class="cell-title">${b.n}</span></td><td data-label="Gesperrt von">${b.by}</td><td data-label="Seit">${b.at}</td><td class="cell-actions"><button type="button" class="btn btn-outline btn-xs" data-act="lift" data-id="${i}">Sperre aufheben</button></td></tr>`).join('') || '<tr><td colspan="4">Niemand ist gesperrt.</td></tr>'}</tbody></table>`;
  const values = '<table class="data-table data-table--stack"><thead><tr><th>Wert</th><th class="num">Basetool</th><th class="num">Im Spiel</th><th class="num">Meldungen</th><th>Status</th><th class="cell-actions"><span class="visually-hidden">Aktion</span></th></tr></thead><tbody><tr><td><span class="cell-title">Installierte Schildkapazität</span><span class="cell-sub">Avenger Titan · Build 4.10.201.48085 · Formelversion 2</span></td><td class="num" data-label="Basetool">7.260</td><td class="num" data-label="Im Spiel">6.900</td><td class="num" data-label="Meldungen">3</td><td data-label="Status"><span class="chip chip--warning">Strittig</span></td><td class="cell-actions"><span class="lo-actions"><button type="button" class="btn btn-ghost btn-xs">Ablehnen</button><button type="button" class="btn btn-outline btn-xs">Bestätigen</button></span></td></tr></tbody></table>';
  return `${pageHead({ eyebrow: 'Administration', title: 'Loadout-Meldungen' })}<nav class="tab-nav" aria-label="Meldungen">${t('shares', 'Geteilte Loadouts', REPORTS.length)}${t('values', 'Falsche Werte', 1)}${t('bans', 'Teilen-Sperren', BANS.length)}</nav><section class="list-panel"><div class="card card--flush"><div class="table-responsive">${tab === 'bans' ? bans : tab === 'values' ? values : shares}</div></div></section>`;
}
