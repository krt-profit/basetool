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
 * Places the signs of the layers that stand on a way (REQ-MAP-031): in its middle, several of one way
 * side by side. It knows nothing of the page.
 */

import { pointAlong } from '/js/starmap/starmap-courses.js';
import { SIGN_SIZE } from '/js/starmap/starmap-node-signs.js';
import { boxAround, overlap } from '/js/starmap/starmap-room.js';

/** @import { ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { LayerPath, LayerSign } from '/js/starmap/starmap-layers.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */

/**
 * A sign on the level.
 *
 * @typedef {object} PlacedSign
 * @property {ScreenPoint} at its middle
 * @property {LayerSign['sign']} sign what it shows
 * @property {number} angle how far it is turned, in degrees
 */

/** @typedef {PlacedSign & { box: ScreenBox }} BoxedSign a sign with the box around it */

/**
 * A way that can carry signs.
 *
 * @typedef {object} SignedWay
 * @property {LayerPath} path the way of the layer
 * @property {ScreenPoint[]} longest its longest line
 */

/** How far signs stand to the right of a line that is too short for them, in pixels. */
const ASIDE = 20;

/**
 * Where the signs of a way may stand, the best place first: `share` is how far along its longest line,
 * and `aside` how far to its right in pixels, which is away from the way back.
 */
const SIGN_PLACES = [
    ...[0.5, 0.35, 0.65, 0.2, 0.8].map((share) => ({ share, aside: 0 })),
    { share: 0.5, aside: ASIDE },
];

/**
 * Lines signs up along a line. A ship turns with it, any other sign stays upright.
 *
 * @param {ScreenPoint[]} line the line
 * @param {typeof SIGN_PLACES[number]} place where the middle of the row stands
 * @param {LayerSign['sign'][]} signs the signs in the direction of the line
 * @returns {BoxedSign[]} the placed signs
 */
function rowOn(line, { share, aside }, signs) {
    const { at, angle } = pointAlong(line, share);
    const turn = (angle * Math.PI) / 180;
    const [cos, sin] = [Math.cos(turn), Math.sin(turn)];
    /** Measures a size along one direction and across the other. */
    const span = (/** @type {number} */ one, /** @type {number} */ other) =>
        one * Math.abs(cos) + other * Math.abs(sin);
    const sized = signs.map((sign) => {
        const [width, height] = SIGN_SIZE[sign];
        return sign === 'ship'
            ? { sign, angle, length: width, box: [span(width, height), span(height, width)] }
            : { sign, angle: 0, length: span(width, height), box: [width, height] };
    });
    let from = -sized.reduce((sum, { length }) => sum + length, 0) / 2;
    return sized.map(({ sign, angle: turned, length, box: [width, height] }) => {
        const along = from + length / 2;
        from += length;
        const [x, y] = [at[0] + along * cos - aside * sin, at[1] + along * sin + aside * cos];
        return { at: [x, y], sign, angle: turned, box: boxAround(x, y, width, height) };
    });
}

/**
 * Places the signs that stand on ways. The way with the ship comes first, so that it has the middle; the
 * signs of another way beside it, such as the way back, move along their line.
 *
 * @param {SignedWay[]} ways the drawn ways
 * @param {{ signs: LayerSign[], taken: ScreenBox[] }} ground the signs of the layers, and what no text
 *     may cover, to which every placed sign is added
 * @returns {PlacedSign[]} the signs, each kind once per way
 */
export function placeWaySigns(ways, { signs, taken }) {
    /** @type {Map<SignedWay, Set<LayerSign['sign']>>} */
    const rows = new Map();
    for (const { on, sign } of signs) {
        if (typeof on === 'string') continue;
        const way = ways.find(
            ({ path }) => path.points[0] === on.from && path.points.at(-1) === on.to,
        );
        if (way) rows.set(way, (rows.get(way) ?? new Set()).add(sign));
    }
    const hasShip = (/** @type {Set<LayerSign['sign']>} */ row) => Number(row.has('ship'));
    /** @type {BoxedSign[]} */
    const placed = [];
    for (const [{ longest }, row] of [...rows].sort(([, a], [, b]) => hasShip(b) - hasShip(a))) {
        const covered = (/** @type {BoxedSign[]} */ spot) =>
            spot.reduce(
                (sum, { box }) =>
                    sum + placed.reduce((area, other) => area + overlap(box, other.box), 0),
                0,
            );
        const spots = SIGN_PLACES.map((place) => rowOn(longest, place, [...row]));
        placed.push(...spots.reduce((best, spot) => (covered(spot) < covered(best) ? spot : best)));
    }
    taken.push(...placed.map(({ box }) => box));
    return placed.map(({ at, sign, angle }) => ({ at, sign, angle }));
}
