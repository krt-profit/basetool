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
 * Places the data of the layers on a composed level (REQ-MAP-031): a point sits at its object, or at
 * the group, body or system that holds it on this level. It knows nothing of the page.
 */

import { joinBadges, placeBadges } from '/js/starmap/starmap-badges.js';
import { liesOnScreen } from '/js/starmap/starmap-frame.js';
import { systemTexts } from '/js/starmap/starmap-labels.js';
import { lineUp, placeNodeSigns } from '/js/starmap/starmap-node-signs.js';
import { markerBoxes } from '/js/starmap/starmap-rings.js';
import { leadWays, placeWays } from '/js/starmap/starmap-ways.js';

/** @import { MarkBox } from '/js/starmap/starmap-beside.js' */
/** @import { MapFrame, MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { MapLabel } from '/js/starmap/starmap-labels.js' */
/** @import { LayerPath, LayerState, LayerView } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
/** @import { SceneState } from '/js/starmap/starmap-scene.js' */
/** @import { PlacedSign } from '/js/starmap/starmap-way-signs.js' */
/** @import { LedWays, MapAnchor, PlacedWays } from '/js/starmap/starmap-ways.js' */

/**
 * What a level shows of the layers besides their ways.
 *
 * @typedef {object} PlacedMarks
 * @property {{ box: ScreenBox, text: string, state: LayerState | 'through', look: LayerPath['look'] }[]
 *     } badges the short texts with their boxes, one per node and look
 * @property {PlacedSign[]} signs the signs
 */

/** @typedef {PlacedWays & PlacedMarks} MapOverlay */

/**
 * The composed level.
 *
 * @typedef {object} ComposedLevel
 * @property {MapFrame} frame what the view shows
 * @property {MapNode[]} nodes the nodes on screen, grouped and pushed apart
 * @property {StarmapModel} model the loaded objects
 * @property {MapSize} size the map area
 */

/** The looks of the short texts; the first keeps the better spot at a node. */
const LOOKS = /** @type {const} */ (['route', 'measure']);

/** The order of the states when one node holds several stops. */
const STATE_RANK = /** @type {const} */ (['current', 'planned', 'unknown', 'done']);

/**
 * Prepares the search for what stands for an object on the level: its own node, or that of its group,
 * body or system. A node off the screen still leads a line.
 *
 * @param {ComposedLevel} level the level
 * @returns {(id: string) => MapAnchor | null} finds it; null when the level shows none of them
 */
function anchorsOf({ frame, nodes, model, size }) {
    /** @type {Map<string, { anchor: MapAnchor, own: boolean }>} */
    const found = new Map();
    const stand = (/** @type {MapNode} */ node, /** @type {boolean} */ seen) => {
        const { id, x, y, r, own } = node;
        const entry = { anchor: { id, x, y, r, through: false, dot: false, seen, node }, own };
        for (const member of node.type === 'group' ? node.members : [id]) {
            if (!found.has(member)) found.set(member, entry);
        }
    };
    nodes.forEach((node) => stand(node, true));
    frame.nodes.forEach((node) => stand(node, false));
    for (const [id, { at, through, dot }] of frame.spots ?? []) {
        const [x, y] = at;
        const seen = liesOnScreen(at, size);
        const anchor = { id, x, y, r: 0, through, dot, seen, node: null };
        found.set(id, { anchor, own: false });
    }
    return (id) => {
        /** @type {string | null} */
        let at = id;
        while (at !== null) {
            const entry = found.get(at);
            if (entry) return entry.own && at !== id ? null : entry.anchor;
            at = model.objects.has(at) || model.systems.has(at) ? model.parentOf(at) : null;
        }
        return null;
    };
}

/**
 * Collects entries by what stands for their objects on screen.
 *
 * @template {{ on: string }} T
 * @param {T[]} entries the entries
 * @param {(id: string) => MapAnchor | null} anchor finds what stands for an object
 * @returns {{ anchor: MapAnchor, entries: T[] }[]} the entries of every anchor that has some
 */
