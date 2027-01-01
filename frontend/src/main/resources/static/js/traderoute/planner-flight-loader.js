/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2027 Lucas Greuloch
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

/** Waits for the flight controls only when opening a flight. */

import { askLast, ReadFailure } from '/js/kernel/last-wish.js';
import { forgetFlight } from '/js/traderoute/route-address.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { BuildOn } from '/js/traderoute/flight-end.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** @type {(() => void) | undefined} */
let refresh;

/** Updates an open flight without starting a download. */
export function rateFlight() {
    refresh?.();
}

/**
 * Opens only if the page still waits for the flight.
 *
 * @param {RouteChoices} choices the choices
 * @param {BuildOn} buildOn continues from the end of the flight
 * @returns {Promise<void>} settles when the flight opens or the request ends
 */
export async function showPlannerFlight(choices, buildOn) {
    const flight = await askLast({ what: 'flight', onDropped: forgetFlight }, async () => {
        try {
            return await import('/js/traderoute/planner-flight.js');
        } catch (_unavailable) {
            throw new ReadFailure(routeText('module.lost'));
        }
    });
    if (!flight) return;
    refresh = flight.rateOpenFlight;
    await flight.showFlight(choices, buildOn);
}
