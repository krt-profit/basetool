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
import { liesOnScreen } from '/js/starmap/starmap-frame.js';
import { placeLabels, placeRowLabels } from '/js/starmap/starmap-labels.js';
import { leadOverlay, placeMarks, placeOverlay } from '/js/starmap/starmap-overlay.js';

/** @import { MapFrame, MapNode, MapSize } from '/js/starmap/starmap-frame.js' */
/** @import { MapLabel } from '/js/starmap/starmap-labels.js' */
/** @import { LayerView } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { KeptSpots, NameState } from '/js/starmap/starmap-name-times.js' */
/** @import { MapOverlay } from '/js/starmap/starmap-overlay.js' */

/**
 * What the member chose and what the layers bring forward.
 *
 * @typedef {object} SceneState
 * @property {string | null} selected the chosen object
 * @property {string | null} cursor the node the keyboard stands on
 * @property {Set<string> | null} front the only places in front, or null when none steps back
 * @property {Set<string> | null} named the only places that keep a name, or null when all may
 */

/**
 * A level as it is drawn.
 *
 * @typedef {object} MapScene
 * @property {MapNode[]} nodes the nodes on screen
 * @property {MapLabel[]} labels their names
 * @property {KeptSpots} kept where the names stand beside their objects, for the next drawing
 * @property {MapFrame['lines']} lines the lines
 * @property {MapFrame['orbits']} orbits the rings of planets and moons
 * @property {MapFrame['equator']} equator the equator of the own body
 * @property {Set<string>} behind the objects the level's own body hides
 * @property {MapFrame['globe']} globe what the 3D drawing shows behind the nodes
 * @property {MapOverlay} overlay the placed data of the layers
 * @property {SceneState} state what the member chose
 */

/**
 * Whether a node lies on screen.
 *
 * @param {MapNode} node the node
 * @param {MapSize} size the map area
 * @returns {boolean} true within the map area and its margin; always true for the own body
 */
function onScreen({ own, x, y }, size) {
    return own || liesOnScreen([x, y], size);
}

/**
 * Composes the scene of a frame.
 *
 * @param {MapFrame} frame what the view shows
 * @param {MapSize} size the map area
 * @param {Pick<SceneState, 'selected' | 'cursor'>} chosen what the member chose
 * @param {{ layers: LayerView, model: StarmapModel, still?: boolean }} over the data of the layers,
 *     the loaded objects, and whether nothing can be pressed, so that no way gets an exit mark
 * @param {NameState} [names] the names of the drawing before; without it every name looks for a spot
 * @returns {MapScene} the scene
 */
export function composeScene(
    frame,
    size,
    { selected, cursor },
    { layers, model, still = false },
    names = { kept: null, moving: false, now: 0 },
) {
    const { front, named } = layers;
    const single = new Set([...layers.single, ...(selected === null ? [] : [selected])]);
    const seen = frame.nodes.filter((node) => onScreen(node, size));
    const nodes =
        frame.nameWidth !== null ? seen : pushApart(groupPlaces(seen, size, single), size);
    const state = { selected, cursor, front, named };
    const level = { frame, nodes, model, size };
    const all = leadOverlay(layers, level);
    const led = still ? { ...all, crossings: [] } : all;
    const ways = led.drawn.flatMap(({ runs }) => runs.map(({ points }) => points));
    const { marks, boxes } = placeMarks(layers, level, ways, { selected, cursor });
    const { labels, kept } =
        frame.nameWidth === null
            ? placeLabels(nodes, size, { ...state, single }, { marks: boxes, ways }, names)
            : { labels: placeRowLabels(nodes, frame.nameWidth, state, boxes), kept: new Map() };
    return {
        nodes,
        labels,
        kept,
        lines: frame.lines,
        orbits: frame.orbits,
        equator: frame.equator,
        behind: frame.behind ?? new Set(),
        globe: frame.globe,
        overlay: placeOverlay(layers, level, { led, labels, marks, boxes }, state),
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
