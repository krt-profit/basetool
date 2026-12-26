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
 * The view *Aufsicht* (REQ-MAP-026): the level from above, zoomed 1 to 24 times and moved within its
 * edges. It places the nodes and draws nothing.
 */

import { partedRuns, pointsOver } from '/js/starmap/starmap-courses.js';
import { objectNode, overviewFrame } from '/js/starmap/starmap-frame.js';
import { layOutLevel } from '/js/starmap/starmap-layout.js';
import { freeRoom } from '/js/starmap/starmap-room.js';

/** @import { MapFrame, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { ViewPoint } from '/js/starmap/starmap-glide.js' */
/** @import { LaidObject } from '/js/starmap/starmap-layout.js' */
/** @import { MapVector, StarmapModel } from '/js/starmap/starmap-model.js' */

/** How far the view zooms in. */
const MAX_ZOOM = 24;

/** The zoom from which zooming into a body or system enters it. */
const ENTER_FROM = 4;

/** The zoom that shows a chosen object among its neighbours. */
const CENTRED_ZOOM = 3;

/** How far the centre of the screen may leave the centre of the level, in unit space. */
const PAN_LIMIT = 1.05;

/** The room around a level at zoom 1, in pixels. */
const FRAME_MARGIN = { mouse: 48, touch: 26 };

/** The least radius a level is drawn with, in pixels. */
const LEAST_FIT = 60;

/** How much a body grows with the zoom at most. */
const MAX_GROWTH = 4;

/** The radius of the equator seen from above in an equal-area projection of the half globe. */
const EQUATOR = Math.SQRT1_2;

/**
 * Limits a number to a range.
 *
 * @param {number} value the number
 * @param {number} least the lower end
 * @param {number} most the upper end
 * @returns {number} the limited number
 */
function clamp(value, least, most) {
    return Math.max(least, Math.min(most, value));
}

/**
 * Looks at a point from above. A place on the surface is projected with equal areas, so the far side
 * lies in the outer ring instead of under the near side.
 *
 * @param {MapVector} at the point in unit space
 * @param {number} radius the radius of the body the point stands on, or 0 for a free point
 * @returns {ScreenPoint} its place, y downwards
 */
function fromAbove(at, radius) {
    if (radius === 0) return [at[0], -at[1]];
    const flat = Math.hypot(at[0], at[1]);
    if (flat === 0) return [0, at[2] < 0 ? radius : 0];
    const reach = Math.sin(Math.acos(clamp(at[2] / radius, -1, 1)) / 2) * radius;
    return [(at[0] / flat) * reach, (-at[1] / flat) * reach];
}

/** Places a level as seen from above. */
export class TopView {
    constructor() {
        /** The centre of the screen in unit space, y downwards, and the zoom. */
        this.centre = { x: 0, y: 0 };
        this.scale = 1;
        this.maxZoom = MAX_ZOOM;
        this.enterFrom = ENTER_FROM;
    }

    /** @returns {boolean} whether the level is zoomed, so there is something to move to */
    get movable() {
        return this.scale > 1;
    }

    /** @returns {boolean} false, because the member chooses the part on screen */
    get whole() {
        return false;
    }

    /**
     * Tells where the view looks.
     *
     * @returns {ViewPoint} its centre and zoom
     */
    look() {
        return { centre: this.centre, scale: this.scale };
    }

    /**
     * Looks somewhere.
     *
     * @param {ViewPoint} point the centre and zoom
     */
    lookAt({ centre: { x, y }, scale }) {
        this.centre = { x, y };
        this.scale = scale;
    }

    /** Shows the whole level again. */
    reset() {
        this.centre = { x: 0, y: 0 };
        this.scale = 1;
    }

    /**
     * Measures the unit of the level.
     *
     * @param {MapSize} size the map area
     * @returns {number} how many pixels 1 has at zoom 1
     */
    unit(size) {
        const { width, height } = freeRoom(size);
        const margin = size.touch ? FRAME_MARGIN.touch : FRAME_MARGIN.mouse;
        return Math.max(LEAST_FIT, Math.min(width, height) / 2 - margin);
    }

    /**
     * Measures the unit of what is on screen. The overview fills the free room, so its axes have a unit
     * each; a level keeps its proportions.
     *
     * @param {string | null} focus the level, or null for the overview
     * @param {MapSize} size the map area
     * @returns {{ x: number, y: number }} how many pixels 1 has along each axis at the current zoom
     */
    units(focus, size) {
        if (focus === null) {
            const { width, height } = freeRoom(size);
            return { x: (width / 2) * this.scale, y: (height / 2) * this.scale };
        }
        const unit = this.unit(size) * this.scale;
        return { x: unit, y: unit };
    }

    /**
     * Tells how much a body has grown with the zoom.
     *
     * @returns {number} the factor
     */
    growth() {
        return Math.min(MAX_GROWTH, Math.sqrt(this.scale));
    }

