/** @returns {any[]} the resolved top slots that can be set, in category order */
function slotTree() { return resolve(ED.ship, ED.work).roots.filter(hasEditable); }

/** @param {any} n @returns {string} */
function categoryOf(n) { return CAT_OF[n.port.t] === 'weapons' && n.kids.length && !hasGun(n) && n.kids.some((k) => k.port.t === 'MissileLauncher') ? 'missiles' : CAT_OF[n.port.t] || 'systems'; }

/**
 * Splits sibling slots into runs: three or more equal leaf slots stand as one group.
 * @param {any[]} nodes
 * @returns {any[][]}
 */
function runs(nodes) {
  const out = [];
  const key = (n) => (n.kids.length || !n.editable ? n.path : JSON.stringify([n.port.k, n.item, n.source, n.entry?.acq, n.entry?.q, ED.work.notes[n.path]]));
  for (const n of nodes) {
    const last = out[out.length - 1];
    if (last && key(last[0]) === key(n)) last.push(n); else out.push([n]);
  }
  return out.flatMap((r) => (r.length >= 3 ? [r] : r.map((n) => [n])));
}

/** @param {any} n @returns {string} the part's name or what stands for it */
function partName(n) {
  return n.item === null ? '<span class="lo-empty">Leer</span>' : esc(CAT.items[n.item].n);
}

/** @returns {string} the page head with the loadout switcher */
function editorHead() {
  const s = SHIP[ED.ship];
  const lo = ED.work;
  const real = ED.id !== 'default';
  const banned = param('state', 'normal') === 'banned';
  const dormant = param('state', 'normal') === 'concept';
  const item = (act, i, label, danger) => `<button type="button" class="overflow-menu__item${danger ? ' overflow-menu__item--danger' : ''}" role="menuitem" data-act="${act}">${ic(i)} <span>${label}</span></button>`;
  const menu = `<div class="overflow-menu"><button type="button" class="btn btn-ghost btn-icon" data-act="menu" aria-haspopup="menu" aria-expanded="${Boolean(ED.menu)}" title="Weitere Aktionen" aria-label="Weitere Aktionen">${ic('more')}</button>${ED.menu ? `<div class="overflow-menu__panel" role="menu">${dormant ? '' : `${item('rename', 'edit', 'Name & Link')}${item('copy', 'copy', 'Kopieren')}<div class="overflow-menu__sep" role="separator"></div>`}${item('delete', 'trash', 'Löschen', true)}</div>` : ''}</div>`;
  const actions = real ? `
      ${lo.active || dormant ? '' : `<button type="button" class="btn btn-outline" data-act="activate">${ic('check')} <span>Als aktiv markieren</span></button>`}
      ${dormant ? '' : `<button type="button" class="btn btn-ghost" data-act="share"${banned ? ' disabled title="Ein Admin hat dir das Teilen entzogen."' : ''}>${ic('share')} <span>${lo.share ? 'Freigabe' : 'Teilen'}</span></button>`}
      ${menu}` : `<button type="button" class="btn btn-outline" data-act="copy">${ic('copy')} <span>Als neues Loadout übernehmen</span></button>`;
  const tab = (l) => `<button type="button" class="lo-tab${l.id === ED.id ? ' is-active' : ''}" data-act="open" data-id="${l.id}"${l.id === ED.id ? ' aria-current="true"' : ''}><span>${esc(l.name)}</span>${l.active || (l.id === 'default' && !loadouts().some((x) => x.active)) ? '<span class="chip chip--success">Aktiv</span>' : ''}${l.share ? `<span class="chip chip--info">Geteilt</span>` : ''}${l.id === ED.id && ED.changes ? '<span class="chip chip--warning">Ungespeichert</span>' : ''}</button>`;
  const strip = `<div class="lo-tabs" role="group" aria-label="Loadouts dieses Schiffs">${tab(DEFAULT)}${loadouts().map(tab).join('')}${dormant ? '' : `<button type="button" class="btn btn-outline btn-xs" data-act="new"${loadouts().length >= 10 ? ' disabled' : ''}>${ic('plus')} <span>Neues Loadout</span></button>`}<span class="lo-tabs__count">${loadouts().length} von 10</span></div>`;
  const facts = [];
  if (!real) facts.push('Was dieser Schiffstyp ab Werk trägt. Nicht änderbar.');
  if (real && lo.active) facts.push(`<strong>Aktiv:</strong> so ist das Schiff im Spiel verbaut. Dieses Loadout sehen die Führung von ${s.unit} und, solange das Schiff einem laufenden Einsatz zugeteilt ist, dessen Leitung und Teilnehmer.`);
  if (real && !lo.active) facts.push('Nicht aktiv: nur du siehst dieses Loadout, außer du teilst es oder wählst es für einen Einsatz.');
  const share = lo.share ? `<div class="alert alert-info lo-share"><span><strong>Geteilt.</strong> Code <code>${lo.share.slice(0, 5)}-${lo.share.slice(5)}</code>. Jedes Mitglied mit dem Code sieht jede gespeicherte Änderung sofort.</span><span class="lo-actions"><button type="button" class="btn btn-ghost btn-xs" data-act="copy-link">${ic('clipboard-check')} <span>Link kopieren</span></button><button type="button" class="btn btn-quiet-danger btn-xs" data-act="unshare">Freigabe beenden</button></span></div>` : '';
  const link = lo.link ? ` <a href="${esc(lo.link)}" target="_blank" rel="noopener noreferrer">Erkul-Build ${ic('external-link')}</a>` : '';
  return `${pageHead({ eyebrow: 'Meine Schiffe', back: true, title: `${s.name} · Loadouts`, actions })}
    <p class="lo-subtitle">${esc(s.type)}</p>${strip}
    ${banned ? '<p class="alert alert-info">Ein Admin hat dir das Teilen per Code entzogen. Deine Loadouts kannst du weiter bearbeiten und fremde Codes öffnen.</p>' : ''}${share}
    ${ED.conflict ? conflictNotice() : ''}
    <p class="lo-facts">${facts.join(' ')}${link}${real ? ` <span class="lo-build">Gespeichert mit Build ${lo.build}</span>` : ''}</p>`;
}

