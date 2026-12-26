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
import { showEnd } from '/js/traderoute/flight-end.js';
import { flightHeading } from '/js/traderoute/flight-head.js';
import { openFlight } from '/js/traderoute/flight-layer.js';
import { flightTools } from '/js/traderoute/flight-tools.js';
import { askLast } from '/js/traderoute/last-wish.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
import { FLIGHT_HASH } from '/js/traderoute/route-address.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { BuildOn } from '/js/traderoute/flight-end.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** Takes the flight out of the address, so a reload does not open it again. */
function forgetFlight() {
    const { pathname, search } = window.location;
    window.history.replaceState(window.history.state, '', pathname + search);
}

/**
 * Opens the flight the member flies, unless the page takes another press until it is read. The address
 * then no longer names the flight, so that "Fortsetzen" changes it again.
 *
 * @param {RouteChoices} choices the choices, which know the terminals and commodities
 * @param {BuildOn} buildOn starts a route where the flight ended
 */
export async function continueFlight(choices, buildOn) {
    const answer = await askLast({ what: 'flight' }, async () => ({
        read: await memberFlight.read(),
    }));
    if (!answer) {
        if (window.location.hash === FLIGHT_HASH) forgetFlight();
        return;
    }
    const { read } = answer;
    if (!read || !memberFlight.flight) {
        showFrontendErrorToast(routeText(read ? 'flight.none' : 'flight.lost'));
        forgetFlight();
        return;
    }
    openFlight({
        ...flightTools(choices),
        store: memberFlight,
        rights: () => ({ fly: true, abandon: true }),
        heading: flightHeading,
        showEnd: (host, ended, close) => showEnd(host, ended, { choices, buildOn, close }),
        onClosed: forgetFlight,
    });
}
