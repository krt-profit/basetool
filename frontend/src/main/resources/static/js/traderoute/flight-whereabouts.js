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

/** Says in one line where a convoy is (REQ-TRADE-161, REQ-TRADE-162). */

import { placeOf } from '/js/traderoute/flight-state.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */

/**
 * Says where the convoy is, with the terminal's name.
 *
 * @param {Flight} flight the flight
 * @returns {string} the stop of how many, or where the convoy flies to
 */
export function whereabouts(flight) {
    const { target, onLeg, stops } = placeOf(flight);
    const terminal = flight.route?.stops?.[target]?.terminalName ?? '';
    return onLeg
        ? routeText('flight.bar.leg', terminal)
        : routeText('flight.bar.stop', target + 1, stops, terminal);
}
