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

/** Names the device a flight was changed on last (REQ-TRADE-158). */

import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */

/**
 * Names the device of the last change.
 *
 * @param {Flight} flight the flight
 * @returns {string} the member's phone or computer, or the connected application; another device where
 *     nobody knows it
 */
export function deviceName({ lastClient, lastDevice }) {
    return lastClient || routeText(lastDevice ? `flight.device.${lastDevice}` : 'flight.device');
}
