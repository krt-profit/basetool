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
 * Keeps crowded markers apart (REQ-MAP-012): places that overlap become a group, and the markers
 * that must stay single are pushed aside from each other and from the bodies. It knows nothing of
 * the page.
 */

import { MARKER_RADIUS } from '/js/starmap/starmap-frame.js';

/** @import { MapNode, MapSize } from '/js/starmap/starmap-frame.js' */

/** The kinds of places that are never grouped. */
const SINGLE_KINDS = new Set(['LANDING_ZONE', 'GATEWAY', 'STATION']);

/** The radius of a group. */
const GROUP_RADIUS = 12.5;

/** How near two places join a group and how far apart the markers stand, in pixels. */
const DISTANCES = { mouse: { join: 23, apart: 24 }, touch: { join: 27, apart: 27 } };

/** How often the markers are pushed apart before what is left stays as it is. */
const ROUNDS = 14;

/** The angle that spreads markers of one spot evenly, in radians. */
const GOLDEN_ANGLE = 2.4;

/** How far a marker moves before a line shows its true spot, in pixels. */
const LEADER_FROM = 6;

/**
 * Whether a place keeps a marker of its own.
 *
 * @param {MapNode} node the node
 * @param {Set<string>} single the objects that must stay single
 * @returns {boolean} true for a landing zone, gateway or station and for a kept object
 */
export function staysSingle(node, single) {
    return SINGLE_KINDS.has(node.kind) || single.has(node.id);
}

/**
 * Joins places that overlap into groups.
 *
 * @param {MapNode[]} nodes the nodes of a level
 * @param {MapSize} size the map area
 * @param {Set<string>} single the objects that must stay single
 * @returns {MapNode[]} the nodes with groups in place of the places they hold
 */
export function groupPlaces(nodes, size, single) {
    const { join } = size.touch ? DISTANCES.touch : DISTANCES.mouse;
    /** @type {{ first: MapNode, ids: string[] }[]} */
    const groups = [];
    /** @type {MapNode[]} */
    const others = [];
    for (const node of nodes) {
        if (node.type !== 'place' || staysSingle(node, single)) {
            others.push(node);
            continue;
        }
        const near = groups.find(
            ({ first }) => Math.hypot(first.x - node.x, first.y - node.y) < join,
        );
        if (near) near.ids.push(node.id);
        else groups.push({ first: node, ids: [node.id] });
    }
    return [
        ...others,
        ...groups.map(({ first, ids }) =>
            ids.length === 1
                ? first
                : /** @type {MapNode} */ ({
                      ...first,
                      type: 'group',
                      r: GROUP_RADIUS,
                      kind: '',
                      symbol: '',
                      members: ids,
                  }),
        ),
    ];
}

/**
 * Pushes markers aside until none overlaps another or a body, as far as the rounds allow. A marker
 * that moved keeps its true spot in `from`.
 *
 * @param {MapNode[]} nodes the nodes
 * @param {MapSize} size the map area
 * @returns {MapNode[]} the nodes at their final places
 */
export function pushApart(nodes, size) {
    const { apart } = size.touch ? DISTANCES.touch : DISTANCES.mouse;
    const bodies = nodes.filter((node) => !isMarker(node) && !node.own);
    const markers = nodes.filter(isMarker).map((node) => ({ node, x: node.x, y: node.y }));
    for (let round = 0; round < ROUNDS; round++) {
        let moved = false;
        markers.forEach((marker, index) => {
            for (const other of markers.slice(index + 1)) {
                moved = push(marker, other, apart, index) || moved;
            }
            for (const body of bodies) {
                moved = push(marker, body, body.r + apart / 2, index) || moved;
            }
        });
        if (!moved) break;
    }
    const placed = new Map(
        markers.map(({ node, x, y }) => {
            const aside = Math.hypot(x - node.x, y - node.y) > LEADER_FROM;
            return [node, { ...node, x, y, from: aside ? [node.x, node.y] : null }];
        }),
    );
    return nodes.map((node) => /** @type {MapNode} */ (placed.get(node) ?? node));
}

/**
 * Whether a node is a place or a group.
 *
 * @param {MapNode} node the node
 * @returns {boolean} true for a marker that may be pushed aside
 */
export function isMarker(node) {
    return node.type === 'place' || node.type === 'group';
}

/**
 * Whether a place steps back behind those a layer brings forward.
 *
 * @param {MapNode} node the node
 * @param {Set<string> | null} front the only places in front, or null when none steps back
 * @param {string | null} selected the chosen object, which never steps back
 * @returns {boolean} true for a place or group with nothing in front
 */
export function stepsBack(node, front, selected) {
    if (front === null || !isMarker(node) || node.id === selected) return false;
    return ![node.id, ...node.members].some((id) => front.has(id));
}

/**
 * Pushes a marker away from a body, or two markers away from each other.
 *
 * @param {{ x: number, y: number }} marker the marker, which moves
 * @param {{ x: number, y: number } & Partial<MapNode>} other the body, which stays, or another marker,
 *     which moves as well
 * @param {number} least how far apart their centres must be
 * @param {number} turn picks a direction when both stand on one spot
 * @returns {boolean} whether anything moved
 */
function push(marker, other, least, turn) {
    const [dx, dy] = [marker.x - other.x, marker.y - other.y];
    const distance = Math.hypot(dx, dy);
    if (distance >= least) return false;
    const angle = turn * GOLDEN_ANGLE;
    const away =
        distance < 0.01 ? [Math.cos(angle), Math.sin(angle)] : [dx / distance, dy / distance];
    const fixed = other.type !== undefined;
    const step = (least - distance) * (fixed ? 1 : 0.5);
    marker.x += away[0] * step;
    marker.y += away[1] * step;
    if (!fixed) {
        other.x -= away[0] * step;
        other.y -= away[1] * step;
    }
    return true;
}

/**
 * Finds the node a tap or click takes: the one it hits, else the nearest marker within reach.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @param {number} x from the left in pixels
 * @param {number} y from the top in pixels
 * @returns {MapNode | null} the node, or null for the empty map
 */
export function nodeAt(nodes, x, y) {
    /** @type {{ node: MapNode, distance: number } | null} */
    let best = null;
    for (const node of nodes) {
        if (node.own) continue;
        const inside = Math.hypot(node.x - x, node.y - y) - node.r;
        const distance = isMarker(node) ? inside + MARKER_RADIUS : Math.max(0, inside);
        if (inside < MARKER_RADIUS && (!best || distance < best.distance))
            best = { node, distance };
    }
    return best && best.node;
}
