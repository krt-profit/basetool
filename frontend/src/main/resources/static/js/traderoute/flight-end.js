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

/** The end of a flight: what it earned and how it goes on (REQ-TRADE-071, REQ-TRADE-160). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { entryOf, flownAgain, readEntry } from '/js/traderoute/flight-entry.js';
import { FLIGHTS_PAGE } from '/js/traderoute/route-address.js';
import { openSaveDialog } from '/js/traderoute/route-dialogs.js';
import { money } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { EndedFlight } from '/js/traderoute/flight-entry.js' */
/** @import { EndedHere } from '/js/traderoute/flight-layer.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/**
 * Starts a route at the last terminal of a flight, with its ships and its request.
 *
 * @callback BuildOn
 * @param {ApiDto<'RouteRequest'> | undefined} request the request of the flight
 * @param {string} terminalId the terminal the flight ended at
 * @returns {Promise<boolean>} whether the member wants it
 */

/**
 * What the end screen works with.
 *
 * @typedef {object} FlightEndPorts
 * @property {RouteChoices} choices the choices, which know the terminals
 * @property {BuildOn} buildOn starts the next route
 * @property {() => void} close closes the screen
 */

/**
 * Finds the terminal a finished flight can go on from.
 *
 * @param {EndedFlight} entry the ended flight
 * @param {RouteChoices} choices the choices
 * @returns {ReturnType<RouteChoices['terminal']>} the terminal, or nothing for a flight that was given up
 *     or whose terminal is gone
 */
function nextStart({ line, route }, choices) {
    return line?.outcome === 'FINISHED'
        ? choices.terminal(route?.stops?.at(-1)?.terminalId)
        : undefined;
}

/**
 * Renders a figure.
 *
 * @param {string} key the text that names it
 * @param {number | undefined} value the aUEC
 * @returns {KrtHtml} the tile
 */
function figure(key, value) {
    return krtHtml`<div class="kpi-total kpi-total--inset"><div class="kpi-label">${routeText(
        key,
    )}</div><div class="kpi-value">${money(value)}</div></div>`;
}

/**
 * Renders the end of a flight.
 *
 * @param {string} id the entry of the history
 * @param {EndedFlight} entry the ended flight
 * @param {string | undefined} start the name of the terminal the next route can start at
 * @returns {KrtHtml} the outcome, the money, the way to go on and the buttons
 */
function endMarkup(id, { line = {} }, start) {
    const { title, outcome, stopReached = 0, earned, planned } = line;
    return krtHtml`<div class="krt-modal-body flight-body"><section class="card flight-step" aria-labelledby="flight-end">
        <h3 class="flight-step__name" id="flight-end" tabindex="-1">${title}</h3>
        <p><span class="chip${outcome === 'FINISHED' ? ' chip--success' : ''}">${routeText(
            `entry.outcome.${outcome}`,
            stopReached,
        )}</span></p>
        <div class="route-figures">${figure('flight.end.earned', earned)}${figure('flight.end.planned', planned)}</div>
        <p class="text-muted">${routeText('flight.end.kept')} <a data-flight-history href="${FLIGHTS_PAGE}">${routeText(
            'flight.end.flights',
        )}</a></p>
    </section>${
        start === undefined
            ? ''
            : krtHtml`<section class="card flight-step" aria-labelledby="flight-on"><h3 class="section-title" id="flight-on">${routeText(
                  'flight.on',
              )}</h3><p>${routeText('flight.on.text', start)}</p><button type="button" class="btn btn-outline" data-flight-end="on">${routeText(
                  'flight.on.build',
              )}</button></section>`
    }</div><div class="krt-modal-foot flight-foot"><button type="button" class="btn btn-ghost" data-flight-end="save">${routeText(
        'entry.save',
    )}</button><a class="btn btn-outline" data-flight-again href="${flownAgain(id)}">${routeText(
        'entry.again',
    )}</a><button type="button" class="btn btn--cta" data-flight-end="close">${routeText(
        'flight.end.close',
    )}</button></div>`;
}

/**
 * Shows the end of a flight.
 *
 * @param {HTMLElement} host the element it is drawn into
 * @param {EndedHere} ended the flight
 * @param {FlightEndPorts} ports what the screen works with
 * @returns {Promise<boolean>} whether its entry in the history could be read
 */
export async function showEnd(host, { flight, entryId }, { choices, buildOn, close }) {
    const id = entryId ?? (await entryOf(flight));
    const entry = id && (await readEntry(id));
    if (!entry) return false;
    const start = nextStart(entry, choices);
    krtHtml.set(host, endMarkup(id, entry, start?.name));
    /** @type {Record<string, () => unknown>} */
    const actions = {
        close,
        save: () =>
            openSaveDialog(
                { entryId: id },
                entry.line?.title ?? '',
                choices.limits.savedRoutes,
                () => {},
            ),
        on: async () => {
            if (!start?.id || !(await buildOn(entry.request, start.id))) return;
            close();
            showFrontendSuccessToast(routeText('flight.on.done', start.name ?? ''));
        },
    };
    host.addEventListener('click', (event) => {
        const button = /** @type {Element} */ (event.target).closest('button');
        actions[button?.dataset.flightEnd ?? '']?.();
    });
    return true;
}