/** @returns {string} the notice of a rejected save */
function conflictNotice() {
  return `<div class="alert alert-warning lo-conflict" role="alert"><span><strong>Nicht gespeichert.</strong> Dieses Loadout wurde inzwischen woanders geändert: <em>Kühler links → Glacier</em>. Deine Änderungen sind noch da.</span><span class="lo-actions"><button type="button" class="btn btn-outline btn-xs" data-act="conflict-merge">Meine Änderungen darauf anwenden</button><button type="button" class="btn btn-ghost btn-xs" data-act="conflict-load">Meine verwerfen, neuen Stand laden</button></span></div>`;
}

/** @returns {string} the sticky save bar */
function saveBar() {
  if (!canEdit() || !ED.changes) return '';
  return `<div class="form-actions--sticky lo-save" role="region" aria-label="Änderungen"><span class="form-actions__summary"><strong>${ED.changes}</strong> ${ED.changes === 1 ? 'Änderung' : 'Änderungen'}</span><button type="button" class="btn btn-ghost" data-act="discard">Verwerfen</button><button type="button" class="btn btn--cta" data-act="save">${ic('save')} <span>Speichern</span></button></div>`;
}

/** @returns {string|null} the page of a ship that has no editor */
function closedState() {
  const st = param('state', 'normal');
  if (st === 'notree') return `${pageHead({ eyebrow: 'Meine Schiffe', back: true, title: `${SHIP[ED.ship].name} · Loadouts` })}<div class="empty-state"><span class="empty-title">Keine Slot-Daten</span><span class="empty-text">Für diesen Schiffstyp enthalten die Spieldaten keine Slots. Deine ${loadouts().length} Loadouts bleiben gespeichert und sind wieder da, sobald ein Import die Slots liefert.</span></div>`;
  if (st === 'concept') return `${editorHead()}<p class="alert alert-info">Dieser Typ gilt als Konzeptschiff. Seine Loadouts ruhen: Du kannst sie lesen und löschen, sie zählen nirgends mit und werden nicht berechnet.</p><section class="card"><ul class="lo-plain">${Object.entries(ED.work.entries).map(([p, e]) => `<li><code class="lo-path">${esc(p)}</code> <strong>${e.item === null ? 'Leer' : esc(CAT.items[e.item].n)}</strong></li>`).join('') || '<li>Keine eigenen Einträge.</li>'}</ul></section>`;
  return null;
}

