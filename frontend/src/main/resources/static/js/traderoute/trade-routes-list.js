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

/** The page "Routen" with the saved, the unit and the shared routes and the ended flights (REQ-TRADE-107). */

import { openCodeDialog } from '/js/traderoute/route-code.js';
import { krtLiveSync } from '/js/kernel/krt-live-sync.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { groupedCode, shareLink } from '/js/kernel/krt-share-code.js';
import { deleteEntry, flownAgain, openEntry, ownEntryUrl } from '/js/traderoute/flight-entry.js';
import { age, time } from '/js/traderoute/route-format.js';
import {
    copy,
    deleteRoute,
    openRenameDialog,
    openSaveFlownDialog,
    openShareDialog,
    revokeShare,
} from '/js/traderoute/route-dialogs.js';
import { listedContent } from '/js/traderoute/route-content.js';
import { readSavedRoutes } from '/js/traderoute/route-reads.js';

/** @import { SentContent } from '/js/traderoute/route-content.js' */

const LISTS = '#route-lists';

const lists = /** @type {HTMLElement} */ (document.querySelector(LISTS));

/** Writes the codes of the list in groups and how old each stored state is. */
function writeRows() {
    for (const element of lists.querySelectorAll('[data-route-age]')) {
        const stored = /** @type {HTMLTimeElement} */ (element);
        stored.textContent = age(stored.dateTime);
        stored.title = time(stored.dateTime);
    }
    for (const code of lists.querySelectorAll('[data-share-code]')) {
        code.textContent = groupedCode(code.getAttribute('data-share-code') ?? '');
    }
}

const sections = krtPageSections.create({
    topicClass: 'TRADE_ROUTES_OWN',
    sections: {
        saved: { container: LISTS, fragmentValue: 'results' },
        shares: { container: LISTS, fragmentValue: 'results' },
        'flight-history': { container: LISTS, fragmentValue: 'results' },
    },
    pageUrl: () => location.pathname + location.search,
    topic: lists.dataset.liveSyncTopic || null,
    dict: () => ({ refreshError: lists.dataset.loadError || '' }),
    keys: { refreshErrorKey: 'refreshError' },
    receiver: { coalesceMs: 300 },
});

/**
 * Draws the lists anew; the backend tells the member's other tabs.
 *
 * @param {'saved' | 'shares' | 'flight-history'} section what changed
 */
function refresh(section) {
    sections.refresh(section, { broadcast: false });
}

/** Draws the lists anew after a change of a unit's routes, which they show beside the saved ones. */
const refreshUnits = () => refresh('saved');

/**
 * Reads the kind of route a row shows.
 *
 * @param {DOMStringMap} data the data of its button
 * @returns {'saved' | 'unit'} the kind
 */
const kindOf = ({ kind }) => (kind === 'unit' ? 'unit' : 'saved');

/**
 * Saves the route of an ended flight.
 *
 * @param {string} entryId the entry
 * @param {string} title its stop sequence
 */
const saveFlight = (entryId, title) =>
    openSaveFlownDialog(entryId, title, Number(lists.dataset.savedLimit), () => refresh('saved'));

/**
 * Opens the detail of an ended flight.
 *
 * @param {string} id the entry
 */
const showFlight = (id) =>
    openEntry(ownEntryUrl(id), {
        again: flownAgain(id),
        save: (title) => saveFlight(id, title),
    });

/**
 * Reads what a saved route holds.
 *
 * @param {string} id the route
 * @returns {Promise<SentContent | null>} the content, null when it cannot be read
 */
async function savedContent(id) {
    const routes = await readSavedRoutes().catch(() => []);
    const route = routes.find((line) => line.id === id);
    return route ? listedContent(route) : null;
}

/** @type {Record<string, (data: DOMStringMap) => void>} */
const ACTIONS = {
    share: ({ id = '', name = '' }) =>
        openShareDialog({ savedRouteId: id }, name, savedContent(id)),
    rename: (data) => {
        const { id = '', unitId, name = '', note = '', labelVersion } = data;
        const route = { id, unitId, name, note, labelVersion: Number(labelVersion) };
        openRenameDialog(kindOf(data), route, () => refresh('saved'));
    },
    delete: (data) => {
        const { id = '', unitId, name = '', contentVersion } = data;
        const route = { id, unitId, name, contentVersion: Number(contentVersion) };
        deleteRoute(kindOf(data), route, () => refresh('saved'));
    },
    'copy-link': ({ code = '' }) => copy(shareLink('ROUTE', code), 'copied.link'),
    'copy-code': ({ code = '' }) => copy(groupedCode(code), 'copied.code'),
    revoke: ({ id = '' }) => revokeShare(id, () => refresh('shares')),
    'save-flight': ({ id = '', name = '' }) => saveFlight(id, name),
    'delete-flight': ({ id = '', name = '' }) =>
        deleteEntry(id, name, () => refresh('flight-history')),
};

lists.addEventListener('click', (event) => {
    const target = /** @type {Element} */ (event.target);
    const entry = target.closest('[data-flight-entry]')?.getAttribute('data-flight-entry');
    if (entry && !event.ctrlKey && !event.metaKey && !event.shiftKey) {
        event.preventDefault();
        void showFlight(entry);
        return;
    }
    const button = target.closest('[data-route-row]');
    if (!button) return;
    const { dataset } = /** @type {HTMLElement} */ (button);
    ACTIONS[dataset.routeRow ?? '']?.(dataset);
});

for (const topic of (lists.dataset.unitTopics ?? '').split(' ').filter(Boolean)) {
    krtLiveSync.subscribe(topic, {
        onChanged: refreshUnits,
        onResync: refreshUnits,
        onDenied: () => {
            /** @type {HTMLElement} */ (document.getElementById('route-lists-not-live')).hidden =
                false;
        },
    });
}
const asked = new URLSearchParams(window.location.search).get('entry');
if (asked) void showFlight(asked);
new MutationObserver(writeRows).observe(lists, { childList: true });
writeRows();

/** @type {HTMLElement} */ (document.getElementById('route-code')).addEventListener(
    'click',
    openCodeDialog,
);
