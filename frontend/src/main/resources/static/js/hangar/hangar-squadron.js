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

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';

/**
 * The ship types whose owner rows are open, so that a new list shows them again.
 *
 * @type {Set<string>}
 */
const openTypes = new Set();

/**
 * Opens or closes the owner rows of one ship type in the org-unit overview. Opened rows ask for the
 * lines that lead to their loadouts.
 *
 * @param {HTMLElement} toggle the type row's chevron button
 * @param {boolean} open whether the rows show
 */
function setSquadronOwners(toggle, open) {
    const groupId = toggle.getAttribute('aria-controls');
    const group = groupId ? document.getElementById(groupId) : null;
    if (!group) {
        return;
    }
    toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
    group.hidden = !open;
    toggle.closest('tr')?.classList.toggle('is-open', open);
    const shipType = group.dataset.shipType || '';
    if (!open) {
        openTypes.delete(shipType);
        return;
    }
    openTypes.add(shipType);
    if (group.dataset.loadoutsUrl) {
        document.dispatchEvent(new CustomEvent('krt:loadout-lines', { detail: { group } }));
    }
}

/** Opens the owner rows again that were open before the list was rendered anew. */
function reopenSquadronOwners() {
    document.querySelectorAll('#squadron-results .hangar-tree__toggle').forEach((toggle) => {
        const group = document.getElementById(toggle.getAttribute('aria-controls') || '');
        if (toggle instanceof HTMLElement && openTypes.has(group?.dataset.shipType || '')) {
            setSquadronOwners(toggle, true);
        }
    });
}

document.addEventListener('krt:swapped', (event) => {
    if (event.detail?.container?.id === 'squadron-results') {
        reopenSquadronOwners();
    }
});

document.addEventListener('click', (event) => {
    const target = event.target instanceof Element ? event.target : null;
    const toggle = target ? target.closest('.hangar-tree__toggle') : null;
    if (toggle instanceof HTMLElement) {
        setSquadronOwners(toggle, toggle.getAttribute('aria-expanded') !== 'true');
    }
});

document.addEventListener('DOMContentLoaded', () => {
    const filterForm = /** @type {HTMLFormElement | null} */ (
        document.getElementById('squadron-filter-form')
    );
    const resultsContainer = document.getElementById('squadron-results');
    const searchInput = /** @type {HTMLInputElement | null} */ (
        document.getElementById('squadron-ship-filter')
    );
    /** @type {number | null} */
    let squadronFilterTimer = null;

    /**
     * Swaps the overview for the given URL, or for the filter form's current state.
     *
     * @param {string | null} url the target URL, or null to build it from the filter form
     */
    function applySquadronFilter(url) {
        let target = url;
        if (!target) {
            const params = new URLSearchParams();
            if (filterForm) {
                const data = new FormData(filterForm);
                for (const [key, value] of data.entries()) {
                    if (value !== '') {
                        params.append(key, String(value));
                    }
                }
            }
            const query = params.toString();
            target = `/hangar/squadron${query ? `?${query}` : ''}`;
        }
        if (!resultsContainer) {
            window.location.assign(target);
            return;
        }
        krtFetch.swap({ url: target, container: resultsContainer, history: true });
    }

    if (filterForm) {
        filterForm.addEventListener('submit', (event) => {
            event.preventDefault();
            clearTimeout(squadronFilterTimer ?? undefined);
            applySquadronFilter(null);
        });
    }
    if (searchInput) {
        searchInput.addEventListener('input', () => {
            clearTimeout(squadronFilterTimer ?? undefined);
            squadronFilterTimer = window.setTimeout(() => {
                applySquadronFilter(null);
            }, 300);
        });
    }
    if (resultsContainer) {
        resultsContainer.addEventListener('click', (event) => {
            const target = event.target instanceof Element ? event.target : null;
            const clear = target ? target.closest('[data-testid="empty-state-action"]') : null;
            if (!clear || !resultsContainer.contains(clear)) {
                return;
            }
            event.preventDefault();
            if (searchInput) {
                searchInput.value = '';
            }
            clearTimeout(squadronFilterTimer ?? undefined);
            applySquadronFilter(clear.getAttribute('href'));
        });
    }
    krtFetch.bindSwap({ container: '#squadron-results', history: true });

    const unitTopic = resultsContainer ? resultsContainer.dataset.liveSyncTopic || '' : '';
    if (unitTopic) {
        krtPageSections.create({
            topicClass: 'HANGAR_UNIT',
            sections: {
                ships: { container: '#squadron-results', refreshWhileModalOpen: true },
            },
            pageUrl() {
                const query = new URLSearchParams(window.location.search).toString();
                return `/hangar/squadron${query ? `?${query}` : ''}`;
            },
            topic: unitTopic,
            receiver: {
                coalesceMs: 1500,
                refresh(keys, run) {
                    document.dispatchEvent(new CustomEvent('krt:loadouts-changed'));
                    run(keys);
                },
            },
        });
    }
});

document.addEventListener('DOMContentLoaded', () => {
    if (!document.querySelector('#squadron-results')) return;
    krtPageSections.create({
        topicClass: 'CATALOGUE',
        topic: 'catalogue',
        sections: { catalogue: { container: '#squadron-results' } },
        pageUrl() {
            return window.location.pathname + window.location.search;
        },
        receiver: { coalesceMs: 1500 },
    });
});
