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
 * The one scene every view draws (ADR-0482): the nodes of a level at their places on screen, with
 * crowded places grouped or pushed aside and the names placed. It knows nothing of the page.
 */

import { groupPlaces, pushApart } from '/js/starmap/starmap-crowding.js';
import { placeLabels } from '/js/starmap/starmap-labels.js';

/** @import { MapFrame, MapNode, MapSize } from '/js/starmap/starmap-frame.js' */
/** @import { MapLabel } from '/js/starmap/starmap-labels.js' */

/**
 * What the member chose.
 *
 * @typedef {object} SceneState
 * @property {string | null} selected the chosen object
 * @property {string | null} cursor the node the keyboard stands on
 */

/**
 * A level as it is drawn.
 *
 * @typedef {object} MapScene
 * @property {MapNode[]} nodes the nodes on screen
 * @property {MapLabel[]} labels their names
 * @property {MapFrame['lines']} lines the lines
 * @property {MapFrame['orbits']} orbits the rings of planets and moons
 * @property {MapFrame['equator']} equator the equator of the own body
 * @property {SceneState} state what the member chose
 */

/** How far outside the map area a node still counts as on screen, in pixels. */
const MARGIN = 20;

/**
 * Whether a node lies on screen.
 *
 * @param {MapNode} node the node
 * @param {MapSize} size the map area
 * @returns {boolean} true within the map area and its margin; always true for the own body
 */
function onScreen({ own, x, y }, { width, height }) {
    return own || (x > -MARGIN && y > -MARGIN && x < width + MARGIN && y < height + MARGIN);
}

/**
 * Composes the scene of a frame.
 *
 * @param {MapFrame} frame what the view shows
 * @param {MapSize} size the map area
 * @param {SceneState} state what the member chose
 * @returns {MapScene} the scene
 */
export function composeScene(frame, size, state) {
    const single = new Set(state.selected === null ? [] : [state.selected]);
    const seen = frame.nodes.filter((node) => onScreen(node, size));
    const nodes = pushApart(groupPlaces(seen, size, single), size);
    return {
        nodes,
        labels: placeLabels(nodes, size, { selected: state.selected, single }),
        lines: frame.lines,
        orbits: frame.orbits,
        equator: frame.equator,
        state,
    };
}

/**
 * Lists the systems and objects a scene shows, the members of its groups included.
 *
 * @param {MapScene} scene the scene
 * @returns {Set<string>} their ids
 */
export function shownIn(scene) {
    return new Set(
        scene.nodes.flatMap((node) => (node.type === 'group' ? node.members : [node.id])),
    );
}
