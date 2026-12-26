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
import { isSeen, markerBoxes, outerRadius } from '/js/starmap/starmap-rings.js';
import {
    clearance,
    hiddenArea,
    hiddenParts,
    isCut,
    LINE_OVER,
    roomCost,
} from '/js/starmap/starmap-room.js';

/** @import { MarkBox } from '/js/starmap/starmap-beside.js' */
/** @import { MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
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
 * @property {ScreenBox} box the room it takes
 */

/**
 * Where a name stood in a drawing, relative to the middle of its object.
 *
 * @typedef {object} KeptSpot
 * @property {string} text the name, or its short form
 * @property {MapLabel['anchor']} anchor the end of the text at its point
 * @property {number} across the point of the text to the right, in pixels
 * @property {number} down the point of the text down, in pixels
 * @property {number} outer the radius of the object with its rings
 * @property {number | null} place which of the spots beside the object it was, or null when it stood
 *     apart, joined by a line
 */

/** @typedef {Map<string, KeptSpot>} KeptSpots the spots of the names in a drawing, by object */

/**
 * What the names of a level go by from one drawing to the next.
 *
 * @typedef {object} NameState
 * @property {KeptSpots | null} kept the spots of the drawing before, or null for the first of a level
 * @property {boolean} moving whether the level is being moved, so that no name looks for a spot
 */

/**
 * A spot a name may take, with the box of its letters, the room it takes and its number beside the
 * object, which is null for one apart.
 *
 * @typedef {Pick<MapLabel, 'x' | 'y' | 'anchor' | 'text' | 'leader'> & { letters: ScreenBox, box: ScreenBox, place: number | null }} LabelSpot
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

/** How far from the edge and the buttons a name can surely move on with the map, in pixels. */
const ROOM_TO_MOVE = 28;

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
function marksOf(node, marks) {
    return marks.filter((mark) => mark.node === node).map(({ box }) => box);
}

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
 * Lists the spots of a name around its node. One that a badge or sign of the node is in the way of
 * lies beyond it.
 *
 * @param {MapNode} node the node
 * @param {string} text the name
 * @param {number} fontSize its font size
 * @param {number} outer the radius of the node with its rings
 * @param {ScreenBox[]} beside the boxes of its badges and signs
 * @returns {LabelSpot[]} right, left, below and above, then below and above to either side
 */
function spotsAround(node, text, fontSize, outer, beside) {
    const { width, half } = roomOf(node, text, fontSize);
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
    return spots.map(([x, y, anchor, from], place) => ({
        x,
        y,
        anchor,
        text,
        ...boxesOf(from, y, { width, half }),
        leader: null,
        place,
    }));
}

/**
 * Lists the spots of a name apart from its node, each with the line that joins them.
 *
 * @param {MapNode} node the node
 * @param {string} text the name
 * @param {number} fontSize its font size
 * @param {number} outer the radius of the node with its rings
 * @returns {LabelSpot[]} the nearest first
 */
function spotsWithLeader(node, text, fontSize, outer) {
    const room = roomOf(node, text, fontSize);
    return spotsApart(node, outer, room)
        .map(({ x, y, anchor, from }) => {
            const boxes = boxesOf(from, y, room);
            const leader = leaderTo(node, outer, boxes.letters);
            return { x, y, anchor, text, ...boxes, leader, place: null };
        })
        .filter(({ leader }) => leader !== null);
}

/**
 * Moves the spot a name had in the drawing before along with its object. It keeps its direction and its
 * distance from the outermost ring.
 *
 * @param {MapNode} node the node
 * @param {KeptSpot} last where the name stood
 * @param {number} fontSize its font size
 * @param {number} outer the radius of the node with its rings
 * @returns {LabelSpot} the spot
 */
function movedSpot(node, last, fontSize, outer) {
    const { text, anchor, across, down, place } = last;
    const reach = Math.hypot(across, down);
    const share = (reach + outer - last.outer) / reach;
    const [x, y] = [node.x + across * share, node.y + down * share];
    const room = roomOf(node, text, fontSize);
    const from = x - { start: 0, middle: room.width / 2, end: room.width }[anchor];
    const boxes = boxesOf(from, y, room);
    const leader = place === null ? leaderTo(node, outer, boxes.letters) : null;
    return { x, y, anchor, text, ...boxes, leader, place };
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
            const outer = Math.max(
                outerRadius(node, { selected, cursor }),
                ...marksOf(node, marks).map(([, , right]) => right - node.x),
            );
            const room = width - (outer - MARKER_RADIUS) - (node.count === null ? 0 : COUNT_WIDTH);
            const most = Math.max(1, Math.floor(room / (fontSize * CHARACTER)));
            const text =
                node.name.length > most ? `${node.name.slice(0, most - 1).trim()}…` : node.name;
            const x = node.x + outer + LABEL_GAP;
            return {
                id: node.id,
                x,
                y: node.y,
                anchor: 'start',
                text,
                count: node.count,
                body,
                selected: node.id === selected,
                leader: null,
                box: boxesOf(x, node.y, roomOf(node, text, fontSize)).box,
            };
        });
}

