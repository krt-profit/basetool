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

import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { buildInPlanner } from '/js/traderoute/flight-next.js';
import { continueFlight } from '/js/traderoute/flight-opening.js';
import { readRouteChoices } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** The choices of the planner, once a flight was opened. */
let choices = /** @type {RouteChoices | null} */ (null);

/** Opens the flight view. What a route can name is read the first time. */
export async function openFlightView() {
    try {
        choices ??= await readRouteChoices();
    } catch (_ignored) {
        showFrontendErrorToast(routeText('flight.lost'));
        return;
    }
    const { historySteps } = choices.limits;
    await continueFlight(choices, (request, terminalId) =>
        buildInPlanner(request, terminalId, historySteps),
    );
}
