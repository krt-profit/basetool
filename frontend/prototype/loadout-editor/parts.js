/** Editor state: the working copy, the open slot and the picker. */
const ED = { ship: 'titan', id: 't1', work: null, basis: 'default', open: null, cat: 'weapons', find: '', sort: '', picker: null, pane: 'slots', valuesOpen: false, expanded: new Set(), conflict: false, changes: 0 };

/** Icons the design system's sprite lacks. */
const EXTRA_ICONS = { copy: '<rect x="8" y="8" width="13" height="13" rx="2"/><path d="M5 16H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h11a1 1 0 0 1 1 1v1"/>', share: '<circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="M8.6 13.5l6.8 4M15.4 6.5l-6.8 4"/>' };

/**
 * Returns an icon of the sprite or one of the prototype's own.
 * @param {string} name
 * @returns {string}
 */
function ic(name) {
  return EXTRA_ICONS[name] ? `<svg class="krt-icon" viewBox="0 0 24 24" aria-hidden="true">${EXTRA_ICONS[name]}</svg>` : icon(name);
}

/** @param {number} n @param {number} [digits] @returns {string} */
function num(n, digits = 0) {
  return n.toLocaleString('de-DE', { minimumFractionDigits: 0, maximumFractionDigits: digits });
}

/** @returns {any[]} */
function loadouts() { return STORE[ED.ship]; }

/** @returns {any} */
function stored() { return ED.id === 'default' ? DEFAULT : loadouts().find((l) => l.id === ED.id) || DEFAULT; }

/** @returns {boolean} whether the loadout on view can be edited */
function canEdit() { return ED.id !== 'default' && !['concept', 'notree'].includes(param('state', 'normal')); }

/**
 * Opens a loadout as a fresh working copy.
 * @param {string} id
 */
function openLoadout(id) {
  Object.assign(ED, { id, open: null, picker: null, changes: 0, conflict: false });
  ED.work = structuredClone(stored());
  if (ED.basis === id) ED.basis = 'default';
  if (id !== 'default' && param('state', 'normal') === 'stale') makeStale(ED.work);
}

/**
 * Gives a working copy the marks a new Build leaves.
 * @param {any} lo
 */
function makeStale(lo) {
  lo.build = '4.9.186.44120';
  if (ED.ship === 'titan') {
    lo.entries.hardpoint_cooler_left = { item: partId('Tundra', 1), acq: 'purchased', q: [], stale: 'passt seit Build 4.10.201 nicht mehr' };
    lo.entries['hardpoint_weapon_chin/hardpoint_class_2'] = { item: partId('CF-337 Panther Repeater', 3), acq: 'crafted', q: [500, 900, 900], stale: 'Slot gibt es nicht mehr' };
    lo.notes['hardpoint_weapon_chin/hardpoint_class_2'] = 'Mit Qualität 900 gebaut, nicht verkaufen.';
  } else {
    lo.entries['hardpoint_turret_top/hardpoint_class_2'] = { item: partId('CF-447 Rhino Repeater', 4), acq: 'purchased', q: [], stale: 'Slot gibt es nicht mehr' };
  }
}

/** Marks the working copy as changed. */
function touch() { ED.changes += 1; }

/**
 * Returns size, grade and class chips of a part.
 * @param {any} it
 * @returns {string}
 */
function partChips(it) {
  const cls = { Military: ['military', 'Militär'], Civilian: ['civilian', 'Zivil'], Industrial: ['industrial', 'Industrie'], Stealth: ['stealth', 'Tarnung'], Competition: ['competition', 'Wettkampf'] }[it.c];
  return `<span class="chip chip--data">S${it.s}${it.g ? ` · ${it.g}` : ''}</span>${cls ? `<span class="chip chip--item-class-${cls[0]}">${cls[1]}</span>` : ''}`;
}

/**
 * Returns the marks of a slot: what differs from the factory and what needs attention.
 * @param {any} n
 * @returns {string}
 */
