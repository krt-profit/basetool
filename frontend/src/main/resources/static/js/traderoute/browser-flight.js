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

/** Holds a flight in the browser: what its store and its view need of one. */

import { flightFetch } from '/js/traderoute/flight-fetch.js';
import { FlightStore } from '/js/traderoute/flight-store.js';
import { StartAttempt } from '/js/traderoute/start-attempt.js';

/** Runs something after a delay in milliseconds, or takes that back. */
export const timers = {
    later: (/** @type {() => void} */ run, /** @type {number} */ delay) =>
        window.setTimeout(run, delay),
    cancel: (/** @type {number} */ handle) => window.clearTimeout(handle),
};

/**
 * Holds the flight of an address.
 *
 * @param {string} home where it is read and started
 * @returns {FlightStore} the flight, which is not read yet
 */
export function flightAt(home) {
    return new FlightStore({
        home,
        fetch: flightFetch,
        online: () => window.navigator.onLine,
        visible: () => document.visibilityState !== 'hidden',
        now: () => Date.now(),
        attempt: new StartAttempt(
            home,
            () => window.sessionStorage,
            () => crypto.randomUUID(),
        ),
        ...timers,
    });
}
