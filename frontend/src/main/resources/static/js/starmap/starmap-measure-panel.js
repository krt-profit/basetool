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

/**
 * Renders a measurement in words above the place list (REQ-MAP-002, REQ-MAP-006, REQ-MAP-008): its
 * points and sections, the total, and what the member can do. Every control is a button, so the
 * measurement works by keyboard alone.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { sectionText } from '/js/starmap/starmap-measure-layer.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { flightText, wayText } from '/js/starmap/starmap-travel-text.js';

/** @import { MapObject } from '/js/starmap/starmap-model.js' */
/** @import { MeasuredSection, MeasurementView } from '/js/starmap/starmap-measurement.js' */

/** How many points a measurement needs. */
const LEAST_POINTS = 2;

/** How a gateway follows another one on a way. */
const THEN = ' \u203a ';

/**
 * Renders a line with the warning icon.
 *
 * @param {string} text the text
 * @returns {KrtHtml} the line
 */
function warning(text) {
    return krtHtml`<span class="route-warning"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-warning"></use></svg><span>${text}</span></span>`;
}

/**
 * Lists what else a known section says.
 *
 * @param {MeasuredSection} section the section
 * @returns {string[]} the straight line, the gateways and why a value is an estimate
 */
function factsOf({ straightMetres, steps = [], estimates = [] }) {
    const gateways = steps
        .filter(({ kind }) => kind === 'TUNNEL')
        .flatMap(({ entryGateway, exitGateway }) => [entryGateway, exitGateway])
        .filter((name) => typeof name === 'string');
    return [
        ...(typeof straightMetres === 'number'
            ? [mapText('measure.straight', wayText(straightMetres))]
            : []),
        ...(gateways.length > 0 ? [mapText('measure.via', gateways.join(THEN))] : []),
        ...estimates.map((estimate) => mapText(`measure.estimate.${estimate}`)),
    ];
}

/**
 * Renders the way to the next point.
 *
 * @param {MeasurementView['sections'][number]} way the section
 * @returns {KrtHtml} the lines below the point it begins at
 */
function sectionMarkup({ state, section }) {
    if (state === 'known' && section) {
        return krtHtml`<div class="route-leg">${sectionText(section)}${factsOf(section).map(
            (fact) => krtHtml`<span class="route-leg__facts">${fact}</span>`,
        )}</div>`;
    }
    const why = section?.gap
        ? warning(mapText(`measure.gap.${section.gap}`))
        : (section?.closures ?? []).map((closure) => warning(mapText(`measure.closed.${closure}`)));
    return krtHtml`<div class="route-leg is-unknown">${mapText(`measure.${state}`)}${why}</div>`;
}

/**
 * Renders a point. One that is gone keeps its letter and name and can be taken out.
 *
 * @param {MeasurementView['points'][number]} point the point
 * @param {number} index its place in the chain
 * @returns {KrtHtml} the point
 */
function pointMarkup({ letter, name, state }, index) {
    const badge = krtHtml`<span class="route-badge route-badge--measure">${letter}</span><span class="route-stop__name">${name}</span>`;
    return state === 'missing'
        ? krtHtml`<div class="route-stop is-unknown">${badge}<span class="route-stop__sub">${mapText(
              'measure.missing',
          )}</span><button type="button" class="btn btn-ghost measure__remove" data-measure-remove="${index}">${mapText(
              'measure.remove',
          )}<span class="visually-hidden"> ${letter}, ${name}</span></button></div>`
        : krtHtml`<button type="button" class="route-stop" data-measure-point="${index}">${badge}</button>`;
}

/**
 * Writes the total.
 *
 * @param {NonNullable<MeasurementView['total']>} total the whole way
 * @returns {string} the distance and the time, or why there is none
 */
export function totalText({ state, metres, seconds }) {
    if (metres === null) return mapText(`measure.${state}`);
    return [wayText(metres), ...(seconds === null ? [] : [flightText(seconds)])].join(' · ');
}

/**
 * Renders what the member hears beside the values: what to do next, a used up budget or a failure.
 *
 * @param {MeasurementView} view the measurement
 * @param {string | null} hint what became of the last choice, or null
 * @returns {KrtHtml} the notes
 */
function notesMarkup({ points, state, reason }, hint) {
    const start = points.length === 0 ? mapText('measure.first') : mapText('measure.next');
    const said = [
        ...(state === 'limited' ? [mapText('measure.limited')] : []),
        ...(hint === null ? [] : [hint]),
        ...(points.length < LEAST_POINTS ? [start] : []),
    ];
    return krtHtml`${said.map((text) => krtHtml`<p class="measure__note">${text}</p>`)}${
        state === 'failed'
            ? krtHtml`<div class="alert alert-danger measure__note" role="alert"><p>${
                  reason ?? mapText('measure.failed')
              }</p><button type="button" class="btn btn-ghost" data-measure-do="retry">${mapText(
                  'retry',
              )}</button></div>`
            : ''
    }`;
}

/**
 * Renders a measurement.
 *
 * @param {MeasurementView} view the measurement
 * @param {{ hint: string | null, body: MapObject | null }} page what became of the last choice, and the
 *     planet or moon on screen, which can be measured itself
 * @returns {KrtHtml} the measurement
 */
export function renderMeasurement(view, { hint, body }) {
    const { points, sections, total } = view;
    return krtHtml`${
        points.length === 0
            ? ''
            : krtHtml`<ol class="route-list">${points.map(
                  (point, index) =>
                      krtHtml`<li>${pointMarkup(point, index)}${
                          sections[index] ? sectionMarkup(sections[index]) : ''
                      }</li>`,
              )}</ol>`
    }${
        total
            ? krtHtml`<p class="measure__total">${mapText('measure.total', totalText(total))}</p>`
            : ''
    }${notesMarkup(view, hint)}<div class="measure__actions">${
        body
            ? krtHtml`<button type="button" class="btn btn-ghost" data-measure-do="body">${mapText(
                  'measure.body',
                  body.name,
              )}</button>`
            : ''
    }${
        points.length > 0
            ? krtHtml`<button type="button" class="btn btn-ghost" data-measure-do="back">${mapText(
                  'measure.back',
              )}</button>`
            : ''
    }<button type="button" class="btn btn-ghost" data-measure-do="end">${mapText(
        'measure.end',
    )}</button></div>`;
}
