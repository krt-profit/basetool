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

/** How far a tile may lie off the place of a jump, in pixels: browsers scroll to whole ones. */
const ROUNDING = 1;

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
 * @param {number[]} tops the distance of each tile's top edge from the place a jump brings it to
 * @returns {number} the last tile that reached this place, or the first one
 */
export function currentStop(tops) {
    const below = tops.findIndex((top) => top > ROUNDING);
    if (below < 0) return Math.max(0, tops.length - 1);
    return Math.max(0, below - 1);
}

/**
 * Measures how far a tile lies below the place a jump brings it to, which its scroll margin and the
 * scroll padding of the page set.
 *
 * @param {Element} tile the tile
 * @returns {number} the distance in pixels, negative above it
 */
function belowJump(tile) {
    const { scrollMarginTop } = window.getComputedStyle(tile);
    const { scrollPaddingTop } = window.getComputedStyle(document.documentElement);
    const place = (parseFloat(scrollMarginTop) || 0) + (parseFloat(scrollPaddingTop) || 0);
    return tile.getBoundingClientRect().top - place;
}

/**
 * Lets the bar of a result follow the scrolling and jump.
 *
 * @param {HTMLElement} result the element the result is drawn in
 * @param {EventTarget[]} [scrollers] what may scroll the timeline, the page when left out
 * @returns {() => void} marks the chip of the current stop, for the time after a redraw
 */
export function bindStopIndex(result, scrollers = [window]) {
    const bar = () => /** @type {HTMLElement | null} */ (result.querySelector('.route-index'));
    const tiles = () => [...result.querySelectorAll(TILE)];
    /** The tile a chip brought up last, and where the page stood then. */
    let jump = /** @type {{ tile: Element, at: number } | null} */ (null);
    /** A tile near the end of the page stays below the bar, so it counts until the page scrolls on. */
    const jumpedTo = () => {
        if (jump?.at !== window.scrollY) jump = null;
        return jump ? tiles().indexOf(jump.tile) : -1;
    };
    const follow = () => {
        const nav = bar();
        if (!nav || nav.offsetParent === null) return;
        const jumped = jumpedTo();
        const current = jumped < 0 ? currentStop(tiles().map(belowJump)) : jumped;
        nav.querySelectorAll('[data-route-jump]').forEach((chip, index) => {
            if (index === current) chip.setAttribute('aria-current', 'true');
            else chip.removeAttribute('aria-current');
        });
    };
    let waiting = false;
    const followSoon = () => {
        if (waiting) return;
        waiting = true;
        window.requestAnimationFrame(() => {
            waiting = false;
            follow();
        });
    };
    for (const scroller of scrollers) {
        scroller.addEventListener('scroll', followSoon, { passive: true });
    }
    result.addEventListener('click', (event) => {
        const chip = /** @type {Element} */ (event.target).closest('[data-route-jump]');
        if (!chip) return;
        const tile = /** @type {HTMLElement | undefined} */ (
            tiles()[Number(chip.getAttribute('data-route-jump'))]
        );
        if (!tile) return;
        tile.scrollIntoView({ behavior: 'auto', block: 'start' });
        jump = { tile, at: window.scrollY };
        tile.focus({ preventScroll: true });
        follow();
    });
    return follow;
}