/**
 * Variant A: one slot table that opens in place, the calculator beside it.
 * @returns {string}
 */
function variantA() {
  const tree = slotTree();
  /** @param {any[]} run @param {number} depth @returns {string} */
  const rows = (run, depth) => {
    const n = run[0];
    if (run.length > 1) {
      const open = ED.expanded.has(n.path);
      const head = `<div class="lo-row lo-row--run" style="--depth:${depth}"><button type="button" class="lo-row__main" data-act="expand" data-path="${esc(n.path)}" aria-expanded="${open}">${ic(open ? 'chevron-down' : 'chevron-right')}<span class="lo-row__slot">${esc(n.name.replace(/ \d+$/, ''))} 1–${run.length}</span><span class="lo-row__part">${run.length} × ${partName(n)}</span><span class="lo-chips">${slotMarks(n)}</span><span class="lo-row__val">${partLine(n)}</span></button>${canEdit() ? `<button type="button" class="btn btn-ghost btn-xs" data-act="pick-run" data-path="${esc(n.path)}" data-count="${run.length}">Alle ändern</button>` : ''}</div>`;
      return head + (open ? run.map((x) => rows([x], depth + 1)).join('') : '');
    }
    const open = ED.open === n.path;
    const changed = n.source === 'entry' ? ' is-set' : n.source === 'stale' ? ' is-stale' : '';
    const main = n.editable
      ? `<button type="button" class="lo-row__main" data-act="toggle" data-path="${esc(n.path)}" aria-expanded="${open}">${ic(open ? 'chevron-down' : 'chevron-right')}<span class="lo-row__slot">${esc(n.name)}</span><span class="lo-row__part">${partName(n)}</span><span class="lo-chips">${slotMarks(n)}</span><span class="lo-row__val">${partLine(n)}</span></button>${canEdit() ? `<button type="button" class="btn btn-ghost btn-xs" data-act="pick" data-path="${esc(n.path)}">Ändern</button>` : ''}`
      : `<button type="button" class="lo-row__main lo-row__main--fixed" data-act="toggle" data-path="${esc(n.path)}" aria-expanded="${open}">${ic(open ? 'chevron-down' : 'chevron-right')}<span class="lo-row__slot">${esc(n.name)}</span><span class="lo-row__part">${partName(n)}</span><span class="lo-chips"><span class="chip chip--muted">Fest</span>${slotMarks(n)}</span></button>`;
    return `<div class="lo-row${changed}" style="--depth:${depth}">${main}</div>${open ? `<div class="lo-detail" style="--depth:${depth}">${slotDetail(n, { pick: true })}</div>` : ''}${runs(n.kids.filter(hasEditable)).map((r) => rows(r, depth + 1)).join('')}`;
  };
  const cats = CATS.map(([key, title]) => {
    const list = tree.filter((n) => categoryOf(n) === key);
    return list.length ? `<section class="card card--flush lo-cat"><h2 class="lo-cat__title">${title}</h2>${runs(list).map((r) => rows(r, 0)).join('')}</section>` : '';
  }).join('');
  return `<div class="lo-a"><div class="lo-a__main">${orphanBox()}${cats}<section class="card lo-paint">${paintField()}</section></div><aside class="lo-a__side">${valuesCard()}</aside></div>${phoneValues()}`;
}

/**
 * Variant B: a workbench of three panes, the slot list, the open slot with its parts, the values.
 * @returns {string}
 */
