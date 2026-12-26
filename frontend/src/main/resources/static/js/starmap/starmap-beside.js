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
 * Lists the spots beside a node, where the badges and signs of the layers can stand (REQ-MAP-012). It
 * knows nothing of the page.
 */

import { MARKER_RADIUS } from '/js/starmap/starmap-frame.js';

/** @import { MapNode } from '/js/starmap/starmap-frame.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */

/**
 * The room a badge or a row of signs takes.
 *
 * @typedef {object} MarkBox
 * @property {MapNode | null} node the node it belongs to, or null at an object without a marker
 * @property {ScreenBox} box the box
 */

/** @typedef {{ box: ScreenBox }} Spot */

/** The gap between the outermost ring or a badge of a node and what stands beside it, in pixels. */
export const SIDE_GAP = 2;

/**
 * Lists where something can stand: at the corners of a node, the upper right one first, and beside it.
 *
 * @param {{ x: number, y: number }} middle the middle of the node
 * @param {number} outer its radius with its rings
 * @param {[number, number]} size the width and height of what stands there
 * @param {{ x: number, y: number }} corner where its inner corner lies beside the middle of a marker,
 *     in pixels
 * @returns {{ corners: Spot[], right: Spot, left: Spot }} the spots
 */
export function spotsBeside({ x, y }, outer, [width, height], corner) {
    const grown = Math.max(1, outer / MARKER_RADIUS);
    const [dx, dy] = [corner.x * grown, corner.y * grown];
    const side = outer + SIDE_GAP;
    const spot = (/** @type {number} */ left, /** @type {number} */ top) => ({
        box: /** @type {ScreenBox} */ ([left, top, left + width, top + height]),
    });
    return {
        corners: [
            spot(x + dx, y - dy - height),
            spot(x - dx - width, y - dy - height),
            spot(x + dx, y + dy),
            spot(x - dx - width, y + dy),
        ],
        right: spot(x + side, y - height / 2),
        left: spot(x - side - width, y - height / 2),
    };
}
