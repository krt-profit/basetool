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
 * The loadouts of a mission's ships (REQ-MISSION-039, REQ-MISSION-040): one request fills the tab and
 * the crew board, and the owner of a ship chooses its loadout. The page tells with
 * `krt:mission-loadouts` whether the reader belongs to the circle, and `krt:loadouts-withheld` tells
 * the page that the server refused.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtLiveSync } from '/js/kernel/krt-live-sync.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { placeLoadoutLines } from '/js/loadout/loadout-places.js';
import { initLoadoutWindow } from '/js/loadout/loadout-window.js';

const REFUSED = [403, 404];

/**
 * Wires the loadouts of the page's mission.
 *
 * @param {HTMLElement} pane the tab, which carries the addresses and texts
 */
function initMissionLoadouts(pane) {
    const view = initLoadoutWindow();
    /** @type {{ unsubscribe(): void } | null} */
    let room = null;
    let latest = 0;

    /**
     * Empties the units whose line the answer no longer holds.
     *
     * @param {Set<string>} held the names of the lines that stand
     */
    function clearOthers(held) {
        document.querySelectorAll('[data-loadout-place]').forEach((place) => {
            const name = place.getAttribute('data-loadout-place') || '';
            if (name !== 'table' && !held.has(name)) place.replaceChildren();
        });
    }

    /** Leaves the circle: nothing of a loadout stays on the page. */
    function close() {
        latest += 1;
        room?.unsubscribe();
        room = null;
        view?.close();
        document
            .querySelectorAll('[data-loadout-place]')
            .forEach((place) => place.replaceChildren());
        document.dispatchEvent(new CustomEvent('krt:loadouts-withheld'));
    }

    /** Reads the loadouts and shows them, unless a later reading was started meanwhile. */
    async function load() {
        latest += 1;
        const turn = latest;
        const response = await krtFetch.get(pane.dataset.url || '').catch(() => null);
        const html = response?.ok ? await response.text() : '';
        if (turn !== latest) return;
        if (response?.ok) clearOthers(placeLoadoutLines(document, html));
        else if (response && REFUSED.includes(response.status)) close();
        else showFrontendErrorToast(pane.dataset.loadError || '');
    }

    /** Shows the loadouts and follows their changes. */
    function open() {
        room ??= krtLiveSync.subscribe(pane.dataset.topic || '', {
            onResync: changed,
            onChanged: changed,
        });
        void load();
    }

    /** Shows a peer's change, also in an open window. */
    function changed() {
        void load();
        view?.refresh();
    }

    krtEvents.on('click', 'loadout-window-open', (button) => view?.open(button.dataset.url || ''));
    krtEvents.on('change', 'mission-loadout-choose', async (field) => {
        const select = /** @type {HTMLSelectElement} */ (field);
        await krtFetch.write({
            method: 'PUT',
            url: select.dataset.url || '',
            payload: {
                loadoutId: select.value || null,
                choiceVersion: Number(select.dataset.version),
            },
            successMessage: pane.dataset.chosen,
            onConflict: (/** @type {any} */ body) => {
                showFrontendErrorToast(body?.detail || pane.dataset.loadError || '');
                return true;
            },
        });
        await load();
    });
    document.addEventListener('krt:mission-loadouts', (event) => {
        if (event.detail.readable) open();
        else close();
    });
    if (pane.dataset.readable === 'true') open();
}

const pane = document.getElementById('pane-loadouts');
if (pane) initMissionLoadouts(pane);
