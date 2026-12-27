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

/** The controls that edit a route: the work bar, the pins and the buttons of a stop (REQ-TRADE-049). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { decimal } from '/js/traderoute/route-format.js';
import { dataTime, secondsOf } from '/js/traderoute/route-status.js';
import { canInsert, canRemove, editStops, isAppended } from '/js/traderoute/route-stops.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { EditStep, RouteHistory } from '/js/traderoute/route-history.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { EditMarkup } from '/js/traderoute/route-timeline.js' */
/** @import { ShownState } from '/js/traderoute/route-work.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */

/** What a history shows and needs of itself. */
/** @typedef {Pick<RouteHistory, 'at' | 'length' | 'dropped' | 'current' | 'canUndo' | 'canRedo'
 *     | 'isEdited' | 'hasForgotten'>} Steps */

/**
 * What the controls depend on.
 *
 * @typedef {object} EditState
 * @property {Steps} history the edit steps of the route
 * @property {boolean} locked whether a search runs, which every edit has to wait for
 * @property {number} searchStops the most stops a search plans
 * @property {number} routeStops the most stops a route has
 * @property {string | null} endTerminalId the asked end of the route
 * @property {boolean} built whether the member builds the route stop by stop
 * @property {(commodityId: string) => string} nameOf names a commodity
 */

/**
 * Locks a button while a search runs.
 *
 * @param {boolean} locked whether one does
 * @returns {KrtHtml | string} the attributes that lock it and say why, none while none runs
 */
const lockOf = (locked) => (locked ? krtHtml` disabled title="${routeText('edit.locked')}"` : '');

/**
 * Renders a button that edits.
 *
 * @param {string} action what it does
 * @param {string} text its text
 * @param {{ locked?: boolean, disabled?: boolean, reason?: string, kind?: string }} [look] whether a
 *     search locks it, whether it can be pressed, why not and how it looks
 * @returns {KrtHtml} the button
 */
export function editButton(
    action,
    text,
    { locked = false, disabled = false, reason, kind = 'btn-ghost' } = {},
) {
    const isOff = disabled ? krtHtml` disabled` : '';
    const why = reason ? krtHtml` title="${reason}"` : '';
    return krtHtml`<button type="button" class="btn ${kind} btn-xs" data-route-edit="${action}"${
        locked ? lockOf(locked) : krtHtml`${isOff}${why}`
    }>${text}</button>`;
}

/**
 * Names a step.
 *
 * @param {Pick<EditStep, 'what' | 'about'> | null} step the step, or null for the computed route
 * @returns {string} what it did
 */
export function stepText(step) {
    return step ? routeText(`step.${step.what}`, step.about ?? '') : routeText('step.computed');
}

/**
 * Names how the cargo of a step came about.
 *
 * @param {EditStep} step the step
 * @returns {string} how
 */
function howText({ how, job }) {
    return how === 'replan' && job
        ? routeText('how.replan', decimal(secondsOf(job, 0), 1))
        : routeText(`how.${how}`);
}

/**
 * Renders the status line of a route with edit steps.
 *
 * @param {Steps} history its steps
 * @param {ShownState} state what shows
 * @returns {{ tint: 'info' | 'warning', markup: KrtHtml }} the line
 */
export function editedStatus(history, { job }) {
    const step = history.current();
    return {
        tint: history.hasForgotten() ? 'warning' : 'info',
        markup: krtHtml`<span>${[
            routeText('edit.step', history.at, history.length, stepText(step)),
            step && howText(step),
            routeText('status.data', dataTime(job.result)),
            routeText('edit.tabOnly'),
        ]
            .filter(Boolean)
            .join(' · ')}</span>${
            history.hasForgotten()
                ? krtHtml`<span>${routeText('edit.dropped', history.dropped)}</span>`
                : ''
        }`,
    };
}

/**
 * Tells why the free stops of a route cannot be searched (REQ-TRADE-058).
 *
 * @param {Route} route the route
 * @param {number} searchStops the most stops a search plans
 * @returns {string | undefined} the reason, or undefined when they can
 */
