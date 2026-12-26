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
 * Moves a member through the levels of the map (REQ-MAP-011, REQ-MAP-027): what a tap, a zoom, an
 * arrow key or Escape does to level, selection, keyboard cursor and view. It knows nothing of the
 * page.
 */

import { isEnterable } from '/js/starmap/starmap-model.js';
import { freeRoom } from '/js/starmap/starmap-room.js';

/** @import { MapNode, MapSize, MapView, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * Where the member is.
 *
 * @typedef {object} MapPlace
 * @property {string | null} focus the star system, planet or moon on screen, or null for the overview
 * @property {string | null} selected the chosen object, or the level itself
 * @property {string | null} cursor the node the keyboard stands on
 * @property {string | null} [looked] an object brought into view without choosing it, until the next
 *     choice
 * @property {string[] | null} listed the places of a group the list shows alone
 */

/** How long a zoom rests after it left or entered a level, in milliseconds. */
const PAUSE = 600;

/** How far a member zooms out at the end of a level before it is left, in doublings. */
const PULL = 0.7;

/** How near the point zoomed about a body must be to be entered, in pixels beside its radius. */
const ENTER_WITHIN = 60;

/** How much a button, a key or a chosen group zooms. */
const STEP = { button: 1.6, group: 2.4 };

/** How far an arrow key moves a level that has nothing in that direction, as a share. */
const PAN_STEP = 0.25;

/** What a pixel beside the direction of an arrow key costs against one along it. */
const SIDEWAYS = 2.5;

/** Holds where the member is and moves them. */
export class MapNavigator {
    /**
     * @param {StarmapModel} model the loaded objects
     * @param {MapView} view the view on screen
     */
    constructor(model, view) {
        this.model = model;
        this.view = view;
        /** @type {MapPlace} */
        this.standing = { focus: null, selected: null, cursor: null, listed: null };
        /**
         * Takes a star or place in place of the selection, or null while a choice selects.
         *
         * @type {((id: string) => void) | null}
         */
        this.pick = null;
        /** When the last zoom movement was, while a pause holds it back. */
        this.pausedAt = -Infinity;
        this.pulled = 0;
    }

    /** @returns {MapPlace} where the member is */
    get place() {
        return this.standing;
    }

    /** @param {MapPlace} place where the member goes; what they chose or look at stays shown */
    set place(place) {
        this.standing = place;
        this.model.chosen = place.selected ?? place.looked ?? null;
    }

    /**
     * Goes to a level.
     *
     * @param {string | null} focus the star system, planet or moon, or null for the overview
     * @param {Partial<Pick<MapPlace, 'selected' | 'cursor' | 'looked'>>} [marks] the chosen object, the
     *     node the keyboard stands on and the object looked at
     */
    go(focus, { selected = null, cursor = null, looked = null } = {}) {
        if (focus !== this.place.focus) this.view.reset();
        this.place = { focus, selected, cursor, looked, listed: null };
        this.pulled = 0;
    }

    /**
     * Opens a system or body, or chooses a star or place and brings it into view. The level on screen is
     * chosen itself. While something else takes the choice, nothing is selected.
     *
     * @param {string} id the system or object
     * @param {MapSize} size the map area
     */
    open(id, size) {
        if (id === this.place.focus) {
            this.place = { ...this.place, selected: this.pick ? null : id, listed: null };
            return;
        }
        const object = this.model.objects.get(id);
        if (!object || isEnterable(object)) {
            this.go(id);
            return;
        }
        this.pick?.(id);
        this.go(this.model.homeOf(object), { selected: this.pick ? null : id, cursor: id });
        this.view.bringIntoView(id, this.model, this.place.focus, size);
    }

    /**
     * Goes to the level where an object has a marker and brings it into view without choosing it.
     *
     * @param {string} id the object
     * @param {MapSize} size the map area
     */
    look(id, size) {
        const object = this.model.objects.get(id);
        if (!object) return;
        this.go(this.model.parentOf(id), { cursor: id, looked: id });
        this.view.bringIntoView(id, this.model, this.place.focus, size);
    }

    /**
     * Leaves the level for the one above and stands on what was left.
     *
     * @returns {boolean} false in the overview
     */
    up() {
        const { focus } = this.place;
        if (focus === null) return false;
        this.go(this.model.parentOf(focus), { cursor: focus });
        return true;
    }

    /**
     * Does what a tap on a node or Enter does: enters a system or body, chooses a star or place, zooms
     * into a group, or lists its places in place of the chosen object when it cannot be zoomed further.
     *
     * @param {MapNode | null} node the node, or null for the empty map, which clears the selection
     * @param {MapSize} size the map area
     */
    activate(node, size) {
        if (!node) {
            this.place = { focus: this.place.focus, selected: null, cursor: null, listed: null };
        } else if (node.type === 'group') {
            const nearer = this.view.scale * STEP.group <= this.view.maxZoom;
            if (nearer) this.view.zoom(STEP.group, [node.x, node.y], size, this.place.focus);
            this.place = {
                ...this.place,
                selected: nearer ? this.place.selected : null,
                cursor: node.id,
                listed: nearer ? null : node.members,
            };
        } else if (node.type === 'place' || node.type === 'star') {
            this.pick?.(node.id);
            const selected = this.pick ? null : node.id;
            this.place = { focus: this.place.focus, selected, cursor: node.id, listed: null };
        } else {
            this.go(node.id);
        }
    }

