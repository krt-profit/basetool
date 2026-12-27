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

/** The card that tells what a new plan of the rest changed (REQ-TRADE-158). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { controlsOf, routeOf } from '/js/traderoute/flight-source.js';
import { unsoldOf } from '/js/traderoute/flight-state.js';
import { flightKey } from '/js/traderoute/flight-text.js';
import { changeBlock } from '/js/traderoute/route-changes.js';
import { markButton } from '/js/traderoute/route-edit-controls.js';
import { decimal } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Replanned } from '/js/traderoute/flight-news.js' */
/** @import { FlightScene } from '/js/traderoute/flight-state.js' */

/**
 * Renders the card.
 *
 * @param {Replanned} replanned the new plan
 * @param {FlightScene} scene the flight
 * @returns {KrtHtml} the step, what the plan changed and what is left without a buyer
 */
export function replannedCard({ what, change, ticked, short }, scene) {
    const { flight } = scene;
    const source = routeOf(scene);
    return krtHtml`<section class="card flight-card" id="flight-replanned" aria-labelledby="flight-card" data-flight-card>
        <h3 class="section-title" id="flight-card">${routeText('flight.card')}</h3>
        <p>${what}</p>
        ${unsoldOf(flight).map(
            ({ name, scu }) =>
                krtHtml`<div class="alert alert-warning"><p>${routeText('flight.card.unsold', decimal(scu), name)}</p></div>`,
        )}
        ${changeBlock({ ...source, route: { ...source.route, change } })}
        ${
            short
                ? krtHtml`<div class="route-actions">${markButton(
                      flight.route ?? {},
                      short,
                      controlsOf(scene),
                      'flight.card.soldOut',
                  )}</div>`
                : ''
        }
        ${ticked ? krtHtml`<p class="form-hint">${routeText(flightKey(flight, 'flight.card.untick'))}</p>` : ''}
    </section>`;
}
