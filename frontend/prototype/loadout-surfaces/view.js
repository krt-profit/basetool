/** Read-only view of a loadout, cut to what its audience may see. Replaces canEdit and valuesNow of the editor prototype. */

/** The open read view: its key, the admin's chosen loadout and the filter. */
const R = { key: null, lo: null, changedOnly: false };

/** @returns {boolean} no surface of this prototype edits a loadout */
function canEdit() { return false; }

/**
 * Splits sibling slots into runs: three or more equal leaf slots stand as one group.
 * @param {any[]} nodes
 * @returns {any[][]}
 */
function runs(nodes) {
  const out = [];
  const key = (n) => (n.kids.length ? n.path : JSON.stringify([n.port.k, n.item, n.source, n.entry?.acq, n.entry?.q]));
  for (const n of nodes) {
    const last = out[out.length - 1];
    if (last && key(last[0]) === key(n)) last.push(n); else out.push([n]);
  }
  return out.flatMap((r) => (r.length >= 3 ? [r] : r.map((n) => [n])));
}

/** @param {any} n @returns {string} */
function categoryOf(n) { return CAT_OF[n.port.t] === 'weapons' && n.kids.length && !hasGun(n) && n.kids.some((k) => k.port.t === 'MissileLauncher') ? 'missiles' : CAT_OF[n.port.t] || 'systems'; }

/** @param {any} n @returns {string} the part's name or what stands for it */
function partName(n) { return n.item === null ? '<span class="lo-empty">Leer</span>' : esc(CAT.items[n.item].n); }

/**
 * Cuts a loadout down to the fields an audience may see.
 * @param {string} ship
 * @param {any} lo null for no active loadout
 * @param {'owner'|'circle'|'share'|'admin'} audience
 * @returns {any}
 */
function project(ship, lo, audience) {
  const w = structuredClone(lo || DEFAULT);
  if (lo && param('state', 'normal') === 'stale') { ED.ship = ship; makeStale(w); }
  if (audience !== 'owner') w.notes = {};
  if (audience === 'share') for (const e of Object.values(w.entries)) { e.acq = 'unknown'; e.q = []; }
  if (audience === 'share' || audience === 'circle') w.link = '';
  return w;
}

/** @returns {{now: any, base: any, label: string}} values on view and of the comparison basis */
function valuesNow() {
  const own = ED.audience === 'share' ? STORE[ED.ship].find((l) => l.id === ED.basis) : null;
  const flat = ED.audience === 'share';
  return { now: calculate(ED.ship, ED.work, { noQuality: flat }), base: calculate(ED.ship, own || DEFAULT, { assign: ED.work.assign, noQuality: flat }), label: own ? own.name : 'Standard-Loadout' };
}

/**
 * Returns the marks of a slot for the audience on view.
 * @param {any} n
 * @returns {string}
 */
function readMarks(n) {
  const out = [];
  if (n.source === 'stale') out.push(`<span class="chip chip--warning" title="${esc(CAT.items[n.entry.item]?.n)} ${esc(n.entry.stale)}">Veraltet · Werksteil zählt</span>`);
  if (n.source === 'entry') {
    if (n.item !== null && fit(n.port, n.item) === 'unverified') out.push('<span class="chip chip--info" title="Die Spieldaten belegen nicht sicher, dass das Teil passt.">Ungeprüft</span>');
    const r = n.item === null ? null : CAT.items[n.item].r;
    if (n.entry.acq === 'crafted' && n.entry.q.length && r) out.push(`<span class="chip chip--primary">Qualität ${Math.round(r.reduce((a, _, i) => a + (n.entry.q[i] ?? 500), 0) / r.length)}</span>`);
    if (ED.audience === 'admin' && n.entry.acq !== 'unknown') out.push(`<span class="chip chip--muted">${ACQ.find(([v]) => v === n.entry.acq)[1]}</span>`);
  }
  if (isTopMount(n) && ED.work.assign[n.path] && !isPdc(n)) out.push(`<span class="chip chip--data">${ED.work.assign[n.path] === 'pilot' ? 'Pilot' : 'Eigene Gruppe'}</span>`);
  return out.join('');
}

