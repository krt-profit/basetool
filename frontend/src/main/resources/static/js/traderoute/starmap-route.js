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
import { dropWish } from '/js/kernel/last-wish.js';
import { timers } from '/js/traderoute/browser-flight.js';
import { readOnReturn } from '/js/traderoute/flight-following.js';
import { closeFlight } from '/js/traderoute/flight-layer.js';
import { openFlightView } from '/js/traderoute/map-flight-view.js';
import { missionFlightOnMap, readFlightsOnReturn } from '/js/traderoute/map-mission-flight.js';
import { MapRatings } from '/js/traderoute/map-ratings.js';
import { MapRoute } from '/js/traderoute/map-route.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
import { RatingsOfToday } from '/js/traderoute/ratings-of-today.js';

/**
 * Finds a part of the page.
 *
 * @param {string} id its id
 * @returns {HTMLElement} the part, which the fragment of the route view provides
 */
function part(id) {
    return /** @type {HTMLElement} */ (document.getElementById(id));
}

/** What the map works with for the member's own flight. */
const OWN_FLIGHT = {
    store: memberFlight,
    rights: () => ({ fly: true }),
    timers,
    view: openFlightView,
};

extendMap((map) => {
    const section = part('starmap-route');
    readOnReturn(readFlightsOnReturn);
    const { liveSyncTopic, ratingsEnabled } = section.dataset;
    const ratings = new RatingsOfToday(map, timers, {
        ownTopic: liveSyncTopic,
        allowed: ratingsEnabled !== undefined,
        enabled: ratingsEnabled === 'true',
    });
    new MapRatings(map, ratings);
    return new MapRoute(
        { section, title: part('starmap-route-title'), body: part('starmap-route-body') },
        map,
        {
            of: (place) => (place.kind === 'flight' ? OWN_FLIGHT : missionFlightOnMap(place)),
            cancelView: dropWish,
            closeView: closeFlight,
        },
        ratings,
    );
});
