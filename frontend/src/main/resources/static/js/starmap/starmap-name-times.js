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
 * Decides which names show while the map moves (REQ-MAP-012). Each keeps its spot beside its object,
 * and none comes and goes in quick turns.
 */

/** @import { MapLabel } from '/js/starmap/starmap-labels.js' */

/**
 * Where a name stands or last stood, relative to the middle of its object.
 *
 * @typedef {object} KeptSpot
 * @property {string} text the name, or its short form
 * @property {MapLabel['anchor']} anchor the end of the text at its point
 * @property {number} across the point of the text to the right, in pixels
 * @property {number} down the point of the text down, in pixels
 * @property {number} outer the radius of the object with its rings
 * @property {number | null} place which of the spots beside the object it is, or null when it stands
 *     apart, joined by a line
 * @property {boolean} shown whether it shows
 * @property {number} since when it came or went while the map moved, in milliseconds; minus infinity
 *     for one that was placed at rest
 */

/** @typedef {Map<string, KeptSpot>} KeptSpots the spots of the names, by object */

/**
 * What the names of a level go by from one drawing to the next.
 *
 * @typedef {object} NameState
 * @property {KeptSpots | null} kept the spots of the drawing before, or null for the first of a level
 * @property {boolean} moving whether the level is being moved, so that no name looks for a spot
 * @property {number} now the time of the drawing in milliseconds
 */

/** How long a name stays shown or away at least while the map moves, in milliseconds. */
const HOLD_TIME = 300;

/**
 * Whether a name came or went only a moment ago.
 *
 * @param {KeptSpot} last the name in the drawing before
 * @param {number} now the time of the drawing in milliseconds
 * @returns {boolean} true while it stays as it is
 */
function isRecent({ since }, now) {
    return now - since < HOLD_TIME;
}

/**
 * Whether a name has just come back, so that only another name makes it go.
 *
 * @param {KeptSpot} last the name in the drawing before
 * @param {number} now the time of the drawing in milliseconds
 * @returns {boolean} true for a moment after its return
 */
export function staysForNow(last, now) {
    return last.shown && isRecent(last, now);
}

/**
 * Whether a name may show while the map moves. The name of a place that was left out waits for the
 * rest; that of a body comes back after a moment.
 *
 * @param {KeptSpot} last the name in the drawing before
 * @param {boolean} body whether it names a star, planet or moon
 * @param {number} now the time of the drawing in milliseconds
 * @returns {boolean} true when it only needs its spot
 */
export function mayShow(last, body, now) {
    return last.shown || (body && !isRecent(last, now));
}

/**
 * Tells since when a name shows.
 *
 * @param {KeptSpot | undefined} last the name in the drawing before
 * @param {{ still: boolean, now: number }} drawing whether the level rests, and the time
 * @returns {number} the time of its return in milliseconds, minus infinity for one placed at rest
 */
export function shownSince(last, { still, now }) {
    if (still) return -Infinity;
    return last?.shown ? last.since : now;
}

/**
 * Remembers the names a drawing leaves out, so that they can come back to their spots.
 *
 * @param {KeptSpots} kept the names it shows, to which the others are added
 * @param {KeptSpots} before the names of the drawing before
 * @param {number} now the time of the drawing in milliseconds
 */
export function rememberMissing(kept, before, now) {
    for (const [id, last] of before) {
        if (kept.has(id)) continue;
        kept.set(id, last.shown ? { ...last, shown: false, since: now } : last);
    }
}