/** @param {any} n @returns {string} every value of the part and its quality per recipe position */
function readDetail(n) {
  if (n.item === null) return '<p class="form-hint">Dieser Slot ist absichtlich leer.</p>';
  const it = CAT.items[n.item];
  const q = n.source === 'entry' && n.entry.acq === 'crafted' ? n.entry.q : null;
  const v = partValues(n.item, q);
  const vals = (COLS[it.t] || []).map((c) => { const x = colValue(v, c); return x === undefined ? '' : `<div><dt>${c[1]}</dt><dd>${num(x, c[3])}${c[2] ? ` <small>${c[2]}</small>` : ''}</dd></div>`; }).join('');
  const quality = q?.length && it.r ? it.r.map((s, i) => `<div><dt>${esc(s.n.charAt(0) + s.n.slice(1).toLowerCase())}</dt><dd>Qualität ${q[i] ?? 500}</dd></div>`).join('') : '';
  const stale = n.source === 'stale' ? `<p class="form-hint">Eingetragen ist <strong>${esc(CAT.items[n.entry.item]?.n)}</strong>: ${esc(n.entry.stale)}. Gerechnet wird mit dem Werksteil.</p>` : '';
  return `${stale}<span class="lo-chips">${partChips(it)}<span class="cell-sub">${esc(it.m || '')}</span></span><dl class="lr-dl">${vals}${quality}</dl>`;
}

/** @param {any} n @returns {boolean} whether the slot or one below it differs from the factory */
function differs(n) { return n.source !== 'default' || n.kids.some(differs); }

/** @returns {string} the slot table by category */
function readSlots() {
  const tree = resolve(ED.ship, ED.work).roots.filter(hasEditable).filter((n) => !R.changedOnly || differs(n));
  /** @param {any[]} run @param {number} depth @returns {string} */
  const rows = (run, depth) => {
    const n = run[0];
    const many = run.length > 1;
    const open = many ? ED.expanded.has(n.path) : ED.open === n.path;
    const cls = n.source === 'entry' ? ' is-set' : n.source === 'stale' ? ' is-stale' : '';
    const label = many ? `${esc(n.name.replace(/ \d+$/, ''))} 1–${run.length}` : esc(n.name);
    const head = `<div class="lo-row${cls}" style="--depth:${depth}"><button type="button" class="lo-row__main" data-act="${many ? 'expand' : 'toggle'}" data-path="${esc(n.path)}" aria-expanded="${open}">${ic(open ? 'chevron-down' : 'chevron-right')}<span class="lo-row__slot">${label}</span><span class="lo-row__part">${many ? `${run.length} × ` : ''}${partName(n)}</span><span class="lo-chips">${readMarks(n)}</span><span class="lo-row__val">${partLine(n)}</span></button></div>`;
    if (many) return head + (open ? run.map((x) => rows([x], depth + 1)).join('') : '');
    const kids = n.kids.filter(hasEditable).filter((k) => !R.changedOnly || differs(k));
    return `${head}${open ? `<div class="lo-detail" style="--depth:${depth}">${readDetail(n)}</div>` : ''}${runs(kids).map((r) => rows(r, depth + 1)).join('')}`;
  };
  const cats = CATS.map(([key, title]) => {
    const list = tree.filter((n) => categoryOf(n) === key);
    return list.length ? `<section class="card card--flush lo-cat"><h3 class="lo-cat__title">${title}</h3>${runs(list).map((r) => rows(r, 0)).join('')}</section>` : '';
  }).join('');
  return cats || '<div class="empty-state"><span class="empty-title">Alles ab Werk</span><span class="empty-text">Dieses Loadout ändert keinen Slot.</span></div>';
}

