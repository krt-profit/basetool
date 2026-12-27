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

/** Remembers what the last write of this page did to the rest of a flight's route (REQ-TRADE-158). */

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */

/**
 * A new plan of the rest.
 *
 * @typedef {object} Replanned
 * @property {Flight} flight the flight with the new plan
 * @property {string} what what the member did
 * @property {ApiDto<'TradeRouteChange'>} change what the new plan changed
 * @property {boolean} [ticked] whether taking a tick back brings the earlier plan back
 * @property {TradeAtStop} [short] the purchase that got less than planned
 */

/** The last new plan this page brought about. */
export class FlightNews {
    constructor() {
        this.last = /** @type {Replanned | null} */ (null);
    }

    /**
     * Keeps a new plan, or forgets the last one.
     *
     * @param {Replanned | null} replanned the plan
     */
    tell(replanned) {
        this.last = replanned;
    }

    /**
     * Finds the new plan that is still in force where the convoy is.
     *
     * @param {Flight} flight the flight as it shows
     * @returns {Replanned | null} the plan, or null once the route or the place changed
     */
    about(flight) {
        const { last } = this;
        if (!last) return null;
        const { id, routeCounter, step } = last.flight;
        const same =
            id === flight.id && routeCounter === flight.routeCounter && step === flight.step;
        return same ? last : null;
    }
}