function variantB() {
  const tree = slotTree();
  const { byPath } = resolve(ED.ship, ED.work);
  if (!ED.open || !byPath.has(ED.open)) ED.open = CATS.flatMap(([key]) => tree.filter((n) => categoryOf(n) === key))[0].path;
  const sel = byPath.get(ED.open);
  /** @param {any[]} run @param {number} depth @returns {string} */
  const item = (run, depth) => {
    const n = run[0];
    const active = run.some((x) => x.path === ED.open);
    const label = run.length > 1 ? `${esc(n.name.replace(/ \d+$/, ''))} 1–${run.length}` : esc(n.name);
    return `<button type="button" class="lo-pick${active ? ' is-active' : ''}${n.source === 'entry' ? ' is-set' : ''}${n.source === 'stale' ? ' is-stale' : ''}" style="--depth:${depth}" data-act="select" data-path="${esc(n.path)}"${active ? ' aria-current="true"' : ''}><span class="cell-sub">${label}${n.editable ? '' : ' · fest'}</span><span class="cell-title">${run.length > 1 ? `${run.length} × ` : ''}${partName(n)}</span></button>${runs(n.kids.filter(hasEditable)).map((r) => item(r, depth + 1)).join('')}`;
  };
  const list = CATS.map(([key, title]) => { const l = tree.filter((n) => categoryOf(n) === key); return l.length ? `<h3 class="lo-pane__group">${title}</h3>${runs(l).map((r) => item(r, 0)).join('')}` : ''; }).join('');
  const siblings = sel.parent ? sel.parent.kids : [];
  const run = runs(siblings.filter(hasEditable)).find((r) => r.length > 1 && r.some((x) => x.path === sel.path));
  const it = sel.item === null ? null : CAT.items[sel.item];
  const mid = `<div class="lo-pane__head"><button type="button" class="btn btn-ghost btn-xs lo-back" data-act="pane" data-pane="slots">${ic('arrow-left')} <span>Slots</span></button><p class="cell-sub">${esc(sel.parent ? `${sel.parent.name} › ${sel.name}` : sel.name)} · Größe ${sel.port.s}</p><h2>${partName(sel)}</h2><span class="lo-chips">${it ? partChips(it) : ''}${slotMarks(sel)}</span><p class="lo-row__val">${partLine(sel)}</p></div>
    ${run && canEdit() ? `<label class="krt-switch lo-all"><input type="checkbox" role="switch" data-input="all"${ED.all ? ' checked' : ''}><span>Für alle ${run.length} gleichen Slots übernehmen</span></label>` : ''}
    ${sel.editable && canEdit() ? `<h3 class="section-title">Passende Teile</h3>${candidateList(sel)}` : sel.editable ? '' : '<p class="form-hint">Dieses Teil ist fest verbaut. Die Slots darunter lassen sich ändern.</p>'}
    <h3 class="section-title">Zu diesem Slot</h3>
    ${slotDetail(sel, { pick: false })}`;
  return `<div class="lo-b" data-pane="${ED.pane}"><div class="lo-pane lo-pane--slots card" role="navigation" aria-label="Slots">${list}<div class="lo-pane__paint">${paintField()}</div></div><section class="lo-pane lo-pane--mid card">${mid}</section><aside class="lo-pane--values">${valuesCard()}</aside></div>${orphanBox()}${phoneValues()}`;
}

/**
 * Variant C: a value strip on top, one tab per system, one card per top slot.
 * @returns {string}
 */
