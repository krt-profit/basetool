/** Choices of the prototype bar: parameter, label, options. */
const BAR = [
  ['page', 'Seite', [['editor', 'Loadout-Editor'], ['hangar', 'Meine Schiffe']]],
  ['ship', 'Schiff', [['titan', 'Avenger Titan (klein)'], ['polaris', 'Polaris (sehr groß)']]],
  ['state', 'Zustand', [['normal', 'Normal'], ['stale', 'Neuer Build: veraltet'], ['conflict', 'Konflikt beim Speichern'], ['banned', 'Teilen-Sperre'], ['notree', 'Ohne Slot-Daten'], ['concept', 'Konzeptschiff']]],
];
const VARIANTS = [['A', 'Slot-Tabelle, Werte daneben'], ['B', 'Werkbank mit drei Spalten'], ['C', 'Systeme als Reiter']];
const ENTRY = [['A', 'Zeile unter dem Namen'], ['B', 'Eigene Spalte']];

/** @returns {string} the hangar list with the way into the editor */
function renderHangar() {
  const v = param('entry', 'A');
  const stale = param('state', 'normal') === 'stale';
  const row = (s) => {
    const active = STORE[s.key].find((l) => l.active);
    const text = active ? esc(active.name) : 'Standard-Loadout';
    const flag = stale && active ? '<span class="chip chip--warning" title="Ein neuer Build hat Einträge entwertet.">Loadout prüfen</span>' : '';
    const count = STORE[s.key].length;
    const link = `<button type="button" class="ln-linkbtn" data-act="goto" data-ship="${s.key}">${text}</button>`;
    return `<tr><td><div class="hangar-row__ship"><label class="hangar-row__pick"><input type="checkbox" aria-label="Auswählen"></label><span class="hangar-row__name"><span class="cell-title">${esc(s.name)}</span> ${flag}<span class="cell-sub">${esc(s.type)}</span>${v === 'A' ? `<span class="lo-entry">${ic('gear')} ${link}${count > 1 ? ` <span class="cell-sub">+${count - 1} weitere</span>` : ''}</span>` : ''}</span></div></td>
      <td class="hangar-cell-loc">${s.loc}</td>${v === 'B' ? `<td data-label="Loadout">${link}<span class="cell-sub">${count} von 10</span></td>` : ''}<td class="hangar-cell-ins"><span class="chip${s.ins === 'LTI' ? ' chip--primary' : ''}">${s.ins === 'LTI' ? 'LTI' : `${s.ins} Mon.`}</span></td><td class="cell-status">${fitBadge(s.fitted)}</td><td class="hangar-cell-unit">${unitBadge(s.unit)}</td>
      <td class="cell-actions"><button type="button" class="btn btn-ghost btn-icon" data-act="goto" data-ship="${s.key}" title="Loadouts" aria-label="Loadouts">${ic('gear')}</button><button type="button" class="btn btn-ghost btn-icon" title="Einheit ändern" aria-label="Einheit ändern">${ic('users')}</button><button type="button" class="btn btn-ghost btn-icon" title="Bearbeiten" aria-label="Bearbeiten">${ic('edit')}</button></td></tr>`;
  };
  return `${pageHead({ eyebrow: 'Einsatz & Flotte', title: 'Hangar', actions: `<button type="button" class="btn btn-ghost">${ic('upload')} <span>Schiffsliste importieren</span></button><button type="button" class="btn btn--cta">${ic('plus')} <span>Schiff hinzufügen</span></button>` })}
    <nav class="tab-nav hangar-tabs" aria-label="Hangar"><a href="#" class="tab active"><span>Meine Schiffe</span><span class="tab-count">2</span></a><a href="#" class="tab"><span>Org-Einheit ALP</span><span class="tab-count">38</span></a></nav>
    <section class="list-panel"><div class="card card--flush"><div class="table-responsive"><table class="data-table data-table--stack hangar-table"><thead><tr><th>Schiff</th><th>Standort</th>${v === 'B' ? '<th>Aktives Loadout</th>' : ''}<th>Versicherung</th><th class="cell-status">Status</th><th>Einheit</th><th class="cell-actions"><span class="visually-hidden">Aktion</span></th></tr></thead><tbody>${Object.values(SHIP).map(row).join('')}</tbody></table></div></div></section>`;
}

