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
import { leaderTo, leadsHome, spotsApart } from '/js/starmap/starmap-leaders.js';
import { runsThrough } from '/js/starmap/starmap-lines.js';
import { isSeen, nodeBox, outerRadius } from '/js/starmap/starmap-rings.js';
import { roomCost } from '/js/starmap/starmap-room.js';

/** @import { MapNode, MapSize } from '/js/starmap/starmap-frame.js' */
/** @import { MapLeader } from '/js/starmap/starmap-leaders.js' */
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
 * @property {MapLeader | null} leader the line to its object when it stands apart, else null
 */

/**
 * A spot a name may take, with the box of its letters and the room it takes.
 *
 * @typedef {Pick<MapLabel, 'x' | 'y' | 'anchor' | 'text' | 'leader'> & { letters: ScreenBox, box: ScreenBox }} LabelSpot
 */

/** The font sizes of the names in pixels. */
const FONT_SIZE = { body: 12.8, place: 11.2 };

/** The width of an average character as a share of the font size. */
const CHARACTER = 0.56;

/** The room for the number of places after a name, in pixels. */
const COUNT_WIDTH = 24;

/** The gap between the outermost ring or the signs of a node and its name, in pixels. */
const LABEL_GAP = 5;

/** The room at both ends of a name, so that a wide one does not touch what is beside it, in pixels. */
const END_ROOM = 4;

/** What a line over something else costs the chosen name, as covered square pixels. */
const LINE_OVER = 60;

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

/** @typedef {Map<MapNode, ScreenBox>} SignBoxes the boxes of the signs beside their nodes */

/**
 * Measures a name with the number after it.
 *
 * @param {MapNode} node the node
 * @param {string} text the name
 * @param {number} fontSize its font size
 * @returns {{ width: number, half: number }} its width and half its height in pixels
 */
function roomOf(node, text, fontSize) {
    return {
        width: text.length * fontSize * CHARACTER + (node.count === null ? 0 : COUNT_WIDTH),
        half: fontSize * 0.62,
    };
}

/**
 * Boxes a name.
 *
 * @param {number} from its left edge
 * @param {number} y its middle line
 * @param {{ width: number, half: number }} room its width and half its height in pixels
 * @returns {{ letters: ScreenBox, box: ScreenBox }} the box of its letters and the room it takes
 */
function boxesOf(from, y, { width, half }) {
    return {
        letters: [from, y - half, from + width, y + half],
        box: [from - END_ROOM, y - half, from + width + END_ROOM, y + half],
    };
}

/**
 * Lists the spots of a name around its node. One that the signs of the node are in the way of
 * lies beyond them.
 *
 * @param {MapNode} node the node
 * @param {string} text the name
 * @param {number} fontSize its font size
 * @param {number} outer the radius of the node with its rings
 * @param {ScreenBox} [signs] the box of its signs
 * @returns {LabelSpot[]} right, left, below and above, then below and above to either side
 */
function spotsAround(node, text, fontSize, outer, signs) {
    const { width, half } = roomOf(node, text, fontSize);
    const { x: middle, y: line } = node;
    const inLine = signs && signs[1] < line + half && signs[3] > line - half;
    const inColumn = signs && signs[0] < middle + width / 2 && signs[2] > middle - width / 2;
    const reach = (/** @type {number} */ past) => Math.max(outer, past) + LABEL_GAP;
    const right = middle + reach(inLine ? signs[2] - middle : 0);
    const left = middle - reach(inLine ? middle - signs[0] : 0);
    const below = line + reach(inColumn ? signs[3] - line : 0) + half;
    const above = line - reach(inColumn ? line - signs[1] : 0) - half;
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
        ...boxesOf(from, y, { width, half }),
        leader: null,
    }));
}

/**
 * Lists the spots of a name apart from its node, each with the line that joins them where one is
 * needed.
 *
 * @param {MapNode} node the node
 * @param {string} text the name
 * @param {number} fontSize its font size
 * @param {number} outer the radius of the node with its rings
 * @returns {LabelSpot[]} the nearest first
 */
function spotsWithLeader(node, text, fontSize, outer) {
    const room = roomOf(node, text, fontSize);
    return spotsApart(node, outer, room).map(({ x, y, anchor, from }) => {
        const boxes = boxesOf(from, y, room);
        return { x, y, anchor, text, ...boxes, leader: leaderTo(node, outer, boxes.letters) };
    });
}

/**
 * Places the names of an arranged view right of their nodes and signs and cuts what does not fit.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @param {number} width the room of a name in pixels
 * @param {SceneState} state the chosen object, the node the keyboard stands on and the only places
 *     that show a name
 * @param {SignBoxes} signs the boxes of the signs
 * @returns {MapLabel[]} the names
 */
