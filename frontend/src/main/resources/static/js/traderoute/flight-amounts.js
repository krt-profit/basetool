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

/** Writes what a loading job plans and what was traded instead. */

import { krtHtml } from '/js/kernel/krt-html.js';
import { isDeviating, isTicked } from '/js/traderoute/flight-state.js';
import { decimal } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { LoadingJob } from '/js/traderoute/flight-state.js' */

/**
 * Writes a quantity with its price.
 *
 * @param {string} key the text
 * @param {number | null | undefined} scu the SCU
 * @param {number | null | undefined} price the aUEC per SCU
 * @returns {string} both
 */
export function traded(key, scu, price) {
    return routeText(key, decimal(scu ?? 0), decimal(price ?? 0, 2));
}

/**
 * Says that a loading job is done.
 *
 * @param {LoadingJob} job the job
 * @returns {string} that it is ticked, with the member who did it in a flight several fly
 */
function tickedText({ tickedBy }) {
    const name = tickedBy?.effectiveName;
    return name ? routeText('flight.job.tickedBy', name) : routeText('flight.job.ticked');
}

/**
 * Writes what is planned, or what was traded instead.
 *
 * @param {LoadingJob} job the job
 * @returns {KrtHtml} the quantity and the price, a deviation with what was planned
 */
export function amounts(job) {
    const { plannedScu, plannedPrice, actualScu, actualPrice } = job;
    if (!isTicked(job)) {
        return krtHtml`${traded('flight.job.planned', plannedScu, plannedPrice)}`;
    }
    const actual = traded('flight.job.actual', actualScu, actualPrice);
    const ticked = tickedText(job);
    if (!isDeviating(job)) return krtHtml`${actual} · ${ticked}`;
    return krtHtml`${actual} <span class="flight-job__instead">${traded(
        'flight.job.instead',
        plannedScu,
        plannedPrice,
    )}</span> · ${ticked}`;
}