function slotMarks(n) {
  const out = [];
  if (n.source === 'stale') out.push(`<span class="chip chip--warning" title="${esc(n.entry.stale)}">Veraltet · Werksteil zählt</span>`);
  if (n.source === 'entry') {
    if (n.item !== null && fit(n.port, n.item) === 'unverified') out.push('<span class="chip chip--info" title="Die Spieldaten belegen nicht sicher, dass das Teil passt.">Ungeprüft</span>');
    if (n.entry.acq === 'crafted') out.push(`<span class="chip chip--primary">Hergestellt${n.entry.q.length ? ` · Q ${Math.round(CAT.items[n.item].r.reduce((a, _, i) => a + (n.entry.q[i] ?? 500), 0) / CAT.items[n.item].r.length)}` : ''}</span>`);
  }
  if (ED.work.notes[n.path]) out.push('<span class="chip chip--muted" title="Private Notiz">Notiz</span>');
  if (isTopMount(n) && ED.work.assign[n.path] && !isPdc(n)) out.push(`<span class="chip chip--data">${ED.work.assign[n.path] === 'pilot' ? 'Pilot' : 'Eigene Gruppe'}</span>`);
  return out.join('');
}

/** The shown values per part type: key, label, unit, digits. */
const COLS = {
  WeaponGun: [['dps', 'DPS', '', 0], ['alpha', 'Alpha', '', 0], ['rpm', 'Schuss/min', '', 0], ['range', 'Flugweite', 'm', 0]],
  Shield: [['shield', 'Kapazität', '', 0], ['regen', 'Regeneration', '/s', 0], ['usePower_seg', 'Strombedarf', 'Seg.', 0]],
  PowerPlant: [['genPower_seg', 'Erzeugt', 'Seg.', 0]],
  Cooler: [['genCoolant_std', 'Kühlleistung', '/s', 1], ['usePower_seg', 'Strombedarf', 'Seg.', 0]],
  QuantumDrive: [['qspeed', 'Tempo', 'km/s', 0], ['spool', 'Anlaufzeit', 's', 1], ['cooldown', 'Abklingzeit', 's', 1]],
  Missile: [['mdmg', 'Schaden', '', 0], ['mspeed', 'Tempo', 'm/s', 0], ['lock', 'Aufschaltung', 's', 1]],
  Radar: [['usePower_seg', 'Strombedarf', 'Seg.', 0]],
};
COLS.Bomb = COLS.Missile;

/** @param {any} v @param {any[]} col @returns {number|undefined} */
function colValue(v, col) { const x = v[col[0]]; return typeof x === 'object' ? total(x) : x; }

/**
 * Returns the short value line of a slot's part.
 * @param {any} n
 * @returns {string}
 */
function partLine(n) {
  if (n.item === null) return '';
  const it = CAT.items[n.item];
  const v = partValues(n.item, n.source === 'entry' && n.entry.acq === 'crafted' ? n.entry.q : null);
  return (COLS[it.t] || []).slice(0, 2).map((c) => { const x = colValue(v, c); return x === undefined ? '' : `${c[1]} ${num(x, c[3])}${c[2] ? ` ${c[2]}` : ''}`; }).filter(Boolean).join(' · ');
}

/**
 * Returns the parts a slot takes, filtered and sorted.
 * @param {any} n
 * @returns {Array<{id: number, it: any, unverified: boolean, v: any}>}
 */
function candidates(n) {
  const ids = CAT.fits[n.port.k].map((f) => ({ id: f[0], unverified: Boolean(f[1]) }));
  if (n.std !== null && !ids.some((x) => x.id === n.std)) ids.unshift({ id: n.std, unverified: false });
  const q = ED.find.trim().toLowerCase();
  const rows = ids.map((x) => ({ ...x, it: CAT.items[x.id], v: CAT.items[x.id].v })).filter((x) => !q || `${x.it.n} ${x.it.m}`.toLowerCase().includes(q));
  const cols = COLS[rows.find((r) => COLS[r.it.t])?.it.t] || [];
  const key = cols.find((c) => c[0] === ED.sort) || cols[0];
  return rows.sort((a, b) => (key ? (colValue(b.v, key) || 0) - (colValue(a.v, key) || 0) : 0) || b.it.s - a.it.s || a.it.n.localeCompare(b.it.n));
}

/**
 * Returns the candidate list of a slot with its search.
 * @param {any} n
 * @returns {string}
 */
