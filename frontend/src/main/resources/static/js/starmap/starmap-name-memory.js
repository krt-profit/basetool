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
 * Remembers where the names of the map stand from one drawing to the next, and knows whether the map
 * is still being moved (REQ-MAP-012).
 */

/** @import { MapView } from '/js/starmap/starmap-frame.js' */
/** @import { KeptSpots, NameState } from '/js/starmap/starmap-name-times.js' */

/** How long the map rests before its names look for new spots, in milliseconds. */
const SETTLE_DELAY = 200;

/** Keeps the spots of the names of one level in one view. */
export class NameMemory {
    /** @param {() => void} onSettled hears that a movement has ended, so that names may move */
    constructor(onSettled) {
        this.onSettled = onSettled;
        /** @type {KeptSpots | null} */
        this.kept = null;
        /** @type {MapView | null} */
        this.view = null;
        /** @type {string | null} */
        this.focus = null;
        /** @type {number | null} */
        this.waiting = null;
    }

    /** Hears that the map moves, by hand or smoothly. */
    moved() {
        this.settled();
        this.waiting = window.setTimeout(() => {
            this.waiting = null;
            this.onSettled();
        }, SETTLE_DELAY);
    }

    /** Hears that the map has reached its place in one step. */
    settled() {
        if (this.waiting !== null) window.clearTimeout(this.waiting);
        this.waiting = null;
    }

    /**
     * Tells what the names of a level go by. Another level or view starts without a memory.
     *
     * @param {MapView} view the view that is drawn
     * @param {string | null} focus the level that is drawn
     * @returns {NameState} the spots of the drawing before, whether the map moves, and the time
     */
    before(view, focus) {
        if (view !== this.view || focus !== this.focus) this.kept = null;
        this.view = view;
        this.focus = focus;
        return { kept: this.kept, moving: this.waiting !== null, now: performance.now() };
    }

    /**
     * Remembers the names of a drawing.
     *
     * @param {KeptSpots} kept their spots
     */
    keep(kept) {
        this.kept = kept;
    }
}
