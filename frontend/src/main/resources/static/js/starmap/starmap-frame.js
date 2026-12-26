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
 * What a view hands to the scene: the objects of the level with their places on screen, and the
 * lines and rings that belong to the view (ADR-0482). It knows nothing of the page.
 */

import { layOutOverview } from '/js/starmap/starmap-layout.js';
import { symbolOf } from '/js/starmap/starmap-kinds.js';
import { isEnterable, isPlace } from '/js/starmap/starmap-model.js';
import { freeRoom } from '/js/starmap/starmap-room.js';

/** @import { WayRun } from '/js/starmap/starmap-courses.js' */
/** @import { GlobeScene } from '/js/starmap/starmap-globe-space.js' */
/** @import { ViewPoint } from '/js/starmap/starmap-glide.js' */
/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */

/**
 * The map area.
 *
 * @typedef {object} MapSize
 * @property {number} width its width in pixels
 * @property {number} height its height in pixels
 * @property {boolean} touch whether it is used by finger
 * @property {ScreenBox[]} [covered] the boxes its buttons cover, none by default
 * @property {ScreenBox[]} [chips] the boxes its filter chips cover, none by default
 */

/** @typedef {[number, number]} ScreenPoint */

/**
 * A node of the map.
 *
 * @typedef {object} MapNode
 * @property {string} id the system or object; a group has the id of its first place
 * @property {'system' | 'star' | 'planet' | 'moon' | 'place' | 'group'} type what it is
 * @property {string} name its name
 * @property {number} x its place from the left in pixels
 * @property {number} y its place from the top in pixels
 * @property {number} r its radius in pixels
 * @property {boolean} own whether it is the level's own body, which cannot be chosen
 * @property {string} kind the kind of a place, else empty
 * @property {string} symbol the sprite symbol of a place, else empty
 * @property {string | null} tone the planet tone of a body
 * @property {string | null} surface how a body looks when it is shown large, else null
 * @property {boolean} solid whether the 3D drawing shows it as a sphere behind the node
 * @property {number | null} count how many places a system, planet or moon holds
 * @property {string[]} members the places of a group
 * @property {ScreenPoint | null} from its true spot when it was pushed aside
 * @property {{ x: number, y: number, r: number, orbit: number, tone: string | null }[]} planets the
 *     planets of a system, relative to it
 */

/**
 * A line of the map.
 *
 * @typedef {object} MapLine
 * @property {'jump' | 'branch' | 'trunk'} type what it stands for
 * @property {ScreenPoint} from where it begins
 * @property {ScreenPoint} to where it ends
 */

/**
 * Where an object without a node lies on the level.
 *
 * @typedef {object} MapSpot
 * @property {ScreenPoint} at its place
 * @property {boolean} through whether the globe hides it
 * @property {boolean} dot whether only a way passes it
 */

/**
 * What a view shows of a level.
 *
 * @typedef {object} MapFrame
 * @property {string | null} focus the level, or null for the overview
 * @property {MapNode[]} nodes the nodes
 * @property {MapLine[]} lines the lines
 * @property {{ x: number, y: number, r: number }[]} orbits the rings of planets and moons
 * @property {{ x: number, y: number, r: number } | null} equator the equator of the own body
 * @property {number | null} nameWidth the room of a name right of its node when the view arranges the
 *     nodes itself; null when crowded markers are grouped and names look for room
 * @property {Set<string>} [behind] the objects the level's own body hides
 * @property {Map<string, MapSpot>} [spots] the objects that have a place but no node
 * @property {(from: string, to: string, arc: boolean) => WayRun[] | null} [course] leads a way from one
 *     object of the level to another; null, or no such function, for a straight line
 * @property {boolean} [direct] whether ways leave their waypoints out
 * @property {GlobeScene | null} globe what the 3D drawing shows behind the nodes, or null in a flat view
 */

/**
 * A view of the map: it places the nodes of a level and holds its own zoom and position.
 *
 * @typedef {object} MapView
 * @property {number} scale the zoom
 * @property {number} maxZoom the greatest zoom
 * @property {number} enterFrom the zoom from which zooming into a body or system enters it
 * @property {boolean} movable whether the level may be moved
 * @property {boolean} whole whether the list names the whole level, whatever part of it is on screen
 * @property {() => ViewPoint} look tells where the view looks
 * @property {(point: ViewPoint) => void} lookAt looks somewhere
 * @property {() => void} reset shows the level as it opens
 * @property {(model: StarmapModel, focus: string | null, size: MapSize) => MapFrame} frame places a
 *     level, or the overview for null
 * @property {(dx: number, dy: number, size: MapSize, focus: string | null) => void} pan moves the
 *     level, or the overview for null, in pixels
 * @property {(factor: number, about: ScreenPoint, size: MapSize, focus: string | null) => boolean
 *     } zoom zooms the level, or the overview for null, about a point and tells whether the zoom changed
 * @property {(id: string, model: StarmapModel, focus: string | null, size: MapSize) => void
 *     } bringIntoView brings an object of the level into view
 */

/** The radius of a marker, whose symbol is 22 pixels wide. */
export const MARKER_RADIUS = 11;

/** The radius from which a body shows its surface with a ring and a light edge. */
const LARGE_FROM = 26;

/** The radius of a body in pixels before the view zooms. */
const DISC_RADIUS = { star: 15, planet: 10, moon: 7 };

/** The radius of a system in the overview as a share of the map area. */
const SYSTEM_SHARE = 0.13;

/** The orbits drawn in a system of the overview, as shares of its radius. */
const SYSTEM_ORBITS = { first: 0.34, span: 0.58 };

