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

/** Writes prices, amounts and ages on the starmap page in its language. */

import { formatNumber } from '/js/kernel/krt-number-format.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** The units an age is told in and their length in seconds, the longest first. */
const AGE_UNITS = /** @type {const} */ ([
    ['day', 86_400],
    ['hour', 3_600],
    ['minute', 60],
]);

/**
 * Tells the page's language.
 *
 * @returns {string} the language tag
 */
function language() {
    return document.documentElement.lang;
}

/**
 * Writes an amount without needless decimals.
 *
 * @param {number} value the amount
 * @param {number} [decimals] how many decimals a broken amount shows
 * @returns {string} the text
 */
export function amountText(value, decimals = 2) {
    return formatNumber(value, Number.isInteger(value) ? 0 : decimals, language());
}

/**
 * Writes a price.
 *
 * @param {number} value the price in aUEC
 * @returns {string} the text with its unit
 */
export function priceText(value) {
    return mapText('auec', amountText(value));
}

/**
 * Tells how long ago something was reported, in the longest whole unit.
 *
 * @param {string | null | undefined} time the time, or nothing when it is unknown
 * @param {number} [now] the time to tell it from
 * @returns {string} the text
 */
export function ageText(time, now = Date.now()) {
    const reported = time ? Date.parse(time) : NaN;
    if (Number.isNaN(reported)) return mapText('age.unknown');
    const seconds = Math.max(0, (now - reported) / 1_000);
    const [unit, length] = AGE_UNITS.find(([, size]) => seconds >= size) ?? AGE_UNITS[2];
    const format = new Intl.RelativeTimeFormat(language() || undefined, { style: 'short' });
    return format.format(-Math.floor(seconds / length), unit);
}
