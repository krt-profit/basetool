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

/** What an administrator does about a share: end it, ban its owner and lift the ban. */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { isConflict } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { runOnce } from '/js/kernel/run-once.js';
import { showFrontendErrorToast, showKrtConfirm } from '/js/kernel/toast.js';

/** The page whose relay endpoints take the writes. */
export const REPORTS_URL = '/admin/loadout-reports';

/** The status of a target that is gone. */
const HTTP_NOT_FOUND = 404;

/**
 * Builds the writer of a page that shows its state anew after each write, and after a refusal
 * because the state on view is old. A second press gets the outcome of the first until the page shows
 * the new state.
 *
 * @param {{ refresh: () => Promise<unknown>, text: (name: string) => string }} page shows the
 *     state of the server, and reads the page's texts
 * @returns {(method: string, path: string, success: string, payload?: object) => Promise<boolean>}
 *     sends a write below {@link REPORTS_URL} and tells whether it was accepted
 */
export function createModerator({ refresh, text }) {
    /** @type {(method: string, path: string, success: string, payload?: object) => Promise<boolean>} */
    async function send(method, path, success, payload) {
        const result = await krtFetch.write({
            method,
            url: REPORTS_URL + path,
            payload,
            successMessage: text(success),
            onError: async (/** @type {number} */ status, /** @type {any} */ body) => {
                if (status !== HTTP_NOT_FOUND && !isConflict(status, body)) return false;
                showFrontendErrorToast(body?.detail || text('loadError'));
                await refresh();
                return true;
            },
        });
        if (result.ok) await refresh();
        return result.ok;
    }

    return (method, path, success, payload) =>
        runOnce(`${method} ${path} ${JSON.stringify(payload)}`, () =>
            send(method, path, success, payload),
        );
}

/**
 * Wires the buttons that end a share, ban a member and lift a ban.
 *
 * @param {ReturnType<typeof createModerator>} send the page's writer
 * @param {(name: string) => string} text reads the page's texts
 */
export function initModeration(send, text) {
    krtEvents.on('click', 'loadout-member-share-end', async (button) => {
        if (!(await showKrtConfirm(text('endTitle'), text('endQuestion'), text('endTitle'))))
            return;
        await send(
            'DELETE',
            `/shares/${encodeURIComponent(button.dataset.loadoutId || '')}`,
            'ended',
        );
    });
    krtEvents.on('click', 'loadout-sharing-ban', async (button) => {
        const { name } = button.dataset;
        const title = name ? `${text('banTitle')}: ${name}` : text('banTitle');
        if (!(await showKrtConfirm(title, text('banQuestion'), text('banTitle')))) return;
        await send('PUT', `/bans/${encodeURIComponent(button.dataset.memberId || '')}`, 'banned');
    });
    krtEvents.on('click', 'loadout-sharing-lift', (button) =>
        send('DELETE', `/bans/${encodeURIComponent(button.dataset.memberId || '')}`, 'lifted'),
    );
}