export function placeRowLabels(nodes, width, { selected, cursor, front }, signs) {
    return nodes
        .filter((node) => !stepsBack(node, front, selected))
        .map((node) => {
            const body = !isMarker(node);
            const fontSize = body ? FONT_SIZE.body : FONT_SIZE.place;
            const outer = Math.max(
                outerRadius(node, { selected, cursor }),
                (signs.get(node)?.[2] ?? node.x) - node.x,
            );
            const room = width - (outer - MARKER_RADIUS) - (node.count === null ? 0 : COUNT_WIDTH);
            const most = Math.max(1, Math.floor(room / (fontSize * CHARACTER)));
            return {
                id: node.id,
                x: node.x + outer + LABEL_GAP,
                y: node.y,
                anchor: 'start',
                text:
                    node.name.length > most ? `${node.name.slice(0, most - 1).trim()}…` : node.name,
                count: node.count,
                body,
                selected: node.id === selected,
                leader: null,
            };
        });
}

/**
 * Finds the spot that costs least.
 *
 * @param {LabelSpot[]} spots the spots, at least one
 * @param {(spot: LabelSpot) => number} costOf what a spot costs
 * @returns {LabelSpot} the first of the cheapest
 */
function cheapest(spots, costOf) {
    const costs = spots.map(costOf);
    return spots[costs.indexOf(Math.min(...costs))];
}

/**
 * Places the names of a level: the chosen object's first, then those of the bodies, of the places that
 * stay single and of the others. When nothing beside it is free, the name of a body or of the chosen
 * object stands apart, joined by a line. A name without a free spot is shortened or left out. Only the
 * chosen object's always shows, else where it covers least.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @param {MapSize} size the map area
 * @param {SceneState & { single: Set<string> }} state the chosen object, the node the keyboard stands
 *     on, the only places that show a name, and the objects that must stay single
 * @param {SignBoxes} signs the boxes of the signs
 * @returns {MapLabel[]} the names
 */
export function placeLabels(nodes, size, { selected, cursor, single, front }, signs) {
    const taken = [
        ...nodes.filter(({ own }) => !own).map((node) => nodeBox(node, { selected, cursor })),
        ...signs.values(),
    ];
    const orderOf = (/** @type {MapNode} */ node) => {
        if (node.id === selected) return ORDER.selected;
        if (!isMarker(node)) return ORDER.body;
        return staysSingle(node, single) ? ORDER.single : ORDER.other;
    };
    const fit = roomCost(size, taken);
    const boxes = [...signs.values(), ...(size.covered ?? [])];
    /** @type {MapLeader[]} */
    const lines = [];
    const around = { nodes, boxes, lines, state: { selected, cursor }, size };
    /** @type {MapLabel[]} */
    const labels = [];
    const isFree = (/** @type {LabelSpot} */ { box }) =>
        fit(box) < 1 && !lines.some((line) => runsThrough(line, box));
    const named = nodes.filter(
        (node) =>
            !node.own &&
            node.type !== 'group' &&
            node.type !== 'system' &&
            !stepsBack(node, front, selected) &&
            (node.id === selected || isSeen(node, { selected, cursor }, size)),
    );
    for (const node of named.sort((a, b) => orderOf(a) - orderOf(b))) {
        const body = !isMarker(node);
        const fontSize = body ? FONT_SIZE.body : FONT_SIZE.place;
        const outer = outerRadius(node, { selected, cursor });
        const isChosen = node.id === selected;
        const texts = [...new Set([node.name, shortName(node.name)])];
        const beside = texts.flatMap((text) =>
            spotsAround(node, text, fontSize, outer, signs.get(node)),
        );
        const besideIt = beside.find(isFree);
        const apart =
            !besideIt && (body || isChosen)
                ? texts.flatMap((text) => spotsWithLeader(node, text, fontSize, outer))
                : [];
        const isClear = (/** @type {LabelSpot} */ { leader, letters }) =>
            leadsHome(leader, node, letters, around);
        const costOf = (/** @type {LabelSpot} */ one) =>
            fit(one.box) + (one.leader && !isClear(one) ? LINE_OVER : 0);
        const spot =
            besideIt ??
            apart.find((one) => isFree(one) && isClear(one)) ??
            (isChosen ? cheapest([...beside, ...apart], costOf) : null);
        if (!spot) continue;
        taken.push(spot.box);
        boxes.push(spot.box);
        if (spot.leader) lines.push(spot.leader);
        const { x, y, anchor, text, leader } = spot;
        labels.push({
            id: node.id,
            x,
            y,
            anchor,
            text,
            count: node.count,
            body,
            selected: isChosen,
            leader,
        });
    }
    return labels;
}
