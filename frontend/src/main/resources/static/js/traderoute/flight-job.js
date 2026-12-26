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
import { amounts } from '/js/traderoute/flight-amounts.js';
import { controlsOf, routeOf } from '/js/traderoute/flight-source.js';
import { isTicked } from '/js/traderoute/flight-state.js';
import { markButton } from '/js/traderoute/route-edit-controls.js';
import { commodityMarkers } from '/js/traderoute/route-markers.js';
import { isMarked } from '/js/traderoute/route-marks.js';
import { shipLabel } from '/js/traderoute/route-timeline.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightScene, LoadingJob } from '/js/traderoute/flight-state.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { ValuesForm } from '/js/traderoute/flight-ticks.js' */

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
    return krtHtml`<form class="flight-values" id="flight-values" data-flight-values="${job.id}">${field(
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
 * Renders the buttons of a loading job.
 *
 * @param {LoadingJob} job the job
 * @param {string} goods what the job loads
 * @param {FlightScene} scene the flight, which the member flies
 * @returns {KrtHtml} the traded values, and the mark of a job that is open and not marked
 */
function jobButtons(job, goods, scene) {
    const { desk } = scene;
    const route = scene.flight.route ?? {};
    const { id = '', stop = 0, commodityId = '' } = job;
    /** @type {TradeAtStop} */
    const trade = { stop, commodityId, side: job.side === 'SALE' ? 'SALE' : 'PURCHASE' };
    const marked = isMarked(route, trade);
    const text = routeText('flight.values');
    return krtHtml`<div class="flight-job__acts"><button type="button" class="btn btn-ghost" data-flight-act="values" data-flight-about="${id}" aria-expanded="${desk.form?.job.id === id}" aria-label="${text}: ${goods}">${text}</button>${isTicked(job) || marked ? '' : markButton(route, trade, controlsOf(scene))}</div>`;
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
    const ofShip = convoy ? shipLabel(routeOf(scene), ship) : '';
    const goods = [`${routeText(`side.${side}`)} ${commodityName}`, ofShip]
        .filter(Boolean)
        .join(', ');
    const saving = desk.pending.has(id);
    return krtHtml`<li class="flight-job" id="flight-job-${id}" data-side="${side}" data-flight-job="${id}"${
        saving ? krtHtml` aria-busy="true"` : ''
    }><div class="flight-job__line"><label class="flight-job__tick"><input type="checkbox" class="flight-job__box" data-flight-tick="${id}"${
        (desk.pending.get(id) ?? isTicked(job)) ? krtHtml` checked` : ''
    }${rights.fly ? '' : krtHtml` disabled`}><span class="flight-job__what"><span><span class="route-cargo__side">${routeText(
        `side.${side}`,
    )}</span> <strong>${commodityName}</strong> ${commodityMarkers(choices.commodity(commodityId))}${
        ofShip ? krtHtml` <span class="text-muted">${ofShip}</span>` : ''
    }</span><span class="flight-job__sum">${
        saving
            ? krtHtml`<span class="flight-job__saving">${routeText('flight.job.saving')}</span> `
            : ''
    }${amounts(job)}</span></span></label>${
        rights.fly ? jobButtons(job, goods, scene) : ''
    }</div>${form && rights.fly ? valuesForm(form) : ''}</li>`;
}
