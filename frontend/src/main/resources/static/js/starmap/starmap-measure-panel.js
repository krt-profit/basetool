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

/** What stands between the two gateways of a tunnel. */
const TUNNEL_LINK = ' \u2013 ';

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
 * @returns {string[]} the straight line, the gateways, why there is no time and why a value is an
 *     estimate
 */
function factsOf({ straightMetres, untimed, steps = [], estimates = [] }) {
    const gateways = steps
        .filter(({ kind }) => kind === 'TUNNEL')
        .flatMap(({ entryGateway, exitGateway }) => [entryGateway, exitGateway])
        .filter((name) => typeof name === 'string');
    return [
        ...(typeof straightMetres === 'number'
            ? [mapText('measure.straight', wayText(straightMetres))]
            : []),
        ...(gateways.length > 0 ? [mapText('measure.via', gateways.join(THEN))] : []),
        ...(untimed ? [mapText(`measure.untimed.${untimed}`)] : []),
        ...estimates.map((estimate) => mapText(`measure.estimate.${estimate}`)),
    ];
}

/**
 * Tells how a detoured section differs from the way without closed tunnels.
 *
 * @param {MeasuredSection} section the section
 * @returns {string[]} the tunnels it leaves out with what that costs, and why they are closed
 */
function detourTexts({ detour }) {
    if (!detour) return [];
    const { closed = [], extraSeconds, extraMetres = 0 } = detour;
    const timed = typeof extraSeconds === 'number';
    const extra = timed ? extraSeconds : extraMetres;
    const size = timed ? flightText(Math.abs(extra)) : wayText(Math.abs(extra));
    const names = closed.map(({ firstGateway, secondGateway }) =>
        [firstGateway, secondGateway].join(TUNNEL_LINK),
    );
    return [
        [
            mapText('measure.detour', names.join(', ')),
            mapText(extra < 0 ? 'measure.detour.shorter' : 'measure.detour.longer', size),
        ].join(', '),
        ...new Set(closed.map(({ reason }) => mapText(`measure.closed.${reason}`))),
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
        )}${detourTexts(section).map(warning)}</div>`;
    }
    const why = section?.gap
        ? warning(mapText(`measure.gap.${section.gap}`))
        : (section?.closures ?? []).map((closure) => warning(mapText(`measure.closed.${closure}`)));
    return krtHtml`<div class="route-leg is-unknown">${mapText(`measure.${state}`)}${why}</div>`;
}

/**
 * Renders a point. One that is gone keeps its letter and name and can be taken out. A button names its
 * point beside the place in the chain, which another point may take.
 *
 * @param {MeasurementView['points'][number]} point the point
 * @param {number} index its place in the chain
 * @returns {KrtHtml} the point
 */
function pointMarkup({ id, letter, name, state }, index) {
    const badge = krtHtml`<span class="route-badge route-badge--measure">${letter}</span><span class="route-stop__name">${name}</span>`;
    return state === 'missing'
        ? krtHtml`<div class="route-stop is-unknown">${badge}<span class="route-stop__sub">${mapText(
              'measure.missing',
          )}</span><button type="button" class="btn btn-ghost measure__remove" data-measure-remove="${index}" data-measure-of="${id}">${mapText(
              'measure.remove',
          )}<span class="visually-hidden"> ${letter}, ${name}</span></button></div>`
        : krtHtml`<button type="button" class="route-stop" data-measure-point="${index}" data-measure-of="${id}">${badge}</button>`;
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
 * Tells what the flight time of a measurement rests on.
 *
 * @param {MeasurementView} view the measurement
 * @param {MeasuringPage['flight']} flight the chosen ship, or null
 * @returns {string[]} the drive, what is estimated and what the time leaves out; nothing without a ship
 */
function flightFacts({ sections, drive }, flight) {
    if (flight === null || !sections.some(({ state }) => state === 'known')) return [];
    if (drive === null) return [mapText('measure.drive.none')];
    const name = flight.driveName(drive.gameItemId);
    const isTimed = sections.some(({ section }) => typeof section?.seconds === 'number');
    return [
        ...(isTimed ? [mapText('measure.flightOnly')] : []),
        ...(name === null ? [] : [mapText('measure.drive.used', name)]),
        ...(drive.estimates ?? []).map((estimate) => mapText(`measure.drive.${estimate}`)),
    ];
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
 * What the page adds to a measurement.
 *
 * @typedef {object} MeasuringPage
 * @property {string | null} hint what became of the last choice, or null
 * @property {MapObject | null} body the planet or moon on screen, which can be measured itself
 * @property {{ driveName: (id: string | null | undefined) => string | null } | null} flight names the
 *     drives of the chosen ship, or null without a ship
 */

/**
 * Renders a measurement.
 *
 * @param {MeasurementView} view the measurement
 * @param {MeasuringPage} page what the page adds
 * @returns {KrtHtml} the measurement
 */
export function renderMeasurement(view, { hint, body, flight }) {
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
    }${flightFacts(view, flight).map(
        (fact) => krtHtml`<p class="measure__note">${fact}</p>`,
    )}${notesMarkup(view, hint)}${
        body
            ? krtHtml`<div class="measure__actions"><button type="button" class="btn btn-ghost" data-measure-do="body">${mapText(
                  'measure.body',
                  body.name,
              )}</button></div>`
            : ''
    }<div class="measure__actions measure__actions--chain">${
        points.length > 0
            ? krtHtml`<button type="button" class="btn btn-ghost" data-measure-do="back">${mapText(
                  'measure.back',
              )}</button>`
            : ''
    }<button type="button" class="btn btn-ghost" data-measure-do="end">${mapText(
        'measure.end',
    )}</button></div>`;
}
