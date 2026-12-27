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

/** Where a route goes whose stored source changed or is gone (REQ-TRADE-106). */

import { missionRoutesUrl } from '/js/traderoute/route-address.js';
import { readUnitTargets } from '/js/traderoute/route-reads.js';

/** @import { RouteSource } from '/js/traderoute/route-work.js' */

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */

/**
 * A list that takes the route: the member's own, the one of a unit, or a mission's with the units
 * that fly the changed route, null when they are not known.
 *
 * @typedef {{ kind: 'saved' } | { kind: 'unit' }
 *     | { kind: 'mission', missionId: string, routes: MissionRoutes, fleet: string[] | null }} Beside
 */

/**
 * Finds the mission's list for a further route.
 *
 * @param {RouteSource} source the mission route
 * @param {Pick<KrtFetchApi, 'getJson'>} fetch the requests
 * @returns {Promise<Beside | null>} the list, null when it is full, the mission is over or it is not
 *     the member's to change
 */
async function besideInMission({ id, missionId = '' }, fetch) {
    /** @type {MissionRoutes} */
    const mission = await fetch.getJson(missionRoutesUrl(missionId));
    const { routes = [], limit = 0, manageable, frozen } = mission;
    if (!manageable || frozen || routes.length >= limit) return null;
    const { fleetSelected, ships = [] } = routes.find((route) => route.id === id) ?? {};
    return {
        kind: 'mission',
        missionId,
        routes: mission,
        fleet: fleetSelected ? ships.map(({ unitId }) => /** @type {string} */ (unitId)) : null,
    };
}

/**
 * Finds the unit's list for a further route.
 *
 * @param {RouteSource} source the unit route
 * @param {Pick<KrtFetchApi, 'getJson'>} fetch the requests
 * @returns {Promise<Beside | null>} the list, null when it is full or not open to the member
 */
async function besideInUnit({ unitId }, fetch) {
    const targets = await readUnitTargets(fetch);
    const { routes = 0, limit = 0 } = targets.find(({ unit }) => unit.id === unitId) ?? {};
    return routes < limit ? { kind: 'unit' } : null;
}

/**
 * Finds the list a route joins beside its source. A list that is full, closed to the member or not
 * readable leaves the member's own one.
 *
 * @param {RouteSource | null} source where the route came from
 * @param {Pick<KrtFetchApi, 'getJson'>} fetch the requests
 * @returns {Promise<Beside>} the list
 */
export async function placeBeside(source, fetch) {
    /** @type {Beside} */
    const own = { kind: 'saved' };
    try {
        if (source?.kind === 'mission') return (await besideInMission(source, fetch)) ?? own;
        if (source?.kind === 'unit') return (await besideInUnit(source, fetch)) ?? own;
    } catch (_ignored) {
        return own;
    }
    return own;
}