function variantC() {
  const { now, base } = valuesNow();
  const tree = slotTree();
  const kpi = (label, value, diff) => `<div class="kpi-total kpi-total--inset lo-kpi"><span class="lo-kpi__k">${label}</span><span class="lo-kpi__v">${value}</span>${diff}</div>`;
  const strip = `<div class="lo-kpis">${kpi('DPS Schiff', num(now.dps), delta(now.dps, base.dps))}${kpi('DPS Pilot', num(now.groups.get('pilot')?.dps || 0), delta(now.groups.get('pilot')?.dps || 0, base.groups.get('pilot')?.dps || 0))}${kpi('Raketen', num(now.missileDmg), delta(now.missileDmg, base.missileDmg))}${kpi('Schild installiert', num(now.shield), delta(now.shield, base.shield))}${kpi('Quantumtempo', now.qspeed === null ? '–' : `${num(now.qspeed / 1000)} <small>Mm/s</small>`, delta(now.qspeed, base.qspeed))}<div class="lo-kpi lo-kpi--basis">${basisSelect()}</div></div>`;
  const cats = CATS.filter(([key]) => tree.some((n) => categoryOf(n) === key));
  if (!cats.some(([k]) => k === ED.cat)) ED.cat = cats[0][0];
  const tabs = `<nav class="tab-nav" aria-label="Systeme">${cats.map(([k, t]) => `<a href="#" class="tab${k === ED.cat ? ' active' : ''}" data-act="cat" data-cat="${k}"><span>${t}</span></a>`).join('')}<a href="#" class="tab${ED.cat === 'paint' ? ' active' : ''}" data-act="cat" data-cat="paint"><span>Lackierung</span></a></nav>`;
  /** @param {any[]} run @param {number} depth @returns {string} */
  const line = (run, depth) => {
    const n = run[0];
    const open = ED.open === n.path;
    return `<div class="lo-cline${n.source === 'entry' ? ' is-set' : ''}${n.source === 'stale' ? ' is-stale' : ''}" style="--depth:${depth}"><div class="lo-cline__top"><span class="cell-sub">${run.length > 1 ? `${esc(n.name.replace(/ \d+$/, ''))} 1–${run.length}` : esc(n.name)}</span><span class="lo-chips">${slotMarks(n)}</span></div>
      ${n.editable ? `<button type="button" class="lo-slotbtn" data-act="${run.length > 1 ? 'pick-run' : 'pick'}" data-count="${run.length}" data-path="${esc(n.path)}"${canEdit() ? '' : ' disabled'}><span>${run.length > 1 ? `${run.length} × ` : ''}${partName(n)}</span>${ic('swap')}</button>` : `<span class="lo-slotfixed">${partName(n)} · fest</span>`}
      <div class="lo-cline__foot"><span class="lo-row__val">${partLine(n)}</span><button type="button" class="btn btn-ghost btn-xs" data-act="toggle" data-path="${esc(n.path)}" aria-expanded="${open}">${open ? 'Weniger' : 'Details'}</button></div>${open ? slotDetail(n, { pick: false }) : ''}</div>${runs(n.kids.filter(hasEditable)).map((r) => line(r, depth + 1)).join('')}`;
  };
  const group = valueGroups().find((g) => g.key === ED.cat);
  const cards = ED.cat === 'paint' ? `<section class="card lo-paint">${paintField()}</section>` : `<div class="lo-cards">${tree.filter((n) => categoryOf(n) === ED.cat).map((n) => `<section class="card lo-card">${line([n], 0)}</section>`).join('')}</div>`;
  return `${orphanBox()}${strip}${tabs}<div class="lo-c"><div>${cards}</div><aside>${group ? `<section class="card lo-values"><div class="card-head"><h2 class="card-title">${group.title}</h2></div>${group.rows}${valuesFoot()}</section>` : ''}</aside></div>`;
}

/** @returns {string} the editor page */
function renderEditor() {
  const closed = closedState();
  if (closed) return closed;
  const v = param('variant', 'A');
  return `${editorHead()}${v === 'B' ? variantB() : v === 'C' ? variantC() : variantA()}${saveBar()}`;
}

/**
 * Opens the picker dialog of a slot.
 * @param {string} path
 * @param {number} count number of equal slots the choice goes to
 */
function openPicker(path, count) {
  ED.picker = { path, count };
  ED.find = '';
  const n = resolve(ED.ship, ED.work).byPath.get(path);
  openDialog({ title: count > 1 ? `${n.name.replace(/ \d+$/, '')} 1–${count}: Teil wählen` : `${n.name}: Teil wählen`, wide: true, id: 'picker', body: `<div id="picker-body">${candidateList(n)}</div>`, foot: `<button type="button" class="btn btn-ghost foot-start" data-act="empty" data-path="${esc(path)}">${ic('minus')} <span>Slot leeren</span></button><button type="button" class="btn btn-ghost" data-act="factory" data-path="${esc(path)}">${ic('reset')} <span>Standard</span></button>` });
}

/**
 * Returns the paths a choice goes to: the slot, or its run of equal neighbours.
 * @param {string} path
 * @returns {string[]}
 */
function targets(path) {
  const many = ED.picker?.path === path ? ED.picker.count > 1 : ED.all && param('variant', 'A') === 'B';
  if (!many) return [path];
  const n = resolve(ED.ship, ED.work).byPath.get(path);
  const run = n.parent && runs(n.parent.kids.filter(hasEditable)).find((r) => r.some((x) => x.path === path));
  return run ? run.map((x) => x.path) : [path];
}

/**
 * Opens the dialog that moves an entry or a note to another slot.
 * @param {string} path
 * @param {boolean} noteOnly
 */