    /**
     * Prepares the way from unit space to the screen.
     *
     * @param {string | null} focus the level, or null for the overview
     * @param {MapSize} size the map area
     * @returns {(at: ScreenPoint) => ScreenPoint} turns a point, y downwards, into its place on screen
     */
    placer(focus, size) {
        const { x: cx, y: cy } = this.centre;
        const units = this.units(focus, size);
        const middle = freeRoom(size);
        return ([x, y]) => [middle.x + (x - cx) * units.x, middle.y + (y - cy) * units.y];
    }

    /**
     * Places a level.
     *
     * @param {StarmapModel} model the loaded objects
     * @param {string | null} focus the star system, planet or moon, or null for the overview
     * @param {MapSize} size the map area
     * @returns {MapFrame} the level on screen
     */
    frame(model, focus, size) {
        const place = this.placer(focus, size);
        if (focus === null) return overviewFrame(model, place, size, this.scale);
        const unit = this.units(focus, size).x;
        const laid = layOutLevel(model, focus);
        const [ox, oy] = place([0, 0]);
        const zoom = this.growth();
        const spotOf = (/** @type {LaidObject} */ { at, surface }) =>
            place(fromAbove(at, surface ? laid.radius : 0));
        const byId = new Map(laid.objects.map((entry) => [entry.object.id, entry]));
        return {
            focus,
            nodes: laid.objects
                .filter(({ marked }) => marked)
                .map((entry) => {
                    const own = entry.object.id === focus;
                    const look = own ? { own, radius: laid.radius * unit } : { zoom };
                    return objectNode(model, entry.object, spotOf(entry), look);
                }),
            spots: new Map(
                laid.objects
                    .filter(({ marked }) => !marked)
                    .map((entry) => [
                        entry.object.id,
                        { at: spotOf(entry), through: false, dot: true },
                    ]),
            ),
            course: (from, to, arc) => {
                const [start, end] = [byId.get(from), byId.get(to)];
                if (!arc || !start?.surface || !end?.surface) return null;
                return partedRuns(
                    pointsOver(start.at, end.at).map((at) => ({
                        at: place(fromAbove(at, laid.radius)),
                        through: false,
                    })),
                );
            },
            lines: [],
            orbits: laid.objects
                .filter(
                    ({ object, marked }) => marked && object.body !== null && object.id !== focus,
                )
                .map(({ at }) => ({ x: ox, y: oy, r: Math.hypot(at[0], at[1]) * unit }))
                .filter(({ r }) => r > 0),
            equator: laid.radius > 0 ? { x: ox, y: oy, r: laid.radius * unit * EQUATOR } : null,
            nameWidth: null,
            globe: null,
        };
    }

    /**
     * Moves the level with the pointer.
     *
     * @param {number} dx to the right in pixels
     * @param {number} dy down in pixels
     * @param {MapSize} size the map area
     * @param {string | null} focus the level, or null for the overview
     */
    pan(dx, dy, size, focus) {
        this.shift(dx, dy, size, focus);
    }

    /**
     * Moves the centre of the screen, never past the edge of the level.
     *
     * @param {number} dx to the right in pixels
     * @param {number} dy down in pixels
     * @param {MapSize} size the map area
     * @param {string | null} focus the level, or null for the overview
     */
    shift(dx, dy, size, focus) {
        const units = this.units(focus, size);
        this.centre = {
            x: clamp(this.centre.x - dx / units.x, -PAN_LIMIT, PAN_LIMIT),
            y: clamp(this.centre.y - dy / units.y, -PAN_LIMIT, PAN_LIMIT),
        };
    }

    /**
     * Zooms about a point, which stays where it is.
     *
     * @param {number} factor how much nearer, below 1 for farther
     * @param {ScreenPoint} about the point on screen
     * @param {MapSize} size the map area
     * @param {string | null} focus the level, or null for the overview
     * @returns {boolean} whether the zoom changed; false at either end
     */
    zoom(factor, [x, y], size, focus) {
        const scale = clamp(this.scale * factor, 1, MAX_ZOOM);
        if (scale === this.scale) return false;
        if (scale === 1) {
            this.centre = { x: 0, y: 0 };
            this.scale = 1;
            return true;
        }
        const middle = freeRoom(size);
        const offset = [x - middle.x, y - middle.y];
        const before = this.units(focus, size);
        this.scale = scale;
        const after = this.units(focus, size);
        this.centre = {
            x: this.centre.x + offset[0] / before.x - offset[0] / after.x,
            y: this.centre.y + offset[1] / before.y - offset[1] / after.y,
        };
        this.shift(0, 0, size, focus);
        return true;
    }

    /**
     * Brings an object to the middle of the screen, at least three times zoomed. An object that is
     * not on the level changes nothing.
     *
     * @param {string} id the object
     * @param {StarmapModel} model the loaded objects
     * @param {string | null} focus the level
     * @param {MapSize} size the map area
     */
    bringIntoView(id, model, focus, size) {
        const node = this.frame(model, focus, size).nodes.find((one) => one.id === id);
        if (!node) return;
        const growth = Math.max(1, CENTRED_ZOOM / this.scale);
        this.scale *= growth;
        const { x, y } = freeRoom(size);
        this.shift((x - node.x) * growth, (y - node.y) * growth, size, focus);
    }
}
