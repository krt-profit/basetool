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

import { bindHangarList } from '/js/hangar/hangar-list.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';

const COALESCE_MS = 1500;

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
    const topic = resultsContainer?.dataset.liveSyncTopic || '';
    const unitSections = krtPageSections.create({
        topicClass: 'HANGAR_UNIT',
        topic,
        sections: {
            ships: { container: '#squadron-results', refreshWhileModalOpen: true },
        },
        pageUrl: () => window.location.pathname + window.location.search,
        receiver: { coalesceMs: COALESCE_MS },
    });
    bindHangarList(unitSections, {
        form: filterForm,
        results: resultsContainer,
        searchId: 'squadron-ship-filter',
        listPath: '/hangar/squadron',
    });

    if (!topic) return;
    krtPageSections.create({
        topicClass: 'HANGAR_UNIT',
        topic,
        sections: { ships: { container: '#loadout-window', signal: true } },
        receiver: {
            coalesceMs: COALESCE_MS,
            // A resync omits signals, but the open window needs the current loadout too.
            expand: (keys) => (keys.length ? keys : ['ships']),
            refresh() {
                document.dispatchEvent(new CustomEvent('krt:loadouts-changed'));
            },
        },
    });
});
