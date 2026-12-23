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

/** Says in words where the keyboard stands on the map (REQ-MAP-027). */

import { mapText } from '/js/starmap/starmap-text.js';

/** @import { MapNode } from '/js/starmap/starmap-frame.js' */

/**
 * Counts places in words.
 *
 * @param {number} count how many places
 * @returns {string} the text
 */
function placesInWords(count) {
    return count === 1 ? mapText('place') : mapText('places', count);
}

/**
 * Describes a node: its name, what it is and how many places it holds.
 *
 * @param {MapNode} node the node
 * @returns {string} the text
 */
export function describeNode(node) {
    if (node.type === 'group') return placesInWords(node.members.length);
    const what =
        node.type === 'place'
            ? mapText(`kind.${node.kind}`)
            : mapText(`body.${node.type.toUpperCase()}`);
    return [node.name, what, ...(node.count === null ? [] : [placesInWords(node.count)])].join(
        ', ',
    );
}