/** @returns {string} the values with their comparison */
function readValues() {
  const { now } = valuesNow();
  const share = ED.audience === 'share';
  const own = share ? STORE[ED.ship] : [];
  const pick = share && param('state', 'normal') !== 'noship' ? `<div class="form-group lo-basis"><label for="basis">Vergleich mit</label><select id="basis" data-input="basis"><option value="default">Standard-Loadout</option>${own.map((l) => `<option value="${l.id}"${l.id === ED.basis ? ' selected' : ''}>${esc(SHIP[ED.ship].name)}: ${esc(l.name)}</option>`).join('')}</select></div>` : '<p class="form-hint lo-basis">Unterschied zum Standard-Loadout</p>';
  const hint = share ? '<p class="alert alert-info lo-small">Alle Werte sind ohne Fertigungsqualität gerechnet, auf beiden Seiten.</p>' : '';
  const stale = now.stale.length ? `<p class="alert alert-warning lo-small"><span>Werksteil eingesetzt für: ${now.stale.map((n) => esc(n.name)).join(', ')}.</span></p>` : '';
  return `<section class="card lo-values" aria-label="Werte"><div class="card-head"><h3 class="card-title">Werte</h3></div>${pick}${hint}${valueGroups().map((g) => `<div class="lo-vg"><h4>${g.title}</h4>${g.rows}</div>`).join('')}${stale}<p class="form-hint">Build ${CAT.build.version} · Formelversion 2</p></section>`;
}

/**
 * Returns the whole read view of a loadout.
 * @param {{ship: string, lo: any, audience: 'owner'|'circle'|'share'|'admin'}} ctx
 * @returns {string}
 */
function readView(ctx) {
  ED.ship = ctx.ship; ED.audience = ctx.audience; ED.work = project(ctx.ship, ctx.lo, ctx.audience);
  const lost = orphans(ED.ship, ED.work).entries.length;
  const { now, base } = valuesNow();
  const paint = ED.work.paint ? esc(ED.work.paint) : 'Werkslackierung';
  const none = ctx.lo ? '' : '<p class="alert alert-info">Kein aktives Loadout. Gezeigt wird, was dieser Schiffstyp ab Werk trägt.</p>';
  const facts = `<div class="lr-facts"><span><span class="lo-label">Lackierung</span> ${paint}</span>${lost ? `<span class="chip chip--warning" title="Diese Slots gibt es im aktuellen Build nicht mehr. Die Einträge zählen nicht mit.">${lost} Eintrag ohne Slot</span>` : ''}${ctx.lo ? `<label class="krt-switch"><input type="checkbox" role="switch" data-input="changed"${R.changedOnly ? ' checked' : ''}><span>Nur Abweichungen vom Standard</span></label>` : ''}</div>`;
  const bar = `<div class="lr-bar">${ED.valuesOpen ? `<div class="lr-bar__sheet">${readValues()}</div>` : ''}<button type="button" class="lo-phonebar__btn" data-act="toggle-values" aria-expanded="${ED.valuesOpen}"><span>DPS <strong>${num(now.dps)}</strong> ${delta(now.dps, base.dps)}</span><span>Schild <strong>${num(now.shield)}</strong> ${delta(now.shield, base.shield)}</span>${ic(ED.valuesOpen ? 'chevron-down' : 'chevron-up')}</button></div>`;
  return `<div class="lr"><div class="lr__grid"><div class="lr__main">${none}${facts}${readSlots()}</div><aside class="lr__side">${readValues()}</aside></div>${bar}</div>`;
}

/**
 * Returns the short sums of a loadout.
 * @param {string} ship
 * @param {any} lo
 * @param {'owner'|'circle'|'share'|'admin'} audience
 * @returns {{v: any, stale: boolean}}
 */
function sums(ship, lo, audience) {
  const w = project(ship, lo, audience);
  const v = calculate(ship, w);
  return { v, stale: v.stale.length > 0 || orphans(ship, w).entries.length > 0 };
}
