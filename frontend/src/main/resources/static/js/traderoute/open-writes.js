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
 * - `running`: the write is on its way, or the job of an edit still runs. What it does is no news.
 * - `unknown`: the answer got lost, or the flight could not be read after it. The next state of the flight
 *   decides: it is as the write wants it, or it can no longer become so, or it stays as it was for a minute.
 * - `missed`: it did not arrive so far. Nothing bounds how long a request or the job of an edit takes, so
 *   the flight still decides.
 * - `lost`: it can no longer count.
 *
 * What the page says stands until the member puts it away, the next write counts or the flight is over. Of
 * two writes to one address it speaks about the later one, and of the earlier one only when it counts.
 */

/** @import { Aim, Vague } from '/js/traderoute/flight-aims.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */

/** After how long the page says that a write did not arrive, in milliseconds since it was sent. */
export const OPEN_FOR = 60_000;

/**
 * What the page says about a write: nobody knows, the flight changed otherwise, or it did not arrive.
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
 * @property {boolean | null} told whether the server said that it counts, null while it said neither
 * @property {'running' | 'arrived' | Word} state how it stands
 * @property {boolean} noted whether the member put away what the page says about it
 * @property {boolean} replaced whether the member wrote to the same address again
 * @property {number} endsTold how often the page had told, when the member asked for it, that the flight of
 *     a write is over
 * @property {number} vaguesTold how often it had told then what came about, whoever did it
 */

/**
 * What a state of the flight told about the open writes.
 *
 * @typedef {object} WriteNews
 * @property {boolean} late whether one counts after all
 * @property {Vague | null} vague what is as one wants it, although it may be the work of others
 * @property {boolean} lost whether one can no longer count
 * @property {boolean} missed whether one did not arrive so far
 * @property {boolean} gone whether one to a flight that is over does not count
 * @property {boolean} over whether one that counts ended its flight
 */

/** @returns {WriteNews} no news */
export const noNews = () => ({
    late: false,
    vague: null,
    lost: false,
    missed: false,
    gone: false,
    over: false,
});

/**
 * Decides what the flight tells about a write.
 *
 * @param {Pick<OpenWrite, 'aim' | 'state' | 'status' | 'told'>} write the write
 * @param {Flight | null | undefined} flight the flight as it was read, undefined where it could not be read
 * @returns {'counts' | 'open' | 'over'} whether it counts, may still count or does not count
 */
export function verdictOn({ aim, state, status, told }, flight) {
    if (state === 'arrived') return 'counts';
    if (flight === undefined) return 'open';
    if (told === true || aim.reached(flight, status)) return 'counts';
    return told === false || !aim.arrives(flight) ? 'over' : 'open';
}

/**
 * Finds what a flight that is as a write wants it tells, where that may be the work of others.
 *
 * @param {Pick<OpenWrite, 'aim' | 'told'>} write the write
 * @param {Flight | null} flight the flight
 * @returns {Vague | null} what came about, null where it was the write
 */
