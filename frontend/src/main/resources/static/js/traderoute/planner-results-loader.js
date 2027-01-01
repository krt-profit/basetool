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

/** Loads the editor and its result view for a new or restored route. */

import { ReadFailure } from '/js/kernel/last-wish.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @returns {Promise<typeof import('/js/traderoute/planner-results.js')>} the result controls */
export async function loadResults() {
    try {
        return await import('/js/traderoute/planner-results.js');
    } catch (_unavailable) {
        throw new ReadFailure(routeText('module.lost'));
    }
}