function candidateList(n) {
  const rows = candidates(n);
  const cols = COLS[rows.find((r) => COLS[r.it.t])?.it.t] || [];
  const sort = cols.some((c) => c[0] === ED.sort) ? ED.sort : cols[0]?.[0];
  const head = cols.map((c) => `<th class="num" aria-sort="${c[0] === sort ? 'descending' : 'none'}"><button type="button" class="sort-header" data-act="sort" data-key="${c[0]}">${c[1]}<span class="sort-header__mark" aria-hidden="true"></span></button></th>`).join('');
  const body = rows.map((r) => {
    const now = r.id === n.item;
    const vals = cols.map((c) => { const x = colValue(r.v, c); return `<td class="num" data-label="${c[1]}">${x === undefined ? '–' : `${num(x, c[3])}${c[2] ? ` <small>${c[2]}</small>` : ''}`}</td>`; }).join('');
    const marks = `${partChips(r.it)}${r.id === n.std ? '<span class="chip chip--muted">Werk</span>' : ''}${r.unverified ? '<span class="chip chip--info">Ungeprüft</span>' : ''}${r.it.r && r.id % 3 === 0 ? '<span class="chip chip--success" title="Du besitzt den Blueprint">Blueprint</span>' : ''}`;
    return `<tr class="lo-cand${now ? ' is-current' : ''}"><td><button type="button" class="lo-cand__pick" data-act="choose" data-item="${r.id}" data-path="${esc(n.path)}"${now ? ' aria-current="true"' : ''}><span class="cell-title">${esc(r.it.n)}</span><span class="cell-sub">${esc(r.it.m || '')}</span></button><span class="lo-chips">${marks}</span></td>${vals}</tr>`;
  }).join('');
  return `<div class="toolbar lo-cand-tools"><div class="toolbar__search">${ic('search')}<input type="search" data-input="find" value="${esc(ED.find)}" placeholder="Teil oder Hersteller suchen" aria-label="Teil suchen"></div>
      <span class="toolbar__count">${rows.length} passende Teile</span></div>
    ${rows.length ? `<div class="table-responsive lo-cand-scroll"><table class="data-table data-table--stack data-table--compact"><thead><tr><th>Teil</th>${head}</tr></thead><tbody>${body}</tbody></table></div>` : '<div class="empty-state"><span class="empty-title">Keine Treffer</span><span class="empty-text">Kein passendes Teil trägt diesen Namen.</span></div>'}`;
}

/**
 * Returns the fields a member sets for one slot.
 * @param {any} n
 * @param {{pick: boolean}} o whether a button opens the picker
 * @returns {string}
 */
function slotDetail(n, o) {
  const edit = canEdit() && n.editable;
  const it = n.item === null ? null : CAT.items[n.item];
  const e = n.source === 'entry' ? n.entry : null;
  const parts = [];
  if (n.source === 'stale') {
    const old = CAT.items[n.entry.item];
    parts.push(`<div class="alert alert-warning"><span><strong>${esc(old ? old.n : 'Teil')}</strong> ${esc(n.entry.stale)}. Bis du etwas änderst, zählt das Werksteil${it ? ` <strong>${esc(it.n)}</strong>` : ''}.</span></div>`);
  }
  if (edit) {
    parts.push(`<div class="lo-actions">
      ${o.pick ? `<button type="button" class="btn btn-outline btn-xs" data-act="pick" data-path="${esc(n.path)}">${ic('swap')} <span>Teil wählen</span></button>` : ''}
      <button type="button" class="btn btn-ghost btn-xs" data-act="empty" data-path="${esc(n.path)}"${n.item === null ? ' disabled' : ''}>${ic('minus')} <span>Slot leeren</span></button>
      <button type="button" class="btn btn-ghost btn-xs" data-act="factory" data-path="${esc(n.path)}"${n.entry ? '' : ' disabled'}>${ic('reset')} <span>Zurück auf Standard</span></button>
      <button type="button" class="btn btn-ghost btn-xs" data-act="move" data-path="${esc(n.path)}"${n.entry ? '' : ' disabled'}>${ic('arrow-right')} <span>Auf anderen Slot übertragen</span></button></div>`);
  }
  if (edit && it && n.source !== 'stale') {
    const acq = e ? e.acq : 'unknown';
    parts.push(`<div class="form-group lo-field"><label for="acq-${esc(n.path)}">Erhalten durch</label><select id="acq-${esc(n.path)}" data-input="acq" data-path="${esc(n.path)}">${ACQ.map(([v, l]) => `<option value="${v}"${v === acq ? ' selected' : ''}>${l}</option>`).join('')}</select>${it.r ? `<p class="form-hint">${n.item % 3 === 0 ? 'Du besitzt den Blueprint für dieses Teil.' : 'Den Blueprint für dieses Teil besitzt du nicht.'}</p>` : ''}</div>`);
    if (acq === 'crafted') {
      parts.push(it.r?.length ? `<fieldset class="lo-quality"><legend>Qualität je Rezeptposition</legend>${it.r.map((s, i) => `<label class="lo-q"><span class="lo-q__name">${esc(s.n.charAt(0) + s.n.slice(1).toLowerCase())}</span><input type="range" min="0" max="1000" step="10" value="${e?.q[i] ?? 500}" data-input="q" data-i="${i}" data-path="${esc(n.path)}"><output>${e?.q[i] ?? 500}</output></label>`).join('')}<p class="form-hint">Ohne Angabe zählt 500.</p></fieldset>` : '<p class="form-hint">Für dieses Teil gibt es keine Qualitätspositionen.</p>');
    }
  }
  if (isTopMount(n)) {
    if (isPdc(n)) parts.push('<p class="form-hint">Schießt selbstständig und ist immer eine eigene Gruppe.</p>');
    else {
      const preset = presetGroup(ED.ship, n) === 'pilot' ? 'Pilot' : 'eigene Gruppe';
      const cur = ED.work.assign[n.path] || '';
      parts.push(`<div class="form-group lo-field"><span class="lo-label">Wer schießt?</span>${segmented(`assign:${n.path}`, [['', `Vorgabe (${preset})`], ['pilot', 'Pilot'], ['own', 'Eigene Gruppe']], cur, 'Wer schießt?')}</div>`);
    }
  }
  if (canEdit()) parts.push(`<div class="form-group lo-field"><label for="note-${esc(n.path)}">Private Notiz</label><textarea id="note-${esc(n.path)}" rows="2" maxlength="2000" data-input="note" data-path="${esc(n.path)}" placeholder="Nur du siehst sie">${esc(ED.work.notes[n.path] || '')}</textarea></div>`);
  return parts.join('');
}

