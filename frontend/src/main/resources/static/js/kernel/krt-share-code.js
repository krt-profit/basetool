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
 * Share codes on the pages: how a code reads, its link and where it leads (REQ-TRADE-088). The code
 * travels in request bodies only.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';

/** Where a code of a page is resolved. */
const LOOKUP = '/api/proxy/share-codes/lookup';

/** The problem code of a share that is unknown or was revoked. */
export const NOT_FOUND = 'NOT_FOUND';

/** How many characters the groups of a shown code have at most. */
const GROUP = 4;

/** The address of what a code opens, by the kind of share. */
const PATHS = /** @type {Record<string, string>} */ ({
    ROUTE: '/trade-routes/code/',
    LOADOUT: '/loadouts/code/',
});

/**
 * Writes a code in groups.
 *
 * @param {string} code the code
 * @returns {string} the code as it is read out
 */
export function groupedCode(code) {
    return (code.match(new RegExp(`.{1,${GROUP}}`, 'g')) ?? []).join('-');
}

/**
 * Builds the link of a code.
 *
 * @param {string} kind the kind of share, `ROUTE` or `LOADOUT`
 * @param {string} code the code
 * @returns {string} the whole address
 */
export function shareLink(kind, code) {
    return new URL(PATHS[kind] + code, window.location.origin).href;
}

/**
 * Finds out what a typed code opens.
 *
 * @param {string} typed the code as typed
 * @param {HTMLButtonElement | null} submitter the button that asked
 * @returns {Promise<string | { status: number, code: string | null, message: string | null }>} the
 *     address of the page, or why there is none
 */
export async function lookUpShareCode(typed, submitter) {
    const answer = await krtFetch.write({
        method: 'POST',
        url: LOOKUP,
        payload: { code: typed },
        toast: false,
        submitter: submitter ?? false,
        onError: () => true,
        onNetworkError: () => true,
    });
    const { ok, status, body } = answer;
    if (ok && PATHS[body?.kind]) return PATHS[body.kind] + encodeURIComponent(body.code);
    return { status, code: body?.code ?? null, message: body?.detail ?? body?.message ?? null };
}
