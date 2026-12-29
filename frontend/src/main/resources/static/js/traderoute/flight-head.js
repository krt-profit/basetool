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

/** The head of the flight view: what is flown, how far it is and what it earns (REQ-TRADE-155). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { money, time } from '/js/traderoute/route-format.js';
import { routeOf } from '/js/traderoute/flight-source.js';
import { placeOf } from '/js/traderoute/flight-state.js';
import { besideExpected } from '/js/traderoute/route-cautious.js';
import { label } from '/js/traderoute/route-markers.js';
import { shipLabel } from '/js/traderoute/route-timeline.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight, FlightScene } from '/js/traderoute/flight-state.js' */

/**
 * Names a member's own flight.
 *
 * @param {Flight} flight the flight
 * @returns {string} what it was started from and since when it runs
 */
export function flightHeading({ sourceKind, sourceName, startedAt }) {
    return routeText(
        'flight.heading',
        sourceName || routeText(`flight.source.${sourceKind}`),
        time(startedAt),
    );
}

/**
 * Says where the convoy is.
 *
 * @param {Flight} flight the flight
 * @returns {string} the stop it is at or flies to, of how many
 */
export function positionText(flight) {
    const { target, onLeg, stops } = placeOf(flight);
    return routeText(onLeg ? 'flight.position.leg' : 'flight.position', target + 1, stops);
}

/**
 * Renders one segment per stop.
 *
 * @param {Flight} flight the flight
 * @returns {KrtHtml} the segments, filled up to the stop the convoy reached last
 */
export function progressMeter(flight) {
    const { stop, stops } = placeOf(flight);
    return krtHtml`<div class="step-meter flight-meter" role="img" aria-label="${positionText(flight)}">${Array.from(
        { length: stops },
        (_none, index) =>
            krtHtml`<span class="step-meter__step${index <= stop ? ' is-reached' : ''}"></span>`,
    )}</div>`;
}

/**
 * Renders the choice whose share of a convoy shows.
 *
 * @param {FlightScene} scene the flight
 * @returns {KrtHtml | null} the choice, or null for a single ship
 */
function shipChoice(scene) {
    const ships = scene.flight.ships ?? [];
    if (ships.length < 2) return null;
    return krtHtml`<div class="flight-ship"><label for="flight-ship">${routeText('flight.ship')}</label><select id="flight-ship" data-flight-ship><option value=""${
        scene.ship === null ? krtHtml` selected` : ''
    }>${routeText('flight.ship.all')}</option>${ships.map(
        (_ship, index) =>
            krtHtml`<option value="${index}"${scene.ship === index ? krtHtml` selected` : ''}>${shipLabel(
                routeOf(scene),
                index,
            )}</option>`,
    )}</select></div>`;
}

/**
 * Renders what the flight earns (REQ-TRADE-142).
 *
 * @param {Flight} flight the flight
 * @returns {KrtHtml} the line
 */
export function moneyLine({ earned = 0, planned = 0, cautiousPlanned = planned, aboardValue }) {
    return krtHtml`<p class="flight-money"><strong>${routeText(
        'flight.money',
        money(earned + planned),
    )}</strong> ${besideExpected(earned + planned, earned + cautiousPlanned)} <span class="text-muted">${routeText('flight.aboardValue', money(aboardValue))}</span></p>`;
}

/**
 * Renders the head of the view.
 *
 * @param {FlightScene} scene the flight
 * @returns {KrtHtml} the route's name, what opens its timeline, the progress, the choice of a ship and
 *     the money line
 */
export function flightHead(scene) {
    const { flight, rights, adjusting } = scene;
    return krtHtml`<div class="flight-head__line"><h3 class="flight-head__name">${flight.route?.title}</h3>${
        rights.fly
            ? krtHtml`<button type="button" class="btn btn-outline" data-flight-act="adjust"${
                  adjusting ? krtHtml` hidden` : ''
              }>${routeText('flight.adjust')}</button>`
            : label(routeText('flight.readOnly'), 'info')
    }</div>${progressMeter(flight)}<div class="flight-head__line">${moneyLine(flight)}${shipChoice(scene)}</div>`;
}
