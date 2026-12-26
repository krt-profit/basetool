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
 * The view *Schema* (REQ-MAP-026): the tree of a level in rows, without position or distance, zoomed 1
 * to 2 times. It places the nodes and draws nothing.
 */

import { WAY_PIECES } from '/js/starmap/starmap-courses.js';
import { MARKER_RADIUS, objectNode, overviewFrame } from '/js/starmap/starmap-frame.js';
import { isPlace } from '/js/starmap/starmap-model.js';
import { comparePlaces, fromCentreOutwards } from '/js/starmap/starmap-place-groups.js';
import { freeRoom } from '/js/starmap/starmap-room.js';

/** @import { MapFrame, MapLine, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { ViewPoint } from '/js/starmap/starmap-glide.js' */
/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */

/** How far the view zooms in. */
const SCHEMA_ZOOM = 2;

/** The height of a row at zoom 1, in pixels. */
const ROW_HEIGHT = { mouse: 26, touch: 32 };

/** The least width of a column at zoom 1, in pixels. */
const COLUMN_WIDTH = 226;

/** Where the root stands in the free part of the map area and how the rows follow it, in pixels at zoom 1. */
const TREE = { left: 28, top: 28, trunk: 18, firstRow: 36, branch: 26 };

/** The room left of a column for the ways and their texts, in pixels. */
const WAY_ROOM = 120;

/** How far a way bends to the left of its column: at least, at most, and per pixel between its ends. */
const WAY_BEND = { least: 14, most: 38, share: 0.12 };

/** The room below the last row, so the buttons of the map never hide it, in pixels. */
const ROOM_BELOW = 72;

/** The gap between a name and the next column, in pixels. */
const NAME_GAP = 12;

/**
 * The tree of a level.
 *
 * @typedef {object} LevelTree
 * @property {MapObject | null} root the level's own body, or the star of a system
 * @property {MapObject[]} rows the planets or moons from the centre outwards, then the places by kind
 */

/**
 * Reads the tree of a level.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} focus the star system, planet or moon
 * @returns {LevelTree} the tree
 */
function treeOf(model, focus) {
    const drawn = model.membersOf(focus).filter((object) => object.drawn);
    const root = model.objects.get(focus) ?? drawn.find(({ body }) => body === 'STAR') ?? null;
    const others = drawn.filter((object) => object !== root);
    return {
        root,
        rows: [
            ...others.filter((object) => !isPlace(object)).sort(fromCentreOutwards(model, focus)),
            ...others.filter(isPlace).sort(comparePlaces),
        ],
    };
}

/**
 * Leads a way beside the names: a bend to the left within one column, else over the line that joins the
 * columns.
 *
 * @param {ScreenPoint} from where it begins
 * @param {ScreenPoint} to where it ends
 * @param {{ bus: number, scale: number, joined: boolean }} tree the height of the line that joins the
 *     columns, the zoom, and whether both ends belong to one column
 * @returns {ScreenPoint[]} its points
 */
function besideNames(from, to, { bus, scale, joined }) {
    const [least, most] = [WAY_BEND.least * scale, WAY_BEND.most * scale];
    if (!joined) {
        const lane = (/** @type {ScreenPoint} */ [x]) => x - most;
        return [
            from,
            [lane(from), from[1]],
            [lane(from), bus],
            [lane(to), bus],
            [lane(to), to[1]],
            to,
        ];
    }
    const bend = Math.min(most, least + Math.abs(to[1] - from[1]) * WAY_BEND.share);
    const left = Math.min(from[0], to[0]) - bend;
    return Array.from({ length: WAY_PIECES + 1 }, (_, index) => {
        const share = index / WAY_PIECES;
        const [out, back] = [(1 - share) ** 2 * (1 + 2 * share), share ** 2 * (3 - 2 * share)];
        const aside = (4 * share * (1 - share)) ** 0.5;
        const x = from[0] * out + to[0] * back;
        return [x + (left - Math.min(from[0], to[0])) * aside, from[1] * out + to[1] * back];
    });
}

/** Places a level as a tree. */
export class SchemaView {
    constructor() {
        /** The top left corner of the screen on the tree, and the zoom. */
        this.centre = { x: 0, y: 0 };
        this.scale = 1;
        this.maxZoom = SCHEMA_ZOOM;
        this.enterFrom = SCHEMA_ZOOM;
        /** The size of the tree at zoom 1. */
        this.extent = { width: 0, height: 0 };
    }

    /** @returns {boolean} true, because a long tree is moved at any zoom */
    get movable() {
        return true;
    }

    /** @returns {boolean} true, because the tree is a list and its rows below the edge belong to it */
    get whole() {
        return true;
    }

    /**
     * Tells where the view looks.
     *
     * @returns {ViewPoint} its corner and zoom
     */
    look() {
        return { centre: this.centre, scale: this.scale };
    }

    /**
     * Looks somewhere.
     *
     * @param {ViewPoint} point the corner and zoom
     */
    lookAt({ centre: { x, y }, scale }) {
        this.centre = { x, y };
        this.scale = scale;
    }

