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

import { runsThrough } from '/js/starmap/starmap-courses.js';
import { isMarker, staysSingle, stepsBack } from '/js/starmap/starmap-crowding.js';
import { MARKER_RADIUS } from '/js/starmap/starmap-frame.js';
import { markerBoxes, outerRadius } from '/js/starmap/starmap-rings.js';
import { leastCovered, roomCost } from '/js/starmap/starmap-room.js';

/** @import { MarkBox } from '/js/starmap/starmap-beside.js' */
/** @import { MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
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
 * @property {ScreenBox} box the room it takes
 */

/** The font sizes of the names in pixels. */
const FONT_SIZE = { body: 12.8, place: 11.2 };

/** The width of an average character as a share of the font size. */
const CHARACTER = 0.56;

/** The room for the number of places after a name, in pixels. */
const COUNT_WIDTH = 24;

/** The gap between the outermost ring or the marks of a node and its name, in pixels. */
const LABEL_GAP = 5;

/** The room at both ends of a name, so that a wide one does not touch what is beside it, in pixels. */
const END_ROOM = 4;

/** How far the name of the chosen object moves away from it to find a free spot, in pixels. */
const CHOSEN_STEPS = [0, 8, 16, 24, 32, 40, 48];

/** The order in which the names take their spots. */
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
 * Finds what stands beside a node.
 *
 * @param {MapNode} node the node
 * @param {MarkBox[]} marks the room of the badges and signs
 * @returns {ScreenBox[]} the boxes of its own ones
 */
function boxesOf(node, marks) {
    return marks.filter((mark) => mark.node === node).map(({ box }) => box);
}

/**
 * Lists the spots of a name around its node. One that a badge or sign of the node is in the way of
 * lies beyond it.
 *
 * @param {MapNode} node the node
 * @param {string} text the name
 * @param {number} fontSize its font size
 * @param {number} outer the radius of the node with its rings
 * @param {ScreenBox[]} beside the boxes of its badges and signs
 * @returns {{ x: number, y: number, anchor: MapLabel['anchor'], text: string, box: ScreenBox }[]} right,
 *     left, below and above, then below and above to either side
 */
function spotsAround(node, text, fontSize, outer, beside) {
    const width = text.length * fontSize * CHARACTER + (node.count === null ? 0 : COUNT_WIDTH);
    const half = fontSize * 0.62;
    const { x: middle, y: line } = node;
    const inLine = beside.filter(([, top, , bottom]) => top < line + half && bottom > line - half);
    const inColumn = beside.filter(
        ([from, , to]) => from < middle + width / 2 && to > middle - width / 2,
    );
    const reach = (/** @type {number[]} */ ...past) => Math.max(outer, ...past) + LABEL_GAP;
    const right = middle + reach(...inLine.map(([, , to]) => to - middle));
    const left = middle - reach(...inLine.map(([from]) => middle - from));
    const below = line + reach(...inColumn.map(([, , , bottom]) => bottom - line)) + half;
    const above = line - reach(...inColumn.map(([, top]) => line - top)) - half;
    /** @type {[number, number, MapLabel['anchor'], number][]} */
    const spots = [
        [right, line, 'start', right],
        [left, line, 'end', left - width],
        [middle, below, 'middle', middle - width / 2],
        [middle, above, 'middle', middle - width / 2],
        [middle, below, 'start', middle],
        [middle, below, 'end', middle - width],
        [middle, above, 'start', middle],
        [middle, above, 'end', middle - width],
    ];
    return spots.map(([x, y, anchor, from]) => ({
        x,
        y,
        anchor,
        text,
        box: [from - END_ROOM, y - half, from + width + END_ROOM, y + half],
    }));
}

/**
 * Places the names of an arranged view right of their nodes and marks and cuts what does not fit.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @param {number} width the room of a name in pixels
 * @param {SceneState} state the chosen object, the node the keyboard stands on and the only places
 *     that show a name
 * @param {MarkBox[]} marks the room of the badges and signs beside the nodes
 * @returns {MapLabel[]} the names
 */
export function placeRowLabels(nodes, width, { selected, cursor, front, named }, marks) {
    return nodes
        .filter(
            (node) => !stepsBack(node, front, selected) && !isUnnamed(node, { named, selected }),
        )
        .map((node) => {
            const body = !isMarker(node);
            const fontSize = body ? FONT_SIZE.body : FONT_SIZE.place;
            const beside = boxesOf(node, marks);
            const outer = Math.max(
                outerRadius(node, { selected, cursor }),
                ...beside.map(([, , right]) => right - node.x),
            );
            const room = width - (outer - MARKER_RADIUS) - (node.count === null ? 0 : COUNT_WIDTH);
            const most = Math.max(1, Math.floor(room / (fontSize * CHARACTER)));
            const text =
                node.name.length > most ? `${node.name.slice(0, most - 1).trim()}…` : node.name;
            const { x, y, box } = spotsAround(node, text, fontSize, outer, beside)[0];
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
 * Places the names of a level: the chosen object's first, then those of the bodies, of the places that
 * stay single and of the others. A name without a free spot is shortened or left out. Only the chosen
 * object's always shows: farther away from it when nothing nearer is free, else where it covers least.
 * Among the free spots equally near one that no way runs through comes first.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @param {MapSize} size the map area
 * @param {SceneState & { single: Set<string> }} state the chosen object, the node the keyboard stands
 *     on, the only places that show a name, and the objects that must stay single
 * @param {{ marks: MarkBox[], lines: ScreenPoint[][] }} around the room of the badges and signs
 *     beside the nodes, and the lines of the ways
 * @returns {MapLabel[]} the names
 */
export function placeLabels(
    nodes,
    size,
    { selected, cursor, single, front, named },
    { marks, lines },
) {
    const taken = [
        ...markerBoxes(nodes, { selected, cursor }).map(({ box }) => box),
        ...marks.map(({ box }) => box),
    ];
    const orderOf = (/** @type {MapNode} */ node) => {
        if (node.id === selected) return ORDER.selected;
        if (!isMarker(node)) return ORDER.body;
        return staysSingle(node, single) ? ORDER.single : ORDER.other;
    };
    const fit = roomCost(size, taken);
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
        const beside = boxesOf(node, marks);
        const isChosen = node.id === selected;
        const rounds = (isChosen ? CHOSEN_STEPS : [0]).map((step) =>
            [node.name, shortName(node.name)].flatMap((text) =>
                spotsAround(node, text, fontSize, outer + step, beside),
            ),
        );
        const free = rounds
            .map((spots) => spots.filter(({ box }) => fit(box) < 1))
            .find((spots) => spots.length > 0);
        const spot = free
            ? (free.find(({ box }) => !lines.some((line) => runsThrough(line, box))) ?? free[0])
            : isChosen
              ? leastCovered(rounds.flat(), fit)
              : null;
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
            selected: isChosen,
        });
    }
    return labels;
}