export function searchObstacle(route, searchStops) {
    if ((route.stops ?? []).length > searchStops) return routeText('optimise.long', searchStops);
    return editStops(route).every(({ pinned }) => pinned) ? routeText('optimise.fixed') : undefined;
}

/**
 * Renders the pin bar.
 *
 * @param {Route} route the route
 * @param {Pick<EditState, 'locked' | 'searchStops'>} state what the controls depend on
 * @returns {KrtHtml} how many stops are fixed and the search for the others
 */
export function pinBar(route, { locked, searchStops }) {
    const stops = editStops(route);
    const fixed = stops.filter(({ pinned }) => pinned).length;
    const long = (route.stops ?? []).length > searchStops;
    const reason = searchObstacle(route, searchStops);
    return krtHtml`<div class="route-bar" data-testid="route-pins"><span>${routeText(
        'pins',
        fixed,
        stops.length,
    )}</span>${editButton('optimise', routeText('optimise'), {
        locked,
        disabled: reason !== undefined,
        reason,
        kind: 'btn-outline',
    })}${long ? krtHtml`<span class="form-hint">${reason}</span>` : ''}</div>`;
}

/**
 * Renders the buttons of a stop.
 *
 * @param {Route} route the route
 * @param {number} index the position of the stop
 * @param {boolean} locked whether every edit has to wait
 * @param {number} [first] the first position a stop can move to
 * @returns {KrtHtml} pin, move and remove
 */
export function stopButtons(route, index, locked, first = 0) {
    const stops = editStops(route);
    const { terminalId, pinned } = stops[index];
    const name = route.stops?.[index].terminalName ?? '';
    const tool = (
        /** @type {string} */ action,
        /** @type {string} */ icon,
        /** @type {boolean} */ possible,
    ) =>
        krtHtml`<button type="button" class="btn btn-ghost btn-icon" data-route-edit="${action}" data-stop="${index}" data-terminal="${terminalId}" aria-label="${routeText(
            `edit.${action}`,
            name,
        )}"${
            locked
                ? lockOf(locked)
                : krtHtml` title="${routeText(`edit.${action}`, name)}"${possible ? '' : krtHtml` disabled`}`
        }><svg class="krt-icon" aria-hidden="true"><use href="${icon}"/></svg></button>`;
    return krtHtml`<div class="route-bar trade-stop__tools"><button type="button" class="krt-toggle" data-route-edit="pin" data-stop="${index}" data-terminal="${terminalId}" aria-pressed="${pinned}" aria-label="${routeText(
        'edit.pin',
        name,
    )}"${lockOf(locked)}>${routeText('pin')}</button>${tool(
        'up',
        '#krt-icon-chevron-up',
        index > first,
    )}${tool('down', '#krt-icon-chevron-down', index < stops.length - 1)}${
        canRemove(route) ? tool('remove', '#krt-icon-close', true) : ''
    }</div>`;
}

/**
 * Renders the button that adds a stop.
 *
 * @param {Route} route the route
 * @param {number} position where the stop goes
 * @param {Pick<EditState, 'locked' | 'routeStops' | 'endTerminalId'>} state what the controls depend
 *     on
 * @returns {KrtHtml | null} the button, or null where no stop can go
 */
export function gapButton(route, position, { locked, routeStops, endTerminalId }) {
    const count = editStops(route).length;
    const appended = isAppended(route, position, endTerminalId);
    if (position < 1 || position > count || (position === count && !appended)) return null;
    const full = !canInsert(route, routeStops);
    const text = routeText(appended ? 'insert.append' : 'insert');
    return krtHtml`<button type="button" class="btn btn-ghost btn-xs route-gap" data-route-edit="insert" data-stop="${position}" aria-label="${text}: ${routeText(
        'insert.after',
        route.stops?.[position - 1]?.terminalName ?? '',
    )}"${
        full ? krtHtml` disabled title="${routeText('insert.full', routeStops)}"` : lockOf(locked)
    }>+ ${text}</button>`;
}

/**
 * Renders the button that marks a trade.
 *
 * @param {Route} route the route
 * @param {TradeAtStop} trade the trade
 * @param {Pick<EditState, 'locked' | 'nameOf'>} state what the controls depend on
 * @param {string} [key] the name of its text, which says what the terminal is out of when left out
 * @returns {KrtHtml} the button
 */
