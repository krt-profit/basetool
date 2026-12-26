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

/** The order of a mission's routes as the dialog knows it that adds a route (REQ-TRADE-111). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */

/** The codes of a write that came from an older state. */
const STALE = ['OPTIMISTIC_LOCK', 'PESSIMISTIC_LOCK'];

/**
 * What a member calls a route they add.
 *
 * @typedef {{ name: string, note: string | null }} RouteLabel
 */

/**
 * The order one opening of a dialog works with.
 *
 * @typedef {object} ShownOrder
 * @property {() => number | undefined} version the version the next request names
 * @property {(isShown: () => boolean) => NonNullable<KrtSendOpts['onError']>} refused hears a
 *     refused request, given whether the dialog still shows this opening
 * @property {(label: RouteLabel) => Promise<boolean>} isStored looks whether a route whose request
 *     got no answer is there
 */

/**
 * Who hears what became of the mission's routes.
 *
 * @typedef {object} OrderPorts
 * @property {HTMLElement} notice the line of the dialog that names the new routes
 * @property {(own: ApiDto<'MissionRouteSummary'>, routes: MissionRoutes) => void} onFound hears that
 *     a route whose request got no answer is there, with the routes of today
 * @property {(routes: MissionRoutes) => void} [onRead] hears of the routes the dialog works with
 */

/**
 * Keeps the order a dialog opened with. When a request came from an older one, the dialog keeps its
 * texts, names the routes that are new since it opened and works with the order of today. A new route
 * with the label of a request without an answer is the member's own.
 *
 * @param {string} url the address of the mission's routes
 * @param {MissionRoutes} routes the routes as the member sees them
 * @param {OrderPorts} ports who hears what became of them
 * @returns {ShownOrder} the order
 */
export function shownOrder(url, routes, { notice, onFound, onRead }) {
    const before = new Set(routes.routes?.map(({ id }) => id));
    const unanswered = /** @type {RouteLabel[]} */ ([]);
    let known = routes;
    notice.hidden = true;
    const newIn = (/** @type {MissionRoutes} */ { routes: held = [] }) =>
        held.filter(({ id }) => !before.has(id));
    /** Reads the routes of today and finishes a request without an answer whose route is there. */
    const read = async () => {
        /** @type {MissionRoutes | null} */
        const today = await krtFetch.getJson(url).catch(() => null);
        const own =
            today &&
            newIn(today).find((route) =>
                unanswered.some(
                    ({ name, note }) => route.name === name && (route.note ?? null) === note,
                ),
            );
        if (!own) return { today, found: false };
        showFrontendSuccessToast(routeText('mission.added'));
        onFound(own, today);
        return { today, found: true };
    };
    const catchUp = async (/** @type {() => boolean} */ isShown) => {
        const { today, found } = isShown() ? await read() : { today: null, found: false };
        if (found) return;
        if (!isShown()) {
            showFrontendErrorToast(routeText('mission.changed.closed'));
            return;
        }
        if (today) {
            known = today;
            onRead?.(today);
        }
        const added = newIn(known).map(({ name }) => name);
        notice.textContent =
            added.length > 0
                ? routeText('mission.changed.added', added.join(', '))
                : routeText('mission.changed');
        notice.hidden = false;
        notice.scrollIntoView({ block: 'nearest' });
    };
    return {
        version: () => known.routesVersion,
        refused: (isShown) => async (_status, body) => {
            if (!STALE.includes(body?.code)) return false;
            await catchUp(isShown);
            return true;
        },
        isStored: async (label) => {
            unanswered.push(label);
            const { found } = await read();
            return found;
        },
    };
}
