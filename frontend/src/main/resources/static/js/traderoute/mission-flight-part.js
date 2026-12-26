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

/** The part a member has in the flight of a mission route (REQ-TRADE-137, REQ-TRADE-162). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight, FlightRights } from '/js/traderoute/flight-state.js' */

/** @typedef {ApiDto<'MissionRouteSummary'>} MissionRoute */
/** @typedef {ApiDto<'MissionFleetUnit'>} FleetUnit */

/**
 * What a member can ask for: start the flight, take part in it, watch it, or fly the stored plan as an own
 * flight.
 *
 * @typedef {'start' | 'join' | 'watch' | 'copy'} FlightAction
 */

/** Where the wish for a flight comes from that a crew card asks for, not the opened plan. */
export const CREW = 'crew';

/**
 * Names what a member can do with the flight of a mission route.
 *
 * @param {MissionRoute} route the mission route
 * @param {boolean} over whether its mission is completed or cancelled
 * @returns {FlightAction[]} the actions, the main one first
 */
export function flightActions({ flies, flown }, over) {
    if (flies && !over) return [flown ? 'join' : 'start'];
    return flown ? ['watch', 'copy'] : ['copy'];
}

/**
 * Renders the button of an action.
 *
 * @param {FlightAction} action the action
 * @param {MissionRoute} route the mission route
 * @param {'btn--cta' | 'btn-outline'} look how it looks
 * @returns {KrtHtml} the button, which names its route to a screen reader
 */
export function flightButton(action, { id, name = '' }, look) {
    const text = routeText(`mission.flight.${action}`);
    return krtHtml`<button type="button" class="btn ${look}" data-mission-flight="${action}" data-mission-flown="${id}" aria-label="${text}: ${name}">${text}</button>`;
}

/**
 * Tells what a member may do with a mission's flight.
 *
 * @param {Flight} flight the flight
 * @returns {FlightRights} what the server allows
 */
export function missionRights({ mission }) {
    return { fly: mission?.flies === true, abandon: mission?.manages === true };
}

/**
 * Finds the ship whose share a member sees first.
 *
 * @param {Flight} flight the flight
 * @param {FleetUnit[]} units the units of the mission
 * @param {string} [unitId] the unit the member asked for
 * @returns {number | undefined} the ship of that unit or the first one they are aboard of, nothing for a
 *     member without one
 */
export function ownShip({ mission }, units, unitId) {
    const aboard = units.filter((unit) => unit.aboard).map(({ id }) => id);
    const wanted = unitId ? [unitId] : aboard;
    const index = (mission?.unitIds ?? []).findIndex((id) => wanted.includes(id));
    return index < 0 ? undefined : index;
}
