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

/** Adds the route view and the ratings to the starmap page (REQ-TRADE-188, REQ-TRADE-196). */

import { extendMap } from '/js/kernel/krt-map-extensions.js';
import { cancelOpening } from '/js/traderoute/flight-claim.js';
import { openFlightView } from '/js/traderoute/map-flight-view.js';
import { MapRatings } from '/js/traderoute/map-ratings.js';
import { MapRoute } from '/js/traderoute/map-route.js';
import { memberFlight } from '/js/traderoute/member-flight.js';

/**
 * Finds a part of the page.
 *
 * @param {string} id its id
 * @returns {HTMLElement} the part, which the fragment of the route view provides
 */
function part(id) {
    return /** @type {HTMLElement} */ (document.getElementById(id));
}

extendMap((map) => {
    const section = part('starmap-route');
    new MapRatings(map, section.dataset.liveSyncTopic);
    return new MapRoute(
        { section, title: part('starmap-route-title'), body: part('starmap-route-body') },
        map,
        {
            store: memberFlight,
            rights: { fly: true },
            timers: {
                later: (run, delay) => window.setTimeout(run, delay),
                cancel: (handle) => window.clearTimeout(handle),
            },
            view: openFlightView,
            cancelView: cancelOpening,
        },
    );
});
