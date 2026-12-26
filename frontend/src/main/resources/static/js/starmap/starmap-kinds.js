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

/**
 * The kinds of map objects in the order of the place list and the filter, with the symbol of the
 * sprite each one is drawn with (REQ-MAP-010, REQ-MAP-029).
 */

/** The kind of the stars, planets and moons. */
export const BODY_KIND = 'CELESTIAL_BODY';

/** The kind of the jump gates. */
export const GATEWAY_KIND = 'GATEWAY';

/** @type {Record<string, { rank: number, symbol: string, startsOn: boolean }>} */
const PLACE_KINDS = {
    LANDING_ZONE: { rank: 0, symbol: 'landing', startsOn: true },
    [GATEWAY_KIND]: { rank: 1, symbol: 'gateway', startsOn: true },
    STATION: { rank: 2, symbol: 'station', startsOn: true },
    OUTPOST: { rank: 3, symbol: 'outpost', startsOn: true },
    LAGRANGE_POINT: { rank: 4, symbol: 'lagrange', startsOn: true },
    ASTEROID_BASE: { rank: 5, symbol: 'asteroid', startsOn: false },
    INSTALLATION: { rank: 6, symbol: 'installation', startsOn: false },
    SPECIAL_SITE: { rank: 7, symbol: 'special', startsOn: false },
};

/** Every kind, in the order of the filter. */
export const ALL_KINDS = [BODY_KIND, ...Object.keys(PLACE_KINDS)];

/**
 * Whether a kind shows before the member switches it.
 *
 * @param {string} kind the kind
 * @returns {boolean} true for a kind that starts switched on
 */
export function startsOn(kind) {
    return kind === BODY_KIND || PLACE_KINDS[kind]?.startsOn === true;
}

/**
 * Names the sprite symbol of a kind of place.
 *
 * @param {string} kind the kind
 * @returns {string} the symbol's name after `krt-map-`
 */
export function symbolOf(kind) {
    return (PLACE_KINDS[kind] || PLACE_KINDS.SPECIAL_SITE).symbol;
}

/**
 * Compares two kinds of places by their order.
 *
 * @param {string} a a kind
 * @param {string} b another kind
 * @returns {number} negative when `a` comes first
 */
export function compareKinds(a, b) {
    return (
        (PLACE_KINDS[a] || PLACE_KINDS.SPECIAL_SITE).rank -
        (PLACE_KINDS[b] || PLACE_KINDS.SPECIAL_SITE).rank
    );
}
