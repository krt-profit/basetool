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
import { showEnd } from '/js/traderoute/flight-end.js';
import { flightFetch } from '/js/traderoute/flight-fetch.js';
import { flightHeading } from '/js/traderoute/flight-head.js';
import { openFlight } from '/js/traderoute/flight-layer.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { openSaveDialog, openUnitDialog } from '/js/traderoute/route-dialogs.js';
import { editDialogs } from '/js/traderoute/route-edit-dialogs.js';
import { readRatings } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { BuildOn } from '/js/traderoute/flight-end.js' */
/** @import { FlightViewPorts } from '/js/traderoute/flight-view.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** Takes the flight out of the address, so a reload does not open it again. */
function forgetFlight() {
    const { pathname, search } = window.location;
    window.history.replaceState(window.history.state, '', pathname + search);
}

/**
 * Opens the flight the member flies.
 *
 * @param {RouteChoices} choices the choices, which know the terminals and commodities
 * @param {BuildOn} buildOn starts a route where the flight ended
 * @param {FlightViewPorts['onMap']} [onMap] names the starmap with the flight, left out over the map
 */
export async function continueFlight(choices, buildOn, onMap) {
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
            fetch: flightFetch,
            later: (run, delay) => window.setTimeout(run, delay),
            cancel: (handle) => window.clearTimeout(handle),
            dialogs: editDialogs,
        },
        stored: {
            fetch: krtFetch,
            save: (route, title) =>
                openSaveDialog(route, title, choices.limits.savedRoutes, () => {}),
            toUnit: (route, title, unitId) => openUnitDialog(route, title, unitId, () => {}),
        },
        onMap,
        heading: flightHeading,
        showEnd: (host, ended, close) => showEnd(host, ended, { choices, buildOn, close }),
        onClosed: forgetFlight,
    });
}
