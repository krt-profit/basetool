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

/** Writes the figures of a route in the language of the page. */

import { routeText } from '/js/traderoute/route-text.js';

export const SECONDS_PER_MINUTE = 60;
const MINUTES_PER_HOUR = 60;
export const HOURS_PER_DAY = 24;
const MILLIS_PER_MINUTE = 60_000;
export const MILLIS_PER_DAY = HOURS_PER_DAY * MINUTES_PER_HOUR * MILLIS_PER_MINUTE;
const METRES_PER_KILOMETRE = 1_000;
const METRES_PER_GIGAMETRE = 1_000_000_000;

/** From this distance on a way is written in Gm. */
const LEAST_GIGAMETRES = 0.01;

/** @returns {string | undefined} the language of the page */
function language() {
    return document.documentElement.lang || undefined;
}

/**
 * Writes a number.
 *
 * @param {number} value the number
 * @param {number} [digits] the most digits after the decimal sign, none when left out
 * @returns {string} the number with the page's separators
 */
export function decimal(value, digits = 0) {
    return new Intl.NumberFormat(language(), { maximumFractionDigits: digits }).format(value);
}

/**
 * Writes an amount of money.
 *
 * @param {number | null | undefined} value the amount in aUEC
 * @returns {string} the whole amount with its unit, or a dash for none
 */
export function money(value) {
    return value === null || value === undefined ? '–' : `${decimal(value)} aUEC`;
}

/**
 * Writes a rate.
 *
 * @param {number | null | undefined} value the profit per hour in aUEC
 * @returns {string} the whole rate with its unit, or a dash for none
 */
export function rate(value) {
    return value === null || value === undefined ? '–' : `${decimal(value)} aUEC/h`;
}

/**
 * Writes a duration, from an hour on in hours and minutes.
 *
 * @param {number | null | undefined} seconds the duration
 * @returns {string} the duration, or that it is unknown
 */
export function duration(seconds) {
    if (seconds === null || seconds === undefined) return routeText('duration.unknown');
    if (seconds < SECONDS_PER_MINUTE) return `${Math.round(seconds)} s`;
    const minutes = Math.round(seconds / SECONDS_PER_MINUTE);
    const hours = Math.floor(minutes / MINUTES_PER_HOUR);
    return hours === 0 ? `${minutes} min` : `${hours} h ${minutes % MINUTES_PER_HOUR} min`;
}

/**
 * Writes a duration that is an estimate, as that of every route is (REQ-TRADE-009).
 *
 * @param {number | null | undefined} seconds the duration
 * @returns {string} the duration with its mark, or that it is unknown
 */
export function estimatedDuration(seconds) {
    return estimate(seconds, duration);
}

/**
 * Writes the rate that follows from an estimated duration.
 *
 * @param {number | null | undefined} value the profit per hour in aUEC
 * @returns {string} the rate with its mark, or a dash for none
 */
export function estimatedRate(value) {
    return estimate(value, rate);
}

/**
 * Writes an amount of money that is an estimate.
 *
 * @param {number | null | undefined} value the amount in aUEC
 * @returns {string} the amount with its mark, or a dash for none
 */
export function estimatedMoney(value) {
    return estimate(value, money);
}

/**
 * Marks a value as an estimate; the mark never stands at the end of a line without its value.
 *
 * @param {number | null | undefined} value the value
 * @param {(value: number | null | undefined) => string} write writes it
 * @returns {string} the marked value, or what stands for none
 */
function estimate(value, write) {
    return value === null || value === undefined ? write(value) : `≈\u00a0${write(value)}`;
}

/**
 * Writes a distance.
 *
 * @param {number | null | undefined} metres the distance
 * @returns {string} the distance in Gm, a short one in km, or a dash for none
 */
export function distance(metres) {
    if (metres === null || metres === undefined) return '–';
    const gigametres = metres / METRES_PER_GIGAMETRE;
    return gigametres < LEAST_GIGAMETRES
        ? `${decimal(metres / METRES_PER_KILOMETRE)} km`
        : `${decimal(gigametres, 2)} Gm`;
}

/**
 * Writes a change with its sign.
 *
 * @param {number} value the change
 * @param {(value: number) => string} [write] writes the amount, a plain number when left out
 * @returns {string} the change
 */
export function signed(value, write = decimal) {
    const sign = value > 0 ? '+' : value < 0 ? '−' : '±';
    return `${sign}${write(Math.abs(value))}`;
}

/**
 * Writes a point in time.
 *
 * @param {string | null | undefined} instant the ISO instant
 * @returns {string} the time of day, with the date unless it is today, or a dash for none
 */
export function time(instant) {
    if (!instant) return '–';
    const date = new Date(instant);
    const today = date.toDateString() === new Date().toDateString();
    return new Intl.DateTimeFormat(language(), {
        ...(today ? {} : { day: '2-digit', month: '2-digit', year: 'numeric' }),
        hour: '2-digit',
        minute: '2-digit',
    }).format(date);
}

/**
 * Writes how long ago something was.
 *
 * @param {string | null | undefined} instant the ISO instant
 * @param {number} [now] the current time in milliseconds
 * @returns {string} the age in minutes, hours or days, or a dash for none
 */
export function age(instant, now = Date.now()) {
    if (!instant) return '–';
    const minutes = Math.max(0, Math.floor((now - Date.parse(instant)) / MILLIS_PER_MINUTE));
    if (minutes < MINUTES_PER_HOUR) return routeText('age.minutes', minutes);
    const hours = Math.floor(minutes / MINUTES_PER_HOUR);
    return hours < HOURS_PER_DAY
        ? routeText('age.hours', hours)
        : routeText('age.days', Math.floor(hours / HOURS_PER_DAY));
}

/**
 * Counts the whole days since something was.
 *
 * @param {string} instant the ISO instant
 * @param {number} [now] the current time in milliseconds
 * @returns {number} the days, none for a time to come
 */
export function daysSince(instant, now = Date.now()) {
    return Math.max(0, Math.floor((now - Date.parse(instant)) / MILLIS_PER_DAY));
}
