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

/** Starts the planner's choices while the browser loads the map and the editor. */

import { readRouteChoices } from '/js/traderoute/route-reads.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/**
 * Handles a failed read even when the planner has not loaded yet.
 *
 * @returns {Promise<RouteChoices | null>} the choices, or null to offer a retry
 */
export function readPlannerChoices() {
    return readRouteChoices().catch(() => null);
}

/** @type {Promise<RouteChoices | null>} */
export const openingChoices = readPlannerChoices();
