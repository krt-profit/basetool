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

/** The buttons that step a flight on the starmap (REQ-TRADE-194). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { openAt, placeOf } from '/js/traderoute/flight-state.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightPace } from '/js/traderoute/flight-pace.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */

/** @typedef {'on' | 'back' | 'view'} StepAct what a button does: a step on or back, or opening the view */

/** The `data-map-flight` value that puts away what the page says about a write. */
export const PUT_AWAY = 'noted';

/**
 * Lists the buttons of the step a flight is at. Loading jobs are ticked in the flight view, and a flight
 * ends there, so the last button opens it while jobs are open and at the last stop.
 *
 * @param {Flight} flight the flight
 * @returns {{ act: StepAct, text: string }[]} the buttons
 */
export function stepsOf(flight) {
    const { stop, onLeg, last } = placeOf(flight);
    if (onLeg) {
        return [
            { act: 'back', text: routeText('flight.back') },
            { act: 'on', text: routeText('flight.arrived') },
        ];
    }
    const open = openAt(flight, stop);
    if (open > 0) return [{ act: 'view', text: routeText('map.flight.jobs', open) }];
    return [
        last
            ? { act: 'view', text: routeText('map.flight.view') }
            : { act: 'on', text: routeText('flight.done') },
    ];
}

/**
 * Renders the buttons. While they take no tap they keep the focus, and the one whose write is under way
 * says so. Each names its step, so the same button of another step does not take over the focus.
 *
 * @param {Flight} flight the flight
 * @param {Pick<FlightPace<StepAct>, 'locked' | 'sending'>} pace whether they take a tap
 * @returns {KrtHtml} the buttons
 */
export function flightSteps(flight, { locked, sending }) {
    return krtHtml`${stepsOf(flight).map(
        ({ act, text }) =>
            krtHtml`<button type="button" class="btn ${act === 'back' ? 'btn-ghost' : 'btn--cta'}" data-map-flight="${act}" data-map-flight-step="${flight.step ?? 0}"${
                locked ? krtHtml` aria-disabled="true"` : ''
            }>${act === sending ? routeText('flight.job.saving') : text}</button>`,
    )}`;
}

/**
 * Renders what became of a write.
 *
 * @param {string} text why it does not count, or that this is unclear
 * @param {boolean} stands whether it stands until the member puts it away
 * @returns {KrtHtml} the notice
 */
export function stepNotice(text, stands) {
    return krtHtml`<div class="alert alert-warning map-section__notice" role="alert"><span>${text}</span>${
        stands
            ? krtHtml`<button type="button" class="btn btn-ghost" data-map-flight="${PUT_AWAY}">${routeText('flight.noted')}</button>`
            : null
    }</div>`;
}