/**
 * Returns the difference of a value to the basis.
 * @param {number|null} now
 * @param {number|null} base
 * @param {{digits?: number, less?: boolean, neutral?: boolean}} [o]
 * @returns {string}
 */
function delta(now, base, o = {}) {
  if (now === null || base === null) return '';
  const d = now - base;
  if (Math.abs(d) < 0.05) return '<span class="lo-delta">±0</span>';
  const good = o.less ? d < 0 : d > 0;
  return `<span class="lo-delta ${o.neutral ? '' : good ? 'is-better' : 'is-worse'}">${d > 0 ? '▲ +' : '▼ −'}${num(Math.abs(d), o.digits || 0)}</span>`;
}

/** @returns {{now: any, base: any, label: string}} values on view and of the basis */
function valuesNow() {
  const now = calculate(ED.ship, ED.work);
  if (ED.basis === 'noquality') return { now, base: calculate(ED.ship, ED.work, { noQuality: true }), label: 'ohne Fertigungsqualität' };
  const other = ED.basis === 'default' ? DEFAULT : loadouts().find((l) => l.id === ED.basis) || DEFAULT;
  return { now, base: calculate(ED.ship, other, { assign: ED.work.assign }), label: other.name };
}

/** @returns {string} the selector of the comparison basis */
function basisSelect() {
  const opts = [['default', 'Standard-Loadout'], ...loadouts().filter((l) => l.id !== ED.id).map((l) => [l.id, l.name]), ['noquality', 'Dieses ohne Fertigungsqualität']];
  return `<div class="form-group lo-basis"><label for="basis">Vergleich mit</label><select id="basis" data-input="basis">${opts.map(([v, l]) => `<option value="${v}"${v === ED.basis ? ' selected' : ''}>${esc(l)}</option>`).join('')}</select></div>`;
}

/**
 * Returns one value row.
 * @param {string} label
 * @param {string} value
 * @param {string} diff
 * @param {string} [mark]
 * @returns {string}
 */
function vrow(label, value, diff, mark = '') {
  return `<div class="lo-v"><span class="lo-v__k">${label}${mark}</span><span class="lo-v__n">${value}</span><span class="lo-v__d">${diff}</span></div>`;
}

const DMG = { physical: 'Physisch', energy: 'Energie', distortion: 'Distortion', thermal: 'Thermisch', biochemical: 'Biochemisch', stun: 'Betäubung' };

/**
 * Returns the value groups, each as title and rows.
 * @returns {Array<{key: string, title: string, rows: string}>}
 */
