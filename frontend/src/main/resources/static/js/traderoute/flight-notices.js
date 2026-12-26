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
import { wordText } from '/js/traderoute/flight-text.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightStore } from '/js/traderoute/flight-store.js' */

/**
 * What a notice is about: a write that was refused or could not be sent, one whose answer got lost, or
 * storing the route.
 *
 * @typedef {'flight' | 'write' | 'store'} About
 */

/** The notices of a view, one for each thing they are about. */
export class FlightNotices {
    /** @param {FlightStore} store knows the writes whose answer got lost */
    constructor(store) {
        this.store = store;
        /** @type {Map<About, string>} */
        this.all = new Map();
    }

    /**
     * Shows a notice in the place of the last one about the same.
     *
     * @param {About} about what it is about
     * @param {string} text what it says
     */
    tell(about, text) {
        this.all.set(about, text);
    }

    /**
     * Takes a notice away.
     *
     * @param {string | undefined} about what it is about
     */
    forget(about) {
        if (about === 'write') this.store.note();
        else this.all.delete(/** @type {About} */ (about));
    }

    /** Takes every notice of this view away, which leaves what the store has to say. */
    clear() {
        this.all.clear();
    }

    /**
     * Renders the notices.
     *
     * @returns {KrtHtml[]} each with a button that takes it away
     */
    render() {
        const unsure = wordText(this.store);
        const all = [...this.all];
        if (unsure) all.unshift(['write', unsure]);
        return all.map(
            ([about, text]) =>
                krtHtml`<div class="alert alert-warning route-status"><span>${text}</span><button type="button" class="btn btn-ghost" data-flight-act="noted" data-flight-about="${about}">${routeText(
                    'flight.noted',
                )}</button></div>`,
        );
    }
}
