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

/** What moving, removing, inserting and pinning does to the stops of a route (REQ-TRADE-052 to REQ-TRADE-064). */

/** @typedef {ApiDto<'TradeRoute'>} Route */

/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/**
 * A stop of an edited route.
 *
 * @typedef {object} EditStop
 * @property {string} terminalId its terminal
 * @property {boolean} pinned whether it keeps its position when the rest is optimised
 */

/** The fewest stops of a route. */
const FEWEST = 2;

/**
 * Reads the stops an edit works on.
 *
 * @param {Route} route the route
 * @returns {EditStop[]} its stops in flying order without a round trip's return
 */
export function editStops({ stops = [], roundTrip }) {
    return (roundTrip ? stops.slice(0, -1) : stops).map(({ terminalId, pinned }) => ({
        terminalId: /** @type {string} */ (terminalId),
        pinned: pinned === true,
    }));
}

/**
 * Whether a stop can be taken off.
 *
 * @param {Route} route the route
 * @returns {boolean} false when only two terminals are left
 */
export function canRemove(route) {
    return editStops(route).length > FEWEST;
}

/**
 * Whether a further stop fits.
 *
 * @param {Route} route the route
 * @param {number} limit the most stops of a route, a round trip's return counted
 * @returns {boolean} false at the limit
 */
export function canInsert({ stops = [] }, limit) {
    return stops.length < limit;
}

/**
 * Finds where a further stop follows the last one.
 *
 * @param {Route} route the route
 * @param {string | null} endTerminalId the asked end of the route
 * @returns {number} the position behind the last stop, or right before it when it is the asked end
 */
export function appendPosition(route, endTerminalId) {
    const stops = editStops(route);
    const ended = endTerminalId !== null && stops.at(-1)?.terminalId === endTerminalId;
    return stops.length - (ended ? 1 : 0);
}

/**
 * Whether a stop at a position follows the last one the route may still grow behind.
 *
 * @param {Route} route the route
 * @param {number} position the position of the new stop
 * @param {string | null} endTerminalId the asked end of the route
 * @returns {boolean} true for the position of a further stop
 */
export function isAppended(route, position, endTerminalId) {
    return position === appendPosition(route, endTerminalId);
}

/**
 * Takes a stop off.
 *
 * @param {EditStop[]} stops the stops
 * @param {number} index its position
 * @returns {EditStop[]} the others
 */
export function without(stops, index) {
    return stops.toSpliced(index, 1);
}

/**
 * Swaps a stop with its neighbour.
 *
 * @param {EditStop[]} stops the stops
 * @param {number} index its position
 * @param {-1 | 1} by the direction
 * @returns {EditStop[] | null} the new order, or null when there is no neighbour
 */
export function moved(stops, index, by) {
    const to = index + by;
    if (to < 0 || to >= stops.length) return null;
    return stops.with(index, stops[to]).with(to, stops[index]);
}

/**
 * Adds a stop, which starts pinned.
 *
 * @param {EditStop[]} stops the stops
 * @param {number} position where it goes
 * @param {string} terminalId its terminal
 * @returns {EditStop[]} the stops with it
 */
export function inserted(stops, position, terminalId) {
    return stops.toSpliced(position, 0, { terminalId, pinned: true });
}

/**
 * Pins a stop or frees it.
 *
 * @param {EditStop[]} stops the stops
 * @param {number} index its position
 * @returns {EditStop[]} the stops
 */
export function pinSwitched(stops, index) {
    const stop = stops[index];
    return stops.with(index, { ...stop, pinned: !stop.pinned });
}

/**
 * Takes a removed terminal out of what a request demands (REQ-TRADE-063).
 *
 * @param {RouteDraft} request the request
 * @param {string} terminalId the removed terminal
 * @returns {RouteDraft} the request without it
 */
export function releasing(request, terminalId) {
    return {
        ...request,
        startTerminalId: request.startTerminalId === terminalId ? null : request.startTerminalId,
        endTerminalId: request.endTerminalId === terminalId ? null : request.endTerminalId,
        forcedTerminalIds: request.forcedTerminalIds.filter((id) => id !== terminalId),
    };
}

/**
 * Lets a request accept an inserted terminal (REQ-TRADE-063).
 *
 * @param {RouteDraft} request the request
 * @param {string} terminalId the inserted terminal
 * @returns {RouteDraft} the request without its exclusion
 */
export function accepting(request, terminalId) {
    return {
        ...request,
        excludedTerminalIds: request.excludedTerminalIds.filter((id) => id !== terminalId),
    };
}
