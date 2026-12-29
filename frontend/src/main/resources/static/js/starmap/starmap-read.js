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
 * One thing the page reads beside the star systems, again and again (REQ-MAP-035). What was read
 * stays while it is read again, when that fails, and when the budget refuses it; after a refusal it
 * tries again by itself.
 */

/** @import { LoadState } from '/js/starmap/starmap-loader.js' */

/** @typedef {LoadState | 'limited'} ReadState */

/** The HTTP status of a request over the budget. */
const TOO_MANY_REQUESTS = 429;

/** How long a refusal that names no time holds, in seconds. */
const DEFAULT_WAIT = 60;

/** @template T */
export class MapRead {
    /**
     * @param {() => Promise<T>} read reads it
     * @param {() => void} onState hears of every change
     */
    constructor(read, onState) {
        this.read = read;
        this.onState = onState;
        /** @type {ReadState} */
        this.state = 'waiting';
        /** @type {T | null} */
        this.answer = null;
        /** Whether it has to be read once more after the running read. */
        this.due = false;
        /** Whether nobody needs the answer any more. */
        this.resting = false;
    }

    /** Reads it, also again. A second call joins the running one, and a refusal is waited for. */
    async load() {
        this.resting = false;
        if (this.state === 'loading' || this.state === 'limited') return;
        this.state = 'loading';
        this.onState();
        try {
            this.answer = await this.read();
            this.state = 'ready';
        } catch (error) {
            const { status, retryAfter } = /** @type {KrtReadError} */ (error);
            this.state = status === TOO_MANY_REQUESTS ? 'limited' : 'failed';
            if (this.state === 'limited') {
                const wait = (retryAfter ?? DEFAULT_WAIT) * 1_000;
                window.setTimeout(() => this.resume(), wait);
            }
        }
        this.onState();
        const { due } = this;
        this.due = false;
        if (due) this.again();
    }

    /** Ends a refusal and tries again, unless nobody needs the answer any more. */
    resume() {
        this.state = 'waiting';
        if (!this.resting) this.load();
    }

    /** Reads it again because it changed: after the running read, or when a refusal ends. */
    again() {
        this.due = this.state === 'loading';
        this.load();
    }

    /** Gives up the next try, because nobody needs the answer any more. */
    rest() {
        this.resting = true;
        this.due = false;
    }

    /** @returns {boolean} whether it is being read for somebody who waits for the answer */
    get isRunning() {
        return this.state === 'loading' && !this.resting;
    }

    /** @returns {ReadState | null} the state when the member has to hear of it, else null */
    get news() {
        const silent = this.state === 'loading' ? this.answer !== null : false;
        return silent || this.state === 'waiting' || this.state === 'ready' ? null : this.state;
    }
}
