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
 * Places the signs of the layers beside their nodes, where neither another marker nor another mark
 * lies (REQ-MAP-012, REQ-MAP-021). It knows nothing of the page.
 */

import { SIDE_GAP, spotsBeside } from '/js/starmap/starmap-beside.js';
import { markerBoxes, outerRadius } from '/js/starmap/starmap-rings.js';
import { leastCovered, roomCost } from '/js/starmap/starmap-room.js';

/** @import { Spot } from '/js/starmap/starmap-beside.js' */
/** @import { MapNode, MapSize } from '/js/starmap/starmap-frame.js' */
/** @import { LayerSign } from '/js/starmap/starmap-layers.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
/** @import { SceneState } from '/js/starmap/starmap-scene.js' */

/**
 * The signs of a node in one row.
 *
 * @typedef {object} NodeSigns
 * @property {MapNode} node the node
 * @property {LayerSign['sign'][]} signs its signs from left to right
 */

/**
 * The width and height of each sign in pixels.
 *
 * @type {Record<LayerSign['sign'], [number, number]>}
 */
export const SIGN_SIZE = {
    'stock-own': [15, 15],
    'stock-unit': [15, 15],
    ship: [26, 20],
    warning: [20, 20],
};

/** How far the empty edges of two neighbouring signs overlap, in pixels. */
const SHARED_EDGE = 2;

/** Where the inner corner of a row lies beside the middle of a marker, in pixels. */
const CORNER = { x: 7, y: 3 };

/**
 * Lists the spots behind the badges that stand in the row of a spot, the nearest one first.
 *
 * @param {Spot} spot the spot
 * @param {ScreenBox[]} badges the boxes of the badges
 * @returns {Spot[]} a spot of the same size behind each of them
 */
function behindBadges({ box }, badges) {
    const [left, top, right, bottom] = box;
    return badges
        .filter(([, from, edge, to]) => edge > left && from < bottom && top < to)
        .sort(([, , a], [, , b]) => a - b)
        .map(([, , edge]) => ({
            box: [edge + SIDE_GAP, top, edge + SIDE_GAP + right - left, bottom],
        }));
}

/**
 * Finds the box of every row of signs. In a view that arranges its nodes in rows, the signs stand
 * between a node and its name, behind a badge that already stands there.
 *
 * @param {NodeSigns[]} rows the nodes with their signs
 * @param {MapNode[]} nodes all nodes on screen
 * @param {ScreenBox[]} badges the boxes of the badges, which stand already
 * @param {MapSize} size the map area
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @param {boolean} arranged whether the view arranges its nodes in rows
 * @returns {(NodeSigns & { box: ScreenBox })[]} the rows with their boxes
 */
export function placeNodeSigns(rows, nodes, badges, size, state, arranged) {
    const markers = markerBoxes(nodes, state);
    /** @type {(NodeSigns & { box: ScreenBox })[]} */
    const placed = [];
    for (const row of rows) {
        const { node, signs } = row;
        const sizes = signs.map((sign) => SIGN_SIZE[sign]);
        const width = sizes.reduce((sum, [wide]) => sum + wide - SHARED_EDGE, SHARED_EDGE);
        const height = Math.max(...sizes.map(([, high]) => high));
        const spots = spotsBeside(node, outerRadius(node, state), [width, height], CORNER);
        const cost = roomCost(size, [
            ...markers.filter((other) => other.node !== node).map(({ box }) => box),
            ...badges,
            ...placed.map(({ box }) => box),
        ]);
        const { box } = leastCovered(
            arranged
                ? [spots.right, ...behindBadges(spots.right, badges)]
                : [...spots.corners, spots.right, spots.left],
            cost,
        );
        placed.push({ ...row, box });
    }
    return placed;
}

/**
 * Lines the signs of a node up in their box.
 *
 * @param {NodeSigns['signs']} signs the signs from left to right
 * @param {ScreenBox} box the box
 * @returns {{ at: [number, number], sign: LayerSign['sign'] }[]} the signs with their middles
 */
export function lineUp(signs, [left, top, , bottom]) {
    let from = left;
    return signs.map((sign) => {
        const [width] = SIGN_SIZE[sign];
        const middle = from + width / 2;
        from += width - SHARED_EDGE;
        return { at: [middle, (top + bottom) / 2], sign };
    });
}