    /** Shows the beginning of the tree again. */
    reset() {
        this.lookAt({ centre: { x: 0, y: 0 }, scale: 1 });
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
        const place = (/** @type {number} */ x, /** @type {number} */ y) =>
            /** @type {ScreenPoint} */ ([
                (x - this.centre.x) * this.scale,
                (y - this.centre.y) * this.scale,
            ]);
        const free = freeRoom(size);
        if (focus === null) {
            this.extent = { width: size.width, height: size.height };
            return overviewFrame(
                model,
                ([x, y]) => place(free.x + (x * free.width) / 2, free.y + (y * free.height) / 2),
                size,
                this.scale,
            );
        }
        const { root, rows } = treeOf(model, focus);
        const rowHeight = size.touch ? ROW_HEIGHT.touch : ROW_HEIGHT.mouse;
        const width = free.width - TREE.left;
        const top = free.y - free.height / 2 + TREE.top;
        const above = top + TREE.firstRow;
        const fitting = Math.max(1, Math.floor((size.height - above - ROOM_BELOW) / rowHeight));
        const gutter = model.passed.size > 0 ? WAY_ROOM : 0;
        const room = Math.max(1, Math.floor(width / (COLUMN_WIDTH + gutter)));
        const columns = Math.max(1, Math.min(room, Math.ceil(rows.length / fitting)));
        const perColumn = Math.ceil(rows.length / columns);
        const columnWidth = width / columns;
        this.extent = {
            width: size.width,
            height: Math.max(size.height, above + perColumn * rowHeight + ROOM_BELOW),
        };

        const left = free.x - free.width / 2 + TREE.left + gutter;
        const trunkAt = (/** @type {number} */ column) => left + column * columnWidth;
        const rowAt = (/** @type {number} */ row) => above + row * rowHeight;
        const bus = top + TREE.trunk;
        /** @type {MapLine[]} */
        const lines = [];
        if (rows.length > 0) {
            const last = Math.ceil(rows.length / perColumn) - 1;
            if (root) {
                lines.push({
                    type: 'trunk',
                    from: place(left, top),
                    to: place(left, bus),
                });
            }
            lines.push({
                type: 'trunk',
                from: place(left, bus),
                to: place(trunkAt(last), bus),
            });
            for (let column = 0; column <= last; column++) {
                const inColumn = Math.min(perColumn, rows.length - column * perColumn);
                lines.push({
                    type: 'trunk',
                    from: place(trunkAt(column), bus),
                    to: place(trunkAt(column), rowAt(inColumn - 1)),
                });
            }
        }
        const nodes = rows.map((object, index) => {
            const [column, row] = [Math.floor(index / perColumn), index % perColumn];
            const [x, y] = [trunkAt(column), rowAt(row)];
            const at = place(x + TREE.branch, y);
            lines.push({ type: 'branch', from: place(x, y), to: [at[0] - MARKER_RADIUS, at[1]] });
            return objectNode(model, object, at);
        });
        if (root) {
            const look = { own: root.id === focus };
            nodes.unshift(objectNode(model, root, place(left, top), look));
        }
        const columnOf = new Map(rows.map(({ id }, index) => [id, Math.floor(index / perColumn)]));
        const spotOf = new Map(
            nodes.map(({ id, x, y }) => [id, /** @type {ScreenPoint} */ ([x, y])]),
        );
        return {
            focus,
            nodes,
            direct: true,
            course: (from, to) => {
                const [start, end] = [spotOf.get(from), spotOf.get(to)];
                if (!start || !end) return null;
                const joined = (columnOf.get(from) ?? 0) === (columnOf.get(to) ?? 0);
                const tree = { bus: place(0, bus)[1], scale: this.scale, joined };
                return [{ points: besideNames(start, end, tree), through: false }];
            },
            lines,
            orbits: [],
            equator: null,
            nameWidth: (columnWidth - gutter - TREE.branch) * this.scale - MARKER_RADIUS - NAME_GAP,
            globe: null,
        };
    }

    /**
     * Moves the tree with the pointer, never past its ends.
     *
     * @param {number} dx to the right in pixels
     * @param {number} dy down in pixels
     * @param {MapSize} size the map area
     */
    pan(dx, dy, { width, height }) {
        const within = (/** @type {number} */ value, /** @type {number} */ most) =>
            Math.max(0, Math.min(Math.max(0, most), value));
        this.centre = {
            x: within(this.centre.x - dx / this.scale, this.extent.width - width / this.scale),
            y: within(this.centre.y - dy / this.scale, this.extent.height - height / this.scale),
        };
    }

    /**
     * Zooms about a point, which stays where it is.
     *
     * @param {number} factor how much nearer, below 1 for farther
     * @param {ScreenPoint} about the point on screen
     * @param {MapSize} size the map area
     * @returns {boolean} whether the zoom changed; false at either end
     */
    zoom(factor, [x, y], size) {
        const scale = Math.max(1, Math.min(SCHEMA_ZOOM, this.scale * factor));
        if (scale === this.scale) return false;
        const shift = 1 / this.scale - 1 / scale;
        this.lookAt({
            centre: { x: this.centre.x + x * shift, y: this.centre.y + y * shift },
            scale,
        });
        this.pan(0, 0, size);
        return true;
    }

    /**
     * Brings an object to the middle of the screen, as far as the tree reaches.
     *
     * @param {string} id the object
     * @param {StarmapModel} model the loaded objects
     * @param {string | null} focus the level
     * @param {MapSize} size the map area
     */
    bringIntoView(id, model, focus, size) {
        const node = this.frame(model, focus, size).nodes.find((one) => one.id === id);
        const { x, y } = freeRoom(size);
        if (node) this.pan(x - node.x, y - node.y, size);
    }
}
