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
 * The view *3D* (REQ-MAP-026, REQ-MAP-028): the level as a globe that can be turned. It places the
 * nodes like the flat views and tells the 3D drawing what lies behind them; it draws nothing itself.
 */

import { partedRuns, pointsBetween, pointsOver } from '/js/starmap/starmap-courses.js';
import { isLarge, objectNode } from '/js/starmap/starmap-frame.js';
import { axesOf, facing, limitedPitch, projected } from '/js/starmap/starmap-globe-space.js';
import { layOutLevel } from '/js/starmap/starmap-layout.js';
import { freeRoom } from '/js/starmap/starmap-room.js';
import { TopView } from '/js/starmap/starmap-view-top.js';

/** @import { MapFrame, MapNode, MapSize, MapSpot } from '/js/starmap/starmap-frame.js' */
/** @import { ViewPoint } from '/js/starmap/starmap-glide.js' */
/** @import { GlobeScene, ScreenAxes, Turn } from '/js/starmap/starmap-globe-space.js' */
/** @import { LaidLevel, LaidObject } from '/js/starmap/starmap-layout.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * How a level opens.
 *
 * @type {Readonly<Turn>}
 */
const FIRST_TURN = { yaw: 0, pitch: 0.6 };

/** How far below the surface a way may run and still lie on it, in unit space. */
const SURFACE_SLACK = 1e-6;

/** Places a level as a globe. Zooming about a point works as in *Aufsicht*; dragging turns. */
export class GlobeView extends TopView {
    constructor() {
        super();
        /** @type {Turn} */
        this.turn = { ...FIRST_TURN };
        /** How far from the pivot the point under the finger lies, in unit space. */
        this.arm = 1;
    }

    /** @returns {boolean} true, because a level can be turned at any zoom */
    get movable() {
        return true;
    }

    /** @returns {boolean} false, because the member chooses the part on screen */
    get whole() {
        return false;
    }

    /**
     * Tells where the view looks.
     *
     * @returns {ViewPoint} its centre, turn and zoom
     */
    look() {
        return { centre: { ...this.centre, ...this.turn }, scale: this.scale };
    }

    /**
     * Looks somewhere.
     *
     * @param {ViewPoint} point the centre, turn and zoom
     */
    lookAt(point) {
        super.lookAt(point);
        const { yaw, pitch } = point.centre;
        this.turn = { yaw, pitch };
    }

    /** Shows the whole level again as it opened. */
    reset() {
        super.reset();
        this.turn = { ...FIRST_TURN };
    }

    /**
     * Places a level. What the level's own body hides has no node and is named in `behind`.
     *
     * @param {StarmapModel} model the loaded objects
     * @param {string | null} focus the star system, planet or moon, or null for the overview
     * @param {MapSize} size the map area
     * @returns {MapFrame} the level on screen
     */
    frame(model, focus, size) {
        const axes = axesOf(this.turn);
        if (focus === null) {
            const flat = super.frame(model, null, size);
            return { ...flat, globe: this.scene(axes, null, size, []) };
        }
        const laid = layOutLevel(model, focus);
        this.arm = laid.radius || 1;
        const place = this.placer(focus, size);
        const unit = this.units(focus, size).x;
        const zoom = this.growth();
        /** @type {MapNode[]} */
        const nodes = [];
        /** @type {Set<string>} */
        const behind = new Set();
        /** @type {Map<string, MapSpot>} */
        const spots = new Map();
        /** @type {GlobeScene['spheres']} */
        const spheres = [];
        for (const { object, at, marked } of laid.objects) {
            const own = object.id === focus;
            const { x, y, depth } = projected(at, axes);
            const hidden = !own && isHidden({ x, y, depth }, laid);
            if (hidden || !marked) {
                spots.set(object.id, { at: place([x, y]), through: hidden, dot: !marked });
                if (marked) behind.add(object.id);
                continue;
            }
            const look = own ? { own, radius: laid.radius * unit } : { zoom };
            const node = objectNode(model, object, place([x, y]), look);
            const solid = node.surface !== null && isLarge(node);
            nodes.push({ ...node, solid });
            if (solid) {
                const surface = /** @type {string} */ (node.surface);
                spheres.push({ id: node.id, surface, at, r: node.r / unit });
            }
        }
        const rings = laid.objects
            .filter(({ object, marked }) => marked && object.body !== null && object.id !== focus)
            .map(({ at }) => ({ r: Math.hypot(at[0], at[1]), z: at[2] }))
            .filter(({ r }) => r > 0);
        const byId = new Map(laid.objects.map(({ object, at }) => [object.id, at]));
        return {
            focus,
            nodes,
            spots,
            course: (from, to, arc) => {
                const [start, end] = [byId.get(from), byId.get(to)];
                if (!start || !end) return null;
                const points = arc ? pointsOver(start, end) : pointsBetween(start, end);
                return partedRuns(
                    points.map((at) => {
                        const point = projected(at, axes);
                        return { at: place([point.x, point.y]), through: isBeneath(point, laid) };
                    }),
                );
            },
            lines: [],
            orbits: [],
            equator: null,
            nameWidth: null,
            behind,
            globe: { ...this.scene(axes, focus, size, spheres), rings },
        };
    }

