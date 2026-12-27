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

/** The ages of a price that are named beside its time. */
const NAMED_AGES = new Set(['STALE', 'EXPIRED']);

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
 * Tells in the longest whole unit how far a time lies ahead or behind.
 *
 * @param {number} seconds the distance, negative for the past
 * @returns {string} the text
 */
function distanceText(seconds) {
    const [unit, length] = AGE_UNITS.find(([, size]) => Math.abs(seconds) >= size) ?? AGE_UNITS[2];
    const format = new Intl.RelativeTimeFormat(language() || undefined, { style: 'short' });
    return format.format(Math.trunc(seconds / length), unit);
}

/**
 * Tells how long it is until something is done.
 *
 * @param {string} time the time
 * @param {number} [now] the time to tell it from
 * @returns {string} the text
 */
export function dueText(time, now = Date.now()) {
    return distanceText(Math.max(0, (Date.parse(time) - now) / 1_000));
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
    return distanceText(-Math.max(0, (now - reported) / 1_000));
}

/**
 * Tells how long ago a price was reported and whether that is long.
 *
 * @param {string} age the backend's band, such as `STALE`
 * @param {string | null | undefined} time the time, or nothing when it is unknown
 * @returns {string} the text
 */
export function reportText(age, time) {
    const told = ageText(time);
    return NAMED_AGES.has(age) ? mapText(`age.${age}`, told) : told;
}
