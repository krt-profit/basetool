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

import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { answerWithin } from '/js/traderoute/answer-time.js';
import { timers } from '/js/traderoute/browser-flight.js';
import { showEnd } from '/js/traderoute/flight-end.js';
import { flightHeading } from '/js/traderoute/flight-head.js';
import { openFlight } from '/js/traderoute/flight-layer.js';
import { flightTools } from '/js/traderoute/flight-tools.js';
import { askLast, ReadFailure } from '/js/traderoute/last-wish.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
import { FLIGHT_HASH } from '/js/traderoute/route-address.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { BuildOn } from '/js/traderoute/flight-end.js' */
/** @import { FlightViewPorts } from '/js/traderoute/flight-view.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/**
 * What a page opens the flight with.
 *
 * @typedef {object} OpeningTools
 * @property {RouteChoices} choices the choices, which know the terminals and commodities
 * @property {BuildOn} buildOn starts a route where the flight ended
 * @property {FlightViewPorts['onMap']} [onMap] names the starmap with the flight, left out over the map
 */

/** Takes the flight out of the address, so a reload does not open it again. */
function forgetFlight() {
    const { pathname, search } = window.location;
    window.history.replaceState(window.history.state, '', pathname + search);
}

/**
 * Gets what the page opens the flight with, for a limited time.
 *
 * @param {() => OpeningTools | Promise<OpeningTools>} prepare gets it
 * @returns {Promise<OpeningTools | null>} it, or null when it is not to be had
 */
async function toolsOf(prepare) {
    try {
        return await answerWithin(prepare(), null, timers);
    } catch (_ignored) {
        return null;
    }
}

/**
 * Opens the flight the member flies, unless the page takes another press until it is read. The address
 * then no longer names the flight, so that "Fortsetzen" changes it again. Asking again while it is under
 * way does nothing.
 *
 * @param {() => OpeningTools | Promise<OpeningTools>} prepare gets what the page opens it with
 * @returns {Promise<void>} settles when the flight is open or the member heard why it is not
 */
export async function continueFlight(prepare) {
    const answer = await askLast({ what: 'flight' }, async () => {
        const tools = await toolsOf(prepare);
        if (tools === null) throw new ReadFailure(routeText('flight.lost'));
        return { tools, read: await memberFlight.read() };
    });
    if (!answer) {
        if (window.location.hash === FLIGHT_HASH) forgetFlight();
        return;
    }
    const { tools, read } = answer;
    const { choices, buildOn, onMap } = tools;
    if (!read || !memberFlight.flight) {
        showFrontendErrorToast(routeText(read ? 'flight.none' : 'flight.lost'));
        forgetFlight();
        return;
    }
    openFlight({
        ...flightTools(choices),
        store: memberFlight,
        onMap,
        rights: () => ({ fly: true, abandon: true }),
        heading: flightHeading,
        showEnd: (host, ended, close) => showEnd(host, ended, { choices, buildOn, close }),
        onClosed: forgetFlight,
    });
}
