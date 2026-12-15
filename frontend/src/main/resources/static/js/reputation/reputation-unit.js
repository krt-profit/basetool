/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

/**
 * The tab „Org-Einheit" of the reputation page (REQ-REP-007): the search and the filters narrow
 * the list in place, the minimum standing offers the chosen scope's ladder, „+ n weitere" opens a
 * row's other holders, and a standing a member changes anywhere re-renders the list.
 */

import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { bindListFilter } from '/js/kernel/krt-list-filter.js';
import { krtFilterChips } from '/js/kernel/krt-filter-chips.js';
import { krtFilterPanel } from '/js/kernel/krt-filter-panel.js';

/** The id of the filter popover's panel. */
const FILTER_PANEL_ID = 'reputation-unit-filter-panel';

const results = document.getElementById('reputation-unit-results');
const filterForm = /** @type {HTMLFormElement | null} */ (
    document.getElementById('reputation-unit-filter-form')
);
const scopeSelect = /** @type {HTMLSelectElement | null} */ (
    document.getElementById('reputation-unit-scope')
);
const minSelect = /** @type {HTMLSelectElement | null} */ (
    document.getElementById('reputation-unit-min')
);
const minHint = document.getElementById('reputation-unit-min-hint');

/**
 * The rows whose other holders are open, by faction, scope and standing, so a re-render keeps them
 * open.
 *
 * @type {Set<string>}
 */
const openRows = new Set();

/**
 * Names a row by the standing it lists.
 *
 * @param {HTMLElement} row the row
 * @returns {string} `faction:scope:standing`
 */
function rowKey(row) {
    return `${row.dataset.factionId}:${row.dataset.scopeId}:${row.dataset.standingId}`;
}

/**
 * Opens or folds the other holders of a row and flips its toggle's label.
 *
 * @param {HTMLButtonElement} toggle the row's „+ n weitere" chip
 * @param {boolean} open whether to open them
 */
function setOpen(toggle, open) {
    const more = document.getElementById(toggle.getAttribute('aria-controls') || '');
    if (!more) return;
    more.hidden = !open;
    toggle.setAttribute('aria-expanded', String(open));
    toggle.textContent = open
        ? results?.dataset.less || toggle.dataset.more || ''
        : toggle.dataset.more || '';
}

/** Reopens the rows that were open before the list re-rendered. */
function restoreOpenRows() {
    if (!results || openRows.size === 0) return;
    /** @type {NodeListOf<HTMLButtonElement>} */ (
        results.querySelectorAll('button.chip-more[aria-controls]')
    ).forEach((toggle) => {
        const row = toggle.closest('tr[data-standing-id]');
        if (row instanceof HTMLElement && openRows.has(rowKey(row))) setOpen(toggle, true);
    });
}

/**
 * Offers the chosen scope's ladder as the minimum standing, or disables the choice without a
 * scope; the minimum starts over at „Alle" either way.
 */
function fillLadder() {
    if (!filterForm || !scopeSelect || !minSelect) return;
    const scopeId = scopeSelect.value;
    const ladder = scopeId
        ? /** @type {HTMLTemplateElement | null} */ (
              filterForm.querySelector(`template[data-ladder-for="${CSS.escape(scopeId)}"]`)
          )
        : null;
    minSelect.options.length = 1;
    if (ladder) minSelect.append(ladder.content.cloneNode(true));
    minSelect.value = '';
    minSelect.disabled = !ladder;
    minSelect.dataset.ladderFor = ladder ? scopeId : '';
    if (minHint) minHint.hidden = Boolean(ladder);
}

/** Rebuilds the minimum standing when the scope changed without the scope filter's own event. */
function syncLadder() {
    if (scopeSelect && minSelect && (minSelect.dataset.ladderFor || '') !== scopeSelect.value) {
        fillLadder();
    }
}

krtPageSections.create({
    topicClass: 'REPUTATION_UNITS',
    sections: { standings: { container: '#reputation-unit-results' } },
    pageUrl: () => location.pathname + location.search,
    topic: results ? results.dataset.liveSyncTopic || null : null,
    dict: () => ({ refreshError: results?.dataset.loadError || '' }),
    keys: { refreshErrorKey: 'refreshError' },
    receiver: { coalesceMs: 1500 },
});

scopeSelect?.addEventListener('change', fillLadder);

results?.addEventListener('click', (event) => {
    const target = /** @type {Element} */ (event.target);
    const toggle = target.closest ? target.closest('button.chip-more[aria-controls]') : null;
    if (!(toggle instanceof HTMLButtonElement) || !results.contains(toggle)) return;
    const row = toggle.closest('tr[data-standing-id]');
    const open = toggle.getAttribute('aria-expanded') !== 'true';
    if (row instanceof HTMLElement) {
        if (open) openRows.add(rowKey(row));
        else openRows.delete(rowKey(row));
    }
    setOpen(toggle, open);
});

document.addEventListener('krt:swapped', (event) => {
    const detail = /** @type {CustomEvent} */ (event).detail;
    if (!detail || detail.container !== results) return;
    syncLadder();
    restoreOpenRows();
    if (filterForm) krtFilterChips.refresh(filterForm);
    krtFilterPanel.refresh(FILTER_PANEL_ID);
});

bindListFilter({
    form: filterForm,
    results,
    searchId: 'reputation-unit-search',
    listPath: results ? results.dataset.listUrl || location.pathname : location.pathname,
});
