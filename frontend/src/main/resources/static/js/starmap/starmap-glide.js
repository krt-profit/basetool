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

/** Moves a view smoothly from where it was to where it goes (REQ-MAP-027). */

/**
 * Where a view looks.
 *
 * @typedef {object} ViewPoint
 * @property {Record<string, number>} centre the centre of the screen as `x` and `y`, and for the globe
 *     how it is turned as `yaw` and `pitch`
 * @property {number} scale the zoom
 */

/**
 * What the browser provides for a movement.
 *
 * @typedef {object} GlideClock
 * @property {(step: (now: number) => void) => number} request asks for the next frame
 * @property {(handle: number) => void} cancel takes the request back
 * @property {() => boolean} still whether movements are replaced by a cut
 */

/** How long a movement takes, in milliseconds. */
const DURATION = 240;

/** Runs one movement at a time. */
export class Glide {
    /**
     * @param {{ look: () => ViewPoint, lookAt: (point: ViewPoint) => void }} view the view
     * @param {(moving: boolean) => void} draw draws the view, during a movement or after a cut
     * @param {GlideClock} clock the browser's frames
     */
    constructor(view, draw, clock) {
        this.view = view;
        this.draw = draw;
        this.clock = clock;
        /** @type {{ handle: number, to: ViewPoint } | null} */
        this.running = null;
    }

    /** Ends a running movement at its goal. */
    finish() {
        if (!this.running) return;
        this.clock.cancel(this.running.handle);
        this.view.lookAt(this.running.to);
        this.running = null;
    }

    /**
     * Changes the view and moves there, or cuts when the member wants no movement.
     *
     * @param {() => boolean} change changes the view and tells whether it still shows the same level;
     *     another level always appears at once
     */
    run(change) {
        this.finish();
        const from = this.view.look();
        const same = change();
        const to = this.view.look();
        const moved =
            from.scale !== to.scale ||
            Object.keys(to.centre).some((axis) => from.centre[axis] !== to.centre[axis]);
        if (!same || !moved || this.clock.still()) {
            this.draw(false);
            return;
        }
        /** @type {number | null} */
        let start = null;
        const step = (/** @type {number} */ now) => {
            start ??= now;
            const time = Math.min(1, (now - start) / DURATION);
            const eased = 1 - (1 - time) ** 3;
            this.view.lookAt(time < 1 ? between(from, to, eased) : to);
            this.running = time < 1 ? { handle: this.clock.request(step), to } : null;
            this.draw(true);
        };
        this.view.lookAt(from);
        this.running = { handle: this.clock.request(step), to };
    }
}

/**
 * Finds a point between two, the zoom in equal ratios.
 *
 * @param {ViewPoint} from where the movement begins
 * @param {ViewPoint} to where it ends
 * @param {number} share how much of it is done, from 0 to 1
 * @returns {ViewPoint} the point
 */
function between(from, to, share) {
    return {
        centre: Object.fromEntries(
            Object.entries(to.centre).map(([axis, end]) => [
                axis,
                from.centre[axis] + (end - from.centre[axis]) * share,
            ]),
        ),
        scale: from.scale * (to.scale / from.scale) ** share,
    };
}