function byAnchor(entries, anchor) {
    /** @type {Map<string, { anchor: MapAnchor, entries: T[] }>} */
    const found = new Map();
    for (const entry of entries) {
        const at = anchor(entry.on);
        if (!at?.seen) continue;
        const held = found.get(at.id);
        if (held) held.entries.push(entry);
        else found.set(at.id, { anchor: at, entries: [entry] });
    }
    return [...found.values()];
}

/**
 * Places the short texts and the signs that stand beside nodes.
 *
 * @param {LayerView} layers the data
 * @param {ComposedLevel} level the level
 * @param {ScreenPoint[][]} ways the lines of the ways
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @returns {{ marks: PlacedMarks, boxes: MarkBox[] }} the placed marks, and the room they take
 */
export function placeMarks(layers, level, ways, state) {
    const { frame, nodes, size } = level;
    const arranged = frame.nameWidth !== null;
    const anchor = anchorsOf(level);
    const texts = LOOKS.flatMap((look) =>
        byAnchor(
            layers.badges.filter((badge) => badge.look === look),
            anchor,
        ).map(({ anchor: at, entries }) => ({
            anchor: at,
            text: joinBadges(entries.map(({ text }) => text)),
            state: at.through
                ? /** @type {const} */ ('through')
                : (STATE_RANK.find((rank) => entries.some((entry) => entry.state === rank)) ??
                  'planned'),
            look,
        })),
    );
    const badges = placeBadges(texts, { nodes, size, ways, arranged }, state);
    const standing = layers.signs.flatMap(({ on, sign }) =>
        typeof on === 'string' ? [{ on, sign }] : [],
    );
    const rows = placeNodeSigns(
        byAnchor(standing, anchor).flatMap(({ anchor: { node }, entries }) =>
            node ? [{ node, signs: [...new Set(entries.map(({ sign }) => sign))] }] : [],
        ),
        nodes,
        badges.map(({ box }) => box),
        size,
        state,
        arranged,
    );
    const signs = rows.flatMap((row) =>
        lineUp(row.signs, row.box).map((placed) => ({ ...placed, angle: 0 })),
    );
    return {
        marks: { badges, signs },
        boxes: [...badges.map(({ anchor: { node }, box }) => ({ node, box })), ...rows],
    };
}

/**
 * Leads the ways of the layers over the level.
 *
 * @param {LayerView} layers the data
 * @param {ComposedLevel} level the level
 * @returns {LedWays} the ways, without their texts and signs
 */
export function leadOverlay(layers, level) {
    const { frame, model } = level;
    return leadWays(layers.paths, { anchor: anchorsOf(level), frame, model, focus: frame.focus });
}

/**
 * Places what belongs to the ways between and around what already stands on the level.
 *
 * @param {LayerView} layers the data
 * @param {ComposedLevel} level the level
 * @param {{ led: LedWays, labels: MapLabel[], marks: PlacedMarks, boxes: MarkBox[] }} placed the
 *     ways, the names, the marks and the room they take
 * @param {Pick<SceneState, 'selected' | 'cursor'>} state the chosen object and the keyboard's node
 * @returns {MapOverlay} the placed data of the layers
 */
export function placeOverlay(layers, level, { led, labels, marks, boxes }, state) {
    const { frame, nodes, model, size } = level;
    /** @type {ScreenBox[]} */
    const taken = [
        ...labels.map(({ box }) => box),
        ...nodes
            .filter(({ type }) => type === 'system')
            .flatMap((node) => Object.values(systemTexts(node)).map(({ box }) => box)),
        ...boxes.map(({ box }) => box),
        ...markerBoxes(nodes, state).map(({ box }) => box),
    ];
    const leaders = labels.flatMap(({ leader }) => (leader ? [leader] : []));
    const ways = placeWays(led, { frame, model, size, signs: layers.signs, taken, leaders });
    return { ...ways, badges: marks.badges, signs: [...marks.signs, ...ways.signs] };
}
