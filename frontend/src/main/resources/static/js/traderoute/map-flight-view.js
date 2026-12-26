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

/** Opens the flight view over the starmap (REQ-TRADE-155, REQ-TRADE-194). */

import { buildInPlanner } from '/js/traderoute/flight-next.js';
import { continueFlight } from '/js/traderoute/flight-opening.js';
import { readRouteChoices } from '/js/traderoute/route-reads.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** The choices of the planner, once a flight was opened. */
let read = /** @type {RouteChoices | null} */ (null);

/**
 * Opens the flight view. What a route can name is read the first time.
 *
 * @returns {Promise<void>} settles when it is open or the member heard why it is not
 */
export function openFlightView() {
    return continueFlight(async () => {
        const choices = (read ??= await readRouteChoices());
        const { historySteps } = choices.limits;
        return {
            choices,
            buildOn: (request, terminalId) => buildInPlanner(request, terminalId, historySteps),
        };
    });
}
