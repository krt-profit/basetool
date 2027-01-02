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

/** Limits how long a planner action waits for its controls. */

import { ReadFailure } from '/js/kernel/last-wish.js';
import { answerWithin } from '/js/traderoute/answer-time.js';
import { timers } from '/js/traderoute/browser-flight.js';
import { routeText } from '/js/traderoute/route-text.js';

/**
 * @template {object} T
 * @param {Promise<T>} loading the requested module
 * @returns {Promise<T>} the controls, rejecting with a member-facing failure on timeout or error
 */
export async function plannerModule(loading) {
    const controls = await answerWithin(
        loading.catch(() => null),
        null,
        timers,
    );
    if (!controls) throw new ReadFailure(routeText('module.lost'));
    return controls;
}