/**
 * Finds the spots that cost least.
 *
 * @param {LabelSpot[]} spots the spots
 * @param {(spot: LabelSpot) => number} costOf what a spot costs
 * @returns {LabelSpot[]} the cheapest, which all cost the same
 */
function cheapest(spots, costOf) {
    const costs = spots.map(costOf);
    const least = Math.min(...costs);
    return spots.filter((_, index) => costs[index] === least);
}

/**
 * What counts for the spots of a name.
 *
 * @typedef {object} SpotRules
 * @property {(spot: LabelSpot) => boolean} isGood whether a spot is free with a clear line
 * @property {(spot: LabelSpot) => boolean} isOpen whether no way of a layer runs through it
 * @property {(spot: LabelSpot) => boolean} isInSight whether it lies on the map and clear of the buttons
 * @property {(spot: LabelSpot) => number} costOf what one costs that is not good
 * @property {(spot: LabelSpot) => number} clearanceOf how far it is from the edge and the buttons
 */

/**
 * Finds the spot of the chosen object's name that can move on farthest with the level: a free one, with
 * the whole name before its short form and beside the object before apart. Where none is free, it is
 * one that covers least among those with room to move.
 *
 * @param {LabelSpot[]} near the spots beside the object
 * @param {LabelSpot[]} far those apart from it
 * @param {SpotRules} rules what counts for a spot
 * @param {string} name the whole name
 * @returns {LabelSpot} the spot
 */
function lastingSpot(near, far, { isGood, costOf, clearanceOf }, name) {
    const isWhole = (/** @type {LabelSpot} */ { text }) => text === name;
    const good = [near, far]
        .map((spots) => spots.filter(isGood))
        .flatMap((spots) => [spots.filter(isWhole), spots])
        .find((spots) => spots.length > 0);
    const all = [...near, ...far];
    const roomy = all.filter((spot) => clearanceOf(spot) >= ROOM_TO_MOVE);
    const best = good ?? (roomy.length > 0 ? cheapest(roomy, costOf) : all);
    return cheapest(best, (spot) => -clearanceOf(spot))[0];
}

/**
 * Finds the first good spot of a name, one that no way runs through before the others of the same
 * text. A way never shortens a name that has a good spot.
 *
 * @param {LabelSpot[]} spots the spots, those of the whole name first and the best place first
 * @param {SpotRules} rules what counts for a spot
 * @returns {LabelSpot | undefined} the spot, or undefined when none is good
 */
function firstGood(spots, { isGood, isOpen }) {
    const first = spots.find(isGood);
    if (!first || isOpen(first)) return first;
    return spots.find((spot) => spot.text === first.text && isOpen(spot) && isGood(spot)) ?? first;
}

/**
 * Chooses the spot of a name. While the level is moved it is the one the name had, or none; at rest it
 * is a free one beside the object, else the one it had, else a free one apart. At rest a name leaves
 * its spot beside the object when a way runs through it and another there is open. The chosen object's
 * name always gets one. While the level is moved it looks for another only when it is out of sight.
 *
 * @param {{ same: LabelSpot | null, beside: () => LabelSpot[], apart: () => LabelSpot[] }} spots the
 *     spot of the drawing before, and those beside the object and apart from it
 * @param {SpotRules} rules what counts for a spot
 * @param {{ still: boolean, isChosen: boolean, name: string }} state whether the level rests, whether
 *     the object is the chosen one, and its whole name
 * @returns {LabelSpot | null} the spot, or null for no name
 */
function chooseSpot({ same, beside, apart }, rules, { still, isChosen, name }) {
    const { isGood, isOpen, isInSight, costOf } = rules;
    const stays = same && isGood(same) ? same : null;
    if (!still) {
        if (stays || !isChosen) return stays;
        if (same && isInSight(same)) return same;
        return lastingSpot(beside(), apart(), rules, name);
    }
    const keeps = stays !== null && !stays.leader && stays.text === name;
    if (keeps && isOpen(stays)) return stays;
    const near = beside();
    const free = firstGood(near, rules) ?? stays;
    if (free) return keeps && !isOpen(free) ? stays : free;
    const far = apart();
    return firstGood(far, rules) ?? (isChosen ? cheapest([...near, ...far], costOf)[0] : null);
}

