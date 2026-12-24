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
 * Places the names of the map where there is room (REQ-MAP-012). It knows nothing of the page.
 */

import { isMarker, staysSingle, stepsBack } from '/js/starmap/starmap-crowding.js';
import { MARKER_RADIUS } from '/js/starmap/starmap-frame.js';
import { outerRadius } from '/js/starmap/starmap-rings.js';

/** @import { MapNode, MapSize } from '/js/starmap/starmap-frame.js' */
/** @import { SceneState } from '/js/starmap/starmap-scene.js' */

/**
 * A name on the map.
 *
 * @typedef {object} MapLabel
 * @property {string} id the node it names
 * @property {number} x where its anchor lies from the left in pixels
 * @property {number} y the middle of its line from the top in pixels
 * @property {'start' | 'middle' | 'end'} anchor which part of the text lies at `x`
 * @property {string} text the name, shortened where there is no room
 * @property {number | null} count how many places the body holds, shown after the name
 * @property {boolean} body whether it names a star, planet or moon
 * @property {boolean} selected whether it names the chosen object
 * @property {LabelBox} box the room it takes
 */

/** @typedef {[number, number, number, number]} LabelBox left, top, right and bottom in pixels */

/** The font sizes of the names in pixels. */
const FONT_SIZE = { body: 12.8, place: 11.2 };

/** The width of an average character as a share of the font size. */
const CHARACTER = 0.56;

/** The room for the number of places after a name, in pixels. */
const COUNT_WIDTH = 24;

/** The gap between the outermost ring of a node and its name, in pixels. */
const LABEL_GAP = 5;

/** The gap between a name and the edge of the map area, in pixels. */
const EDGE = 2;

/** What a name outside the map area costs; more than any overlap. */
const OUTSIDE = 5000;

/** Names of this order or below always show; the chosen object comes first. */
const ORDER = { selected: 0, body: 1, single: 2, other: 3 };

/** Matches the short code a Lagrange point's name begins with. */
const LAGRANGE_CODE = /^([A-Z]{3}-L\d)\b/;

/**
 * Shortens the name of a Lagrange point to its code.
 *
 * @param {string} name the name
 * @returns {string} the code, or the name as it is
 */
export function shortName(name) {
    return LAGRANGE_CODE.exec(name)?.[1] ?? name;
}

/**
 * Measures how much two boxes overlap.
 *
 * @param {LabelBox} a a box
 * @param {LabelBox} b another one
 * @returns {number} the shared area in square pixels
 */
function overlap(a, b) {
    return (
        Math.max(0, Math.min(a[2], b[2]) - Math.max(a[0], b[0])) *
        Math.max(0, Math.min(a[3], b[3]) - Math.max(a[1], b[1]))
    );
}

/**
 * Measures what a text costs at a spot.
 *
 * @param {LabelBox} box the spot
 * @param {LabelBox[]} taken what it should not cover
 * @param {MapSize} size the map area
 * @returns {number} the covered area in square pixels, and far more outside the map area
 */
function costOf(box, taken, { width, height }) {
    return (
        taken.reduce((sum, other) => sum + overlap(box, other), 0) +
        (box[0] < EDGE || box[1] < EDGE || box[2] > width - EDGE || box[3] > height - EDGE
            ? OUTSIDE
            : 0)
    );
}

/**
 * Finds the spot that covers the least.
 *
 * @template {{ box: LabelBox }} T
 * @param {T[]} spots the spots, the best place first
 * @param {LabelBox[]} taken what should not be covered
 * @param {MapSize} size the map area
 * @returns {T} the first of the cheapest spots
 */
export function leastCovered(spots, taken, size) {
    return spots
        .map((spot) => ({ spot, cost: costOf(spot.box, taken, size) }))
        .reduce((a, b) => (b.cost < a.cost ? b : a)).spot;
}

/**
 * Whether a layer takes the name of a place away.
 *
 * @param {MapNode} node the node
 * @param {Pick<SceneState, 'named' | 'selected'>} state the only places that keep a name, and the
 *     chosen object, which keeps its own
 * @returns {boolean} true for a place without a name
 */
function isUnnamed(node, { named, selected }) {
    return named !== null && isMarker(node) && node.id !== selected && !named.has(node.id);
}

/**
 * Lists the four spots of a name around its node.
 *
 * @param {MapNode} node the node
 * @param {string} text the name
 * @param {number} fontSize its font size
 * @param {number} outer the radius of the node with its rings
 * @returns {{ x: number, y: number, anchor: MapLabel['anchor'], text: string, box: LabelBox }[]} right,
 *     left, below and above
 */
