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

/** Words how a write to a flight ended (REQ-TRADE-143). */

import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightOutcome } from '/js/traderoute/flight-store.js' */

/**
 * Says why a write did not count.
 *
 * @param {FlightOutcome} outcome how it ended
 * @returns {string} the reason of the server, or what the page knows itself
 */
export function outcomeText({ reason, message }) {
    return (reason === 'refused' && message) || routeText(`flight.not.${reason}`);
}
