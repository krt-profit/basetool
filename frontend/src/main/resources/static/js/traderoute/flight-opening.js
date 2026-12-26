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
import { claimLayer } from '/js/traderoute/flight-claim.js';
import { showEnd } from '/js/traderoute/flight-end.js';
import { flightHeading } from '/js/traderoute/flight-head.js';
import { openFlight } from '/js/traderoute/flight-layer.js';
import { flightTools } from '/js/traderoute/flight-tools.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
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

/**
 * An opening of the flight.
 *
 * @typedef {object} Opening
 * @property {() => boolean} isDue whether nothing cancelled it
 * @property {Promise<void>} done settles when it is over
 */

/** The last opening, null once it is over. */
let opening = /** @type {Opening | null} */ (null);

/** Takes the flight out of the address, so a reload does not open it again. */
function forgetFlight() {
    const { pathname, search } = window.location;
    window.history.replaceState(window.history.state, '', pathname + search);
}

/**
 * Opens the flight the member flies. Asking again while it is under way waits for the same opening, and
 * asks anew once that one was cancelled.
 *
 * @param {() => OpeningTools | Promise<OpeningTools>} prepare gets what the page opens it with
 * @returns {Promise<void>} settles when the flight is open or the member heard why it is not
 */
export function continueFlight(prepare) {
    if (opening?.isDue()) return opening.done;
    const isDue = claimLayer();
    const own = {
        isDue,
        done: readAndOpen(prepare, isDue).finally(() => {
            if (opening === own) opening = null;
        }),
    };
    opening = own;
    return own.done;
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
 * Reads the flight and opens it, unless that is cancelled meanwhile.
 *
 * @param {() => OpeningTools | Promise<OpeningTools>} prepare gets what the page opens it with
 * @param {() => boolean} isDue whether nothing cancelled it
 */
async function readAndOpen(prepare, isDue) {
    const tools = await toolsOf(prepare);
    if (!isDue()) return;
    if (tools === null) {
        showFrontendErrorToast(routeText('flight.lost'));
        return;
    }
    const { choices, buildOn, onMap } = tools;
    const read = await memberFlight.read();
    if (!isDue()) return;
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
