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

/** What the route of a flight answers and what an edit of it starts from (REQ-TRADE-141). */

import { endAhead } from '/js/traderoute/flight-state.js';
import { draftOf, freshDraft, sameDraft } from '/js/traderoute/route-request.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { EditBody } from '/js/traderoute/route-editor.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/**
 * Reads what a flight was planned for.
 *
 * @param {Flight} flight the flight
 * @returns {RouteDraft} the request
 */
const plannedFor = ({ request }) => (request ? draftOf(request) : freshDraft());

/**
 * Reads what the rest of a flight answers.
 *
 * @param {Flight} flight the flight
 * @returns {RouteDraft} the request without an end the convoy has reached
 */
export function requestOf(flight) {
    return { ...plannedFor(flight), endTerminalId: endAhead(flight) };
}

/**
 * Changes what the rest of a flight answers.
 *
 * @param {Flight} flight the flight
 * @param {(request: RouteDraft) => RouteDraft} [change] the change
 * @returns {RouteDraft | undefined} the request, or nothing when it stays the one of the flight
 */
export function changedRequest(flight, change = (request) => request) {
    const request = change(requestOf(flight));
    return sameDraft(request, plannedFor(flight)) ? undefined : request;
}

/**
 * Names a flight as what a job starts from.
 *
 * @param {Flight} flight the flight
 * @returns {EditBody} its id with the counter of the route, and its request where that changed
 */
export function basisOf(flight) {
    const { id, routeCounter } = flight;
    return { base: { flightId: id, routeCounter }, request: changedRequest(flight) };
}
