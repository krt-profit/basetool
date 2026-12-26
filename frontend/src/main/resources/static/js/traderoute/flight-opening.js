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

/** Opens the member's own flight in the full-screen layer (REQ-TRADE-155). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { flightHeading } from '/js/traderoute/flight-head.js';
import { openFlight } from '/js/traderoute/flight-layer.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { editDialogs } from '/js/traderoute/route-edit-dialogs.js';
import { readRatings } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** What a page's address ends in to open the flight. */
export const FLIGHT_HASH = '#flight';

/** Takes the flight out of the address, so a reload does not open it again. */
function forgetFlight() {
    const { pathname, search } = window.location;
    window.history.replaceState(window.history.state, '', pathname + search);
}

/**
 * Opens the flight the member flies.
 *
 * @param {RouteChoices} choices the choices, which know the terminals and commodities
 */
export async function continueFlight(choices) {
    const read = await memberFlight.read();
    if (!read || !memberFlight.flight) {
        showFrontendErrorToast(routeText(read ? 'flight.none' : 'flight.lost'));
        forgetFlight();
        return;
    }
    openFlight({
        store: memberFlight,
        choices,
        rights: { fly: true, abandon: true },
        ratings: { read: readRatings, report: openReportDialog },
        edit: {
            fetch: krtFetch,
            later: (run, delay) => window.setTimeout(run, delay),
            cancel: (handle) => window.clearTimeout(handle),
            dialogs: editDialogs,
        },
        heading: flightHeading,
        onClosed: forgetFlight,
    });
}
