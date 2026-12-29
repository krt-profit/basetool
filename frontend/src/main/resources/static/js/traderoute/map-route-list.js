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
 * Renders the short list of a route on the starmap (REQ-TRADE-189, REQ-TRADE-190): every stop with its
 * cargo and every leg, also those the map cannot draw. It is the way through the route for keyboard and
 * screen reader.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { stepOfLeg, stepOfStop } from '/js/traderoute/flight-steps.js';
import { isMarked } from '/js/traderoute/map-route-layer.js';
import { decimal, distance } from '/js/traderoute/route-format.js';
import { detourText, legTime } from '/js/traderoute/route-way.js';
import { routeText } from '/js/traderoute/route-text.js';
import { isDangerous } from '/js/traderoute/route-warnings.js';

/** @import { Leg, Route, Stop, StopSpot } from '/js/traderoute/map-route-layer.js' */

/**
 * A route that can take the place of the shown one.
 *
 * @typedef {object} RouteChoice
 * @property {string} key what tells it from the others, also after their order changed
 * @property {string} name what it is called
 */

/**
 * What the list shows.
 *
 * @typedef {object} MapRouteView
 * @property {Route} route the route
 * @property {(StopSpot | null)[]} spots where its stops stand
 * @property {boolean} complete whether every star system is loaded, so a missing spot is a fact
 * @property {RouteChoice[]} choices the routes that can take its place, itself among them
 * @property {string} chosen its key among them
 * @property {string} note which state it is
 * @property {string | null} page the page of the route, null for a flight that is over
 * @property {number | null} step the step of a running flight, null for a route nobody flies
 * @property {boolean} convoy whether a mission flies it, so the reader need not be aboard
 * @property {KrtHtml | null} controls the buttons that step the flight, null without any
 */

/** How a gateway follows another one on a way. */
const THEN = ' › ';

/**
 * Renders a line with the warning icon.
 *
 * @param {string} text the text
 * @returns {KrtHtml} the line
 */
function warningLine(text) {
    return krtHtml`<span class="route-warning"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-warning"></use></svg><span>${text}</span></span>`;
}

/**
 * Words what a stop sells and buys.
 *
 * @param {Stop} stop the stop
 * @returns {string} the trades, or that there are none
 */
function cargoText({ trades = [] }) {
    return (
        trades
            .map(
                ({ side, commodityName, scu = 0 }) =>
                    `${routeText(`side.${side}`)} ${decimal(scu)} SCU ${commodityName}`,
            )
            .join(' · ') || routeText('stop.empty')
    );
}

/**
 * Names the class of an entry of a flight.
 *
 * @param {number} own its step of the route
 * @param {number | null} step the step of a running flight
 * @returns {string} the class with a gap before it, empty for what is still to come
 */
function flownClass(own, step) {
    if (step === null || own > step) return '';
    return own === step ? ' is-current' : ' is-done';
}

/**
 * Marks the entry a flight is at for a screen reader.
 *
 * @param {number} own its step of the route
 * @param {number | null} step the step of a running flight
 * @returns {KrtHtml | string} the attribute, or nothing
 */
function currentStep(own, step) {
    return own === step ? krtHtml` aria-current="step"` : '';
}

/**
 * Says in words what is flown and where the flight is.
 *
 * @param {number} own its step of the route
 * @param {Pick<MapRouteView, 'step' | 'convoy'>} view the step of a running flight, and whose it is
 * @param {string} look the class of the words
 * @returns {KrtHtml | string} the words, or nothing for what is still to come
 */
function stepNote(own, { step, convoy }, look) {
    if (step === null || own > step) return '';
    const here = convoy ? 'map.flight.convoy' : 'map.flight.current';
    const text = routeText(own === step ? here : 'map.flight.done');
    return krtHtml`<span class="${look}">${text}</span>`;
}

/**
 * Renders a stop. One the map can place is a button that leads there.
 *
 * @param {Stop} stop the stop
 * @param {number} index its position
 * @param {MapRouteView} view what the list shows
 * @returns {KrtHtml} the stop
 */