export const vagueOn = ({ aim, told }, flight) => (told ? null : (aim.vague?.(flight) ?? null));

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

    /** @returns {boolean} whether a write may still count, also one that did not arrive so far */
    get waits() {
        return [...this.all].some(mayCount);
    }

    /**
     * Whether a write may still count.
     *
     * @param {OpenWrite} write the write
     * @returns {boolean} false once its end is known or a later write took its place
     */
    awaits(write) {
        return mayCount(write) && this.all.has(write);
    }

    /**
     * Finds what the page has to say, first of all that something is unknown.
     *
     * @param {Flight | null} flight the flight that shows
     * @returns {Word | null} the word, of a start only while no other flight than the one it replaces runs
     */
    wordOn(flight) {
        const said = new Set(
            [...this.all].filter((write) => isSaid(write, flight)).map(({ state }) => state),
        );
        const words = /** @type {const} */ (['unknown', 'lost', 'missed']);
        return words.find((word) => said.has(word)) ?? null;
    }

    /**
     * Follows a write. An earlier one to the same address may still count, but the page speaks about the
     * later one.
     *
     * @param {OpenWrite} write the write
     * @param {'running' | 'unknown'} state how it stands
     */
    follow(write, state) {
        for (const earlier of this.all) {
            earlier.replaced ||=
                earlier !== write && write.url !== null && earlier.url === write.url;
        }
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

    /** Puts away what the page says. That a write counts after all is told all the same. */
    note() {
        this.forget(isDenied);
        for (const write of this.all) write.noted = true;
    }

    /**
     * Takes a write of the page that counts. It settles an earlier one to the same address, an edit also
     * one that did not arrive, and every one to a flight it ended. What the page says about others that do
     * not count is put away. A start stays, as the flight after the write tells its end.
     *
     * @param {OpenWrite} counting the write
     * @param {Flight | null} flight the flight after it
     */
    confirm(counting, flight) {
        this.forget(
            (write) =>
                write === counting ||
                (write.url === counting.url && (write.url !== null || isMissed(write))) ||
                isDenied(write) ||
                (!isAbout(write, flight) && !write.aim.starts),
        );
        for (const write of this.all) write.noted ||= isMissed(write);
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
            const { aim, state } = write;
            if (state !== 'running' && !mayCount(write)) continue;
            const verdict = verdictOn(write, flight);
            if (verdict === 'counts') {
                write.state = 'arrived';
                if (state === 'running') continue;
                this.all.delete(write);
                const vague = vagueOn(write, flight);
                if (news.vague !== 'flight') news.vague = vague ?? news.vague;
                news.late ||= vague === null;
                news.over ||= aim.ends === true;
            } else if (state !== 'running') {
                const word = this.deny(write, verdict, flight, now);
                if (word) news[word] = true;
            }
        }
        this.forget((write) => isDenied(write) && !isAbout(write, flight));
        return news;
    }

    /**
     * Takes a state of the flight that does not show a write.
     *
     * @param {OpenWrite} write the write, which was sent and has no answer
     * @param {'open' | 'over'} verdict whether it may still count
     * @param {Flight | null | undefined} flight the state
     * @param {number} now the time in milliseconds
     * @returns {'lost' | 'missed' | 'gone' | null} what is new about it, null when nothing is, as for a
     *     missed write that the member put away or whose flight is over, and for one that a later one
     *     replaced
     */
    deny(write, verdict, flight, now) {
        const { aim, noted, replaced } = write;
        const wasMissed = isMissed(write);
        if (verdict === 'open') {
            if (wasMissed || now - write.sentAt < OPEN_FOR) return null;
            write.state = 'missed';
        } else {
            write.state = 'lost';
        }
        const isMeant = isAbout(write, flight ?? null);
        if (replaced || (wasMissed && (noted || !isMeant))) {
            if (isDenied(write)) this.all.delete(write);
            return null;
        }
        write.noted = false;
        return aim.starts || isMeant ? write.state : 'gone';
    }
}

/**
 * Whether a write can no longer count.
 *
 * @param {OpenWrite} write the write
 * @returns {boolean} true once that is known
 */
const isDenied = ({ state }) => state === 'lost';

/**
 * Whether the page speaks about a write.
 *
 * @param {OpenWrite} write the write
 * @param {Flight | null} flight the flight that shows
 * @returns {boolean} false once the member put that away, and for a start on a flight that came of another one
 */
const isSaid = (write, flight) =>
    !write.noted && (!write.aim.starts || flight === null || isAbout(write, flight));

/**
 * Whether a write did not arrive so far.
 *
 * @param {OpenWrite} write the write
 * @returns {boolean} true from a minute after it was sent until its end is known
 */
const isMissed = ({ state }) => state === 'missed';

/**
 * Whether a write without an answer may still count.
 *
 * @param {OpenWrite} write the write
 * @returns {boolean} false while it is on its way and once its end is known
 */
const mayCount = (write) => write.state === 'unknown' || isMissed(write);

/**
 * Whether a write is about a flight.
 *
 * @param {Pick<OpenWrite, 'aim'>} write the write
 * @param {Flight | null} flight the flight, or null when none runs
 * @returns {boolean} false once the flight of the write is over
 */
export const isAbout = ({ aim }, flight) => aim.flightId === (flight?.id ?? null);
