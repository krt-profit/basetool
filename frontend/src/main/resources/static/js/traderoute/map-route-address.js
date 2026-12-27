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

/** The addresses that lead from a stored route to the starmap and back (REQ-TRADE-188, REQ-TRADE-193). */

import { addressPart, FLIGHT_PAGE, missionPageUrl } from '/js/traderoute/route-address.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { LabelledKind } from '/js/traderoute/route-address.js' */

/** @typedef {'flight' | 'missionFlight'} FlightKind the member's own flight, or the one of a mission route */

/** @typedef {LabelledKind | FlightKind} MapRouteKind */

/**
 * A stored route or a flight the address of the map names.
 *
 * @typedef {object} MapRouteAddress
 * @property {MapRouteKind} kind the kind of route
 * @property {string} id the route, for the flight of a mission route that route
 * @property {string} [missionId] the mission that holds it, only of a mission route and its flight
 */

/** @typedef {MapRouteAddress & { kind: LabelledKind }} StoredRouteAddress a stored route alone */
/** @typedef {MapRouteAddress & { kind: FlightKind }} FlightAddress a flight alone */

/** The names of the routes in an address, by their kind. */
const PARAMS = /** @type {const} */ ({
    saved: 'savedRoute',
    unit: 'unitRoute',
    mission: 'missionRoute',
    flight: 'flight',
    missionFlight: 'missionFlight',
});

/** The kinds that belong to a mission. */
const OF_MISSION = /** @type {MapRouteKind[]} */ (['mission', 'missionFlight']);

/** The form of an id. */
const ID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

/** The name of the mission in an address. */
const MISSION = 'mission';

/** The page of each kind of route. */
const PAGES = /** @type {Record<MapRouteKind, (route: MapRouteAddress) => string>} */ ({
    saved: ({ id }) => `/trade-routes?${new URLSearchParams({ saved: id })}`,
    unit: ({ id }) => `/trade-routes/unit/${addressPart(id)}`,
    mission: missionPageUrl,
    flight: () => FLIGHT_PAGE,
    missionFlight: missionPageUrl,
});

/**
 * Reads the route an address names.
 *
 * @param {URLSearchParams} params the query
 * @returns {MapRouteAddress | null} the route, or null when it names none
 */
export function readMapRoute(params) {
    for (const [kind, name] of Object.entries(PARAMS)) {
        const id = params.get(name);
        if (!id) continue;
        const route = { kind: /** @type {MapRouteKind} */ (kind), id };
        return OF_MISSION.includes(route.kind)
            ? { ...route, missionId: params.get(MISSION) ?? '' }
            : route;
    }
    return null;
}

/**
 * Whether an address can name a route at all, so that nothing else gets into a request.
 *
 * @param {MapRouteAddress} route the route
 * @returns {boolean} true when it consists of ids
 */
export function isRouteAddress({ kind, id, missionId = '' }) {
    return ID.test(id) && (!OF_MISSION.includes(kind) || ID.test(missionId));
}

/**
 * Whether an address names a flight.
 *
 * @param {MapRouteAddress} route the route
 * @returns {route is FlightAddress} false for a stored route
 */
export function isFlight(route) {
    return route.kind === 'flight' || route.kind === 'missionFlight';
}

/**
 * Names a route in an address.
 *
 * @param {MapRouteAddress | null} route the route, or null for none
 * @returns {Record<string, string>} the parts of the query, in the same order for the same route
 */
export function writeMapRoute(route) {
    if (route === null) return {};
    const { kind, id, missionId } = route;
    return { ...(missionId === undefined ? {} : { [MISSION]: missionId }), [PARAMS[kind]]: id };
}

/**
 * Names the address of the map with a route.
 *
 * @param {MapRouteAddress | null} route the stored route, or null for the one of the tab
 * @param {string | null} [object] the star system to open, or null for where the route opens by itself
 * @returns {string} the address
 */
export function mapUrl(route, object = null) {
    const query = new URLSearchParams({ ...writeMapRoute(route), ...(object ? { object } : {}) });
    return query.size > 0 ? `/starmap?${query}` : '/starmap';
}

/**
 * Names the address of the map with a flight.
 *
 * @param {Pick<Flight, 'id' | 'mission'>} flight the member's own flight or the one of a mission route
 * @param {string | null} system the star system to open, or null for where the flight opens by itself
 * @returns {string} the address
 */
export function flightMapUrl({ id = '', mission }, system) {
    if (!mission) return mapUrl({ kind: 'flight', id }, system);
    const { missionId, missionRouteId = '' } = mission;
    return mapUrl({ kind: 'missionFlight', id: missionRouteId, missionId }, system);
}

/**
 * Names the page of a route.
 *
 * @param {MapRouteAddress} route the route
 * @returns {string} the address
 */
export function routePageUrl(route) {
    return PAGES[route.kind](route);
}
