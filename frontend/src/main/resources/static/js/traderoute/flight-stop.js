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

/** The step at a stop of a flight: the terminal and its loading jobs (REQ-TRADE-156). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { jobRow } from '/js/traderoute/flight-job.js';
import { controlsOf } from '/js/traderoute/flight-source.js';
import { appendBarrier, jobsAt, placeOf } from '/js/traderoute/flight-state.js';
import { flightKey } from '/js/traderoute/flight-text.js';
import { markRows } from '/js/traderoute/route-edit-controls.js';
import { routeText } from '/js/traderoute/route-text.js';
import { placeOfStop, stopTime, terminalSymbols } from '/js/traderoute/route-way.js';

/** @import { FlightScene } from '/js/traderoute/flight-state.js' */

/** What can be marked at a stop. */
const SIDES = ['PURCHASE', 'SALE'];

/**
 * Renders the note at the last planned stop.
 *
 * @param {FlightScene} scene the flight, which the member flies
 * @returns {KrtHtml} how it goes on
 */
function lastNote({ flight, choices }) {
    const { routeStops } = choices.limits;
    const barrier = appendBarrier(flight, routeStops);
    return krtHtml`<p class="flight-last" id="flight-last" data-flight-last>${routeText(
        flightKey(flight, barrier ? `flight.last.${barrier}` : 'flight.last'),
        routeStops,
    )}</p>`;
}

/**
 * Renders the step at a stop.
 *
 * @param {FlightScene} scene the flight, which is at a stop
 * @param {KrtHtml | null} description the link to the current warning, if any
 * @returns {KrtHtml} the terminal, its ratings, the loading jobs, sales first, and at the last stop how it
 *     goes on
 */
export function stopStep(scene, description) {
    const { flight, choices, ratings, ship, rights } = scene;
    const { stop, stops, last } = placeOf(flight);
    const here = flight.route?.stops?.[stop] ?? {};
    const jobs = jobsAt(flight, stop, ship);
    const marks = rights.fly ? markRows(flight.route ?? {}, stop, SIDES, controlsOf(scene)) : [];
    return krtHtml`<section class="card flight-step" id="flight-stop" aria-labelledby="flight-step">
        <p class="text-muted">${routeText('flight.position', stop + 1, stops)}</p>
        <h3 class="flight-step__name" id="flight-step" tabindex="-1"${description}>${here.terminalName}</h3>
        <p class="text-muted">${placeOfStop(here)}</p>
        ${terminalSymbols(choices.terminal(here.terminalId))}
        ${ratings.at(here, stop)}
        <h4 class="section-title">${routeText('flight.jobs')}</h4>
        ${
            jobs.length > 0
                ? krtHtml`<ul class="flight-jobs" id="flight-jobs">${jobs.map((job) => jobRow(job, scene))}</ul>`
                : krtHtml`<p class="text-muted">${routeText('stop.empty')}</p>`
        }
        ${marks.length > 0 ? krtHtml`<ul class="flight-jobs" id="flight-marks">${marks}</ul>` : ''}
        ${stopTime(here)}
    </section>${last && rights.fly ? lastNote(scene) : ''}`;
}