/**
 * Places the names of a level: the chosen object's first, then those of the bodies, of the places that
 * stay single and of the others. When nothing beside it is free, the name of a body or of the chosen
 * object stands apart, joined by a line. A name without a free spot is shortened or left out. Only the
 * chosen object's always shows; without a free spot it stands where it covers least. Among the free
 * spots of the same text one that no way runs through comes first.
 *
 * While the level is moved, a name stays where it stands beside its object, or is left out once it no
 * longer fits there; only the chosen object's looks for another spot, once it is out of sight.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @param {MapSize} size the map area
 * @param {SceneState & { single: Set<string> }} state the chosen object, the node the keyboard stands
 *     on, the only places that show a name, and the objects that must stay single
 * @param {{ marks: MarkBox[], ways: ScreenPoint[][] }} drawn the room of the badges and signs beside
 *     the nodes, and the lines of the ways
 * @param {NameState} before the names of the drawing before
 * @returns {{ labels: MapLabel[], kept: KeptSpots }} the names and their spots
 */
export function placeLabels(
    nodes,
    size,
    { selected, cursor, single, front, named },
    { marks, ways },
    before,
) {
    const marked = marks.map(({ box }) => box);
    const taken = [...markerBoxes(nodes, { selected, cursor }).map(({ box }) => box), ...marked];
    const orderOf = (/** @type {MapNode} */ node) => {
        if (node.id === selected) return ORDER.selected;
        if (!isMarker(node)) return ORDER.body;
        return staysSingle(node, single) ? ORDER.single : ORDER.other;
    };
    const fit = roomCost(size, taken);
    const boxes = [...marked, ...hiddenParts(size)];
    /** @type {MapLeader[]} */
    const lines = [];
    const around = { nodes, boxes, lines, state: { selected, cursor }, size };
    /** @type {MapLabel[]} */
    const labels = [];
    /** @type {KeptSpots} */
    const kept = new Map();
    const still = !before.moving || before.kept === null;
    const wasShown = (/** @type {MapNode} */ { id }) => Number(before.kept?.has(id) ?? false);
    const isFree = (/** @type {LabelSpot} */ { box }) =>
        fit(box) < 1 && !lines.some((line) => runsThrough(line, box));
    const shown = nodes.filter(
        (node) =>
            !node.own &&
            node.type !== 'group' &&
            node.type !== 'system' &&
            !stepsBack(node, front, selected) &&
            !isUnnamed(node, { named, selected }) &&
            (node.id === selected || isSeen(node, { selected, cursor }, size)),
    );
    shown.sort((a, b) => orderOf(a) - orderOf(b) || wasShown(b) - wasShown(a));
    for (const node of shown) {
        const body = !isMarker(node);
        const fontSize = body ? FONT_SIZE.body : FONT_SIZE.place;
        const outer = outerRadius(node, { selected, cursor });
        const isChosen = node.id === selected;
        const texts = [...new Set([node.name, shortName(node.name)])];
        const mayStandApart = body || isChosen;
        const isClear = (/** @type {LabelSpot} */ { leader, letters }) =>
            !leader || (mayStandApart && leadsHome(leader, node, letters, around));
        const own = marksOf(node, marks);
        const beside = (/** @type {string} */ text) =>
            spotsAround(node, text, fontSize, outer, own);
        const last = before.kept?.get(node.id);
        const spotOf = (/** @type {KeptSpot} */ kept) =>
            still && kept.place !== null
                ? beside(kept.text)[kept.place]
                : movedSpot(node, kept, fontSize, outer);
        const spot = chooseSpot(
            {
                same: last && texts.includes(last.text) ? spotOf(last) : null,
                beside: () => texts.flatMap(beside),
                apart: () =>
                    mayStandApart
                        ? texts.flatMap((text) => spotsWithLeader(node, text, fontSize, outer))
                        : [],
            },
            {
                isGood: (one) => isFree(one) && isClear(one),
                isOpen: ({ box }) => !ways.some((way) => runsThrough(way, box)),
                isInSight: ({ box }) => !isCut(size, box),
                clearanceOf: ({ box }) => clearance(size, box),
                costOf: (one) =>
                    fit(one.box) + hiddenArea(size, one.box) + (isClear(one) ? 0 : LINE_OVER),
            },
            { still, isChosen, name: node.name },
        );
        if (!spot) continue;
        taken.push(spot.box);
        boxes.push(spot.box);
        if (spot.leader) lines.push(spot.leader);
        const { x, y, anchor, text, leader, place } = spot;
        const [across, down] = [x - node.x, y - node.y];
        kept.set(node.id, { text, anchor, across, down, outer, place });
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
            box: spot.box,
        });
    }
    return { labels, kept };
}