function valueGroups() {
  const { now, base } = valuesNow();
  const byPath = resolve(ED.ship, ED.work).byPath;
  const miss = now.missing.length ? ` <span class="chip chip--warning" title="Ohne Wert: ${esc(now.missing.map((m) => CAT.items[m.item].n).join(', '))}">Unvollständig</span>` : '';
  const est = '<span class="chip chip--info" title="Annahme: Die Reichweite von min bis max gilt je Schadensart in der üblichen Reihenfolge. Noch nicht gemessen.">Geschätzt</span>';
  const disputed = ED.ship === 'titan' ? ' <span class="chip chip--warning" title="Drei Mitglieder haben im Spiel einen anderen Wert gesehen.">Strittig</span>' : '';
  const groups = [...now.groups].filter(([k]) => k !== 'pilot').map(([k, g]) => ({ k, name: byPath.get(k)?.name || k, g }));
  const pdcs = groups.filter((x) => x.k.includes('pdc'));
  const turrets = groups.filter((x) => !x.k.includes('pdc'));
  const pilot = now.groups.get('pilot') || { alpha: 0, dps: 0, guns: 0 };
  const pilotB = base.groups.get('pilot') || { alpha: 0, dps: 0 };
  let fire = vrow('<strong>DPS Schiff</strong>', num(now.dps), delta(now.dps, base.dps), miss) + vrow('Alpha Schiff', num(now.alpha), delta(now.alpha, base.alpha));
  fire += vrow(`Pilot <small>${pilot.guns} Waffen</small>`, num(pilot.dps), delta(pilot.dps, pilotB.dps));
  for (const t of turrets) fire += vrow(`${esc(t.name)} <small>${t.g.guns}</small>`, num(t.g.dps), delta(t.g.dps, base.groups.get(t.k)?.dps ?? 0));
  if (pdcs.length) fire += vrow(`PDCs <small>${pdcs.length}</small>`, num(pdcs.reduce((a, x) => a + x.g.dps, 0)), delta(pdcs.reduce((a, x) => a + x.g.dps, 0), pdcs.reduce((a, x) => a + (base.groups.get(x.k)?.dps ?? 0), 0)));
  fire += `<p class="lo-v__types">${Object.entries(now.types).map(([k, d]) => `${DMG[k]} ${num(d)}`).join(' · ') || 'Kein Schaden'}</p>`;
  const s = SHIP[ED.ship];
  const c = CAT.ships[ED.ship];
  return [
    { key: 'weapons', title: 'Feuerkraft', rows: fire },
    { key: 'missiles', title: 'Raketen', rows: vrow('Schaden installiert', num(now.missileDmg), delta(now.missileDmg, base.missileDmg)) + vrow('Stück', num(now.missiles), delta(now.missiles, base.missiles)) },
    { key: 'defence', title: 'Verteidigung', rows: vrow('Installierte Schildkapazität', num(now.shield), delta(now.shield, base.shield), disputed) + vrow('Schildwiderstand Energie', '0–25 %', '', ` ${est}`) + vrow('Rumpf', num(c.hull), '') },
    { key: 'energy', title: 'Energie & Kühlung, installiert', rows: vrow('Strom erzeugt', `${num(now.genPower, 1)} <small>Seg.</small>`, delta(now.genPower, base.genPower, { digits: 1 })) + vrow('Strom benötigt', `${num(now.usePowerSeg)} <small>Seg.</small>`, delta(now.usePowerSeg, base.usePowerSeg, { neutral: true })) + vrow('Strom benötigt', `${num(now.usePowerStd, 1)} <small>Einh./s</small>`, delta(now.usePowerStd, base.usePowerStd, { digits: 1, neutral: true })) + vrow('Kühlmittel erzeugt', `${num(now.genCoolant, 1)} <small>/s</small>`, delta(now.genCoolant, base.genCoolant, { digits: 1 })) },
    { key: 'drive', title: 'Antrieb & Flug', rows: (now.qspeed === null ? vrow('Quantumtempo', 'kein Antrieb', '') : vrow('Quantumtempo', `${num(now.qspeed)} <small>km/s</small>`, delta(now.qspeed, base.qspeed)) + vrow('Anlaufzeit', `${num(now.spool, 1)} <small>s</small>`, delta(now.spool, base.spool, { digits: 1, less: true }))) + vrow('SCM / NAV', `${num(s.scm)} / ${num(s.nav)} <small>m/s</small>`, '') },
    { key: 'systems', title: 'Laderaum', rows: vrow('Fracht', `${num(Number(c.scu))} <small>SCU</small>`, '') },
  ];
}