/** The least radius of a planet drawn in a system of the overview, in pixels. */
const LEAST_PLANET = 3.5;

/** How far outside the map area something still counts as on screen, in pixels. */
const MARGIN = 20;

/** The gap between a system and its jump connection, in pixels. */
const JUMP_GAP = 8;

/**
 * Whether a point lies on screen.
 *
 * @param {ScreenPoint} at the point
 * @param {MapSize} size the map area
 * @returns {boolean} true within the map area and its margin
 */
export function liesOnScreen([x, y], { width, height }) {
    return x > -MARGIN && y > -MARGIN && x < width + MARGIN && y < height + MARGIN;
}

/**
 * Whether a node is a body shown large.
 *
 * @param {Pick<MapNode, 'r' | 'surface'>} node the node
 * @returns {boolean} true from a radius of 26 pixels on
 */
export function isLarge({ r, surface }) {
    return surface !== null && r >= LARGE_FROM;
}

/**
 * Makes a node.
 *
 * @param {Pick<MapNode, 'id' | 'type' | 'name' | 'x' | 'y' | 'r'> & Partial<MapNode>} known what is
 *     known of it
 * @returns {MapNode} the node
 */
function mapNode(known) {
    return {
        own: false,
        kind: '',
        symbol: '',
        tone: null,
        surface: null,
        solid: false,
        count: null,
        members: [],
        from: null,
        planets: [],
        ...known,
    };
}

/**
 * Makes the node of a map object.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {MapObject} object the object
 * @param {ScreenPoint} at its place on screen
 * @param {{ zoom?: number, own?: boolean, radius?: number }} [look] how much a body grows, whether it
 *     is the level's own, and a radius in place of its usual one
 * @returns {MapNode} the node
 */
export function objectNode(model, object, [x, y], look = {}) {
    const known = { id: object.id, name: object.name, x, y };
    if (isPlace(object)) {
        return mapNode({
            ...known,
            type: 'place',
            r: MARKER_RADIUS,
            kind: object.kind,
            symbol: symbolOf(object.kind),
        });
    }
    const type = object.body === 'STAR' ? 'star' : object.body === 'MOON' ? 'moon' : 'planet';
    return mapNode({
        ...known,
        type,
        r: look.radius ?? DISC_RADIUS[type] * (look.zoom ?? 1),
        own: look.own === true,
        tone: object.tone,
        surface: object.surface,
        count: isEnterable(object) ? model.placesOn(object.id) : null,
    });
}

/**
 * Draws the planets of a system in small.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} id the star system
 * @param {number} radius the radius of the system in pixels
 * @returns {MapNode['planets']} the planets from the star outwards, none while the system is missing
 */
function smallPlanets(model, id, radius) {
    const planets = model
        .childrenOf(id)
        .flatMap(({ body, position, tone }) =>
            body === 'PLANET' && position ? [{ position, tone }] : [],
        )
        .sort((a, b) => Math.hypot(...a.position) - Math.hypot(...b.position));
    return planets.map(({ position, tone }, index) => {
        const orbit =
            radius * (SYSTEM_ORBITS.first + (SYSTEM_ORBITS.span * (index + 1)) / planets.length);
        const angle = Math.atan2(-position[1], position[0]);
        return {
            x: orbit * Math.cos(angle),
            y: orbit * Math.sin(angle),
            r: Math.max(LEAST_PLANET, radius * 0.07),
            orbit,
            tone,
        };
    });
}

/**
 * Shows the overview: every system and one line per jump connection (REQ-MAP-011).
 *
 * @param {StarmapModel} model the loaded systems
 * @param {(at: ScreenPoint) => ScreenPoint} place turns a place from -1 to 1 into one on screen
 * @param {MapSize} size the map area
 * @param {number} [zoom] how much the systems grow
 * @returns {MapFrame} the overview
 */
export function overviewFrame(model, place, size, zoom = 1) {
    const systems = [...model.systems.values()];
    const { width, height } = freeRoom(size);
    const r = Math.min(width, height) * SYSTEM_SHARE * zoom;
    const spots = new Map(
        [...layOutOverview(systems.map(({ id }) => id))].map(([id, at]) => [id, place(at)]),
    );
    const nodes = systems.flatMap(({ id, name, places }) => {
        const at = spots.get(id);
        if (!at) return [];
        const planets = smallPlanets(model, id, r);
        return [
            mapNode({ id, type: 'system', name, x: at[0], y: at[1], r, count: places, planets }),
        ];
    });
    const lines = model.connections.flatMap(({ firstSystemId, secondSystemId }) => {
        const from = spots.get(firstSystemId || '');
        const to = spots.get(secondSystemId || '');
        return from && to ? [jumpLine(from, to, r + JUMP_GAP)] : [];
    });
    return { focus: null, nodes, lines, orbits: [], equator: null, nameWidth: null, globe: null };
}

/**
 * Draws a jump connection from edge to edge.
 *
 * @param {ScreenPoint} from the centre of a system
 * @param {ScreenPoint} to the centre of the other one
 * @param {number} gap how far from both centres the line ends
 * @returns {MapLine} the line
 */
function jumpLine(from, to, gap) {
    const [dx, dy] = [to[0] - from[0], to[1] - from[1]];
    const cut = Math.min(0.5, gap / Math.max(1, Math.hypot(dx, dy)));
    return {
        type: 'jump',
        from: [from[0] + dx * cut, from[1] + dy * cut],
        to: [to[0] - dx * cut, to[1] - dy * cut],
    };
}
