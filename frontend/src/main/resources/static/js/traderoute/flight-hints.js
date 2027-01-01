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

/** The hints on a flight whose prices or ships changed since its plan (REQ-TRADE-133, REQ-TRADE-141). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { routeOf } from '/js/traderoute/flight-source.js';
import { isTicked, jobsAt, placeOf } from '/js/traderoute/flight-state.js';
import { uncertainSales } from '/js/traderoute/route-warnings.js';
import { flightKey } from '/js/traderoute/flight-text.js';
import { shipLabel } from '/js/traderoute/route-timeline.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightScene } from '/js/traderoute/flight-state.js' */

/**
 * Warns before the current step about open sales with unknown demand.
 *
 * @param {FlightScene} scene the current flight and selected ship
 * @returns {KrtHtml | null} the quantities still to sell, when any are at risk
 */
export function flightDemand({ flight, ship }) {
    const { target } = placeOf(flight);
    const open = uncertainSales(flight.route ?? {}, (stop, trade) => {
        if (stop < target) return 0;
        return jobsAt(flight, stop, ship)
            .filter(
                (job) =>
                    job.side === 'SALE' && job.commodityId === trade.commodityId && !isTicked(job),
            )
            .reduce((sum, job) => sum + (job.plannedScu ?? 0), 0);
    });
    return open.length
        ? krtHtml`<div class="alert alert-warning flight-hint" data-flight-hint="demand"><p>${routeText(
              'flight.demand',
              open.join(', '),
          )}</p></div>`
        : null;
}

/**
 * Renders the hints. Nothing changes the flight before the member asks for it.
 *
 * @param {FlightScene} scene the flight
 * @returns {KrtHtml[]} the new prices, the ships with other values and the ones that are gone
 */
export function flightHints(scene) {
    const { flight, rights, editing } = scene;
    const { pricesChanged, shipStates = [] } = flight;
    const source = { ...routeOf(scene), fleet: scene.fleet };
    const named = (/** @type {'gone' | 'valuesChanged'} */ state) =>
        shipStates
            .flatMap((ship, index) => (ship[state] ? [shipLabel(source, index)] : []))
            .join(', ');
    const button = (/** @type {string} */ action, /** @type {string} */ text) =>
        rights.fly
            ? krtHtml`<button type="button" class="btn btn-outline" data-route-edit="${action}"${
                  editing.busy ? krtHtml` disabled` : ''
              }>${routeText(text)}</button>`
            : '';
    const changed = named('valuesChanged');
    const gone = named('gone');
    return [
        ...(pricesChanged
            ? [
                  krtHtml`<div class="alert alert-info flight-hint" id="flight-hint-prices" data-flight-hint="prices"><p>${routeText(
                      flightKey(flight, 'flight.prices'),
                  )}</p>${button('check', 'flight.prices.check')}</div>`,
              ]
            : []),
        ...(changed
            ? [
                  krtHtml`<div class="alert alert-info flight-hint" id="flight-hint-ships" data-flight-hint="ships"><p>${routeText(
                      'flight.ships.changed',
                      changed,
                  )}</p>${button('ships', 'flight.ships.take')}</div>`,
              ]
            : []),
        ...(gone
            ? [
                  krtHtml`<div class="alert alert-info flight-hint" id="flight-hint-gone" data-flight-hint="gone"><p>${routeText(
                      flightKey(flight, 'flight.ships.gone'),
                      gone,
                  )}</p></div>`,
              ]
            : []),
    ];
}
