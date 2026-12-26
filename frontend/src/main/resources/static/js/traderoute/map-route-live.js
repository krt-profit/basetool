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

/** Hears in the live-sync rooms when the route open on the starmap was changed (REQ-FE-010). */

/** @import { MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { LabelledKind } from '/js/traderoute/route-address.js' */
/** @import { StoredRouteAddress } from '/js/traderoute/map-route-address.js' */

/**
 * The room that announces the changes of a route.
 *
 * @typedef {object} RouteRoom
 * @property {string | undefined} topic the room
 * @property {string} section its section with the routes
 */

/** @type {Record<LabelledKind, (route: StoredRouteAddress, unitId: string, own?: string) => RouteRoom>} */
const ROOMS = {
    saved: (_route, _unitId, own) => ({ topic: own, section: 'saved' }),
    unit: (_route, unitId) => ({ topic: `traderoutes-unit:${unitId}`, section: 'list' }),
    mission: ({ missionId }) => ({ topic: `mission:${missionId}`, section: 'routes' }),
};

/**
 * Hears of the changes of a route.
 *
 * @param {MapPort['join']} join joins a live-sync room
 * @param {StoredRouteAddress} route the route
 * @param {string} unitId the unit that keeps it, empty without one
 * @param {string | undefined} ownTopic the member's own room
 * @param {() => void} onChange hears that it may have changed
 * @returns {() => void} ends that
 */
export function hearRoute(join, route, unitId, ownTopic, onChange) {
    const { topic, section } = ROOMS[route.kind](route, unitId, ownTopic);
    return topic ? join(topic, { [section]: onChange }) : () => {};
}
