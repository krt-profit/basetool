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
 * Stores a route from a dialog, which shows that it runs and stays open with the reason when the route
 * was not stored (REQ-TRADE-148).
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { isLost } from '/js/traderoute/lost-answer.js';
import { refusalOf } from '/js/traderoute/route-job.js';
import { withWait, workingStatus } from '/js/traderoute/route-status.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { ComputedRoute, FlownRoute } from '/js/traderoute/route-work.js' */

/** The refusals of a route that changed since the page read it. */
const CHANGED = ['OPTIMISTIC_LOCK', 'TRADE_ROUTE_FLIGHT_CHANGED'];

/**
 * The route of a running flight, which may change while a dialog is open.
 *
 * @typedef {object} LiveRoute
 * @property {() => FlownRoute} current names it as the page shows it
 * @property {() => Promise<unknown>} refresh reads it again
 */

/** @typedef {ComputedRoute | LiveRoute} StorableRoute */

/**
 * A request that stores a route.
 *
 * @typedef {object} Storing
 * @property {string} url the address
 * @property {object} payload the body
 * @property {{ done: string, failed: string }} texts the keys of what it says at its end
 * @property {LiveRoute | null} live the route of the flight it stores, null for any other one
 * @property {HTMLButtonElement | null} submitter the pressed button
 * @property {(route: any) => void} onStored hears of the stored route
 */

/**
 * Names a route for a request.
 *
 * @param {StorableRoute} route the route
 * @returns {ComputedRoute | FlownRoute} the job result, or the flight as it is now
 */
export const sourceOf = (route) => ('current' in route ? route.current() : route);

/**
 * Finds the route of a flight.
 *
 * @param {object} route a route
 * @returns {LiveRoute | null} the route, null for any other one
 */
export const liveOf = (route) => ('current' in route ? /** @type {LiveRoute} */ (route) : null);

/**
 * Finds the line of a dialog that shows how storing goes.
 *
 * @param {string} dialog what the ids of the dialog start with
 * @returns {HTMLElement} the line
 */
const line = (dialog) => /** @type {HTMLElement} */ (document.getElementById(`${dialog}-state`));

/**
 * Empties the line of a dialog.
 *
 * @param {string} dialog what the ids of the dialog start with
 */
export function clearState(dialog) {
    line(dialog).hidden = true;
}

/**
 * Shows how storing goes.
 *
 * @param {string} dialog what the ids of the dialog start with
 * @param {'info' | 'danger'} tint the tint of the line
 * @param {KrtHtml} markup what it says
 */
function showState(dialog, tint, markup) {
    const state = line(dialog);
    state.className = `alert alert-${tint} route-status`;
    krtHtml.set(state, markup);
    state.hidden = false;
}

/**
 * Stores a route.
 *
 * @param {string} dialog what the ids of the dialog start with
 * @param {Storing} storing the request
 */
export async function storeRoute(dialog, { url, payload, texts, live, submitter, onStored }) {
    let refused = /** @type {string | null} */ (null);
    showState(dialog, 'info', workingStatus('store.running').markup);
    submitter?.setAttribute('aria-busy', 'true');
    const lost = () => {
        refused = routeText('store.unknown');
        return true;
    };
    await krtFetch.write({
        method: 'POST',
        url,
        payload,
        successMessage: routeText(texts.done),
        errorMessage: routeText(texts.failed),
        submitter,
        onSuccess: onStored,
        onNetworkError: lost,
        onError: async (status, body, response) => {
            if (isLost(status)) return lost();
            const { code, message, retryAfter } = refusalOf(status, body, response);
            if (live && CHANGED.includes(code ?? '')) {
                await live.refresh();
                refused = routeText('flight.store.changed');
            } else {
                refused = withWait(message ?? routeText(texts.failed), retryAfter);
            }
            return true;
        },
    });
    submitter?.removeAttribute('aria-busy');
    if (refused === null) clearState(dialog);
    else showState(dialog, 'danger', krtHtml`<span>${refused}</span>`);
}
