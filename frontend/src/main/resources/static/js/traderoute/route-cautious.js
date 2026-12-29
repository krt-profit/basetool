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

/** Tells what a plan earns with its safety margin beside what is expected (REQ-TRADE-200). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { money } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {number | null | undefined} Amount */

/**
 * Whether a cautious value says anything beside the expected one, as it does under a margin.
 *
 * @param {Amount} expected the expected value
 * @param {Amount} cautious the cautious one
 * @returns {boolean} true when both are known and differ
 */
export function isCautious(expected, cautious) {
    return typeof expected === 'number' && typeof cautious === 'number' && cautious !== expected;
}

/**
 * Renders the cautious value that stands beside an expected one.
 *
 * @param {Amount} expected the expected value
 * @param {Amount} cautious the cautious one
 * @param {(value: Amount) => string} [write] writes a value with its unit, money when left out
 * @returns {KrtHtml | string} the value with its word, a loss in the warning tint; empty where it says
 *     nothing
 */
export function besideExpected(expected, cautious, write = money) {
    if (!isCautious(expected, cautious)) return '';
    return krtHtml`<span${Number(cautious) < 0 ? krtHtml` class="text-warning"` : ''}>${routeText(
        'cautious',
        write(cautious),
    )}</span>`;
}

/**
 * Writes both values where a list ranks by the cautious one.
 *
 * @param {Amount} expected the expected value
 * @param {Amount} cautious the cautious one
 * @param {(value: Amount) => string} [write] writes a value with its unit, money when left out
 * @returns {string} the cautious value, then the expected one; that one alone without a margin
 */
export function cautiousFirst(expected, cautious, write = money) {
    return isCautious(expected, cautious)
        ? `${routeText('cautious', write(cautious))} · ${routeText('expected', write(expected))}`
        : write(expected);
}
