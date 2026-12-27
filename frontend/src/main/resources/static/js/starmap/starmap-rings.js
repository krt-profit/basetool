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
 * The rings around the bodies and markers of the map, and how far they reach (REQ-MAP-029). It knows
 * nothing of the page.
 */

import { isLarge } from '/js/starmap/starmap-frame.js';

/** @import { MapNode, MapSize } from '/js/starmap/starmap-frame.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
/** @import { SceneState } from '/js/starmap/starmap-scene.js' */

/** The radius of the ring behind a chosen place, in pixels. */
export const CHOSEN_RADIUS = 14;

/** How far the ring of the keyboard cursor stands off a node, in pixels. */
export const CURSOR_GAP = 5;

/** How far the line of a star's glow, a painted body's hue and its edge stand off the disc, in pixels. */
export const BODY_RINGS = { glow: 3, hue: 1.5, edge: 3.5 };

/** Half the width of the drawn lines, in pixels. */
const HALF_LINE = { glow: 3.5, edge: 0.5, marker: 1 };

/**
 * Measures how far a node reaches with its outermost ring, the keyboard cursor's included.
 *
 * @param {MapNode} node the node
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @returns {number} the radius in pixels
 */
export function outerRadius(node, { selected, cursor }) {
    const ring = node.id === cursor ? node.r + CURSOR_GAP + HALF_LINE.marker : 0;
    return Math.max(ownRadius(node, selected), ring);
}

/**
 * Measures how far a node reaches with the rings of its look and of the choice.
 *
 * @param {MapNode} node the node
 * @param {string | null} selected the chosen object
 * @returns {number} the radius in pixels
 */
function ownRadius(node, selected) {
    if (node.type === 'star') return node.r + BODY_RINGS.glow + HALF_LINE.glow;
    if (isLarge(node)) return node.r + BODY_RINGS.edge + HALF_LINE.edge;
    if (node.type === 'place' && node.id === selected) return CHOSEN_RADIUS + HALF_LINE.marker;
    return node.r;
}

/**
 * Whether any part of a node with its rings lies within the map area.
 *
 * @param {MapNode} node the node
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @param {MapSize} size the map area
 * @returns {boolean} false for one wholly outside
 */
export function isSeen(node, state, { width, height }) {
    const [left, top, right, bottom] = nodeBox(node, state);
    return right > 0 && bottom > 0 && left < width && top < height;
}

/**
 * Boxes a node with its rings.
 *
 * @param {MapNode} node the node
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @returns {ScreenBox} the box
 */
function nodeBox(node, state) {
    const r = outerRadius(node, state);
    return [node.x - r, node.y - r, node.x + r, node.y + r];
}

/**
 * Boxes the markers of a level with their rings. Its own body has none.
 *
 * @param {MapNode[]} nodes all nodes on screen
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @returns {{ node: MapNode, box: ScreenBox }[]} the markers with their boxes
 */
export function markerBoxes(nodes, state) {
    return nodes.filter(({ own }) => !own).map((node) => ({ node, box: nodeBox(node, state) }));
}