export function markButton(
    { stops = [] },
    { stop, commodityId, side },
    { locked, nameOf },
    key = `mark.set.${side}`,
) {
    const text = routeText(key);
    return krtHtml`<button type="button" class="btn btn-ghost btn-xs" data-route-edit="mark" data-stop="${stop}" data-commodity="${commodityId}" data-side="${side}" aria-label="${text}: ${nameOf(
        commodityId,
    )}, ${stops[stop]?.terminalName}"${lockOf(locked)}>${text}</button>`;
}

/**
 * Renders the marks of a stop.
 *
 * @param {Route} route the route
 * @param {number} stop the position of the stop
 * @param {string[]} sides what the route can do there
 * @param {Pick<EditState, 'locked' | 'nameOf'>} state what the controls depend on
 * @returns {KrtHtml[]} a row per mark with what can be done about it
 */
export function markRows({ stops = [], marks = [] }, stop, sides, { locked, nameOf }) {
    return marks
        .filter(
            ({ terminalId, side }) =>
                terminalId === stops[stop]?.terminalId && sides.includes(side ?? ''),
        )
        .map(({ commodityId, side, remainingScu = 0 }) => {
            const name = nameOf(commodityId ?? '');
            const act = (/** @type {string} */ action, /** @type {string} */ key) =>
                krtHtml`<button type="button" class="btn btn-ghost btn-xs" data-route-edit="${action}" data-stop="${stop}" data-commodity="${commodityId}" data-side="${side}" aria-label="${routeText(key)}: ${name}, ${stops[stop]?.terminalName}"${lockOf(
                    locked,
                )}>${routeText(key)}</button>`;
            return krtHtml`<li class="route-bar route-marked" data-mark="${side}"><strong>${name}</strong><span>${routeText(`marked.${side}`, decimal(remainingScu))}</span>${act(
                'alternatives',
                'mark.alternatives',
            )}${act('unmark', 'mark.undo')}</li>`;
        });
}

/**
 * Tells what a stop is to a route that is built stop by stop (REQ-TRADE-070).
 *
 * @param {Route} route the route
 * @param {number} index the position of the stop
 * @param {string | null} endTerminalId the asked end of the route
 * @returns {'start' | 'end' | 'appended'} its part
 */
function roleOf({ stops = [] }, index, endTerminalId) {
    if (index === 0) return 'start';
    return stops[index]?.terminalId === endTerminalId ? 'end' : 'appended';
}

/**
 * Renders the controls of a route.
 *
 * @param {Route} route the route
 * @param {EditState} state what they depend on
 * @returns {EditMarkup} the controls
 */
export function editMarkup(route, state) {
    const { history, locked, built, endTerminalId } = state;
    return {
        step: history.isEdited() ? stepText(history.current()) : '',
        bar: krtHtml`<div class="route-bar" role="group" aria-label="${routeText('edit')}" data-testid="route-edit-bar">${editButton(
            'undo',
            routeText('edit.undo'),
            { locked, disabled: !history.canUndo() },
        )}${editButton('redo', routeText('edit.redo'), {
            locked,
            disabled: !history.canRedo(),
        })}${
            built
                ? ''
                : editButton('restore', routeText('edit.restore'), {
                      locked,
                      disabled: !history.isEdited(),
                  })
        }${editButton('replan', routeText('edit.replan'), { locked })}${
            history.length > 0
                ? krtHtml`<span class="text-muted">${countText(built ? 'edit.sinceStart' : 'edit.steps', history.length)}</span>`
                : ''
        }</div>`,
        pins: pinBar(route, state),
        done: 0,
        stop: (index) => stopButtons(route, index, locked),
        gap: (position) => gapButton(route, position, state),
        trade: (trade) => markButton(route, trade, state),
        marks: (index, sides) => markRows(route, index, sides, state),
        role: (index) => (built ? roleOf(route, index, endTerminalId) : null),
        full: canInsert(route, state.routeStops)
            ? ''
            : routeText('insert.full.hint', state.routeStops),
    };
}
