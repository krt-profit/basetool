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
 * Measures of lines on screen: what they run through and how far something lies off them. It knows
 * nothing of the page.
 */

/** @import { ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */

/**
 * Whether a line runs through a box.
 *
 * @param {ScreenPoint[]} points the points of the line
 * @param {ScreenBox} box the box
 * @returns {boolean} true when a part of the line lies inside; its edges do not count
 */
export function runsThrough(points, [left, top, right, bottom]) {
    return points.slice(1).some(([x, y], index) => {
        const [fromX, fromY] = points[index];
        let [enter, leave] = [0, 1];
        for (const [from, by, low, high] of [
            [fromX, x - fromX, left, right],
            [fromY, y - fromY, top, bottom],
        ]) {
            if (by === 0) {
                if (from <= low || from >= high) return false;
                continue;
            }
            const [a, b] = [(low - from) / by, (high - from) / by];
            enter = Math.max(enter, Math.min(a, b));
            leave = Math.min(leave, Math.max(a, b));
        }
        return enter < leave;
    });
}

/**
 * Measures how far a point lies off a line.
 *
 * @param {ScreenPoint} point the point
 * @param {ScreenPoint[]} points the points of the line
 * @returns {number} the distance in pixels
 */
export function distanceTo([x, y], points) {
    return Math.min(
        ...points.slice(1).map(([toX, toY], index) => {
            const [fromX, fromY] = points[index];
            const [dx, dy] = [toX - fromX, toY - fromY];
            const square = dx * dx + dy * dy;
            const along = square === 0 ? 0 : ((x - fromX) * dx + (y - fromY) * dy) / square;
            const share = Math.max(0, Math.min(1, along));
            return Math.hypot(x - fromX - dx * share, y - fromY - dy * share);
        }),
    );
}

/**
 * Whether two straight lines cross.
 *
 * @param {[ScreenPoint, ScreenPoint]} one a line by its ends
 * @param {[ScreenPoint, ScreenPoint]} other another one
 * @returns {boolean} true when they share a point; two that lie on each other count as crossing
 */
export function crosses(one, other) {
    const sideOf = (
        /** @type {[ScreenPoint, ScreenPoint]} */ [from, to],
        /** @type {ScreenPoint} */ [x, y],
    ) => Math.sign((to[0] - from[0]) * (y - from[1]) - (to[1] - from[1]) * (x - from[0]));
    return (
        sideOf(one, other[0]) * sideOf(one, other[1]) <= 0 &&
        sideOf(other, one[0]) * sideOf(other, one[1]) <= 0
    );
}