    /**
     * Zooms by wheel or pinch. After it entered or left a level it rests until no such movement came
     * for 0.6 s, so one movement passes one level.
     *
     * @param {number} factor how much nearer, below 1 for farther
     * @param {ScreenPoint} about the point that stays where it is
     * @param {{ size: MapSize, nodes: MapNode[], now: number }} screen the map area, its nodes and the
     *     time in milliseconds
     */
    zoomBy(factor, about, { size, nodes, now }) {
        if (now - this.pausedAt < PAUSE) {
            this.pausedAt = now;
            return;
        }
        if (factor > 1) this.pulled = 0;
        const crossed = factor > 1 ? this.enterNear(nodes, about) : this.pullOut(factor);
        if (crossed) {
            this.pausedAt = now;
            return;
        }
        if (this.view.zoom(factor, about, size, this.place.focus)) this.pulled = 0;
        this.place = { ...this.place, listed: null };
    }

    /**
     * Zooms by button or key about the chosen object, the keyboard cursor or the middle. At the end of
     * a level a further step out leaves it.
     *
     * @param {'in' | 'out'} direction nearer or farther
     * @param {{ size: MapSize, nodes: MapNode[], held?: boolean }} screen the map area, its nodes, and
     *     whether the key is held, which never passes a level
     */
    step(direction, { size, nodes, held = false }) {
        const { selected, cursor } = this.place;
        const node = nodes.find(({ id }) => id === (cursor ?? selected));
        const { x, y } = node ?? freeRoom(size);
        /** @type {ScreenPoint} */
        const about = [x, y];
        const factor = direction === 'in' ? STEP.button : 1 / STEP.button;
        if (!held && direction === 'in' && this.enterNear(nodes, about)) return;
        const zoomed = this.view.zoom(factor, about, size, this.place.focus);
        if (zoomed) this.place = { ...this.place, listed: null };
        else if (direction === 'out' && !held) this.up();
    }

    /**
     * Counts a zoom out at the end of the level and leaves it when it went far enough.
     *
     * @param {number} factor how much farther
     * @returns {boolean} whether the level was left
     */
    pullOut(factor) {
        if (this.view.scale > 1 || this.place.focus === null) return false;
        this.pulled -= Math.log2(factor);
        return this.pulled >= PULL && this.up();
    }

    /**
     * Enters the system or body a member zoomed into.
     *
     * @param {MapNode[]} nodes the nodes on screen
     * @param {ScreenPoint} about the point zoomed about
     * @returns {boolean} whether a level was entered
     */
    enterNear(nodes, about) {
        if (this.view.scale < this.view.enterFrom) return false;
        const near = nodes
            .filter(({ type, own }) => !own && ['system', 'planet', 'moon'].includes(type))
            .map(({ id, x, y, r }) => ({
                id,
                gap: Math.hypot(x - about[0], y - about[1]) - r,
            }))
            .filter(({ gap }) => gap < ENTER_WITHIN)
            .sort((a, b) => a.gap - b.gap);
        if (near.length === 0) return false;
        this.go(near[0].id);
        return true;
    }

    /**
     * Moves the keyboard to the next node in a direction. Without a cursor it takes the node nearest to
     * the middle; without a node in that direction a movable level moves.
     *
     * @param {ScreenPoint} direction one step to the right and down
     * @param {{ size: MapSize, nodes: MapNode[] }} screen the map area and its nodes
     */
    moveCursor([dx, dy], { size, nodes }) {
        const targets = nodes.filter(({ own }) => !own);
        const from = targets.find(({ id }) => id === this.place.cursor);
        const start = from ?? freeRoom(size);
        const best = targets
            .filter((node) => node !== from)
            .map((node) => {
                const [ox, oy] = [node.x - start.x, node.y - start.y];
                const along = ox * dx + oy * dy;
                const beside = Math.abs(ox * dy - oy * dx);
                return from
                    ? { id: node.id, along, cost: along + SIDEWAYS * beside }
                    : { id: node.id, along: 1, cost: Math.hypot(ox, oy) };
            })
            .filter(({ along }) => along > 0)
            .sort((a, b) => a.cost - b.cost);
        if (best.length > 0) {
            this.place = { ...this.place, cursor: best[0].id };
        } else if (this.view.movable) {
            const [x, y] = [-dx * size.width * PAN_STEP, -dy * size.height * PAN_STEP];
            this.view.pan(x, y, size, this.place.focus);
        }
    }

    /** Forgets the chosen object and the places of an opened group. */
    deselect() {
        this.place = { ...this.place, selected: null, listed: null };
    }

    /**
     * Does what Escape does: clears the selection, else goes one level up.
     *
     * @returns {boolean} false when there was nothing to clear or leave
     */
    escape() {
        if (this.place.selected === null && this.place.listed === null) return this.up();
        this.deselect();
        return true;
    }
}
