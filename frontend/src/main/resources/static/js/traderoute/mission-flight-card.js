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

/** Shows the running and the last flight of a mission route in its opened plan (REQ-TRADE-162). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { progressMeter } from '/js/traderoute/flight-head.js';
import { isTicked } from '/js/traderoute/flight-state.js';
import { whereabouts } from '/js/traderoute/flight-whereabouts.js';
import { flightMapUrl } from '/js/traderoute/map-route-address.js';
import { money, time } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { PlannedShip } from '/js/traderoute/route-timeline.js' */

/** @typedef {ApiDto<'MissionFleetUnit'>} FleetUnit */
/** @typedef {ApiDto<'FlightHistoryLine'>} EndedLine */

/**
 * Names the ships of a mission's flight by the units it started with.
 *
 * @param {Flight} flight the flight
 * @param {FleetUnit[]} units the units of the mission
 * @param {RouteChoices} choices the choices, which know the ship types
 * @returns {PlannedShip[]} the ships in the order of the flight
 */
export function crewedShips({ mission, ships = [] }, units, choices) {
    return ships.map((ship, index) => {
        const unit = units.find(({ id }) => id !== undefined && id === mission?.unitIds?.[index]);
        const name = [unit?.name, choices.shipName(ship)].filter(Boolean).join(' · ');
        return { name: name || routeText('ship.unknown'), own: unit?.aboard === true };
    });
}

/**
 * Renders how far each ship is with its loading jobs.
 *
 * @param {Flight} flight the flight
 * @param {PlannedShip[]} fleet the names of its ships
 * @returns {KrtHtml} a row per ship
 */
function shipRows({ loadingJobs = [] }, fleet) {
    return krtHtml`<ul class="mission-flight__ships">${fleet.map(({ name, own }, index) => {
        const jobs = loadingJobs.filter(({ ship }) => ship === index);
        return krtHtml`<li${own ? krtHtml` class="route-own"` : ''}><span>${name}</span> <span>${routeText(
            'mission.flight.jobs',
            jobs.filter(isTicked).length,
            jobs.length,
        )}</span></li>`;
    })}</ul>`;
}

/**
 * Renders the running flight.
 *
 * @param {Flight} flight the flight
 * @param {PlannedShip[]} fleet the names of its ships
 * @param {boolean} manageable whether the member can change the stored plan
 * @returns {KrtHtml} where the convoy is, each ship, the last change, the money, the way to the starmap and
 *     what a manager has to know
 */
export function runningCard(flight, fleet, manageable) {
    return krtHtml`<section class="card card--inset mission-flight" aria-labelledby="mission-flight">
        <h4 class="section-title" id="mission-flight">${routeText('mission.flight.running')} · ${whereabouts(flight)}</h4>
        ${progressMeter(flight)}
        ${shipRows(flight, fleet)}
        <p>${routeText('mission.flight.since', time(flight.lastWriteAt), money(flight.earned))}</p>
        <a class="btn btn-ghost" href="${flightMapUrl(flight, null)}">${routeText('map.open')}</a>
        ${manageable ? krtHtml`<p class="form-hint">${routeText('mission.flight.note')}</p>` : ''}
    </section>`;
}

/**
 * Renders why a press did nothing.
 *
 * @param {string} text the reason
 * @returns {KrtHtml} the notice
 */
export const flightNotice = (text) =>
    krtHtml`<p class="alert alert-warning" role="alert">${text}</p>`;

/**
 * Renders the last ended flight.
 *
 * @param {EndedLine} line the flight
 * @returns {KrtHtml} its outcome, its end and its money with the button to its details
 */
export function endedLine({ outcome, stopReached = 0, endedAt, earned, planned }) {
    return krtHtml`<p class="mission-flight__last"><span>${routeText(
        'mission.flight.last',
        routeText(`entry.outcome.${outcome}`, stopReached),
        time(endedAt),
        money(earned),
        money(planned),
    )}</span> <button type="button" class="btn btn-ghost" data-mission-flight="details">${routeText(
        'mission.flight.details',
    )}</button></p>`;
}
