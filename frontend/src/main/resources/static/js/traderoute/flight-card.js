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

/** The card that tells what a tick did to the rest of the route (REQ-TRADE-158). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { traded } from '/js/traderoute/flight-job.js';
import { routeOf, unsoldOf } from '/js/traderoute/flight-state.js';
import { changeBlock } from '/js/traderoute/route-changes.js';
import { decimal } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightScene } from '/js/traderoute/flight-state.js' */
/** @import { Replanned } from '/js/traderoute/flight-ticks.js' */

/**
 * Says which tick planned the rest anew.
 *
 * @param {Replanned} replanned the tick
 * @returns {string} the job with what was traded and planned, or that its tick was taken back
 */
function stepOf({ job, tick }) {
    const { side, commodityName = '', plannedScu, plannedPrice } = job;
    const what = `${routeText(`side.${side}`)} ${commodityName}`;
    if (!tick.ticked) return routeText('flight.card.unticked', what);
    return `${what}: ${traded('flight.job.actual', tick.scu, tick.price)} ${traded(
        'flight.job.instead',
        plannedScu,
        plannedPrice,
    )}`;
}

/**
 * Renders the card.
 *
 * @param {Replanned} replanned the tick that planned the rest anew
 * @param {FlightScene} scene the flight
 * @returns {KrtHtml} the step, what the plan changed and what is left without a buyer
 */
export function replannedCard(replanned, scene) {
    const { flight } = scene;
    const source = routeOf(scene);
    return krtHtml`<section class="card flight-card" aria-labelledby="flight-card" data-flight-card>
        <h3 class="section-title" id="flight-card">${routeText('flight.card')}</h3>
        <p>${stepOf(replanned)}</p>
        ${unsoldOf(flight).map(
            ({ name, scu }) =>
                krtHtml`<div class="alert alert-warning"><p>${routeText('flight.card.unsold', decimal(scu), name)}</p></div>`,
        )}
        ${changeBlock({ ...source, route: { ...source.route, change: replanned.change } })}
        ${replanned.tick.ticked ? krtHtml`<p class="form-hint">${routeText('flight.card.untick')}</p>` : ''}
    </section>`;
}
