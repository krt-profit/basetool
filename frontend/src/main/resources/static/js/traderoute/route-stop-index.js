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

/** The bar of stop numbers that jumps to any stop of a long route on a phone (REQ-TRADE-078). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { isUnchanged } from '/js/traderoute/route-changes.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'TradeRouteStop'>} Stop */

/** From this many stops on the bar shows. */
export const LEAST_STOPS_OF_INDEX = 6;

/** The tile a chip jumps to and the chip that follows the scrolling. */
const TILE = '[data-route-stop-tile]';

/** @typedef {'mark' | 'warning' | 'change'} Signal */

/**
 * Finds the strongest signal of a stop.
 *
 * @param {Stop} stop the stop
 * @param {Route} route its route
 * @returns {Signal | null} a mark, a warning, a change, or null for none
 */
export function signalOf({ terminalId, violations = [], inserted }, { marks = [], change }) {
    if (marks.some((mark) => mark.terminalId === terminalId)) return 'mark';
    const lines = (change?.lines ?? []).filter(
        ({ buyTerminalId, sellTerminalId }) =>
            buyTerminalId === terminalId || sellTerminalId === terminalId,
    );
    if (violations.length > 0 || lines.some(({ status }) => status === 'NOT_SELLABLE_AS_PLANNED')) {
        return 'warning';
    }
    return inserted || lines.some((line) => !isUnchanged(line)) ? 'change' : null;
}

/**
 * Renders the bar.
 *
 * @param {Route} route the route
 * @param {number} [done] how many stops at the start are behind the convoy of a flight
 * @returns {KrtHtml | null} one chip per stop, or null for a short route
 */
export function stopIndex(route, done = 0) {
    const { stops = [] } = route;
    if (stops.length < LEAST_STOPS_OF_INDEX) return null;
    return krtHtml`<nav class="route-index" aria-label="${routeText('index')}">${stops.map(
        (stop, index) => {
            const signal = signalOf(stop, route);
            const name = [
                routeText('index.stop', index + 1, stop.terminalName ?? ''),
                stop.pinned && routeText('index.pinned'),
                index < done && routeText('index.done'),
                signal && routeText(`index.${signal}`),
            ]
                .filter(Boolean)
                .join(', ');
            return krtHtml`<button type="button" class="route-index__chip" data-route-jump="${index}" aria-label="${name}"${
                stop.pinned ? krtHtml` data-pinned` : ''
            }${index < done ? krtHtml` data-done` : ''}${signal ? krtHtml` data-signal="${signal}"` : ''}>${index + 1}</button>`;
        },
    )}</nav>`;
}

/**
 * Finds the stop at the top of the visible timeline.
 *
 * @param {number[]} tops the distance of each tile's top edge from the bar's lower edge
 * @returns {number} the last tile that reached the bar, or the first one
 */
export function currentStop(tops) {
    const below = tops.findIndex((top) => top > 1);
    if (below < 0) return Math.max(0, tops.length - 1);
    return Math.max(0, below - 1);
}

/**
 * Lets the bar of a result follow the scrolling and jump.
 *
 * @param {HTMLElement} result the element the result is drawn in
 * @param {EventTarget} [scroller] what scrolls the timeline, the page when left out
 * @returns {() => void} marks the chip of the current stop, for the time after a redraw
 */
export function bindStopIndex(result, scroller = window) {
    const bar = () => /** @type {HTMLElement | null} */ (result.querySelector('.route-index'));
    const tiles = () => [...result.querySelectorAll(TILE)];
    const follow = () => {
        const nav = bar();
        if (!nav || nav.offsetParent === null) return;
        const edge = nav.getBoundingClientRect().bottom;
        const current = currentStop(tiles().map((tile) => tile.getBoundingClientRect().top - edge));
        nav.querySelectorAll('[data-route-jump]').forEach((chip, index) => {
            if (index === current) chip.setAttribute('aria-current', 'true');
            else chip.removeAttribute('aria-current');
        });
    };
    let waiting = false;
    scroller.addEventListener(
        'scroll',
        () => {
            if (waiting) return;
            waiting = true;
            window.requestAnimationFrame(() => {
                waiting = false;
                follow();
            });
        },
        { passive: true },
    );
    result.addEventListener('click', (event) => {
        const chip = /** @type {Element} */ (event.target).closest('[data-route-jump]');
        if (!chip) return;
        const tile = /** @type {HTMLElement | undefined} */ (
            tiles()[Number(chip.getAttribute('data-route-jump'))]
        );
        tile?.scrollIntoView({ behavior: 'auto', block: 'start' });
        tile?.focus({ preventScroll: true });
        follow();
    });
    return follow;
}
