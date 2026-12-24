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

/** Says in words where the keyboard stands on the map and what a step chose (REQ-MAP-027). */

import { mapText } from '/js/starmap/starmap-text.js';

/** @import { MapNode } from '/js/starmap/starmap-frame.js' */
/** @import { MapPlace } from '/js/starmap/starmap-navigator.js' */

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

/**
 * Says what a step did to the selection: an object was chosen, the places of a group stand in the
 * list, or nothing is chosen any more.
 *
 * @param {MapPlace} before where the member was
 * @param {MapPlace} after where they are
 * @param {(id: string) => string} nameOf names an object
 * @returns {string} the text, empty when the step changed neither
 */
export function describeStep(before, after, nameOf) {
    if (after.selected !== null && after.selected !== before.selected) {
        return mapText('selected', nameOf(after.selected));
    }
    if (after.listed !== null && after.listed !== before.listed) {
        return mapText('listed', after.listed.length);
    }
    const held = before.selected !== null || before.listed !== null;
    const holds = after.selected !== null || after.listed !== null;
    return held && !holds && after.focus === before.focus ? mapText('cleared') : '';
}
