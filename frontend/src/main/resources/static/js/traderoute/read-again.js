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

/** Reads something again while nobody answers (REQ-TRADE-156). */

/** The first pause before another read and the longest one, in milliseconds. Each is twice the one before. */
const FIRST_PAUSE = 5_000;
const LONGEST_PAUSE = 60_000;

/**
 * What the reads work with.
 *
 * @typedef {object} ReadAgainPorts
 * @property {(run: () => void, delay: number) => number} later runs something after a delay
 * @property {(handle: number) => void} cancel takes that back
 * @property {() => boolean} visible whether somebody can see the page
 */

/** The reads that follow one without an answer, one at a time and none while nobody looks at the page. */
export class ReadAgain {
    /**
     * @param {ReadAgainPorts} ports what the reads work with
     * @param {() => void} read reads
     */
    constructor(ports, read) {
        this.ports = ports;
        this.read = read;
        this.pause = FIRST_PAUSE;
        this.timer = /** @type {number | null} */ (null);
    }

    /** Reads after a pause, unless a read waits already. */
    ask() {
        this.timer ??= this.ports.later(() => {
            this.timer = null;
            if (!this.ports.visible()) {
                this.pause = FIRST_PAUSE;
                return;
            }
            this.pause = Math.min(2 * this.pause, LONGEST_PAUSE);
            this.read();
        }, this.pause);
    }

    /** Takes that somebody answered, so nothing has to be read again. */
    rest() {
        if (this.timer !== null) this.ports.cancel(this.timer);
        this.timer = null;
        this.pause = FIRST_PAUSE;
    }
}
