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
 * The jump connections and star systems a member avoids, one list for the trade routes and for
 * measuring on the starmap (REQ-TRADE-029, REQ-MAP-005). It is kept per browser as
 * `{ connections: [{ gatewayOrbitId, otherGatewayOrbitId }], starSystemIds: [] }`.
 */

/**
 * What a way must not take.
 *
 * @typedef {object} RouteAvoidanceLists
 * @property {{ gatewayOrbitId: string, otherGatewayOrbitId: string }[]} connections the connections
 * @property {string[]} starSystemIds the star systems
 */

/** The key of the lists in the browser's storage. */
export const ROUTE_AVOIDANCES_KEY = 'trade_route_avoidances';

/** How the id of an orbit or a star system is written. */
const UUID = /^[\da-f]{8}(-[\da-f]{4}){3}-[\da-f]{12}$/i;

/**
 * Reads the lists.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the browser's storage, which may refuse
 * @returns {RouteAvoidanceLists} the lists; what is missing or broken is left out
 */
export function readRouteAvoidances(storage) {
    try {
        const { connections, starSystemIds } =
            JSON.parse(storage().getItem(ROUTE_AVOIDANCES_KEY) || '{}') || {};
        const isId = (/** @type {unknown} */ id) => typeof id === 'string' && UUID.test(id);
        return {
            connections: (Array.isArray(connections) ? connections : [])
                .filter((entry) => isId(entry?.gatewayOrbitId) && isId(entry?.otherGatewayOrbitId))
                .map(({ gatewayOrbitId, otherGatewayOrbitId }) => ({
                    gatewayOrbitId,
                    otherGatewayOrbitId,
                })),
            starSystemIds: (Array.isArray(starSystemIds) ? starSystemIds : []).filter(isId),
        };
    } catch (_ignored) {
        return { connections: [], starSystemIds: [] };
    }
}

/**
 * Stores the lists. A browser that refuses storage forgets them.
 *
 * @param {() => Pick<Storage, 'setItem'>} storage opens the browser's storage, which may refuse
 * @param {RouteAvoidanceLists} lists the lists
 */
export function storeRouteAvoidances(storage, lists) {
    try {
        storage().setItem(ROUTE_AVOIDANCES_KEY, JSON.stringify(lists));
    } catch (_ignored) {
        return;
    }
}
