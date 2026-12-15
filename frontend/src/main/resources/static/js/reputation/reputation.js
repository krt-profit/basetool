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
 * The standings list of „Mein Ruf" and of the admin's member tab „Ruf" (REQ-REP-006): a picker
 * stores or clears its row's standing at once, the list re-renders in place and tells the member's
 * other open pages, and the search and the segment filter the list in place.
 */

import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { bindListFilter } from '/js/kernel/krt-list-filter.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';

/** The segments of the state filter that carry a count, with the stats attribute of each. */
const STATE_COUNTS = [
    ['RECORDED', 'data-recorded'],
    ['OPEN', 'data-open'],
];

const results = document.getElementById('reputation-results');
const filterForm = /** @type {HTMLFormElement | null} */ (
    document.getElementById('reputation-filter-form')
);

/**
 * Tells whether the member is working a standing picker of the list, so a peer's change waits.
 *
 * @param {string} _key the section key
 * @param {Element | '' | null} container the section's container
 * @returns {boolean} true while a picker of the container has the focus
 */
function pickerInUse(_key, container) {
    const active = document.activeElement;
    return (
        container instanceof Element &&
        active instanceof HTMLSelectElement &&
        container.contains(active)
    );
}

const sections = krtPageSections.create({
    topicClass: 'REPUTATION_OWN',
    sections: { standings: { container: '#reputation-results' } },
    pageUrl: () => location.pathname + location.search,
    topic: results ? results.dataset.liveSyncTopic || null : null,
    dict: () => ({ refreshError: results?.dataset.loadError || '' }),
    keys: { refreshErrorKey: 'refreshError' },
    receiver: { coalesceMs: 1500, busyTest: pickerInUse },
});

/**
 * Finds the row of one scope of one faction in the current list.
 *
 * @param {string} factionId the faction's id
 * @param {string} scopeId the scope's id
 * @returns {HTMLElement | null} the row, or null when the list does not show it
 */
function rowOf(factionId, scopeId) {
    if (!results) return null;
    return /** @type {HTMLElement | null} */ (
        results.querySelector(
            `tr[data-faction-id="${CSS.escape(factionId)}"][data-scope-id="${CSS.escape(scopeId)}"]`,
        )
    );
}

/**
 * Copies the segment counts the re-rendered list carries into the filter's segments.
 */
function syncStateCounts() {
    const stats = document.getElementById('reputation-stats');
    if (!filterForm || !stats) return;
    STATE_COUNTS.forEach(([value, name]) => {
        const count = stats.getAttribute(name);
        const input = filterForm.querySelector(`input[name="state"][value="${value}"]`);
        const badge = input?.closest('label')?.querySelector('.krt-segmented__count');
        if (badge && count !== null && count !== '') badge.textContent = count;
    });
}

/**
 * Stores the standing a row's picker names, or clears the row's standing for the empty choice,
 * then re-renders the list and gives the picker its focus back.
 *
 * @param {HTMLSelectElement} picker the row's standing picker
 */
async function save(picker) {
    const row = picker.closest('tr[data-scope-id]');
    if (!(row instanceof HTMLElement) || !results) return;
    const factionId = row.dataset.factionId || '';
    const scopeId = row.dataset.scopeId || '';
    const standingId = picker.value;
    const base = `${results.dataset.listUrl}/factions/${encodeURIComponent(
        factionId,
    )}/scopes/${encodeURIComponent(scopeId)}`;
    /** @returns {string} the version the list shows for the row now, empty while none is stored */
    const version = () => rowOf(factionId, scopeId)?.dataset.version || '';
    const clearing = standingId === '';
    if (clearing && version() === '') return;
    const result = await sections.write({
        method: clearing ? 'DELETE' : 'PUT',
        url: () => (clearing ? `${base}?version=${encodeURIComponent(version())}` : base),
        payload: clearing
            ? undefined
            : () => ({ standingId, version: version() === '' ? null : Number(version()) }),
        serialize: `reputation:${factionId}:${scopeId}`,
        submitter: false,
        successMessage: clearing ? results.dataset.cleared : results.dataset.saved,
        refresh: 'standings',
        onConflict() {
            showFrontendErrorToast(results.dataset.conflict || '');
            return true;
        },
    });
    if (!result.ok) await sections.refresh('standings', { broadcast: false });
    const picked = rowOf(factionId, scopeId)?.querySelector('select.reputation-standing');
    if (picked instanceof HTMLSelectElement) picked.focus();
}

results?.addEventListener('change', (event) => {
    const picker = event.target;
    if (picker instanceof HTMLSelectElement && picker.classList.contains('reputation-standing')) {
        void save(picker);
    }
});

document.addEventListener('krt:swapped', (event) => {
    const detail = /** @type {CustomEvent} */ (event).detail;
    if (detail && detail.container === results) syncStateCounts();
});

bindListFilter({
    form: filterForm,
    results,
    searchId: 'reputation-search',
    listPath: results ? results.dataset.listUrl || location.pathname : location.pathname,
});
