/** Three ways to open another member's loadout, switchable with ?variant= on the mission, the unit tab and the member hangar. */
const VARIANTS = [['D', 'Gewählt: Fenster + Tabelle'], ['A', 'Zeile, öffnet Fenster'], ['B', 'Klappt an Ort auf'], ['C', 'Eigener Reiter und Seite']];
const PAGES = [['mission', 'Einsatz'], ['unit', 'Einheitshangar'], ['member', 'Mitgliederhangar (Admin)'], ['share', 'Geteiltes Loadout'], ['hangar', 'Meine Schiffe: Code öffnen'], ['reports', 'Meldungen (Admin)']];
const ROLES = { mission: [['participant', 'Teilnehmer'], ['manager', 'Leitung'], ['reader', 'Nur Leser']], unit: [['officer', 'Führung'], ['plain', 'Mitglied']], share: [['member', 'Mitglied'], ['admin', 'Admin']] };
const STATES = {
  mission: [['normal', 'Läuft'], ['stale', 'Teile veraltet'], ['finished', 'Abgeschlossen']],
  unit: [['normal', 'Normal'], ['stale', 'Teile veraltet']],
  member: [['normal', 'Normal'], ['stale', 'Teile veraltet']],
  share: [['normal', 'Normal'], ['stale', 'Teile veraltet'], ['noship', 'Kein passendes Schiff'], ['full', 'Zehn Loadouts'], ['ended', 'Beendet / unbekannt'], ['dormant', 'Ruht']],
};
const RENDER = { mission: missionPage, unit: unitPage, member: memberPage, share: sharePage, hangar: hangarPage, reports: reportsPage };

/** @returns {string} */
function page() { return param('page', 'mission'); }

/** Renders the page, the open window and the prototype bar. */
function render() {
  const a = /** @type {any} */ (document.activeElement);
  const keep = a?.id ? `#${CSS.escape(a.id)}` : a?.dataset?.path ? `[data-path="${CSS.escape(a.dataset.path)}"]` : a?.dataset?.key ? `[data-key="${a.dataset.key}"]` : a?.dataset?.input ? `[data-input="${a.dataset.input}"]` : null;
  const own = R.key && param('variant', 'D') === 'C';
  /** @type {HTMLElement} */ (document.getElementById('app')).innerHTML = own ? readPage(R.key) : RENDER[page()]();
  const body = document.getElementById('read-body');
  if (body && R.key) { const top = body.parentElement.scrollTop; body.innerHTML = readBody(R.key); body.parentElement.scrollTop = top; }
  if (keep) /** @type {any} */ ((body || document).querySelector(keep))?.focus({ preventScroll: true });
  renderBar();
}

/** Renders the prototype bar. */
function renderBar() {
  const field = (key, label, opts) => { const cur = param(key, opts[0][0]); return `<label class="ln-bar__field"><span>${label}</span><select data-bar="${key}">${opts.map(([v, l]) => `<option value="${v}"${v === cur ? ' selected' : ''}>${l}</option>`).join('')}</select></label>`; };
  const p = page();
  const cur = VARIANTS.find(([v]) => v === param('variant', 'D'));
  const varied = ['mission', 'unit', 'member'].includes(p);
  /** @type {HTMLElement} */ (document.getElementById('proto-root')).innerHTML = `<div class="ln-bar" role="region" aria-label="Prototyp-Steuerung"><span class="ln-bar__tag">Prototyp</span>${varied ? `<button type="button" class="ln-bar__arrow" data-step="-1" aria-label="Vorherige Variante">‹</button><strong class="ln-bar__variant">${cur[0]} · ${cur[1]}</strong><button type="button" class="ln-bar__arrow" data-step="1" aria-label="Nächste Variante">›</button>` : ''}${field('page', 'Seite', PAGES)}${p === 'share' ? field('ship', 'Schiff', [['titan', 'Avenger Titan'], ['polaris', 'Polaris']]) : ''}${ROLES[p] ? field('role', 'Rolle', ROLES[p]) : ''}${STATES[p] ? field('state', 'Zustand', STATES[p]) : ''}</div>`;
}

/** Closes the read view and forgets what was open in it. */
function closeRead() { Object.assign(R, { key: null, lo: null, changedOnly: false }); Object.assign(ED, { open: null, valuesOpen: false, basis: 'default' }); ED.expanded.clear(); }

/** @param {number} by */
function step(by) {
  if (!['mission', 'unit', 'member'].includes(page())) return;
  const i = VARIANTS.findIndex(([v]) => v === param('variant', 'D'));
  closeRead(); setParams({ variant: VARIANTS[(i + by + VARIANTS.length) % VARIANTS.length][0] }); render();
}

/** @param {string} to */
function go(to) { closeRead(); closeDialog(); setParams({ page: to, role: null, state: null }); window.scrollTo(0, 0); render(); }