    /**
     * Describes what the 3D drawing shows, without rings.
     *
     * @param {ScreenAxes} axes the directions of the screen
     * @param {string | null} focus the level, or null for the overview
     * @param {MapSize} size the map area
     * @param {GlobeScene['spheres']} spheres the bodies shown large
     * @returns {GlobeScene} the scene
     */
    scene(axes, focus, size, spheres) {
        const units = this.units(focus, size);
        const middle = freeRoom(size);
        const window = {
            x: this.centre.x + (size.width / 2 - middle.x) / units.x,
            y: this.centre.y + (size.height / 2 - middle.y) / units.y,
            width: size.width / units.x,
            height: size.height / units.y,
        };
        return { axes, window, spheres, rings: [] };
    }

    /**
     * Turns the level under the pointer; the overview moves as in *Aufsicht*.
     *
     * @param {number} dx to the right in pixels
     * @param {number} dy down in pixels
     * @param {MapSize} size the map area
     * @param {string | null} focus the level, or null for the overview
     */
    pan(dx, dy, size, focus) {
        if (focus === null) {
            super.pan(dx, dy, size, focus);
            return;
        }
        const reach = this.units(focus, size).x * this.arm;
        this.turn = {
            yaw: this.turn.yaw - dx / reach,
            pitch: limitedPitch(this.turn.pitch + dy / reach),
        };
    }

    /**
     * Brings an object to the middle of the screen and turns the level to it when it stands on the
     * surface or is hidden.
     *
     * @param {string} id the object
     * @param {StarmapModel} model the loaded objects
     * @param {string | null} focus the level
     * @param {MapSize} size the map area
     */
    bringIntoView(id, model, focus, size) {
        const laid = focus === null ? null : layOutLevel(model, focus);
        const found = laid?.objects.find(({ object }) => object.id === id);
        if (laid && found && mustTurn(found, laid, this.turn)) {
            this.turn = facing(found.at, this.turn);
        }
        super.bringIntoView(id, model, focus, size);
    }
}

/**
 * Whether the level's own body hides a point.
 *
 * @param {{ x: number, y: number, depth: number }} point the projected point
 * @param {LaidLevel} level the level
 * @returns {boolean} true behind the body's disc
 */
function isHidden({ x, y, depth }, { radius }) {
    return depth < 0 && Math.hypot(x, y) < radius;
}

/**
 * Whether the level's own body covers a point of a way, which may also run through the body.
 *
 * @param {{ x: number, y: number, depth: number }} point the projected point
 * @param {LaidLevel} level the level
 * @returns {boolean} true below the side of the body that faces the viewer
 */
function isBeneath({ x, y, depth }, { radius }) {
    const height = radius ** 2 - x ** 2 - y ** 2;
    return height > 0 && depth < Math.sqrt(height) - SURFACE_SLACK;
}

/**
 * Whether the level has to turn before an object can be seen well.
 *
 * @param {LaidObject} object the object
 * @param {LaidLevel} level the level
 * @param {Turn} turn how the level is turned
 * @returns {boolean} true for a place on the surface and for a hidden object
 */
function mustTurn({ at, surface }, level, turn) {
    return surface || isHidden(projected(at, axesOf(turn)), level);
}
