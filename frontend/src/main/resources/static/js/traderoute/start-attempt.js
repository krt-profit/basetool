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

/** What names a member's attempt to start a flight (REQ-TRADE-135). */

import { keep, readKept } from '/js/traderoute/kept-value.js';

/** What the keys of the attempts in the browser tab begin with. */
const ATTEMPT_KEY = 'trade_route_start:';

/**
 * The id of an attempt to start a flight. Every repeat sends the same one, whatever route it flies, so the
 * server starts at most one flight for all of them, however late a request arrives. A refusal does not end
 * the attempt, as an earlier request of it may still be under way. The id outlives a reload of the tab.
 */
export class StartAttempt {
    /**
     * @param {string} home where the flight is started
     * @param {() => Pick<Storage, 'getItem' | 'setItem'>} storage opens the storage of the tab, which may
     *     refuse
     * @param {() => string} newId makes an id
     */
    constructor(home, storage, newId) {
        this.key = ATTEMPT_KEY + home;
        this.storage = storage;
        this.newId = newId;
        this.id = /** @type {string | null} */ (readKept(storage, this.key));
    }

    /** @returns {string} the id of the attempt, which begins here unless one is open */
    begin() {
        if (this.id === null) this.hold(this.newId());
        return /** @type {string} */ (this.id);
    }

    /** Ends the attempt, so the next start is one of its own. */
    end() {
        if (this.id !== null) this.hold(null);
    }

    /**
     * Ends the attempt when a flight came of it.
     *
     * @param {string | null | undefined} startId the id a flight was started with
     * @returns {boolean} whether it is the one of this attempt
     */
    meet(startId) {
        const isMet = this.id !== null && this.id === startId;
        if (isMet) this.end();
        return isMet;
    }

    /**
     * Keeps the id here and in the tab.
     *
     * @param {string | null} id the id, null for none
     */
    hold(id) {
        this.id = id;
        keep(this.storage, this.key, id);
    }
}
