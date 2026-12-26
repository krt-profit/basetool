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

/** Writes distances and flight times on the starmap page in its language. */

import { mapText } from '/js/starmap/starmap-text.js';
import { amountText } from '/js/starmap/starmap-values.js';

/** The units of a distance and their length in metres, the longest first. */
const DISTANCE_UNITS = /** @type {const} */ ([
    ['Gm', 1e9],
    ['Mm', 1e6],
    ['km', 1e3],
    ['m', 1],
]);

/** How often a unit holds the next shorter one. */
const UNIT_STEP = 1e3;

const MINUTE = 60;
const HOUR = 3_600;

/**
 * Rounds to one decimal.
 *
 * @param {number} value the value
 * @returns {number} the rounded value
 */
function tenths(value) {
    return Math.round(value * 10) / 10;
}

/**
 * Writes a distance. It always reads as an approximation, because bodies turn in the game while the
 * stored positions are fixed (REQ-MAP-002).
 *
 * @param {number} metres the distance in metres
 * @returns {string} the text in the longest fitting unit
 */
export function wayText(metres) {
    const [unit, length] =
        DISTANCE_UNITS.find(([, size]) => tenths(metres / (size / UNIT_STEP)) >= UNIT_STEP) ??
        DISTANCE_UNITS[DISTANCE_UNITS.length - 1];
    return `${mapText('about', amountText(tenths(metres / length), 1))} ${unit}`;
}

/**
 * Writes a flight time in seconds, minutes or hours.
 *
 * @param {number} seconds the time in seconds
 * @returns {string} the text
 */
export function flightText(seconds) {
    const whole = Math.round(seconds);
    const two = (/** @type {number} */ value) => String(value).padStart(2, '0');
    const [minutes, rest] = [Math.floor((whole % HOUR) / MINUTE), whole % MINUTE];
    if (whole < MINUTE) return `${whole} s`;
    if (whole < HOUR) return `${minutes}:${two(rest)} min`;
    return `${Math.floor(whole / HOUR)}:${two(minutes)}:${two(rest)} h`;
}
