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
 * The writes of a page to the flight whose end nobody told yet. One set of rules decides what becomes of
 * them (REQ-TRADE-156):
 *
 * - `running`: the job of an edit still runs. What it does to the route is no news.
 * - `unknown`: the answer got lost. The next state of the flight decides: it is as the write wants it, or
 *   it can no longer become so, or it stays as it was for a minute.
 * - `lost` and `missed`: it does not count. This stands until the member puts it away or the next write
 *   counts.
 */

/** @import { Aim } from '/js/traderoute/flight-aims.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */

/** How long a write may stay unknown after it was sent, in milliseconds. */
export const OPEN_FOR = 60_000;

/**
 * What the page says about a write: nobody knows, the flight changed otherwise, or it never arrived.
 *
 * @typedef {'unknown' | 'lost' | 'missed'} Word
 */

/**
 * A write and how it stands.
 *
 * @typedef {object} OpenWrite
 * @property {Aim} aim what tells its end
 * @property {string | null} url its address, null for the job of an edit
 * @property {number} sentAt when it was sent, in milliseconds
 * @property {number} status its HTTP status, 0 without an answer
 * @property {boolean} denied whether the server said that it does not count
 * @property {'running' | 'arrived' | Word} state how it stands
 * @property {boolean} noted whether the member put away what the page says about it
 */

/**
 * What a state of the flight told about the open writes.
 *
 * @typedef {object} WriteNews
 * @property {boolean} late whether one counts after all
 * @property {boolean} lost whether one can no longer count
 * @property {boolean} missed whether one did not arrive in time
 * @property {boolean} over whether one that counts ended its flight
 */

/** @returns {WriteNews} no news */
export const noNews = () => ({ late: false, lost: false, missed: false, over: false });

/** The writes of one page. */
export class OpenWrites {
    constructor() {
        /** @type {Set<OpenWrite>} */
        this.all = new Set();
    }

    /** @returns {boolean} whether the job of an edit still runs */
    get running() {
        return [...this.all].some(({ state }) => state === 'running');
    }

    /** @returns {boolean} whether nobody knows yet what became of a write */
    get unknown() {
        return [...this.all].some(({ state }) => state === 'unknown');
    }

    /** @returns {Word | null} what the page has to say, first of all that something is unknown */
    get word() {
        const said = new Set([...this.all].filter(({ noted }) => !noted).map(({ state }) => state));
        const words = /** @type {const} */ (['unknown', 'lost', 'missed']);
        return words.find((word) => said.has(word)) ?? null;
    }

    /**
     * Follows a write in the place of an earlier one to the same address.
     *
     * @param {OpenWrite} write the write
     * @param {'running' | 'unknown'} state how it stands
     */
    follow(write, state) {
        if (write.url !== null) this.forget(({ url }) => url === write.url);
        write.state = state;
        this.all.add(write);
    }

    /**
     * Forgets writes.
     *
     * @param {(write: OpenWrite) => boolean} which which ones
     */
    forget(which) {
        for (const write of this.all) if (which(write)) this.all.delete(write);
    }

    /** Puts away what the page says. The end of an unknown write is told all the same. */
    note() {
        this.forget(isOver);
        for (const write of this.all) write.noted = true;
    }

    /**
     * Takes a write of the page that counts.
     *
     * @param {string} url its address, which settles an earlier one to it as well
     * @param {Flight | null} flight the flight after it
     */
    confirm(url, flight) {
        this.forget((write) => flight === null || write.url === url || isOver(write));
    }

    /**
     * Takes a state of the flight.
     *
     * @param {Flight | null} flight the state
     * @param {number} now the time in milliseconds
     * @returns {WriteNews} what it tells
     */
    meet(flight, now) {
        const news = noNews();
        for (const write of this.all) {
            const { aim, state, status, sentAt } = write;
            if (state !== 'running' && state !== 'unknown') continue;
            if (aim.reached(flight, status)) {
                write.state = 'arrived';
                if (state === 'running') continue;
                this.all.delete(write);
                news.late = true;
                news.over ||= aim.ends === true;
            } else if (state === 'unknown') {
                const lost = write.denied || !aim.arrives(flight);
                if (!lost && now - sentAt < OPEN_FOR) continue;
                write.state = lost ? 'lost' : 'missed';
                write.noted = false;
                news[write.state] = true;
            }
        }
        if (flight === null) this.forget(isOver);
        return news;
    }
}

/**
 * Whether a write does not count.
 *
 * @param {OpenWrite} write the write
 * @returns {boolean} true once that is known
 */
const isOver = ({ state }) => state === 'lost' || state === 'missed';
