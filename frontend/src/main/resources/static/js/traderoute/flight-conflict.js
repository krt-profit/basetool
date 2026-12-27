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

/** The banner of an edit that met a flight which changed meanwhile (REQ-TRADE-158). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { deviceName } from '/js/traderoute/flight-device.js';
import { conflictText } from '/js/traderoute/flight-editor.js';
import { positionText } from '/js/traderoute/flight-head.js';
import { isTicked } from '/js/traderoute/flight-state.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightEdit } from '/js/traderoute/flight-editor.js' */
/** @import { Flight, LoadingJob } from '/js/traderoute/flight-state.js' */

/**
 * Lists what changed between two states of a flight.
 *
 * @param {Flight} before the flight the edit was asked on
 * @param {Flight} now the flight as it is
 * @returns {string[]} one text per ticked or unticked loading job, for the place and for the route
 */
export function changesOf(before, now) {
    const earlier = new Map((before.loadingJobs ?? []).map((job) => [job.id, job]));
    const nameOf = (/** @type {LoadingJob} */ { side, commodityName = '', stop = 0 }) =>
        `${routeText(`side.${side}`)} ${commodityName} · ${now.route?.stops?.[stop]?.terminalName ?? ''}`;
    const ticks = (now.loadingJobs ?? []).flatMap((job) => {
        const old = earlier.get(job.id);
        const wasTicked = old !== undefined && isTicked(old);
        if (!isTicked(job)) {
            return wasTicked ? [routeText('flight.conflict.unticked', nameOf(job))] : [];
        }
        const same =
            wasTicked &&
            old.actualScu === job.actualScu &&
            Number(old.actualPrice) === Number(job.actualPrice);
        return same ? [] : [routeText('flight.conflict.ticked', nameOf(job))];
    });
    return [
        ...ticks,
        ...(before.step === now.step ? [] : [positionText(now)]),
        ...(before.routeCounter === now.routeCounter ? [] : [routeText('flight.conflict.route')]),
    ];
}

/**
 * Renders the banner.
 *
 * @param {FlightEdit} edit the edit
 * @param {Flight} flight the flight as it is
 * @param {{ locked: boolean, flies: boolean }} member whether another write of the route is under way, which
 *     both buttons wait for, and whether the member may still fly the flight
 * @returns {KrtHtml} what changed and where, the edit, and the ways to run it again or to drop it
 */
export function conflictBanner(edit, flight, { locked, flies }) {
    const lock = locked ? krtHtml` aria-disabled="true"` : '';
    const changes = changesOf(edit.before, flight);
    return krtHtml`<section class="alert alert-danger flight-conflict" id="flight-conflict" role="alert" data-flight-conflict>
        <strong>${routeText('flight.conflict')}</strong>
        <p>${routeText('flight.conflict.by', deviceName(flight))}</p>
        ${changes.length > 0 ? krtHtml`<ul>${changes.map((text) => krtHtml`<li>${text}</li>`)}</ul>` : ''}
        <p>${conflictText(edit)}</p>
        <div class="route-actions">${
            flies
                ? krtHtml`<button type="button" class="btn btn-outline" data-flight-act="again"${lock}>${routeText(
                      'flight.conflict.again',
                  )}</button>`
                : ''
        }<button type="button" class="btn btn-ghost" data-flight-act="drop"${lock}>${routeText(
            'flight.conflict.drop',
        )}</button></div>
    </section>`;
}
