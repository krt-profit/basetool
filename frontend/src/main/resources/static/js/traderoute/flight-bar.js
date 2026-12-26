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

/** The bar of every page while the member flies (REQ-TRADE-161). */

import { placeOf } from '/js/traderoute/flight-state.js';
import { followMemberFlight, memberFlight } from '/js/traderoute/member-flight.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */

/**
 * Says where the convoy is, with the terminal's name.
 *
 * @param {Flight} flight the flight
 * @returns {string} the stop of how many, or where the convoy flies to
 */
export function whereabouts(flight) {
    const { target, onLeg, stops } = placeOf(flight);
    const terminal = flight.route?.stops?.[target]?.terminalName ?? '';
    return onLeg
        ? routeText('flight.bar.leg', terminal)
        : routeText('flight.bar.stop', target + 1, stops, terminal);
}

/**
 * Shows the flight in the bar.
 *
 * @param {HTMLElement} bar the bar
 * @param {Flight | null} flight the flight, or null to take the bar away
 */
function show(bar, flight) {
    bar.hidden = flight === null;
    const unsure = /** @type {HTMLElement} */ (bar.querySelector('[data-flight-bar="unsure"]'));
    const { word } = memberFlight;
    unsure.hidden = word === null;
    unsure.textContent = word && routeText(`flight.not.${word}`);
    if (flight === null) return;
    const texts = { name: flight.route?.title ?? '', place: whereabouts(flight) };
    for (const [name, text] of Object.entries(texts)) {
        const slot = /** @type {HTMLElement} */ (bar.querySelector(`[data-flight-bar="${name}"]`));
        slot.textContent = text;
    }
}

const bar = /** @type {HTMLElement} */ (document.getElementById('flight-bar'));
memberFlight.listen((flight) => show(bar, flight));
followMemberFlight(bar.dataset.liveSyncTopic);
