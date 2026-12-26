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
 * The part of the map area that the buttons on it leave free. Every view fits its level into it, and
 * names stay out from under the buttons (REQ-MAP-012). It knows nothing of the page.
 */

/** @import { MapSize } from '/js/starmap/starmap-frame.js' */

/** @typedef {[number, number, number, number]} ScreenBox left, top, right and bottom in pixels */

/**
 * The free part of the map area.
 *
 * @typedef {object} FreeRoom
 * @property {number} x its middle from the left in pixels
 * @property {number} y its middle from the top in pixels
 * @property {number} width its width in pixels
 * @property {number} height its height in pixels
 */

/**
 * Measures how much two boxes overlap.
 *
 * @param {ScreenBox} a a box
 * @param {ScreenBox} b another one
 * @returns {number} the shared area in square pixels
 */
export function overlap(a, b) {
    return (
        Math.max(0, Math.min(a[2], b[2]) - Math.max(a[0], b[0])) *
        Math.max(0, Math.min(a[3], b[3]) - Math.max(a[1], b[1]))
    );
}

/** The gap between what is drawn and the edge of the map area, in pixels. */
const EDGE = 2;

/** What a box outside the map area or under a button costs; more than any overlap. */
const OUTSIDE = 5000;

/**
 * Whether a box leaves the map area or lies under a button.
 *
 * @param {MapSize} size the map area
 * @param {ScreenBox} box the box
 * @returns {boolean} true when a part of it is out of sight
 */
export function isCut({ width, height, covered = [] }, box) {
    return (
        box[0] < EDGE ||
        box[1] < EDGE ||
        box[2] > width - EDGE ||
        box[3] > height - EDGE ||
        covered.some((button) => overlap(box, button) > 0)
    );
}

/**
 * Measures how much of a box is off the map area or under a button.
 *
 * @param {MapSize} size the map area
 * @param {ScreenBox} box the box
 * @returns {number} the hidden area in square pixels
 */
export function hiddenArea({ width, height, covered = [] }, box) {
    const onMap = overlap(box, [0, 0, width, height]);
    const underButtons = covered.reduce((sum, button) => sum + overlap(box, button), 0);
    return overlap(box, box) - onMap + underButtons;
}

/**
 * Measures how far a box can move in any direction before it leaves the map area or meets a button.
 *
 * @param {MapSize} size the map area
 * @param {ScreenBox} box the box
 * @returns {number} the distance in pixels, negative for a box that is there already
 */
export function clearance({ width, height, covered = [] }, [left, top, right, bottom]) {
    const toButtons = covered.map((button) =>
        Math.max(button[0] - right, left - button[2], button[1] - bottom, top - button[3]),
    );
    return Math.min(left, top, width - right, height - bottom, ...toButtons);
}

/**
 * Makes a measure for how badly a box fits: what it shares with taken boxes, and a high price for one
 * that leaves the map area or lies under a button.
 *
 * @param {MapSize} size the map area
 * @param {ScreenBox[]} taken the taken boxes, to which more can be added
 * @returns {(box: ScreenBox) => number} the measure, 0 for a free spot
 */
export function roomCost(size, taken) {
    return (box) =>
        taken.reduce((sum, other) => sum + overlap(box, other), 0) +
        (isCut(size, box) ? OUTSIDE : 0);
}

/**
 * Cuts a covered box off the side where that costs the least room.
 *
 * @param {ScreenBox} free the free box
 * @param {ScreenBox} covered the covered one
 * @returns {ScreenBox} what stays free
 */
function without(free, covered) {
    if (overlap(free, covered) === 0) return free;
    const [left, top, right, bottom] = free;
    /** @type {ScreenBox[]} */
    const rests = [
        [covered[2], top, right, bottom],
        [left, covered[3], right, bottom],
        [left, top, covered[0], bottom],
        [left, top, right, covered[1]],
    ];
    return rests.reduce((best, rest) => (overlap(rest, free) > overlap(best, free) ? rest : best));
}

/**
 * Finds the free part of the map area.
 *
 * @param {MapSize} size the map area
 * @returns {FreeRoom} the largest part that no button covers, cut from the sides
 */
export function freeRoom({ width, height, covered = [] }) {
    const [left, top, right, bottom] = covered.reduce(
        without,
        /** @type {ScreenBox} */ ([0, 0, width, height]),
    );
    return {
        x: (left + right) / 2,
        y: (top + bottom) / 2,
        width: right - left,
        height: bottom - top,
    };
}
