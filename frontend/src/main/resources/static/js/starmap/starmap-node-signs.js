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
 * Places the signs of the layers beside their nodes, where neither another marker nor another sign
 * lies (REQ-MAP-012, REQ-MAP-021). It knows nothing of the page.
 */

import { MARKER_RADIUS } from '/js/starmap/starmap-frame.js';
import { nodeBox, outerRadius } from '/js/starmap/starmap-rings.js';
import { leastCovered, roomCost } from '/js/starmap/starmap-room.js';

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

/** The number of the spot at the right of a node. */
const RIGHT_SIDE = 4;

/** The gap between the outermost ring of a node and a row beside it, in pixels. */
const SIDE_GAP = 2;

/**
 * Lists where a row of signs can stand: at the corners of its node, the upper right one first, then
 * at its right and left.
 *
 * @param {MapNode} node the node
 * @param {number} outer its radius with its rings
 * @param {[number, number]} size the width and height of the row
 * @returns {{ box: ScreenBox }[]} the boxes
 */
function spotsOf({ x, y }, outer, [width, height]) {
    const grown = Math.max(1, outer / MARKER_RADIUS);
    const [dx, dy] = [CORNER.x * grown, CORNER.y * grown];
    const side = outer + SIDE_GAP;
    /** @type {[number, number][]} */
    const corners = [
        [x + dx, y - dy - height],
        [x - dx - width, y - dy - height],
        [x + dx, y + dy],
        [x - dx - width, y + dy],
        [x + side, y - height / 2],
        [x - side - width, y - height / 2],
    ];
    return corners.map(([left, top]) => ({ box: [left, top, left + width, top + height] }));
}

/**
 * Finds the box of every row of signs. In a view that arranges its nodes in rows, the signs stand
 * between a node and its name.
 *
 * @param {NodeSigns[]} rows the nodes with their signs
 * @param {MapNode[]} nodes all nodes on screen
 * @param {MapSize} size the map area
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @param {boolean} arranged whether the view arranges its nodes in rows
 * @returns {Map<MapNode, ScreenBox>} the boxes
 */
export function placeNodeSigns(rows, nodes, size, state, arranged) {
    const taken = new Map(
        nodes.filter(({ own }) => !own).map((node) => [node, nodeBox(node, state)]),
    );
    /** @type {Map<MapNode, ScreenBox>} */
    const placed = new Map();
    for (const { node, signs } of rows) {
        const sizes = signs.map((sign) => SIGN_SIZE[sign]);
        const width = sizes.reduce((sum, [wide]) => sum + wide - SHARED_EDGE, SHARED_EDGE);
        const height = Math.max(...sizes.map(([, high]) => high));
        const spots = spotsOf(node, outerRadius(node, state), [width, height]);
        const others = [...taken].flatMap(([other, box]) => (other === node ? [] : [box]));
        const cost = roomCost(size, [...others, ...placed.values()]);
        const { box } = leastCovered(arranged ? [spots[RIGHT_SIDE]] : spots, cost);
        placed.set(node, box);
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