function openMove(path, noteOnly) {
  const { byPath } = resolve(ED.ship, ED.work);
  const e = ED.work.entries[path];
  const nodes = [...byPath.values()].filter((n) => n.path !== path && n.editable && (noteOnly || e.item === null || fit(n.port, e.item) !== 'no'));
  const opts = nodes.map((n) => `<option value="${esc(n.path)}">${esc(n.parent ? `${n.parent.name} › ${n.name}` : n.name)} – ${n.item === null ? 'leer' : esc(CAT.items[n.item].n)}</option>`).join('');
  const body = nodes.length ? `<p>${noteOnly ? 'Die Notiz' : `<strong>${e.item === null ? 'Leer' : esc(CAT.items[e.item].n)}</strong> mit Herkunft, Qualitäten, Notiz und allem darunter`} wandert auf den gewählten Slot.</p><div class="form-group"><label for="move-to">Ziel</label><select id="move-to">${opts}</select></div><p class="form-hint">Ein Eintrag am Ziel wird ersetzt. Hat das Ziel schon eine Notiz, bleibt sie dort, und die mitgebrachte bleibt am alten Slot.</p>` : '<p>Kein anderer Slot nimmt dieses Teil auf.</p>';
  openDialog({ title: noteOnly ? 'Notiz übertragen' : 'Auf anderen Slot übertragen', body, foot: `<button type="button" class="btn btn-ghost" data-act="close-dialog">Abbrechen</button>${nodes.length ? `<button type="button" class="btn btn--cta" data-act="do-move" data-path="${esc(path)}" data-note="${noteOnly ? 1 : ''}">Übertragen</button>` : ''}` });
}

/**
 * Opens a plain confirmation.
 * @param {string} title
 * @param {string} body
 * @param {string} act
 * @param {string} label
 * @param {boolean} [danger]
 */
function confirmDialog(title, body, act, label, danger) {
  openDialog({ title, body, danger, foot: `<button type="button" class="btn btn-ghost" data-act="close-dialog">Abbrechen</button><button type="button" class="btn ${danger ? 'btn-danger' : 'btn--cta'}" data-act="${act}">${label}</button>` });
}

/**
 * Handles the editor's inputs.
 * @param {Event} ev
 * @returns {boolean} whether the page needs a re-render
 */
function editorInput(ev) {
  const t = /** @type {HTMLInputElement} */ (ev.target);
  const path = t.dataset.path || '';
  if (t.dataset.input === 'find') {
    ED.find = t.value;
    const body = document.getElementById('picker-body');
    if (!body) return true;
    body.innerHTML = candidateList(resolve(ED.ship, ED.work).byPath.get(ED.picker.path));
    const again = /** @type {HTMLInputElement} */ (body.querySelector('[data-input="find"]'));
    again.focus(); again.setSelectionRange(ED.find.length, ED.find.length);
    return false;
  }
  if (t.dataset.input === 'q' && ev.type === 'input') { /** @type {HTMLElement} */ (t.nextElementSibling).textContent = t.value; return false; }
  if (ev.type !== 'change') return false;
  if (t.name?.startsWith('assign:')) { const p = t.name.slice(7); if (t.value) ED.work.assign[p] = t.value; else delete ED.work.assign[p]; touch(); return true; }
  switch (t.dataset.input) {
    case 'basis': ED.basis = t.value; return true;
    case 'all': ED.all = t.checked; return true;
    case 'paint': ED.work.paint = t.value || null; touch(); return true;
    case 'acq': case 'q': {
      const n = resolve(ED.ship, ED.work).byPath.get(path);
      const e = ED.work.entries[path] || (ED.work.entries[path] = { item: n.item, acq: 'unknown', q: [] });
      if (t.dataset.input === 'acq') { e.acq = t.value; if (t.value !== 'crafted') e.q = []; } else e.q[Number(t.dataset.i)] = Number(t.value);
      touch(); return true;
    }
    case 'note': if (t.value) ED.work.notes[path] = t.value; else delete ED.work.notes[path]; if (ED.id !== 'default') { stored().notes = structuredClone(ED.work.notes); toast('Notiz gespeichert.'); } return true;
    default: return false;
  }
}

/**
 * Handles the editor's clicks.
 * @param {HTMLElement} btn
 * @returns {boolean} whether the page needs a re-render
 */