function spotsAround(node, text, fontSize, outer) {
    const width = text.length * fontSize * CHARACTER + (node.count === null ? 0 : COUNT_WIDTH);
    const reach = outer + LABEL_GAP;
    const half = fontSize * 0.62;
    /** @type {[number, number, MapLabel['anchor'], number][]} */
    const spots = [
        [node.x + reach, node.y, 'start', node.x + reach],
        [node.x - reach, node.y, 'end', node.x - reach - width],
        [node.x, node.y + reach + half, 'middle', node.x - width / 2],
        [node.x, node.y - reach - half, 'middle', node.x - width / 2],
    ];
    return spots.map(([x, y, anchor, left]) => ({
        x,
        y,
        anchor,
        text,
        box: [left, y - half, left + width, y + half],
    }));
}

/**
 * Places the names of an arranged view right of their nodes and cuts what does not fit.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @param {number} width the room of a name in pixels
 * @param {SceneState} state the chosen object, the node the keyboard stands on and the only places
 *     that show a name
 * @returns {MapLabel[]} the names
 */
export function placeRowLabels(nodes, width, { selected, cursor, front, named }) {
    return nodes
        .filter(
            (node) => !stepsBack(node, front, selected) && !isUnnamed(node, { named, selected }),
        )
        .map((node) => {
            const body = !isMarker(node);
            const fontSize = body ? FONT_SIZE.body : FONT_SIZE.place;
            const outer = outerRadius(node, { selected, cursor });
            const room = width - (outer - MARKER_RADIUS) - (node.count === null ? 0 : COUNT_WIDTH);
            const most = Math.max(1, Math.floor(room / (fontSize * CHARACTER)));
            const text =
                node.name.length > most ? `${node.name.slice(0, most - 1).trim()}…` : node.name;
            const { x, y, box } = spotsAround(node, text, fontSize, outer)[0];
            return {
                id: node.id,
                x,
                y,
                anchor: 'start',
                text,
                box,
                count: node.count,
                body,
                selected: node.id === selected,
            };
        });
}

/**
 * Places the names of a level. The chosen object, the bodies and the places that stay single always
 * show theirs, shortened or over something else when there is no free spot; any other place shows it
 * only when there is one.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @param {MapSize} size the map area
 * @param {SceneState & { single: Set<string> }} state the chosen object, the node the keyboard stands
 *     on, the only places that show a name, and the objects that must stay single
 * @returns {MapLabel[]} the names
 */
export function placeLabels(nodes, size, { selected, cursor, single, front, named = null }) {
    /** @type {LabelBox[]} */
    const taken = nodes
        .filter((node) => !node.own)
        .map((node) => {
            const r = outerRadius(node, { selected, cursor });
            return [node.x - r, node.y - r, node.x + r, node.y + r];
        });
    const orderOf = (/** @type {MapNode} */ node) => {
        if (node.id === selected) return ORDER.selected;
        if (!isMarker(node)) return ORDER.body;
        return staysSingle(node, single) ? ORDER.single : ORDER.other;
    };
    /** @type {MapLabel[]} */
    const labels = [];
    const shown = nodes.filter(
        (node) =>
            !node.own &&
            node.type !== 'group' &&
            node.type !== 'system' &&
            !stepsBack(node, front, selected) &&
            !isUnnamed(node, { named, selected }),
    );
    for (const node of shown.sort((a, b) => orderOf(a) - orderOf(b))) {
        const body = !isMarker(node);
        const fontSize = body ? FONT_SIZE.body : FONT_SIZE.place;
        const outer = outerRadius(node, { selected, cursor });
        const free = [node.name, shortName(node.name)]
            .flatMap((text) => spotsAround(node, text, fontSize, outer))
            .find((spot) => costOf(spot.box, taken, size) < 1);
        const spot =
            free ||
            (orderOf(node) < ORDER.other
                ? leastCovered(
                      spotsAround(node, shortName(node.name), fontSize, outer),
                      taken,
                      size,
                  )
                : null);
        if (!spot) continue;
        taken.push(spot.box);
        const { x, y, anchor, text, box } = spot;
        labels.push({
            id: node.id,
            x,
            y,
            anchor,
            text,
            box,
            count: node.count,
            body,
            selected: node.id === selected,
        });
    }
    return labels;
}
