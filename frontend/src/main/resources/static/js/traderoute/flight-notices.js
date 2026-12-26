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

/**
 * What the view of a flight has to tell about a write that does not count, or whose end nobody knows. It
 * stands in the view, as the page shows no error toasts while the server is out of reach (REQ-FE-040).
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { routeText } from '/js/traderoute/route-text.js';

/**
 * What a notice is about: the flight itself, or storing its route.
 *
 * @typedef {'flight' | 'store'} About
 */

/** The notices of a view, one for each thing they are about. */
export class FlightNotices {
    constructor() {
        /** @type {Map<About, { text: string, holds: () => boolean }>} */
        this.all = new Map();
    }

    /**
     * Shows a notice in the place of the last one about the same.
     *
     * @param {About} about what it is about
     * @param {string} text what it says
     * @param {() => boolean} [holds] whether it is still true, left out where only the member or the next
     *     write takes it away
     */
    tell(about, text, holds = () => true) {
        this.all.set(about, { text, holds });
    }

    /**
     * Takes a notice away.
     *
     * @param {About} about what it is about
     */
    forget(about) {
        this.all.delete(about);
    }

    /**
     * Renders the notices that are still true.
     *
     * @returns {KrtHtml[]} each with a button that takes it away
     */
    render() {
        for (const [about, { holds }] of this.all) if (!holds()) this.all.delete(about);
        return [...this.all].map(
            ([about, { text }]) =>
                krtHtml`<div class="alert alert-warning route-status"><span>${text}</span><button type="button" class="btn btn-ghost" data-flight-act="noted" data-flight-about="${about}">${routeText(
                    'flight.noted',
                )}</button></div>`,
        );
    }
}
