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
import { markerBoxes, outerRadius } from '/js/starmap/starmap-rings.js';
import { leastCovered, roomCost } from '/js/starmap/starmap-room.js';

/** @import { Spot } from '/js/starmap/starmap-beside.js' */
/** @import { MapNode, MapSize } from '/js/starmap/starmap-frame.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
/** @import { SceneState } from '/js/starmap/starmap-scene.js' */
/** @import { MapAnchor } from '/js/starmap/starmap-ways.js' */

/** The height, the least width, the room per character and the room beside the text, in pixels. */
const BADGE = { height: 17, least: 20, character: 6.6, padding: 12 };

/** Where the inner corner of a badge lies beside the middle of a marker, in pixels. */
const BADGE_CORNER = { x: 3, y: 4.5 };

/** How much further out each try lies on the way from the middle of a body to its rim, in pixels. */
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
 * Finds the box of every badge. In a view that arranges its nodes in rows, the badges stand left of
 * them, because the names stand right; where the left is cut, they stand between a node and its name.
 * The level's own body fills the map: its badges stand as near as possible to its middle, where the
 * ways end.
 *
 * @template {{ anchor: MapAnchor, text: string }} T
 * @param {T[]} badges the badges with what they stand at; the first of a node keeps the better spot
 * @param {MapNode[]} nodes all nodes on screen
 * @param {MapSize} size the map area
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @param {boolean} arranged whether the view arranges its nodes in rows
 * @returns {(T & { box: ScreenBox })[]} the badges with their boxes
 */
export function placeBadges(badges, nodes, size, state, arranged) {
    const markers = markerBoxes(nodes, state);
    /** @type {(T & { box: ScreenBox })[]} */
    const placed = [];
    for (const badge of badges) {
        const { anchor, text } = badge;
        const { node } = anchor;
        const width = Math.max(BADGE.least, text.length * BADGE.character + BADGE.padding);
        const outer = node ? outerRadius(node, state) : anchor.r;
        const spotsAt = (/** @type {number} */ reach) =>
            spotsBeside(anchor, reach, [width, BADGE.height], BADGE_CORNER);
        const spots = spotsAt(outer);
        const steps = node?.own ? Math.ceil(outer / BADGE_STEP) : 0;
        const inside = Array.from({ length: steps }, (_, step) => spotsAt(step * BADGE_STEP));
        const before = placed.find((other) => other.anchor.id === anchor.id);
        const further = before ? [outward(before.box, anchor.x, width)] : [];
        const cost = roomCost(size, [
            ...markers.filter((other) => other.node !== node).map(({ box }) => box),
            ...placed.map(({ box }) => box),
        ]);
        const { box } = leastCovered(
            arranged
                ? [spots.left, ...further, spots.right]
                : [
                      ...[...inside, spots].flatMap(({ corners, right, left }) => [
                          ...corners,
                          right,
                          left,
                      ]),
                      ...further,
                  ],
            cost,
        );
        placed.push({ ...badge, box });
    }
    return placed;
}
