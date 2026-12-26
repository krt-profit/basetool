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
 * Finds the spots of a name that stands apart from its object, and the line that joins them
 * (REQ-MAP-012). It knows nothing of the page.
 */

import { isMarker } from '/js/starmap/starmap-crowding.js';
import { crosses, distanceTo, runsThrough } from '/js/starmap/starmap-lines.js';
import { outerRadius } from '/js/starmap/starmap-rings.js';

/** @import { MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { MapLabel } from '/js/starmap/starmap-labels.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
/** @import { SceneState } from '/js/starmap/starmap-scene.js' */

/** @typedef {[ScreenPoint, ScreenPoint]} MapLeader the end at the object and the end at the name */

/** @typedef {Pick<MapLabel, 'x' | 'y' | 'anchor'> & { from: number }} ApartSpot with the left edge of the name */

/**
 * What a line must keep clear of.
 *
 * @typedef {object} Surroundings
 * @property {MapNode[]} nodes the nodes on screen
 * @property {ScreenBox[]} boxes the names and signs placed so far, and the buttons
 * @property {MapLeader[]} lines the lines of the names placed so far
 * @property {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @property {MapSize} size the map area
 */

/** How far apart from the outermost ring of its object a name may stand, in pixels. */
const APART_DISTANCES = [16, 24, 32, 40, 48];

/** The directions a name may stand in, as right and down shares, those along the axes first. */
const APART_DIRECTIONS = [0, 8, 4, 12, 2, 6, 10, 14, 1, 3, 5, 7, 9, 11, 13, 15].map((sixteenth) => {
    const angle = (sixteenth * Math.PI) / 8;
    return [Math.cos(angle), Math.sin(angle)].map((share) => Number(share.toFixed(6)));
});

/** How far a line begins outside the outermost ring of its object, in pixels. */
const LEADER_START = 1;

/** How far before the letters of the name a line ends, in pixels. */
const LEADER_END = 3;

/** The empty edge of the symbol of a place, in pixels. */
const EMPTY_EDGE = 1;

/** Up to this distance from a body a name reads as the name of that body, in pixels. */
const BESIDE_BODY = 10;

/**
 * Lists the spots of a name apart from its node, the nearest first: over or under the end of each
 * direction, and beginning or ending there.
 *
 * @param {MapNode} node the node
 * @param {number} outer the radius of the node with its rings
 * @param {{ width: number, half: number }} room the width of the name and half its height
 * @returns {ApartSpot[]} the spots
 */
export function spotsApart(node, outer, { width, half }) {
    return APART_DISTANCES.flatMap((distance) =>
        APART_DIRECTIONS.flatMap(([across, down]) => {
            const x = node.x + across * (outer + distance);
            const y = node.y + down * (outer + distance);
            /** @type {ApartSpot[]} */
            const spots = [];
            if (down !== 0) {
                const beyond = y + Math.sign(down) * half;
                spots.push({ x, y: beyond, anchor: 'middle', from: x - width / 2 });
            }
            if (across >= 0) spots.push({ x, y: y + down * half, anchor: 'start', from: x });
            if (across <= 0) spots.push({ x, y: y + down * half, anchor: 'end', from: x - width });
            return spots;
        }),
    );
}

/**
 * Finds the point of a box that is nearest to a node.
 *
 * @param {MapNode} node the node
 * @param {ScreenBox} box the box
 * @returns {{ at: ScreenPoint, distance: number }} the point and how far it lies from the middle of
 *     the node, in pixels
 */
function nearestOf({ x, y }, [left, top, right, bottom]) {
    const at = /** @type {ScreenPoint} */ ([
        Math.min(Math.max(x, left), right),
        Math.min(Math.max(y, top), bottom),
    ]);
    return { at, distance: Math.hypot(at[0] - x, at[1] - y) };
}

/**
 * Draws the shortest line from the outermost ring of a node to its name.
 *
 * @param {MapNode} node the node
 * @param {number} outer the radius of the node with its rings
 * @param {ScreenBox} letters the box of the letters
 * @returns {MapLeader | null} the line, or null when the name stands beside the node
 */
export function leaderTo(node, outer, letters) {
    const { at, distance } = nearestOf(node, letters);
    if (distance <= outer + BESIDE_BODY) return null;
    const along = (/** @type {number} */ length) =>
        /** @type {ScreenPoint} */ ([
            node.x + ((at[0] - node.x) * length) / distance,
            node.y + ((at[1] - node.y) * length) / distance,
        ]);
    return [along(outer + LEADER_START), along(distance - LEADER_END)];
}

/**
 * Whether a name stands beside another body than its own.
 *
 * @param {MapNode} node the node of the name
 * @param {ScreenBox} letters the box of the letters
 * @param {MapNode[]} nodes the nodes on screen
 * @returns {boolean} true when it reads as the name of that body
 */
export function standsByAnother(node, letters, nodes) {
    return nodes.some(
        (other) =>
            other !== node &&
            !other.own &&
            !isMarker(other) &&
            nearestOf(other, letters).distance <= other.r + BESIDE_BODY,
    );
}

/**
 * Whether nobody takes a name for that of a neighbour: it stands beside no other body, and its line
 * begins on the map and keeps clear of everything else there. The line of a place may run over the
 * level's own body, on which the place stands.
 *
 * @param {MapLeader} leader the line
 * @param {MapNode} node the node of the name
 * @param {ScreenBox} letters the box of the letters
 * @param {Surroundings} around what is on the map
 * @returns {boolean} true when the name is clearly that of its node
 */
export function leadsHome(leader, node, letters, { nodes, boxes, lines, state, size }) {
    const others = nodes.filter((other) => other !== node);
    const [[x, y]] = leader;
    return (
        !standsByAnother(node, letters, nodes) &&
        x >= 0 &&
        y >= 0 &&
        x <= size.width &&
        y <= size.height &&
        !boxes.some((box) => runsThrough(leader, box)) &&
        !lines.some((line) => crosses(leader, line)) &&
        others.every((other) => {
            if (other.own && isMarker(node)) return true;
            const drawn = outerRadius(other, state) - (isMarker(other) ? EMPTY_EDGE : 0);
            return distanceTo([other.x, other.y], leader) >= drawn;
        })
    );
}