function editorClick(btn) {
  const path = btn.dataset.path || '';
  const lo = ED.work;
  switch (btn.dataset.act) {
    case 'open': {
      if (ED.changes) { ED.next = btn.dataset.id; confirmDialog('Ungespeicherte Änderungen', `<p>„${esc(lo.name)}“ hat ${ED.changes} ungespeicherte Änderungen. Beim Wechsel gehen sie verloren.</p>`, 'open-anyway', 'Verwerfen und wechseln', true); return false; }
      openLoadout(String(btn.dataset.id)); return true;
    }
    case 'open-anyway': closeDialog(); openLoadout(ED.next); return true;
    case 'toggle': ED.open = ED.open === path ? null : path; return true;
    case 'select': ED.open = path; ED.find = ''; ED.pane = 'part'; return true;
    case 'pane': ED.pane = String(btn.dataset.pane); return true;
    case 'expand': if (ED.expanded.has(path)) ED.expanded.delete(path); else ED.expanded.add(path); return true;
    case 'cat': ED.cat = String(btn.dataset.cat); ED.open = null; return true;
    case 'menu': return true;
    case 'toggle-values': ED.valuesOpen = !ED.valuesOpen; return true;
    case 'sort': { ED.sort = String(btn.dataset.key); const body = document.getElementById('picker-body'); if (body) { body.innerHTML = candidateList(resolve(ED.ship, lo).byPath.get(ED.picker.path)); return false; } return true; }
    case 'pick': openPicker(path, 1); return false;
    case 'pick-run': openPicker(path, Number(btn.dataset.count)); return false;
    case 'choose': case 'empty': {
      const item = btn.dataset.act === 'empty' ? null : Number(btn.dataset.item);
      const list = targets(path);
      const res = list.map((p) => putPart(ED.ship, lo, p, item));
      const kept = res.reduce((a, r) => a + r.kept, 0); const dropped = res.reduce((a, r) => a + r.dropped, 0);
      closeDialog(); ED.picker = null; touch();
      if (kept || dropped) toast([kept ? `Darunter übernommen: ${kept}.` : '', dropped ? `Darunter entfernt, weil es nicht mehr passt: ${dropped}.` : ''].filter(Boolean).join(' '), dropped ? '' : 'info');
      return true;
    }
    case 'factory': for (const p of targets(path)) { for (const k of Object.keys(lo.entries)) if (k === p || k.startsWith(`${p}/`)) delete lo.entries[k]; } closeDialog(); ED.picker = null; touch(); return true;
    case 'move': openMove(path, false); return false;
    case 'move-note': openMove(path, true); return false;
    case 'do-move': {
      const to = /** @type {HTMLSelectElement} */ (document.getElementById('move-to')).value;
      if (!btn.dataset.note) {
        for (const k of Object.keys(lo.entries)) if (k.startsWith(`${to}/`)) delete lo.entries[k];
        const { stale: _stale, ...e } = lo.entries[path];
        lo.entries[to] = e; delete lo.entries[path];
        const { byPath } = resolve(ED.ship, lo);
        for (const k of Object.keys(lo.entries)) if (k.startsWith(`${path}/`) && byPath.has(to + k.slice(path.length))) { lo.entries[to + k.slice(path.length)] = lo.entries[k]; delete lo.entries[k]; }
      }
      if (lo.notes[path] && !lo.notes[to]) { lo.notes[to] = lo.notes[path]; delete lo.notes[path]; }
      closeDialog(); ED.open = to; touch(); toast('Übertragen.'); return true;
    }
    case 'drop-entry': delete lo.entries[path]; touch(); return true;
    case 'drop-note': delete lo.notes[path]; return true;
    case 'save': {
      if (param('state', 'normal') === 'conflict' && !ED.resolved) { ED.conflict = true; window.scrollTo(0, 0); return true; }
      lo.build = CAT.build.version; Object.assign(stored(), structuredClone(lo)); ED.changes = 0; toast('Loadout gespeichert.'); return true;
    }
    case 'conflict-merge': lo.entries.hardpoint_cooler_left = lo.entries.hardpoint_cooler_left || { item: partId('Glacier', 1), acq: 'unknown', q: [] }; ED.conflict = false; ED.resolved = true; toast('Neuer Stand geladen, deine Änderungen liegen darauf. Prüfe und speichere.'); return true;
    case 'conflict-load': openLoadout(ED.id); ED.resolved = true; ED.work.entries.hardpoint_cooler_left = { item: partId('Glacier', 1), acq: 'unknown', q: [] }; toast('Neuer Stand geladen.'); return true;
    case 'discard': openLoadout(ED.id); return true;
    case 'activate': loadouts().forEach((l) => { l.active = l.id === ED.id; }); lo.active = true; toast(`„${lo.name}“ ist aktiv.`); return true;
    case 'new': case 'copy': {
      const src = btn.dataset.act === 'copy' ? lo : DEFAULT;
      const id = `n${Date.now()}`;
      const base = btn.dataset.act === 'copy' && ED.id !== 'default' ? `${lo.name} (2)` : 'Neues Loadout';
      loadouts().push({ ...structuredClone(src), id, name: base, active: false, share: null }); openLoadout(id); toast(`„${base}“ angelegt.`); return true;
    }
    case 'rename': openDialog({ title: 'Name & Link', body: `<div class="form-group"><label for="lo-name">Name</label><input id="lo-name" maxlength="60" value="${esc(lo.name)}"></div><div class="form-group"><label for="lo-link">Link zu Erkul (optional)</label><input id="lo-link" type="url" value="${esc(lo.link)}" placeholder="https://www.erkul.games/…"><p class="form-hint">Nur ein Verweis. Das Basetool liest nichts von dort.</p></div>`, foot: `<button type="button" class="btn btn--cta" data-act="do-rename">${ic('save')} <span>Speichern</span></button>` }); return false;
    case 'do-rename': { const name = /** @type {HTMLInputElement} */ (document.getElementById('lo-name')).value.trim() || lo.name; const link = /** @type {HTMLInputElement} */ (document.getElementById('lo-link')).value; Object.assign(lo, { name, link }); Object.assign(stored(), { name, link }); closeDialog(); toast('Gespeichert.'); return true; }
    case 'share': confirmDialog('Loadout teilen', '<p>Jedes angemeldete Mitglied mit dem Code sieht Teile, Lackierung, Name und Werte, immer im aktuellen Stand. Herkunft, Qualitäten, Notizen, Erkul-Link und dein Name bleiben verborgen.</p>', 'do-share', 'Code erzeugen'); return false;
    case 'do-share': lo.share = 'Q4ZP8M1WXK'; stored().share = lo.share; closeDialog(); return true;
    case 'unshare': lo.share = null; stored().share = null; toast('Freigabe beendet. Der Code gilt nicht mehr.'); return true;
    case 'copy-link': toast('Link kopiert.', 'info'); return false;
    case 'delete': confirmDialog(`„${esc(lo.name)}“ löschen`, `<p>Das Loadout und ${Object.keys(lo.notes).length} Notizen werden endgültig gelöscht.</p>${lo.active ? '<p>Es ist aktiv. Danach zählt das Standard-Loadout, bis du ein anderes aktiv markierst.</p><p>Für den Einsatz „Konvoischutz Pyro“ hast du es gewählt; dort zeigt sich dann das aktive.</p>' : ''}${lo.share ? '<p>Die Freigabe endet.</p>' : ''}`, 'do-delete', 'Löschen', true); return false;
    case 'do-delete': STORE[ED.ship] = loadouts().filter((l) => l.id !== ED.id); closeDialog(); openLoadout(loadouts()[0]?.id || 'default'); toast('Loadout gelöscht.'); return true;
    case 'report': { const o = valueGroups().flatMap((g) => [...g.rows.matchAll(/lo-v__k">(.*?)<\/span>/g)].map((m) => m[1].replace(/<[^>]+>/g, '').trim())); openDialog({ title: 'Wert stimmt nicht', body: `<div class="form-group"><label for="r-v">Welcher Wert?</label><select id="r-v">${[...new Set(o)].map((x) => `<option>${esc(x)}</option>`).join('')}</select></div><div class="form-group"><label for="r-n">Was zeigt das Spiel?</label><input id="r-n" inputmode="decimal"></div><div class="form-group"><label for="r-t">Wie gemessen? (optional)</label><textarea id="r-t" rows="2" maxlength="500"></textarea></div><p class="form-hint">Mitgeschickt werden Schiffstyp, Build, Formelversion und die Teile mit Qualitäten. Name und Notizen nicht.</p>`, foot: '<button type="button" class="btn btn--cta" data-act="do-report">Melden</button>' }); return false; }
    case 'do-report': closeDialog(); toast('Danke, die Admins sehen deine Meldung.'); return false;
    default: return false;
  }
}
