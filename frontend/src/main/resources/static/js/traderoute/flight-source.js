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

/** Hands a running flight to what draws a route (REQ-TRADE-133). */

import { routeText } from '/js/traderoute/route-text.js';
import { shipName } from '/js/traderoute/route-timeline.js';

/** @import { FlightScene } from '/js/traderoute/flight-state.js' */
/** @import { EditState } from '/js/traderoute/route-edit-controls.js' */
/** @import { PlannedShip, TimelineSource } from '/js/traderoute/route-timeline.js' */

/**
 * Names the ships of a flight and marks the hangar ships that are gone (REQ-TRADE-133).
 *
 * @param {FlightScene} scene the flight
 * @returns {PlannedShip[] | undefined} the names, left out where the choices name every ship
 */
function shipsOf({ flight, choices, fleet }) {
    const { ships = [], shipStates = [] } = flight;
    if (!shipStates.some(({ gone }) => gone)) return fleet;
    return ships.map((_ship, index) => {
        const name = shipName({ job: { ships }, choices, fleet }, index);
        const marked = shipStates[index]?.gone ? routeText('flight.ship.gone', name) : name;
        return { own: false, ...fleet?.[index], name: marked };
    });
}

/**
 * Hands a flight to what draws a route.
 *
 * @param {FlightScene} scene the flight
 * @returns {TimelineSource} its route with its ships
 */
export function routeOf(scene) {
    const { flight, choices, ratings } = scene;
    return {
        route: flight.route ?? {},
        job: { request: flight.request, ships: flight.ships },
        choices,
        ratings,
        fleet: shipsOf(scene),
    };
}

/**
 * Tells the controls of a flight's trades what they depend on.
 *
 * @param {FlightScene} scene the flight
 * @returns {Pick<EditState, 'locked' | 'nameOf'>} whether something changes the route already, and what names a
 *     commodity
 */
export function controlsOf({ choices, editing }) {
    return {
        locked: editing.busy,
        nameOf: (id) => choices.commodity(id)?.name ?? routeText('chip.gone'),
    };
}