/** @returns {string} the line that names stale slots, the Build and the report action */
function valuesFoot() {
  const { now } = valuesNow();
  const stale = now.stale.length ? `<p class="alert alert-warning lo-small"><span>Werksteil eingesetzt für: ${now.stale.map((n) => esc(n.name)).join(', ')}.</span></p>` : '';
  const assignHint = !['default', 'noquality'].includes(ED.basis) ? '<p class="form-hint">Beide Seiten rechnen mit der Waffenzuordnung dieses Loadouts.</p>' : '';
  return `${stale}${assignHint}<p class="form-hint">Build ${CAT.build.version} · Formelversion 2</p><button type="button" class="btn btn-ghost btn-xs" data-act="report">${ic('warning')} <span>Wert stimmt nicht</span></button>`;
}

/** @returns {string} the whole calculator as a card */
function valuesCard() {
  return `<section class="card lo-values" aria-label="Werte"><div class="card-head"><h2 class="card-title">Werte</h2></div>${basisSelect()}${valueGroups().map((g) => `<div class="lo-vg"><h3>${g.title}</h3>${g.rows}</div>`).join('')}${valuesFoot()}</section>`;
}

/** @returns {string} the phone's value bar with the opened values above it */
function phoneValues() {
  const { now, base } = valuesNow();
  return `<div class="lo-phonebar${ED.valuesOpen ? ' is-open' : ''}">${ED.valuesOpen ? `<div class="lo-phonebar__sheet">${valuesCard()}</div>` : ''}<button type="button" class="lo-phonebar__btn" data-act="toggle-values" aria-expanded="${ED.valuesOpen}"><span>DPS <strong>${num(now.dps)}</strong> ${delta(now.dps, base.dps)}</span><span>Schild <strong>${num(now.shield)}</strong> ${delta(now.shield, base.shield)}</span>${ic(ED.valuesOpen ? 'chevron-down' : 'chevron-up')}</button></div>`;
}

/** @returns {string} the paint field */
function paintField() {
  const paints = CAT.ships[ED.ship].paints;
  return `<div class="form-group lo-field"><label for="paint">Lackierung</label><select id="paint" data-input="paint"${canEdit() ? '' : ' disabled'}><option value="">Werkslackierung</option>${paints.map((p) => `<option${p === ED.work.paint ? ' selected' : ''}>${esc(p)}</option>`).join('')}</select></div>`;
}

/** @returns {string} entries and notes whose slot is gone */
function orphanBox() {
  const o = orphans(ED.ship, ED.work);
  if (!o.entries.length && !o.notes.length) return '';
  const label = (p) => `<code class="lo-path">${esc(p)}</code>`;
  const rows = o.entries.map((p) => { const e = ED.work.entries[p]; return `<li><div><strong>${e.item === null ? 'Leer' : esc(CAT.items[e.item].n)}</strong> ${e.acq === 'crafted' ? '<span class="chip chip--primary">Hergestellt</span>' : ''}<br>${label(p)}</div><span class="lo-actions"><button type="button" class="btn btn-outline btn-xs" data-act="move" data-path="${esc(p)}">${ic('arrow-right')} <span>Übertragen</span></button><button type="button" class="btn btn-quiet-danger btn-xs" data-act="drop-entry" data-path="${esc(p)}">${ic('trash')} <span>Entfernen</span></button></span></li>`; }).join('');
  const notes = o.notes.map((p) => `<li><div>${esc(ED.work.notes[p])}<br>${label(p)}</div><span class="lo-actions"><button type="button" class="btn btn-outline btn-xs" data-act="move-note" data-path="${esc(p)}">${ic('arrow-right')} <span>Übertragen</span></button><button type="button" class="btn btn-quiet-danger btn-xs" data-act="drop-note" data-path="${esc(p)}">${ic('trash')} <span>Löschen</span></button></span></li>`).join('');
  return `<section class="card lo-orphans">${rows ? `<h3 class="section-title">Einträge ohne Slot</h3><p class="form-hint">Diese Slots gibt es im aktuellen Build nicht mehr. Die Einträge zählen nicht mit.</p><ul>${rows}</ul>` : ''}${notes ? `<h3 class="section-title">Notizen ohne Slot</h3><ul>${notes}</ul>` : ''}</section>`;
}