/** @param {string} key */
function openRead(key) {
  const same = R.key === key;
  closeRead();
  const v = param('variant', 'D');
  if (v === 'B' && same) { render(); return; }
  R.key = key;
  if (v === 'A' || v === 'D') {
    const ctx = contextOf(key);
    const d = openDialog({ title: ctx.title, id: 'read', wide: true, body: `<p class="lo-subtitle">${esc(ctx.sub)}</p><div id="read-body"></div>`, foot: '<button type="button" class="btn btn-ghost" data-act="close-dialog">Schließen</button>' });
    d.addEventListener('close', () => { if (R.key === key) { closeRead(); render(); } });
  }
  if (v === 'C') window.scrollTo(0, 0);
  render();
}

/**
 * Opens a confirmation.
 * @param {string} title @param {string} body @param {string} act @param {string} label @param {boolean} [danger] @param {string} [data]
 */
function ask(title, body, act, label, danger, data = '') {
  openDialog({ title, body, danger, foot: `<button type="button" class="btn btn-ghost" data-act="close-dialog">Abbrechen</button><button type="button" class="btn ${danger ? 'btn-danger' : 'btn--cta'}" data-act="${act}" data-id="${esc(data)}">${label}</button>` });
}

/** Opens the dialog that takes a shared loadout over. */
function openTake() {
  const ship = param('ship', 'titan');
  const ships = ship === 'titan' ? [['Nachtfalke', STORE.titan.length], ['Loaner Avenger Titan', 0]] : [['Schwerer Kreuzer', STORE.polaris.length]];
  openDialog({ title: 'Loadout übernehmen', body: `<div class="form-group"><label for="take-ship">Auf welches Schiff?</label><select id="take-ship">${ships.map(([n, c]) => `<option>${n} (${c} von 10 Loadouts)</option>`).join('')}</select></div><div class="form-group"><label for="take-name">Name</label><input id="take-name" maxlength="60" value="${esc(OTHERS[ship].name)}"></div><p class="form-hint">Du bekommst eine eigene Kopie, wie das Loadout jetzt ist. Spätere Änderungen am Original kommen nicht mit. Die Kopie ist nicht aktiv, und die Herkunft jedes Teils steht auf „Unbekannt“.</p>`, foot: '<button type="button" class="btn btn-ghost" data-act="close-dialog">Abbrechen</button><button type="button" class="btn btn--cta" data-act="do-take">Übernehmen</button>' });
}

