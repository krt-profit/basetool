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
import { isConflict } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtLiveSync } from '/js/kernel/krt-live-sync.js';
import { answerMark } from '/js/kernel/krt-live-sync-marks.js';
import { isHeld, pressSettled } from '/js/kernel/krt-press.js';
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
     * The choices under way by their address: how many are queued, and the counter of the last answer.
     *
     * @type {Map<string, { queued: number, version: number }>}
     */
    const choosing = new Map();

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

    /**
     * Reads the loadouts, shows them and follows their changes from that answer on, unless a later
     * reading was started meanwhile. While a choice is under way nothing is read, since its end
     * reads the state of the server.
     */
    async function load() {
        if (choosing.size) return;
        latest += 1;
        const turn = latest;
        const response = await krtFetch.get(pane.dataset.url || '').catch(() => null);
        const html = response?.ok ? await response.text().catch(() => null) : null;
        if (turn !== latest || choosing.size) return;
        if (response && REFUSED.includes(response.status)) {
            close();
            return;
        }
        if (html !== null) {
            for (const place of document.querySelectorAll('[data-loadout-place]')) {
                if (isHeld(place)) await pressSettled(place);
            }
            if (turn !== latest || choosing.size) return;
            clearOthers(placeLoadoutLines(document, html));
        } else showFrontendErrorToast(pane.dataset.loadError || '');
        room ??= krtLiveSync.subscribe(
            pane.dataset.topic || '',
            { onResync: changed, onChanged: changed },
            { since: (response && html !== null && answerMark(response)) || undefined },
        );
    }

    /** Shows a peer's change, also in an open window. */
    function changed() {
        void load();
        view?.refresh();
    }

    krtEvents.on('click', 'loadout-window-open', (button) => view?.open(button.dataset.url || ''));
    krtEvents.on('change', 'mission-loadout-choose', async (field) => {
        const select = /** @type {HTMLSelectElement} */ (field);
        const url = select.dataset.url || '';
        const loadoutId = select.value || null;
        const own = choosing.get(url) || { queued: 0, version: Number(select.dataset.version) };
        own.queued += 1;
        choosing.set(url, own);
        await krtFetch.write({
            method: 'PUT',
            url,
            serialize: `mission-loadout:${url}`,
            payload: () => ({ loadoutId, choiceVersion: own.version }),
            successMessage: pane.dataset.chosen,
            onSuccess: (/** @type {ApiDto<'MissionUnitLoadoutDto'>} */ body) => {
                own.version = body.choiceVersion ?? own.version;
            },
            onError: (/** @type {number} */ status, /** @type {any} */ body) => {
                if (!isConflict(status, body)) return false;
                showFrontendErrorToast(body?.detail || pane.dataset.loadError || '');
                return true;
            },
        });
        own.queued -= 1;
        if (own.queued) return;
        choosing.delete(url);
        await load();
    });
    document.addEventListener('krt:mission-loadouts', (event) => {
        if (event.detail.readable) void load();
        else close();
    });
    if (pane.dataset.readable === 'true') void load();
}

const pane = document.getElementById('pane-loadouts');
if (pane) initMissionLoadouts(pane);
