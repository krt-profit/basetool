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

/** Reads the texts the fragments of the route tool provide. */

import { krtI18nText } from '/js/kernel/krt-i18n.js';

/**
 * Finds a text among those the page's fragments provide: the route's, that of a wait, the flight's and
 * the bar's.
 *
 * @param {string} key the text's name
 * @returns {string | undefined} the text, or undefined when the page has none
 */
function provided(key) {
    return (
        window.krtRouteI18n?.[key] ??
        window.krtRouteWaitI18n?.[key] ??
        window.krtFlightI18n?.[key] ??
        window.krtFlightBarI18n?.[key]
    );
}

/**
 * Reads a text and fills its placeholders.
 *
 * @param {string} key the text's name
 * @param {...(string | number)} values what stands for `{0}`, `{1}` and so on
 * @returns {string} the text
 */
export function routeText(key, ...values) {
    const text = krtI18nText(provided(key), `krtRouteI18n.${key}`);
    return values.reduce(
        (/** @type {string} */ filled, value, index) =>
            filled.replaceAll(`{${index}}`, () => String(value)),
        text,
    );
}

/**
 * Says why a value is an estimate.
 *
 * @param {string} reason the reason the server names
 * @returns {string} its text, or that of any other reason when the page has none for it
 */
export function estimateText(reason) {
    const key = `estimate.${reason}`;
    return routeText(provided(key) ? key : 'estimate.other');
}

/**
 * Says why a route cannot be planned.
 *
 * @param {string} code the problem code of the server
 * @returns {string} its text, or that of any other reason when the page has none for it
 */
export function refusedText(code) {
    const key = `refused.${code}`;
    return routeText(provided(key) ? key : 'refused.other');
}

/**
 * Reads the text for a count, which has a form of its own for one.
 *
 * @param {string} key the text's name; the form for one ends in `.one`
 * @param {number} count the count, which stands for `{0}`
 * @param {...(string | number)} values what stands for `{1}` and so on
 * @returns {string} the text
 */
export function countText(key, count, ...values) {
    return routeText(count === 1 ? `${key}.one` : key, count, ...values);
}
