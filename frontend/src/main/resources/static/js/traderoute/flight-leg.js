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

/** The way to the next stop of a flight and what follows it (REQ-TRADE-157). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { loadsAt, placeOf, scuAboard } from '/js/traderoute/flight-state.js';
import { decimal, distance } from '/js/traderoute/route-format.js';
import { marker } from '/js/traderoute/route-markers.js';
import { countText, estimateText, routeText } from '/js/traderoute/route-text.js';
import { driveEstimates } from '/js/traderoute/route-timeline.js';
import { crossings, detourText, legTime, placeOfStop } from '/js/traderoute/route-way.js';

/** @import { Flight, FlightScene } from '/js/traderoute/flight-state.js' */
/** @import { Leg } from '/js/traderoute/route-way.js' */

/** How many following stops show before the member asks for the rest. */
const NEXT_STOPS = 3;

/**
 * Renders the way as numbered steps.
 *
 * @param {Leg} leg the leg
 * @returns {KrtHtml | null} the steps through the gateways, or null within one system
 */
function gatewaySteps(leg) {
    const jumps = crossings(leg);
    if (jumps.length === 0) return null;
    const way = (leg.points ?? [])
        .map(({ name, nameDe }) => localisedName(name, nameDe))
        .join(' → ');
    return krtHtml`<h4 class="section-title">${countText('leg.jumps', jumps.length)}</h4><ol class="flight-way">${jumps.map(
        ({ from, to }) => krtHtml`<li>${routeText('flight.jump', from, to)}</li>`,
    )}</ol>${way ? krtHtml`<p class="text-muted">${way}</p>` : ''}`;
}

/**
 * Renders the step on a leg.
 *
 * @param {FlightScene} scene the flight, which is on the way
 * @param {KrtHtml | null} description the link to the current warning, if any
 * @returns {KrtHtml} the target, the figures of the way, the detour and the gateways
 */
export function legStep({ flight, ship }, description) {
    const { stop, target } = placeOf(flight);
    const next = flight.route?.stops?.[target] ?? {};
    /** @type {Leg} */
    const leg = flight.route?.legs?.[stop] ?? {};
    const { metres, gap, estimates = [] } = leg;
    const drives = gap ? [] : driveEstimates(flight);
    const reasons = [...estimates, ...drives].map(estimateText).join(', ');
    const detour = detourText(leg);
    return krtHtml`<section class="card flight-step" id="flight-leg" aria-labelledby="flight-step">
        <p class="text-muted">${routeText('flight.position.leg', target + 1, flight.route?.stops?.length ?? 0)}</p>
        <h3 class="flight-step__name" id="flight-step" tabindex="-1"${description}>${routeText('flight.leg.to', next.terminalName ?? '')}</h3>
        <p class="text-muted">${placeOfStop(next)}</p>
        <p class="flight-step__figures"><strong>${legTime(leg)}</strong><span>${distance(metres)}</span><span>${routeText(
            'flight.aboard',
            decimal(scuAboard(flight, ship)),
        )}</span>${reasons ? marker('estimated', reasons) : ''}</p>
        ${
            detour
                ? krtHtml`<div class="alert alert-warning flight-detour"><strong>${detour}</strong><p>${routeText('flight.detour.game')}</p></div>`
                : ''
        }
        ${gatewaySteps(leg)}
    </section>`;
}

/**
 * Renders the stops after the one the convoy is at or flies to.
 *
 * @param {FlightScene} scene the flight
 * @param {boolean} all whether every following stop shows
 * @returns {KrtHtml | null} the stops with what is loaded there, or null when none follows
 */
export function nextStops({ flight, ship }, all) {
    const first = placeOf(flight).target + 1;
    const stops = (flight.route?.stops ?? []).slice(first);
    if (stops.length === 0) return null;
    const hidden = stops.length - NEXT_STOPS;
    return krtHtml`<section class="flight-next" id="flight-after" aria-labelledby="flight-next"><h3 class="section-title" id="flight-next">${routeText(
        'flight.next',
    )}</h3><ol class="flight-next__stops" start="${first + 1}">${(all
        ? stops
        : stops.slice(0, NEXT_STOPS)
    ).map(
        ({ terminalName }, index) =>
            krtHtml`<li class="flight-next__stop"><span class="trade-stop__number" aria-hidden="true">${
                first + index + 1
            }</span><div><strong>${terminalName}</strong>${nextLoads(flight, first + index, ship)}</div></li>`,
    )}</ol>${
        hidden > 0
            ? krtHtml`<button type="button" class="btn btn-ghost" data-flight-act="next" aria-expanded="${all}">${
                  all ? routeText('flight.next.less') : countText('flight.next.more', hidden)
              }</button>`
            : ''
    }</section>`;
}

/**
 * Renders what is loaded at a following stop.
 *
 * @param {Flight} flight the flight
 * @param {number} stop the position of the stop
 * @param {number | null} ship the ship whose share shows, null for the whole convoy
 * @returns {KrtHtml} the commodities with their planned SCU
 */
function nextLoads(flight, stop, ship) {
    const loads = loadsAt(flight, stop, ship).map(
        ({ side, name, scu }) => `${routeText(`side.${side}`)} ${name} ${decimal(scu)} SCU`,
    );
    return krtHtml`<p class="text-muted">${loads.join(' · ') || routeText('stop.empty')}</p>`;
}
