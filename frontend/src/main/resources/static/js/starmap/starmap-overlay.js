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

import { liesOnScreen } from '/js/starmap/starmap-frame.js';
import { lineUp } from '/js/starmap/starmap-node-signs.js';
import { placeWays } from '/js/starmap/starmap-ways.js';

/** @import { MapFrame, MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { MapLabel } from '/js/starmap/starmap-labels.js' */
/** @import { LayerPath, LayerSign, LayerState, LayerView } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { NodeSigns } from '/js/starmap/starmap-node-signs.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
/** @import { MapAnchor, PlacedWays } from '/js/starmap/starmap-ways.js' */

/**
 * What a level shows of the layers besides their ways.
 *
 * @typedef {object} PlacedMarks
 * @property {{ at: ScreenPoint, text: string, state: LayerState | 'through', look: LayerPath['look'] }[]
 *     } badges the short texts, one per node and look
 * @property {{ at: ScreenPoint, sign: LayerSign['sign'], angle: number }[]} signs the signs with their
 *     middles; `angle` turns one on a way, in degrees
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

/** How many short texts a node shows before the rest is counted. */
const BADGE_TEXTS = 2;

/** From how many short texts on the rest is counted. */
const BADGE_COUNT_FROM = 4;

/** Where the short text of a node stands beside its middle, in pixels; left where names stand right. */
const BADGE_PLACE = { x: 13, y: -13 };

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
 * Places the short texts and the signs that stand beside nodes.
 *
 * @param {LayerView} layers the data
 * @param {ComposedLevel} level the level
 * @param {(rows: NodeSigns[]) => Map<MapNode, ScreenBox>} placeSigns finds the boxes of the signs that
 *     stand beside nodes
 * @returns {{ marks: PlacedMarks, signBoxes: Map<MapNode, ScreenBox> }} the placed marks and the boxes
 *     of the signs
 */
export function placeMarks(layers, level, placeSigns) {
    const anchor = anchorsOf(level);
    const side = level.frame.direct ? -1 : 1;
    const looks = /** @type {const} */ (['route', 'measure']);
    const badges = looks.flatMap((look) =>
        byAnchor(
            layers.badges.filter((badge) => badge.look === look),
            anchor,
        ).map(({ anchor: { x, y, through }, entries }) => ({
            at: /** @type {ScreenPoint} */ ([x + BADGE_PLACE.x * side, y + BADGE_PLACE.y]),
            text: joinBadges(entries.map(({ text }) => text)),
            state: through
                ? /** @type {const} */ ('through')
                : (STATE_RANK.find((state) => entries.some((entry) => entry.state === state)) ??
                  'planned'),
            look,
        })),
    );
    const standing = layers.signs.flatMap(({ on, sign }) =>
        typeof on === 'string' ? [{ on, sign }] : [],
    );
    const rows = byAnchor(standing, anchor).flatMap(({ anchor: { node }, entries }) =>
        node ? [{ node, signs: [...new Set(entries.map(({ sign }) => sign))] }] : [],
    );
    const signBoxes = placeSigns(rows);
    const signs = rows.flatMap(({ node, signs }) =>
        lineUp(signs, /** @type {ScreenBox} */ (signBoxes.get(node))).map((placed) => ({
            ...placed,
            angle: 0,
        })),
    );
    return { marks: { badges, signs }, signBoxes };
}

/**
 * Places the ways between and around what already stands on the level.
 *
 * @param {LayerView} layers the data
 * @param {ComposedLevel} level the level
 * @param {{ labels: MapLabel[], marks: PlacedMarks, signBoxes: Map<MapNode, ScreenBox> }} placed the
 *     names, the marks and the boxes of the signs
 * @returns {MapOverlay} the placed data of the layers
 */
export function placeOverlay(layers, level, { labels, marks, signBoxes }) {
    const { frame, nodes, model, size } = level;
    const { focus } = frame;
    /** @type {ScreenBox[]} */
    const taken = [
        ...labels.map(({ box }) => box),
        ...signBoxes.values(),
        ...nodes
            .filter(({ own }) => !own)
            .map(({ x, y, r }) => /** @type {ScreenBox} */ ([x - r, y - r, x + r, y + r])),
        ...marks.badges.map(
            ({ at: [x, y] }) => /** @type {ScreenBox} */ ([x - 10, y - 9, x + 10, y + 9]),
        ),
    ];
    const ways = placeWays(layers.paths, {
        anchor: anchorsOf(level),
        frame,
        model,
        focus,
        size,
        taken,
    });
    const onWays = layers.signs.flatMap(({ on, sign }) => {
        if (typeof on === 'string') return [];
        const found = ways.paths.find(
            ({ path }) => path.points[0] === on.from && path.points.at(-1) === on.to,
        );
        return found ? [{ ...found.middle, sign }] : [];
    });
    return { ...ways, badges: marks.badges, signs: [...marks.signs, ...onWays] };
}