/** @param {HTMLElement} btn */
function act(btn) {
  const d = btn.dataset;
  const ctx = R.key ? contextOf(R.key) : null;
  switch (d.act) {
    case 'close-dialog': closeDialog(); return;
    case 'page': go(String(d.page)); return;
    case 'read': openRead(String(d.key)); return;
    case 'toggle': ED.open = ED.open === d.path ? null : d.path; break;
    case 'expand': if (ED.expanded.has(d.path)) ED.expanded.delete(d.path); else ED.expanded.add(d.path); break;
    case 'toggle-values': ED.valuesOpen = !ED.valuesOpen; break;
    case 'mtab': setParams({ mtab: String(d.tab) }); break;
    case 'rtab': setParams({ rtab: String(d.tab) }); break;
    case 'unfold': if (UNFOLDED.has(d.ship)) UNFOLDED.delete(d.ship); else UNFOLDED.add(d.ship); break;
    case 'admin-lo': R.lo = d.id; ED.open = null; break;
    case 'admin-unshare': MEMBER.ships.flatMap((s) => s.los).find((l) => l.id === ctx.lo.id).share = null; toast('Freigabe beendet. Moth wird benachrichtigt.'); break;
    case 'admin-delete': { const { id, name, active, share } = ctx.lo; const ship = ctx.ship; closeDialog(); ask(`„${esc(name)}“ löschen`, `<p>Das Loadout von ${MEMBER.name} wird endgültig gelöscht, zusammen mit allen privaten Notizen darin. Du kannst nicht sehen, ob es welche gibt.</p>${active ? '<p>Es ist aktiv. Danach zählt das Standard-Loadout.</p>' : ''}${share ? '<p>Die Freigabe endet.</p>' : ''}<p>${MEMBER.name} wird benachrichtigt.</p>`, 'do-admin-delete', 'Endgültig löschen', true, `${ship}:${id}`); return; }
    case 'do-admin-delete': { const [ship, id] = String(d.id).split(':'); const s = MEMBER.ships.find((x) => x.ship === ship); s.los = s.los.filter((l) => l.id !== id); closeDialog(); closeRead(); toast('Loadout gelöscht.'); break; }
    case 'ban': ask('Teilen sperren', `<p>${esc(d.name)} kann danach keine Loadouts und keine Handelsrouten mehr per Code teilen. Alle laufenden Freigaben enden sofort und kommen auch nach dem Aufheben nicht zurück.</p><p>Eigene Loadouts, das Öffnen fremder Codes und das Übernehmen bleiben möglich. ${esc(d.name)} wird benachrichtigt.</p>`, 'do-ban', 'Teilen sperren', true, d.name); return;
    case 'do-ban': closeDialog(); BANS.push({ n: String(d.id), by: 'Vantage', at: '22.12.2026' }); if (d.id === MEMBER.name) { MEMBER.banned = true; MEMBER.ships.flatMap((s) => s.los).forEach((l) => { l.share = null; }); } REPORTS.filter((r) => r.owner === d.id).forEach((r) => { r.running = false; }); toast(`${d.id} kann nicht mehr teilen.`); if (page() === 'share') setParams({ state: 'ended' }); break;
    case 'unban': MEMBER.banned = false; toast('Sperre aufgehoben.'); break;
    case 'lift': BANS.splice(Number(d.id), 1); toast('Sperre aufgehoben.'); break;
    case 'end-share': REPORTS.filter((r) => String(r.id) === d.id).forEach((r) => { r.running = false; }); toast('Freigabe beendet. Der Besitzer wird benachrichtigt.'); if (page() === 'share') setParams({ state: 'ended' }); break;
    case 'view-share': go('share'); setParams({ role: 'admin' }); break;
    case 'close-report': REPORTS.splice(REPORTS.findIndex((r) => String(r.id) === d.id), 1); toast('Meldung erledigt.'); break;
    case 'take': openTake(); return;
    case 'do-take': closeDialog(); toast('Übernommen. Das neue Loadout liegt in „Meine Schiffe“ und ist noch nicht aktiv.'); return;
    case 'report': openDialog({ title: 'Loadout melden', body: '<p>Die Admins sehen den Namen des Loadouts, den Besitzer und dich. Der Besitzer erfährt nicht, wer gemeldet hat.</p><div class="form-group"><label for="rep">Was stimmt nicht? (optional)</label><textarea id="rep" rows="3" maxlength="500"></textarea></div>', foot: '<button type="button" class="btn btn-ghost" data-act="close-dialog">Abbrechen</button><button type="button" class="btn btn--cta" data-act="do-report">Melden</button>' }); return;
    case 'do-report': closeDialog(); toast('Gemeldet. Die Admins sehen es sich an.'); return;
    case 'code': openDialog({ title: 'Code öffnen', body: '<div class="form-group"><label for="code-in">Freigabecode eines Loadouts oder einer Handelsroute</label><input id="code-in" maxlength="14" autocomplete="off" placeholder="R7KQ-2M9X-PD"><p class="form-hint">Zehn Zeichen. Groß- und Kleinschreibung und Bindestriche sind egal. Loadouts und Handelsrouten gehen beide. Im Prototyp öffnet jeder Code mit zehn Zeichen ein Loadout, mit T am Anfang eine Route.</p></div>', foot: '<button type="button" class="btn btn-ghost" data-act="close-dialog">Abbrechen</button><button type="button" class="btn btn--cta" data-act="code-go">Öffnen</button>' }); return;
    case 'code-go': { const code = /** @type {HTMLInputElement} */ (document.getElementById('code-in')).value.replace(/[\s-]/g, ''); const ok = code.length === 10; if (ok && /^t/i.test(code)) { closeDialog(); toast('Das ist eine Handelsroute. Hier öffnet sich die Seite der geteilten Route.', 'info'); return; } go('share'); if (!ok) setParams({ state: 'ended' }); break; }
    default: return;
  }
  render();
}

document.addEventListener('click', (ev) => {
  const t = /** @type {HTMLElement} */ (ev.target);
  const arrow = /** @type {HTMLElement|null} */ (t.closest('[data-step]'));
  if (arrow) { step(Number(arrow.dataset.step)); return; }
  const a = t.closest('a');
  if (a?.getAttribute('href') === '#') {
    ev.preventDefault();
    if (a.classList.contains('page-eyebrow')) { if (R.key) { closeRead(); render(); } else if (page() === 'share') go('hangar'); return; }
  }
  const btn = /** @type {HTMLElement|null} */ (t.closest('[data-act]'));
  if (btn) act(btn);
});
document.addEventListener('change', (ev) => {
  const t = /** @type {any} */ (ev.target);
  if (t.dataset.bar) { closeRead(); closeDialog(); setParams(t.dataset.bar === 'page' ? { page: t.value, role: null, state: null } : { [t.dataset.bar]: t.value }); window.scrollTo(0, 0); render(); return; }
  if (t.dataset.input === 'changed') R.changedOnly = t.checked;
  else if (t.dataset.input === 'basis') ED.basis = t.value;
  else if (t.dataset.input === 'choice') { MINE.choice = t.value; toast('Gespeichert. Leitung und Teilnehmer sehen es sofort.'); } else return;
  render();
});
document.addEventListener('keydown', (ev) => {
  const t = ev.target;
  if (t instanceof HTMLInputElement || t instanceof HTMLSelectElement || t instanceof HTMLTextAreaElement || document.querySelector('#dialog-root dialog')) return;
  if (ev.key === 'ArrowLeft') step(-1); else if (ev.key === 'ArrowRight') step(1);
});
render();
