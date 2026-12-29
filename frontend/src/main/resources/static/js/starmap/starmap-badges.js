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
 * Places the short texts of the layers beside their nodes, where neither another marker nor another
 * short text lies (REQ-MAP-012, REQ-MAP-031). It knows nothing of the page.
 */

import { spotsBeside } from '/js/starmap/starmap-beside.js';
import { runsThrough } from '/js/starmap/starmap-lines.js';
import { markerBoxes, outerRadius } from '/js/starmap/starmap-rings.js';
import { leastCovered, roomCost } from '/js/starmap/starmap-room.js';

/** @import { Spot } from '/js/starmap/starmap-beside.js' */
/** @import { MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
/** @import { SceneState } from '/js/starmap/starmap-scene.js' */
/** @import { MapAnchor } from '/js/starmap/starmap-ways.js' */

/**
 * What the badges are placed on.
 *
 * @typedef {object} BadgeGround
 * @property {MapNode[]} nodes all nodes on screen
 * @property {ScreenBox[]} names the boxes of the texts that stand already
 * @property {MapSize} size the map area
 * @property {ScreenPoint[][]} ways the lines of the ways
 * @property {boolean} arranged whether the view arranges its nodes in rows
 */

/** The height, the least width, the room per character and the room beside the text, in pixels. */
const BADGE = { height: 17, least: 20, character: 6.6, padding: 12 };

/** Where the inner corner of a badge lies beside the middle of a marker, in pixels. */
const BADGE_CORNER = { x: 3, y: 4.5 };

/**
 * How much further out each try lies on the way from the middle of a body to its rim, in pixels. Spots
 * within one step are equally near.
 */
const BADGE_STEP = 8;

/** The gap between two badges of one node, in pixels. */
const BADGE_GAP = 2;

/** How many short texts a node shows before the rest is counted. */
const BADGE_TEXTS = 2;

/** From how many short texts on the rest is counted. */
const BADGE_COUNT_FROM = 4;

/**
 * Joins the short texts of a node, from four on with a count of the rest.
 *
 * @param {string[]} texts the texts
 * @returns {string} such as „1 · 5" or „1 · 5 · +2"
 */
export function joinBadges(texts) {
    const shown = texts.length < BADGE_COUNT_FROM ? texts : texts.slice(0, BADGE_TEXTS);
    const rest = texts.length - shown.length;
    return [...shown, ...(rest > 0 ? [`+${rest}`] : [])].join(' · ');
}

/**
 * Finds the spot that continues a badge away from its node.
 *
 * @param {ScreenBox} badge the box of the badge
 * @param {number} middle the middle of the node from the left
 * @param {number} width the width of the next badge
 * @returns {Spot} the spot
 */
function outward([left, top, right, bottom], middle, width) {
    const from = left < middle ? left - BADGE_GAP - width : right + BADGE_GAP;
    return { box: [from, top, from + width, bottom] };
}

/**
 * Whether a point lies on the map area itself, without the margin around it.
 *
 * @param {{ x: number, y: number }} point the point
 * @param {MapSize} size the map area
 * @returns {boolean} true up to its edge
 */
function isOnMap({ x, y }, { width, height }) {
    return x >= 0 && y >= 0 && x <= width && y <= height;
}

/**
 * Lists the spots of a badge at the level's own body, which fills the map: from its middle, where the
 * ways end, out to its rim.
 *
 * @param {MapAnchor} anchor the body
 * @param {number} outer its radius with its rings
 * @param {number} width the width of the badge
 * @param {ScreenPoint[][]} ways the lines of the ways
 * @returns {Spot[]} the spots, those on no way first and the nearest of them before the others
 */
function ownSpots(anchor, outer, width, ways) {
    const { x, y } = anchor;
    const stepsAway = (/** @type {Spot} */ { box: [left, top, right, bottom] }) =>
        Math.floor(
            Math.hypot(Math.max(left - x, 0, x - right), Math.max(top - y, 0, y - bottom)) /
                BADGE_STEP,
        );
    return Array.from({ length: Math.ceil(outer / BADGE_STEP) + 1 }, (_, step) => {
        const reach = Math.min(outer, step * BADGE_STEP);
        const { corners, right, left } = spotsBeside(
            anchor,
            reach,
            [width, BADGE.height],
            BADGE_CORNER,
        );
        return [...corners, right, left];
    })
        .flat()
        .map((spot) => ({
            spot,
            struck: Number(ways.some((way) => runsThrough(way, spot.box))),
            steps: stepsAway(spot),
        }))
        .sort((a, b) => a.struck - b.struck || a.steps - b.steps)
        .map(({ spot }) => spot);
}

/**
 * Lists the spots of a badge, the better ones first.
 *
 * @param {MapAnchor} anchor what it stands at
 * @param {number} outer the radius it keeps clear of
 * @param {number} width the width of the badge
 * @param {Spot[]} further the spot beyond the badge before it at the same node, if there is one
 * @param {BadgeGround} ground the level
 * @returns {Spot[]} the spots
 */
function badgeSpots(anchor, outer, width, further, { ways, arranged }) {
    if (anchor.node?.own && !arranged) {
        return [...ownSpots(anchor, outer, width, ways), ...further];
    }
    const { corners, right, left } = spotsBeside(
        anchor,
        outer,
        [width, BADGE.height],
        BADGE_CORNER,
    );
    return arranged ? [left, ...further, right] : [...corners, right, left, ...further];
}

/**
 * Finds the box of every badge. In a view that arranges its nodes in rows, the badges stand left of
 * them, because the names stand right; where the left is cut, they stand between a node and its name.
 * The badges of the level's own body come last, since they have the most spots, and only while its
 * middle is on the map.
 *
 * @template {{ anchor: MapAnchor, text: string }} T
 * @param {T[]} badges the badges with what they stand at; the first of a node keeps the better spot
 * @param {BadgeGround} ground the level
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @returns {(T & { box: ScreenBox })[]} the placed badges with their boxes
 */
export function placeBadges(badges, ground, state) {
    const { nodes, names, size } = ground;
    const markers = markerBoxes(nodes, state);
    const isOwn = (/** @type {T} */ { anchor }) => anchor.node?.own === true;
    /** @type {(T & { box: ScreenBox })[]} */
    const placed = [];
    for (const badge of [
        ...badges.filter((other) => !isOwn(other)),
        ...badges.filter((other) => isOwn(other) && isOnMap(other.anchor, size)),
    ]) {
        const { anchor, text } = badge;
        const { node } = anchor;
        const width = Math.max(BADGE.least, text.length * BADGE.character + BADGE.padding);
        const outer = node ? outerRadius(node, state) : anchor.r;
        const before = placed.find((other) => other.anchor.id === anchor.id);
        const further = before ? [outward(before.box, anchor.x, width)] : [];
        const cost = roomCost(size, [
            ...markers.filter((other) => other.node !== node).map(({ box }) => box),
            ...names,
            ...placed.map(({ box }) => box),
        ]);
        const { box } = leastCovered(badgeSpots(anchor, outer, width, further, ground), cost);
        placed.push({ ...badge, box });
    }
    return placed;
}
