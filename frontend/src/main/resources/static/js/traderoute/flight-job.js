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

/** The row of a loading job at the stop a convoy is at: its checkbox and its values (REQ-TRADE-156). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { isDeviating, isTicked, routeOf } from '/js/traderoute/flight-state.js';
import { decimal } from '/js/traderoute/route-format.js';
import { commodityMarkers } from '/js/traderoute/route-markers.js';
import { shipLabel } from '/js/traderoute/route-timeline.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightScene, LoadingJob } from '/js/traderoute/flight-state.js' */
/** @import { ValuesForm } from '/js/traderoute/flight-ticks.js' */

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
 * Writes what is planned, or what was traded instead.
 *
 * @param {LoadingJob} job the job
 * @returns {KrtHtml} the quantity and the price, a deviation with what was planned
 */
function amounts(job) {
    const { plannedScu, plannedPrice, actualScu, actualPrice } = job;
    if (!isTicked(job)) {
        return krtHtml`${traded('flight.job.planned', plannedScu, plannedPrice)}`;
    }
    const actual = traded('flight.job.actual', actualScu, actualPrice);
    const ticked = routeText('flight.job.ticked');
    if (!isDeviating(job)) return krtHtml`${actual} · ${ticked}`;
    return krtHtml`${actual} <span class="flight-job__instead">${traded(
        'flight.job.instead',
        plannedScu,
        plannedPrice,
    )}</span> · ${ticked}`;
}

/**
 * Renders the form that takes the traded values.
 *
 * @param {ValuesForm} form what the member entered so far
 * @returns {KrtHtml} the form
 */
function valuesForm({ job, scu, price }) {
    const field = (
        /** @type {'scu' | 'price'} */ name,
        /** @type {string} */ value,
        /** @type {string} */ least,
        /** @type {string} */ step,
        /** @type {'numeric' | 'decimal'} */ mode,
    ) =>
        krtHtml`<div class="form-group"><label for="flight-value-${name}">${routeText(
            `flight.values.${name}`,
        )}</label><input type="text" data-number-input inputmode="${mode}" id="flight-value-${name}" name="${name}" data-flight-value="${name}" min="${least}" step="${step}" value="${value}" required></div>`;
    return krtHtml`<form class="flight-values" data-flight-values="${job.id}">${field(
        'scu',
        scu,
        '0',
        '1',
        'numeric',
    )}${field('price', price, '0.01', '0.01', 'decimal')}<button type="submit" class="btn btn-outline">${routeText(
        'flight.values.tick',
    )}</button></form>`;
}

/**
 * Renders a loading job.
 *
 * @param {LoadingJob} job the job
 * @param {FlightScene} scene the flight
 * @returns {KrtHtml} the row with its checkbox, and for who flies with its values
 */
export function jobRow(job, scene) {
    const { id = '', side, ship = 0, commodityId, commodityName } = job;
    const { flight, choices, rights, desk } = scene;
    const convoy = (flight.ships ?? []).length > 1 && scene.ship === null;
    const form = desk.form?.job.id === id ? desk.form : null;
    return krtHtml`<li class="flight-job" data-side="${side}" data-flight-job="${id}"><div class="flight-job__line"><label class="flight-job__tick"><input type="checkbox" class="flight-job__box" data-flight-tick="${id}"${
        (desk.pending.get(id) ?? isTicked(job)) ? krtHtml` checked` : ''
    }${rights.fly ? '' : krtHtml` disabled`}><span class="flight-job__what"><span><span class="route-cargo__side">${routeText(
        `side.${side}`,
    )}</span> <strong>${commodityName}</strong> ${commodityMarkers(choices.commodity(commodityId))}${
        convoy ? krtHtml` <span class="text-muted">${shipLabel(routeOf(scene), ship)}</span>` : ''
    }</span><span class="flight-job__sum">${amounts(job)}</span></span></label>${
        rights.fly
            ? krtHtml`<button type="button" class="btn btn-ghost" data-flight-act="values" data-flight-about="${id}" aria-expanded="${form !== null}">${routeText(
                  'flight.values',
              )}</button>`
            : ''
    }</div>${form && rights.fly ? valuesForm(form) : ''}</li>`;
}