/** Renders the page, keeping focus and the scroll of the panes. */
function render() {
  const app = /** @type {HTMLElement} */ (document.getElementById('app'));
  const a = /** @type {any} */ (document.activeElement);
  const keep = a?.id ? `#${CSS.escape(a.id)}` : a?.dataset?.input === 'find' ? '[data-input="find"]' : a?.dataset?.act && a.dataset.path ? `[data-act="${a.dataset.act}"][data-path="${CSS.escape(a.dataset.path)}"]` : null;
  const caret = a instanceof HTMLInputElement && a.type === 'search' ? a.selectionStart : null;
  const scroll = [...app.querySelectorAll('.lo-pane--slots, .lo-cand-scroll')].map((e) => e.scrollTop);
  app.innerHTML = param('page', 'editor') === 'hangar' ? renderHangar() : renderEditor();
  [...app.querySelectorAll('.lo-pane--slots, .lo-cand-scroll')].forEach((e, i) => { e.scrollTop = scroll[i] || 0; });
  if (keep) { const el = /** @type {any} */ (app.querySelector(keep)); if (el) { el.focus({ preventScroll: true }); if (caret !== null) el.setSelectionRange(caret, caret); } }
  renderBar();
}

/** Renders the prototype bar. */
function renderBar() {
  const field = (key, label, opts) => { const cur = param(key, opts[0][0]); return `<label class="ln-bar__field"><span>${label}</span><select data-bar="${key}">${opts.map(([v, l]) => `<option value="${v}"${v === cur ? ' selected' : ''}>${l}</option>`).join('')}</select></label>`; };
  const hangar = param('page', 'editor') === 'hangar';
  const dim = hangar ? ['entry', ENTRY] : ['variant', VARIANTS];
  const cur = dim[1].find(([v]) => v === param(dim[0], 'A')) || dim[1][0];
  /** @type {HTMLElement} */ (document.getElementById('proto-root')).innerHTML = `<div class="ln-bar" role="region" aria-label="Prototyp-Steuerung"><span class="ln-bar__tag">Prototyp</span><button type="button" class="ln-bar__arrow" data-step="-1" aria-label="Vorherige Variante">‹</button><strong class="ln-bar__variant">${cur[0]} · ${cur[1]}</strong><button type="button" class="ln-bar__arrow" data-step="1" aria-label="Nächste Variante">›</button>${BAR.map(([k, l, o]) => field(k, l, o)).join('')}</div>`;
}

/** @param {number} by */
function step(by) {
  const [key, list] = param('page', 'editor') === 'hangar' ? ['entry', ENTRY] : ['variant', VARIANTS];
  const i = list.findIndex(([v]) => v === param(key, 'A'));
  setParams({ [key]: list[(i + by + list.length) % list.length][0] });
  render();
}

/** Opens the ship named in the address. */
function openShip() {
  ED.ship = param('ship', 'titan'); ED.resolved = false; ED.expanded.clear();
  openLoadout(STORE[ED.ship].find((l) => l.active)?.id || STORE[ED.ship][0]?.id || 'default');
}

document.addEventListener('click', (ev) => {
  const t = /** @type {HTMLElement} */ (ev.target);
  const arrow = /** @type {HTMLElement|null} */ (t.closest('[data-step]'));
  if (arrow) { step(Number(arrow.dataset.step)); return; }
  const a = t.closest('a');
  if (a?.getAttribute('href') === '#') { ev.preventDefault(); if (a.classList.contains('page-eyebrow')) { setParams({ page: 'hangar' }); render(); return; } }
  const btn = /** @type {HTMLElement|null} */ (t.closest('[data-act]'));
  const wasOpen = ED.menu;
  ED.menu = btn?.dataset.act === 'menu' && !wasOpen;
  if (wasOpen && btn?.dataset.act !== 'menu') render();
  if (!btn) return;
  if (btn.dataset.act === 'close-dialog') { closeDialog(); return; }
  if (btn.dataset.act === 'goto') { setParams({ page: 'editor', ship: String(btn.dataset.ship) }); openShip(); window.scrollTo(0, 0); render(); return; }
  if (editorClick(btn)) render();
});
document.addEventListener('input', (ev) => { if (editorInput(ev)) render(); });
document.addEventListener('change', (ev) => {
  const t = /** @type {any} */ (ev.target);
  if (t.dataset.bar) { setParams({ [t.dataset.bar]: t.value }); if (t.dataset.bar !== 'page') openShip(); window.scrollTo(0, 0); render(); return; }
  if (t.dataset.input !== 'find' && editorInput(ev)) render();
});
document.addEventListener('keydown', (ev) => {
  const t = ev.target;
  if (t instanceof HTMLInputElement || t instanceof HTMLSelectElement || t instanceof HTMLTextAreaElement || document.querySelector('#dialog-root dialog')) return;
  if (ev.key === 'ArrowLeft') step(-1); else if (ev.key === 'ArrowRight') step(1);
});
openShip();
render();
