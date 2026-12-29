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

/** Keeps the browser's address and history in step with the map (REQ-MAP-033). */

import { readAddress, writeAddress } from '/js/starmap/starmap-address.js';

/** @import { MapAddress, WrittenAddress } from '/js/starmap/starmap-address.js' */

/**
 * The address bar. Another object is a step of the history, a tab or filter is none. What others
 * keep in the state of an entry stays and goes on with the next one.
 */
export class AddressBar {
    /** @param {(address: MapAddress) => void} onBack hears that the member went back or forward */
    constructor(onBack) {
        /**
         * The object of the history entry on screen.
         *
         * @type {string | null}
         */
        this.object = this.address.object;
        window.addEventListener('popstate', () => {
            const { address } = this;
            this.object = address.object;
            onBack(address);
        });
    }

    /** @returns {MapAddress} what the address says */
    get address() {
        return readAddress(window.location.search);
    }

    /**
     * Counts an object as that of the entry on screen, because no member chose it.
     *
     * @param {string | null} object the object, or null for the overview
     */
    settle(object) {
        this.object = object;
    }

    /**
     * Writes where the member is.
     *
     * @param {WrittenAddress} address where they are
     */
    show(address) {
        const { pathname, search } = window.location;
        const { state } = window.history;
        const query = writeAddress(address);
        const step = address.object !== this.object;
        this.object = address.object;
        if (query === search) return;
        if (step) window.history.pushState(state, '', pathname + query);
        else window.history.replaceState(state, '', pathname + query);
    }
}
