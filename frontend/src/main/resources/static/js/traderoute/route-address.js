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

/** The addresses of the stored routes, which belong to a member, a unit or a mission. */

/** What the address of the planner ends in to open the member's flight. */
export const FLIGHT_HASH = '#flight';

/** The page that shows the member's flight. */
export const FLIGHT_PAGE = `/trade-routes${FLIGHT_HASH}`;

/** The address of the member's own flight, below which every flight is written to. */
export const FLIGHT_URL = '/api/proxy/trade-routes/flight';

/** The page that lists the member's ended flights. */
export const FLIGHTS_PAGE = '/trade-routes/routes?tab=flights';

/**
 * The stored routes a name, a note and versions belong to.
 *
 * @typedef {'saved' | 'unit' | 'mission'} LabelledKind
 */

/** The page of the planner. */
export const PLANNER_PAGE = '/trade-routes';

/**
 * Writes an id so that it stays one part of an address, whatever characters it holds.
 *
 * @param {string | number | null | undefined} id the id
 * @returns {string} the encoded id
 */
export function addressPart(id) {
    return encodeURIComponent(String(id));
}

/**
 * Names the address of a mission's routes.
 *
 * @param {string} missionId the mission
 * @returns {string} the address
 */
export function missionRoutesUrl(missionId) {
    return `/api/proxy/missions/${addressPart(missionId)}/trade-routes`;
}

/**
 * Names the page of a mission's routes.
 *
 * @param {{ missionId?: string }} route a route of the mission
 * @returns {string} the address
 */
export function missionPageUrl({ missionId = '' }) {
    return `/missions/${addressPart(missionId)}?tab=routes`;
}

/**
 * Names the address of the stored routes the member can see.
 *
 * @param {'saved' | 'unit'} kind the kind of routes
 * @returns {string} the address
 */
export function storedRoutesUrl(kind) {
    return `/api/proxy/trade-routes/${kind}`;
}

/**
 * Names the address of a stored route.
 *
 * @param {LabelledKind} kind the kind of route
 * @param {{ id?: string | null, missionId?: string }} route the route, with its mission when it
 *     belongs to one
 * @returns {string} the address
 */
export function storedRouteUrl(kind, { id, missionId = '' }) {
    return kind === 'mission'
        ? `${missionRoutesUrl(missionId)}/${addressPart(id)}`
        : `${storedRoutesUrl(kind)}/${addressPart(id)}`;
}

/** Takes the flight out of the address, so a reload does not open it again. */
export function forgetFlight() {
    const { hash, pathname, search } = window.location;
    if (hash !== FLIGHT_HASH) return;
    window.history.replaceState(window.history.state, '', pathname + search);
}