function stopMarkup(stop, index, view) {
    const { route, spots, complete, step } = view;
    const spot = spots[index];
    const own = stepOfStop(index);
    const look = `${spot?.exact ? '' : ' is-unknown'}${flownClass(own, step)}`;
    const where = spot
        ? spot.exact
            ? null
            : routeText('map.near', stop.bodyName ?? '')
        : complete
          ? routeText('map.nowhere')
          : null;
    const subs = [cargoText(stop), ...(where ? [where] : [])];
    const warnings = [
        ...(isDangerous(stop)
            ? [routeText('map.danger', decimal(stop.danger?.value ?? 0, 1))]
            : []),
        ...(isMarked(stop, route) ? [routeText('map.marked')] : []),
    ];
    const text = krtHtml`<span class="route-badge">${index + 1}</span><span class="route-stop__name">${
        stop.terminalName
    }</span>${stepNote(own, view, 'route-stop__sub')}${subs.map((sub) => krtHtml`<span class="route-stop__sub">${sub}</span>`)}${warnings.map(
        warningLine,
    )}`;
    return spot
        ? krtHtml`<button type="button" class="route-stop${look}" data-map-route-stop="${stop.terminalId}">${text}</button>`
        : krtHtml`<div class="route-stop${look}">${text}</div>`;
}

/**
 * Names the gateways of a leg.
 *
 * @param {Leg} leg the leg
 * @returns {string} their names in flying order, empty without a tunnel
 */
function gatewaysText({ points = [], sections = [] }) {
    return sections
        .flatMap(({ tunnel }, index) => (tunnel ? points.slice(index, index + 2) : []))
        .map(({ name, nameDe }) => localisedName(name, nameDe))
        .filter(Boolean)
        .join(THEN);
}

/**
 * Renders the way to the next stop.
 *
 * @param {Leg} leg the leg
 * @param {number} own its step of the route
 * @param {MapRouteView} view what the list shows
 * @returns {KrtHtml} the leg
 */
function legMarkup(leg, own, view) {
    const { step } = view;
    const gateways = gatewaysText(leg);
    const detour = detourText(leg);
    return krtHtml`<div class="route-leg${leg.gap ? ' is-unknown' : ''}${flownClass(own, step)}"${currentStep(own, step)}>${stepNote(own, view, 'route-leg__facts')}${`${legTime(leg)} · ${distance(
        leg.metres,
    )}`}${
        gateways
            ? krtHtml`<span class="route-leg__facts">${routeText('map.via', gateways)}</span>`
            : ''
    }${detour ? warningLine(detour) : ''}</div>`;
}

/**
 * Renders the switch between the routes of a source.
 *
 * @param {MapRouteView} view what the list shows
 * @returns {KrtHtml | string} a button per route, or nothing for a single one
 */
function choicesMarkup({ choices, chosen }) {
    if (choices.length < 2) return '';
    return krtHtml`<div class="map-section__choices" role="group" aria-label="${routeText('tabs')}">${choices.map(
        ({ key, name }) =>
            krtHtml`<button type="button" class="krt-toggle" aria-pressed="${key === chosen}" data-map-route-choice="${key}">${name}</button>`,
    )}</div>`;
}

/**
 * Renders the route.
 *
 * @param {MapRouteView} view what the list shows
 * @returns {KrtHtml} the state, the switch, the stops with the legs between them, and the ways out
 */
export function renderMapRoute(view) {
    const { stops = [], legs = [] } = view.route;
    return krtHtml`<p class="map-section__note">${view.note}</p>${choicesMarkup(view)}<ol class="route-list">${stops.map(
        (stop, index) =>
            krtHtml`<li${currentStep(stepOfStop(index), view.step)}>${stopMarkup(stop, index, view)}${
                legs[index] ? legMarkup(legs[index], stepOfLeg(index), view) : ''
            }</li>`,
    )}</ol>${
        view.controls &&
        krtHtml`<div class="map-section__actions map-section__actions--flight" role="group" aria-label="${routeText('map.flight')}" tabindex="-1" data-map-flight-buttons>${view.controls}</div>`
    }<div class="map-section__actions">${
        view.page &&
        krtHtml`<a class="btn btn-ghost" href="${view.page}" data-map-route-page>${routeText('map.page')}</a>`
    }<button type="button" class="btn btn-ghost" data-map-route-close>${routeText(
        'map.close',
    )}</button></div>`;
}
