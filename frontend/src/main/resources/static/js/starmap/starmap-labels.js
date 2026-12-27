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
import { leaderTo, spotsApart } from '/js/starmap/starmap-leaders.js';
import { NameRoom } from '/js/starmap/starmap-name-room.js';
import {
    mayShow,
    rememberMissing,
    shownSince,
    staysForNow,
} from '/js/starmap/starmap-name-times.js';
import { isSeen, outerRadius } from '/js/starmap/starmap-rings.js';
import { countText } from '/js/starmap/starmap-text.js';

/** @import { MarkBox } from '/js/starmap/starmap-beside.js' */
/** @import { MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { MapLeader } from '/js/starmap/starmap-leaders.js' */
/** @import { KeptSpot, KeptSpots, NameState } from '/js/starmap/starmap-name-times.js' */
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

/** How far the middle lines of a system's name and number lie below its edge, in pixels. */
const SYSTEM_LINES = { name: 14, count: 30 };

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
 * Measures a line of text.
 *
 * @param {string} text the text
 * @param {number} fontSize its font size
 * @returns {{ width: number, half: number }} its width and half its height in pixels
 */
function textRoom(text, fontSize) {
    return { width: text.length * fontSize * CHARACTER, half: fontSize * 0.62 };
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
    const { width, half } = textRoom(text, fontSize);
    return { width: width + (node.count === null ? 0 : COUNT_WIDTH), half };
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
 * Places the name of a system of the overview below it, and the number of its places below the name.
 *
 * @param {MapNode} node the system
 * @returns {Record<'name' | 'count', { text: string, y: number, box: ScreenBox }>} the two texts, whose
 *     middle lies below that of the system, with the middle of their lines and the room they take
 */
export function systemTexts(node) {
    const line = (
        /** @type {string} */ text,
        /** @type {number} */ fontSize,
        /** @type {number} */ below,
    ) => {
        const y = node.y + node.r + below;
        const room = textRoom(text, fontSize);
        return { text, y, box: boxesOf(node.x - room.width / 2, y, room).box };
    };
    return {
        name: line(node.name, FONT_SIZE.body, SYSTEM_LINES.name),
        count: line(
            countText('place', 'places', node.count ?? 0),
            FONT_SIZE.place,
            SYSTEM_LINES.count,
        ),
    };
}

/**
 * Lists the room of the texts below the systems of the overview.
 *
 * @param {MapNode[]} nodes the nodes on screen
 * @returns {ScreenBox[]} the boxes of their names and numbers, none on another level
 */
export function systemTextBoxes(nodes) {
    return nodes
        .filter(({ type }) => type === 'system')
        .flatMap((node) => Object.values(systemTexts(node)).map(({ box }) => box));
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
 * What a name may choose from.
 *
 * @typedef {object} NameChoice
 * @property {MapNode} node the node of the name
 * @property {KeptSpot | undefined} last the name in the drawing before
 * @property {LabelSpot | null} same the spot it had then, or null without one
 * @property {() => LabelSpot[]} beside lists the spots beside the object
 * @property {() => LabelSpot[]} apart lists those apart from it
 */

/**
 * Chooses the spot of a name at rest: a free one beside the object, else the one it had, else a free
 * one apart. It leaves its spot beside the object when a way runs through it and another there is
 * open. The chosen object's name always gets one.
 *
 * @param {NameChoice} choice what it may choose from
 * @param {NameRoom} room what lies on the map
 * @param {boolean} isChosen whether the object is the chosen one
 * @returns {LabelSpot | null} the spot, or null for no name
 */
function restingSpot({ node, same, beside, apart }, room, isChosen) {
    const stays = same && room.isGood(node, same) ? same : null;
    const keeps = stays !== null && !stays.leader && stays.text === node.name;
    if (keeps && room.isOpen(stays)) return stays;
    const near = beside();
    const free = firstGood(node, near, room) ?? stays;
    if (free) return keeps && !room.isOpen(free) ? stays : free;
    const far = apart();
    const good = firstGood(node, far, room);
    if (good || !isChosen) return good ?? null;
    return cheapest([...near, ...far], (spot) => room.costOf(node, spot))[0];
}

/**
 * Finds the spot of the chosen object's name that can move on farthest with the level: a free one, with
 * the whole name before its short form and beside the object before apart. Where none is free, it is
 * one that covers least among those with room to move.
 *
 * @param {NameChoice} choice what it may choose from
 * @param {NameRoom} room what lies on the map
 * @returns {LabelSpot} the spot
 */
function lastingSpot({ node, beside, apart }, room) {
    const isWhole = (/** @type {LabelSpot} */ { text }) => text === node.name;
    const [near, far] = [beside(), apart()];
    const good = [near, far]
        .map((spots) => spots.filter((spot) => room.isGood(node, spot)))
        .flatMap((spots) => [spots.filter(isWhole), spots])
        .find((spots) => spots.length > 0);
    const all = [...near, ...far];
    const roomy = all.filter((spot) => room.clearanceOf(spot) >= ROOM_TO_MOVE);
    const costOf = (/** @type {LabelSpot} */ spot) => room.costOf(node, spot);
    const best = good ?? (roomy.length > 0 ? cheapest(roomy, costOf) : all);
    return cheapest(best, (spot) => -room.clearanceOf(spot))[0];
}

/**
 * Finds the first good spot of a name, one that no way runs through before the others of the same
 * text. A way never shortens a name that has a good spot.
 *
 * @param {MapNode} node the node of the name
 * @param {LabelSpot[]} spots the spots, those of the whole name first and the best place first
 * @param {NameRoom} room what lies on the map
 * @returns {LabelSpot | undefined} the spot, or undefined when none is good
 */
function firstGood(node, spots, room) {
    const isGood = (/** @type {LabelSpot} */ spot) => room.isGood(node, spot);
    const first = spots.find(isGood);
    if (!first || room.isOpen(first)) return first;
    return (
        spots.find((spot) => spot.text === first.text && room.isOpen(spot) && isGood(spot)) ?? first
    );
}

/**
 * Finds the spot of a name while the level is moved: the one it has, or none. The name of a body may
 * lie over marks there, and one that has just come back goes only for another name or when it would read
 * as that of another body. The chosen object's name always shows, and looks for another spot once it is
 * out of sight.
 *
 * @param {NameChoice} choice what it may choose from
 * @param {NameRoom} room what lies on the map
 * @param {{ isChosen: boolean, now: number }} state whether the object is the chosen one, and the time
 * @returns {LabelSpot | null} the spot, or null for no name
 */
function movingSpot(choice, room, { isChosen, now }) {
    const { node, last, same } = choice;
    if (isChosen) return same && room.isInSight(same) ? same : lastingSpot(choice, room);
    const body = !isMarker(node);
    if (!same || !last || !mayShow(last, body, now)) return null;
    if (!body) return room.isGood(node, same) ? same : null;
    if (room.misleads(node, same)) return null;
    const stands = staysForNow(last, now)
        ? !room.isOnName(same)
        : room.isGoodAboveMarks(node, same);
    return stands ? same : null;
}

/**
 * Collects what a name may choose from.
 *
 * @param {MapNode} node the node
 * @param {KeptSpot | undefined} last the name in the drawing before
 * @param {number} outer the radius of the node with its rings
 * @param {ScreenBox[]} own the boxes of its badges and signs
 * @param {{ room: NameRoom, still: boolean }} drawing what lies on the map, and whether the level rests
 * @returns {NameChoice} the choice
 */
function choiceOf(node, last, outer, own, { room, still }) {
    const fontSize = isMarker(node) ? FONT_SIZE.place : FONT_SIZE.body;
    const texts = [...new Set([node.name, shortName(node.name)])];
    const beside = (/** @type {string} */ text) => spotsAround(node, text, fontSize, outer, own);
    const spotOf = (/** @type {KeptSpot} */ kept) =>
        still && kept.place !== null
            ? beside(kept.text)[kept.place]
            : movedSpot(node, kept, fontSize, outer);
    return {
        node,
        last,
        same: last && texts.includes(last.text) ? spotOf(last) : null,
        beside: () => texts.flatMap(beside),
        apart: () =>
            room.mayStandApart(node)
                ? texts.flatMap((text) => spotsWithLeader(node, text, fontSize, outer))
                : [],
    };
}

/**
 * Orders the names by who chooses first: the chosen object, the bodies, the places that stay single,
 * the others. Of the same rank those come first that can stay where they stand. While the level is
 * moved the names on show come before all that were left out.
 *
 * @template {NameChoice} T
 * @param {T[]} choices the names
 * @param {NameRoom} room what lies on the map
 * @param {{ selected: string | null, single: Set<string>, still: boolean }} state the chosen object, the
 *     objects that must stay single, and whether the level rests
 * @returns {T[]} the names in their order
 */
function inTurn(choices, room, { selected, single, still }) {
    const rankOf = (/** @type {MapNode} */ node) => {
        if (node.id === selected) return ORDER.selected;
        if (!isMarker(node)) return ORDER.body;
        return staysSingle(node, single) ? ORDER.single : ORDER.other;
    };
    const canStay = (/** @type {NameChoice} */ { node, last, same }) =>
        Boolean(last?.shown && same && !same.leader && room.isGood(node, same));
    const orderOf = (/** @type {NameChoice} */ choice) => {
        const { node, last } = choice;
        const rank = rankOf(node);
        if (still) return [rank, Number(!canStay(choice))];
        return [Number(!last?.shown && node.id !== selected), rank];
    };
    return choices
        .map((choice) => ({ choice, order: orderOf(choice) }))
        .sort((a, b) => a.order[0] - b.order[0] || a.order[1] - b.order[1])
        .map(({ choice }) => choice);
}

/**
 * Places the names of a level: the chosen object's first, then those of the bodies, of the places that
 * stay single and of the others. When nothing beside it is free, the name of a body or of the chosen
 * object stands apart, joined by a line. A name without a free spot is shortened or left out. Only the
 * chosen object's always shows; without a free spot it stands where it covers least. Among the free
 * spots of the same text one that no way runs through comes first.
 *
 * While the level is moved, a name stays at its spot beside its object or is left out; only the chosen
 * object's looks for another, once it is out of sight. That of a body may then lie over marks, but not
 * over another name, and comes back.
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
    const still = !before.moving || before.kept === null;
    const boxes = marks.map(({ box }) => box);
    const room = new NameRoom(nodes, size, { selected, cursor }, { marks: boxes, ways });
    const choices = nodes
        .filter(
            (node) =>
                !node.own &&
                node.type !== 'group' &&
                node.type !== 'system' &&
                !stepsBack(node, front, selected) &&
                !isUnnamed(node, { named, selected }) &&
                (node.id === selected || isSeen(node, { selected, cursor }, size)),
        )
        .map((node) => {
            const last = before.kept?.get(node.id);
            const outer = outerRadius(node, { selected, cursor });
            return { ...choiceOf(node, last, outer, marksOf(node, marks), { room, still }), outer };
        });
    /** @type {MapLabel[]} */
    const labels = [];
    /** @type {KeptSpots} */
    const kept = new Map();
    for (const choice of inTurn(choices, room, { selected, single, still })) {
        const { node, last, outer } = choice;
        const isChosen = node.id === selected;
        const spot = still
            ? restingSpot(choice, room, isChosen)
            : movingSpot(choice, room, { isChosen, now: before.now });
        if (!spot) continue;
        room.take(spot);
        const { x, y, anchor, text, leader, place } = spot;
        kept.set(node.id, {
            text,
            anchor,
            across: x - node.x,
            down: y - node.y,
            outer,
            place,
            shown: true,
            since: shownSince(last, { still, now: before.now }),
        });
        labels.push({
            id: node.id,
            x,
            y,
            anchor,
            text,
            count: node.count,
            body: !isMarker(node),
            selected: isChosen,
            leader,
            box: spot.box,
        });
    }
    if (!still && before.kept) rememberMissing(kept, before.kept, before.now);
    return { labels, kept };
}
