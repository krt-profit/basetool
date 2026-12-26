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
 * The courses of the ways a layer supplies, in unit space and on screen (REQ-MAP-031): arcs over a
 * body, the parts a body hides, the shift of two ways beside each other, and points along a line. It
 * knows nothing of the page.
 */

/** @import { ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { MapVector } from '/js/starmap/starmap-model.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */

/**
 * A part of a way.
 *
 * @typedef {object} WayRun
 * @property {ScreenPoint[]} points its points in flying order
 * @property {boolean} through whether it shines through the globe
 */

/** Into how many pieces a bent or partly hidden way is cut. */
export const WAY_PIECES = 32;

/** Below this sine two directions point the same or the opposite way. */
const PARALLEL = 1e-6;

/**
 * Finds a direction at right angles to another.
 *
 * @param {MapVector} vector the direction
 * @returns {MapVector} one across it, of length 1
 */
function across([x, y, z]) {
    const flat = Math.hypot(x, y);
    return flat < PARALLEL * Math.abs(z) || flat === 0 ? [1, 0, 0] : [-y / flat, x / flat, 0];
}

/**
 * Lists points on the straight line between two points.
 *
 * @param {MapVector} from the first point
 * @param {MapVector} to the last point
 * @returns {MapVector[]} the points, both ends included
 */
export function pointsBetween(from, to) {
    return Array.from({ length: WAY_PIECES + 1 }, (_, index) => {
        const share = index / WAY_PIECES;
        return /** @type {MapVector} */ (
            from.map((value, axis) => value + (to[axis] - value) * share)
        );
    });
}

/**
 * Lists points on the shortest arc over a body between two points on its surface.
 *
 * @param {MapVector} from the first point, the centre of the body at the origin
 * @param {MapVector} to the last point
 * @returns {MapVector[]} the points, both ends included
 */
export function pointsOver(from, to) {
    const [near, far] = [Math.hypot(...from), Math.hypot(...to)];
    if (near === 0 || far === 0) return pointsBetween(from, to);
    const start = from.map((value) => value / near);
    const end = to.map((value) => value / far);
    const cosine = Math.max(
        -1,
        Math.min(
            1,
            start.reduce((sum, v, axis) => sum + v * end[axis], 0),
        ),
    );
    const angle = Math.acos(cosine);
    const beside = end.map((value, axis) => value - start[axis] * cosine);
    const width = Math.hypot(...beside);
    if (width < PARALLEL && cosine > 0) return pointsBetween(from, to);
    const side =
        width < PARALLEL
            ? across(/** @type {MapVector} */ (start))
            : beside.map((value) => value / width);
    return Array.from({ length: WAY_PIECES + 1 }, (_, index) => {
        const share = index / WAY_PIECES;
        const [cos, sin] = [Math.cos(angle * share), Math.sin(angle * share)];
        const height = near + (far - near) * share;
        return /** @type {MapVector} */ (
            start.map((value, axis) => (value * cos + side[axis] * sin) * height)
        );
    });
}

/**
 * Parts a course where it goes behind a body and where it comes out again.
 *
 * @param {{ at: ScreenPoint, through: boolean }[]} course the points in flying order
 * @returns {WayRun[]} the parts, each beginning where the one before ends
 */
export function partedRuns(course) {
    /** @type {WayRun[]} */
    const runs = [];
    course.slice(1).forEach(({ at, through }, index) => {
        const from = course[index];
        const hidden = through && from.through;
        const last = runs.at(-1);
        if (last && last.through === hidden) last.points.push(at);
        else runs.push({ points: [from.at, at], through: hidden });
    });
    return runs;
}

/**
 * Moves a course to its right in flying direction.
 *
 * @param {WayRun[]} runs the course
 * @param {number} by how far, in pixels
 * @returns {WayRun[]} the moved course
 */
export function movedRight(runs, by) {
    const points = runs.flatMap((run) => run.points);
    const [first, last] = [points[0], points[points.length - 1]];
    const [dx, dy] = [last[0] - first[0], last[1] - first[1]];
    const length = Math.hypot(dx, dy) || 1;
    const [x, y] = [(-dy / length) * by, (dx / length) * by];
    return runs.map((run) => ({
        ...run,
        points: run.points.map((at) => /** @type {ScreenPoint} */ ([at[0] + x, at[1] + y])),
    }));
}

/**
 * Measures a line.
 *
 * @param {ScreenPoint[]} points its points
 * @returns {number} its length in pixels
 */
export function lengthOf(points) {
    return points
        .slice(1)
        .reduce(
            (sum, [x, y], index) => sum + Math.hypot(x - points[index][0], y - points[index][1]),
            0,
        );
}

/**
 * Finds a point on a line and the direction the line has there.
 *
 * @param {ScreenPoint[]} points the points of the line, at least two
 * @param {number} share how far along it, from 0 to 1
 * @returns {{ at: ScreenPoint, angle: number }} the point, and the direction in degrees
 */
export function pointAlong(points, share) {
    let rest = lengthOf(points) * share;
    let index = 0;
    let length = lengthOf(points.slice(0, 2));
    while (rest > length && index < points.length - 2) {
        rest -= length;
        index += 1;
        length = lengthOf(points.slice(index, index + 2));
    }
    const [from, to] = [points[index], points[index + 1]];
    const [dx, dy] = [to[0] - from[0], to[1] - from[1]];
    const part = length === 0 ? 0 : Math.min(1, rest / length);
    return {
        at: [from[0] + dx * part, from[1] + dy * part],
        angle: (Math.atan2(dy, dx) * 180) / Math.PI,
    };
}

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
function distanceTo([x, y], points) {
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
 * Measures the gap between a line and a box.
 *
 * @param {ScreenPoint[]} points the points of the line
 * @param {ScreenBox} box the box
 * @returns {number} the gap in pixels, 0 when the line runs through the box
 */
export function gapBetween(points, box) {
    if (runsThrough(points, box)) return 0;
    const [left, top, right, bottom] = box;
    const corners = /** @type {ScreenPoint[]} */ ([
        [left, top],
        [right, top],
        [right, bottom],
        [left, bottom],
    ]);
    return Math.min(
        ...corners.map((corner) => distanceTo(corner, points)),
        ...points.map(([x, y]) =>
            Math.hypot(Math.max(left - x, 0, x - right), Math.max(top - y, 0, y - bottom)),
        ),
    );
}
