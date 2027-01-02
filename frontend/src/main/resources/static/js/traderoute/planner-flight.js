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

/** Opens the planner's full flight controls. */

import { rateOpenFlight } from '/js/traderoute/flight-layer.js';
import { continueFlight } from '/js/traderoute/flight-opening.js';
import { flightMapUrl } from '/js/traderoute/map-route-address.js';

/** @import { BuildOn } from '/js/traderoute/flight-end.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

export { rateOpenFlight };

/**
 * @param {RouteChoices} choices the choices
 * @param {BuildOn} buildOn continues from the end of the flight
 * @returns {Promise<void>} settles when the flight is open or the reason is known
 */
export function showFlight(choices, buildOn) {
    return continueFlight(() => ({ choices, buildOn, onMap: flightMapUrl }));
}
