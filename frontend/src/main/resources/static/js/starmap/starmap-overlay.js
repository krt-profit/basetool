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

/** @import { MapNode, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { LayerPath, LayerState, LayerView } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * The placed data of the layers.
 *
 * @typedef {object} MapOverlay
 * @property {{ from: ScreenPoint, to: ScreenPoint, state: LayerState, look: LayerPath['look'],
 *     label: string }[]} paths the ways
 * @property {{ at: ScreenPoint, text: string, state: LayerState, look: LayerPath['look'] }[]} badges
 *     the short texts, one per node and look
 * @property {{ at: ScreenPoint, sign: string, angle: number }[]} signs the signs; `angle` turns one on
 *     a way, in degrees
 */

/** How many short texts a node shows before the rest is counted. */
const BADGE_TEXTS = 2;

/** From how many short texts on the rest is counted. */
const BADGE_COUNT_FROM = 4;

/** Where the signs of a node stand beside its middle, and how far apart. */
const SIGN_PLACE = { x: 7, y: -7, apart: 13 };

/** Where the short text of a node stands beside its middle, in pixels. */
const BADGE_PLACE = { x: 13, y: -13 };

/** The order of the states when one node holds several stops. */
const STATE_RANK = /** @type {const} */ (['current', 'planned', 'unknown', 'done']);

/**
 * Finds the node that stands for an object on the level.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {Map<string, MapNode>} nodes the nodes by the objects they show
 * @param {string} id the object
 * @returns {MapNode | null} its own node, or that of its group, body or system; null when the level
 *     shows none of them
 */
function anchorOf(model, nodes, id) {
    /** @type {string | null} */
    let at = id;
    while (at !== null) {
        const node = nodes.get(at);
        if (node) return node.own && at !== id ? null : node;
        at = model.objects.has(at) || model.systems.has(at) ? model.parentOf(at) : null;
    }
    return null;
}

/**
 * Collects entries by node.
 *
 * @template T
 * @param {T[]} entries the entries
 * @param {(entry: T) => MapNode | null} find finds the node of an entry
 * @returns {Map<MapNode, T[]>} the entries of every node that has some
 */
function byNode(entries, find) {
    /** @type {Map<MapNode, T[]>} */
    const found = new Map();
    for (const entry of entries) {
        const node = find(entry);
        if (node) found.set(node, [...(found.get(node) ?? []), entry]);
    }
    return found;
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
 * Places the data of the layers.
 *
 * @param {LayerView} layers the data
 * @param {MapNode[]} nodes the nodes on screen
 * @param {StarmapModel} model the loaded objects
 * @returns {MapOverlay} the placed data
 */
export function placeOverlay(layers, nodes, model) {
    const shown = new Map(
        nodes.flatMap((node) =>
            (node.type === 'group' ? node.members : [node.id]).map((id) => [id, node]),
        ),
    );
    const anchor = (/** @type {string} */ id) => anchorOf(model, shown, id);
    const way = (/** @type {{ from: string, to: string }} */ { from, to }) => {
        const [start, end] = [anchor(from), anchor(to)];
        return start && end && start !== end ? { start, end } : null;
    };

    const looks = /** @type {const} */ (['route', 'measure']);
    const badges = looks.flatMap((look) =>
        [
            ...byNode(
                layers.badges.filter((badge) => badge.look === look),
                ({ on }) => anchor(on),
            ),
        ].map(([node, entries]) => ({
            at: /** @type {ScreenPoint} */ ([node.x + BADGE_PLACE.x, node.y + BADGE_PLACE.y]),
            text: joinBadges(entries.map(({ text }) => text)),
            state:
                STATE_RANK.find((state) => entries.some((entry) => entry.state === state)) ??
                'planned',
            look,
        })),
    );
    const standing = layers.signs.flatMap(({ on, sign }) =>
        typeof on === 'string' ? [{ on, sign }] : [],
    );
    const onNodes = [...byNode(standing, ({ on }) => anchor(on))].flatMap(([node, entries]) =>
        [...new Set(entries.map(({ sign }) => sign))].map((sign, index) => ({
            at: /** @type {ScreenPoint} */ ([
                node.x + (SIGN_PLACE.x + index * SIGN_PLACE.apart) * besideOf(node),
                node.y + SIGN_PLACE.y * besideOf(node),
            ]),
            sign,
            angle: 0,
        })),
    );
    const onWays = layers.signs.flatMap(({ on, sign }) => {
        const found = typeof on === 'string' ? null : way(on);
        if (!found) return [];
        const { start, end } = found;
        return [
            {
                at: /** @type {ScreenPoint} */ ([(start.x + end.x) / 2, (start.y + end.y) / 2]),
                sign,
                angle: (Math.atan2(end.y - start.y, end.x - start.x) * 180) / Math.PI,
            },
        ];
    });
    return {
        paths: layers.paths.flatMap((path) => {
            const found = way(path);
            if (!found) return [];
            const { start, end } = found;
            const { state, look, label = '' } = path;
            return [{ from: [start.x, start.y], to: [end.x, end.y], state, look, label }];
        }),
        badges,
        signs: [...onNodes, ...onWays],
    };
}

/**
 * Moves the signs of a large body out to its edge.
 *
 * @param {MapNode} node the node
 * @returns {number} how much farther out they stand than at a marker
 */
function besideOf({ r }) {
    return Math.max(1, r / 11);
}
