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

/** "Route anpassen": the timeline of a flight, whose part after the current stop can change (REQ-TRADE-159). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { controlsOf, routeOf } from '/js/traderoute/flight-source.js';
import { endAhead, isTicked, jobsAt, placeOf } from '/js/traderoute/flight-state.js';
import { flightKey } from '/js/traderoute/flight-text.js';
import {
    editButton,
    gapButton,
    markButton,
    markRows,
    pinBar,
    stopButtons,
} from '/js/traderoute/route-edit-controls.js';
import { label } from '/js/traderoute/route-markers.js';
import { workingStatus } from '/js/traderoute/route-status.js';
import { stopIndex } from '/js/traderoute/route-stop-index.js';
import { canInsert } from '/js/traderoute/route-stops.js';
import { timeline } from '/js/traderoute/route-timeline.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightScene } from '/js/traderoute/flight-state.js' */
/** @import { EditMarkup } from '/js/traderoute/route-timeline.js' */

/**
 * Renders the bar with the undo, which the server holds for every device (REQ-TRADE-147).
 *
 * @param {FlightScene} scene the flight
 * @returns {KrtHtml} undo with its count, redo, the new plan and what ends the undo
 */
function workBar({ flight, editing }) {
    const { undoSteps = 0, redoSteps = 0 } = flight;
    const locked = editing.busy;
    return krtHtml`<div class="route-bar" role="group" aria-label="${routeText('edit')}">${editButton(
        'undo',
        routeText('flight.adjust.undo', undoSteps),
        { disabled: locked || undoSteps === 0 },
    )}${editButton('redo', routeText('edit.redo'), {
        disabled: locked || redoSteps === 0,
    })}${editButton('replan', routeText('edit.replan'), {
        disabled: locked,
    })}</div><p class="form-hint">${routeText(flightKey(flight, 'flight.adjust.note'))}</p>`;
}

/**
 * Renders the controls of the timeline. The done stops and the one the convoy is at or flies to are
 * fixed (REQ-TRADE-066).
 *
 * @param {FlightScene} scene the flight
 * @returns {EditMarkup} the controls
 */
function flightMarkup(scene) {
    const { flight, choices } = scene;
    const { route = {} } = flight;
    const { target } = placeOf(flight);
    const { searchStops, routeStops } = choices.limits;
    const free = target + 1;
    const state = {
        ...controlsOf(scene),
        searchStops,
        routeStops,
        endTerminalId: endAhead(flight),
    };
    return {
        step: '',
        bar: workBar(scene),
        pins: pinBar(route, state),
        done: target,
        stop: (index) =>
            index < free
                ? index < target
                    ? label(routeText('flight.stop.done'), 'muted')
                    : label(routeText('flight.stop.current'), 'info')
                : stopButtons(route, index, state.locked, free),
        gap: (position) => (position < free ? null : gapButton(route, position, state)),
        trade: (trade) => {
            const open = jobsAt(flight, trade.stop, null).some(
                ({ commodityId, side, ...job }) =>
                    commodityId === trade.commodityId && side === trade.side && !isTicked(job),
            );
            return trade.stop >= target && open ? markButton(route, trade, state) : null;
        },
        marks: (index, sides) => (index < target ? [] : markRows(route, index, sides, state)),
        role: () => null,
        full: canInsert(route, routeStops) ? '' : routeText('insert.full.hint', routeStops),
    };
}

/**
 * Renders the ways to store the route.
 *
 * @param {FlightScene} scene the flight
 * @returns {KrtHtml | null} a button for each, or null where nothing can be stored
 */
function storeBar({ flight, stored, editing }) {
    if (!stored) return null;
    const { ways, running } = stored;
    return krtHtml`<h4 class="section-title" id="flight-store">${routeText(
        'flight.store',
    )}</h4><p class="form-hint" id="flight-store-hint">${routeText(
        flightKey(flight, 'flight.store.hint'),
    )}</p><div class="route-actions" role="group" aria-labelledby="flight-store" aria-describedby="flight-store-hint">${ways.map(
        ({ way, key }) =>
            krtHtml`<button type="button" class="btn btn-ghost" data-flight-store="${way}"${
                editing.busy || running ? krtHtml` disabled` : ''
            }>${routeText(key)}</button>`,
    )}</div>${
        running
            ? krtHtml`<div class="alert alert-info route-status" role="status">${workingStatus('store.running').markup}</div>`
            : ''
    }`;
}

/**
 * Renders the timeline of a flight with what changes it.
 *
 * @param {FlightScene} scene the flight, which the member flies
 * @param {KrtHtml | null} news what the last plan of this page changed
 * @returns {KrtHtml} the work bar, the change, the stop index, the stops and the ways to store the route
 */
export function adjustStep(scene, news) {
    const editing = flightMarkup(scene);
    return krtHtml`<section class="flight-adjust" id="flight-route" aria-labelledby="flight-adjust"><h3 class="section-title" id="flight-adjust" tabindex="-1">${routeText(
        'flight.adjust',
    )}</h3>${editing.bar}${news}${editing.pins}${stopIndex(
        scene.flight.route ?? {},
        editing.done,
    )}${timeline({ ...routeOf(scene), editing })}${storeBar(scene)}</section>`;
}
