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

/** Lets the buttons that move a convoy take one tap at a time, whatever surface shows them (REQ-TRADE-156). */

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightOutcome, FlightPorts } from '/js/traderoute/flight-store.js' */

/**
 * How long the buttons rest once they mean something else, in milliseconds, so the second half of a double
 * tap counts for nothing.
 */
const REST = 500;

/**
 * The pace of the buttons of one surface.
 *
 * @template {string} Act
 */
export class FlightPace {
    /**
     * @param {Pick<FlightPorts, 'later' | 'cancel'>} timers runs something after a delay
     * @param {() => void} draw draws the buttons again
     */
    constructor(timers, draw) {
        this.timers = timers;
        this.draw = draw;
        /** The button whose write is under way. */
        this.sending = /** @type {Act | null} */ (null);
        /** What the buttons do and to what, as they were drawn last. */
        this.meaning = '';
        /** The timer of the buttons that rest. */
        this.resting = /** @type {number | null} */ (null);
    }

    /** @returns {boolean} whether the buttons take no tap */
    get locked() {
        return this.sending !== null || this.resting !== null;
    }

    /**
     * Sends what a button writes, unless another write is under way.
     *
     * @param {Act} act the button
     * @param {() => Promise<FlightOutcome>} write sends it
     * @returns {Promise<FlightOutcome | null>} how it ended, null when it was not sent
     */
    async send(act, write) {
        if (this.sending !== null) return null;
        this.sending = act;
        this.draw();
        const outcome = await write();
        this.sending = null;
        return outcome;
    }

    /**
     * Lets the buttons rest for a moment once they do something else or do it to another state of the flight.
     *
     * @param {Flight} flight the flight as it is about to show
     * @param {{ act: Act }[]} buttons the buttons it is about to show
     */
    follow({ id, step }, buttons) {
        const meaning = [id, step, ...buttons.map(({ act }) => act)].join(' ');
        if (buttons.length === 0 || meaning === this.meaning) return;
        this.meaning = meaning;
        this.leave();
        this.resting = this.timers.later(() => {
            this.resting = null;
            this.draw();
        }, REST);
    }

    /** Lets the buttons rest no longer, which draws nothing any more. */
    leave() {
        if (this.resting !== null) this.timers.cancel(this.resting);
        this.resting = null;
    }
}
