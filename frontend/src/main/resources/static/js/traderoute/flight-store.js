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
 * Holds the flight the member flies. Writes go out one after the other, and every read that a write
 * overtook is repeated, so the shown flight never falls back (REQ-TRADE-143, REQ-TRADE-144).
 */

import {
    CONFLICT,
    endAim,
    marksAim,
    shipsAim,
    startAim,
    stepAim,
    tickAim,
    walkAim,
} from '/js/traderoute/flight-aims.js';
import { isLost } from '/js/traderoute/lost-answer.js';
import { isAbout, noNews, OPEN_FOR, OpenWrites, verdictOn } from '/js/traderoute/open-writes.js';

/** @import { Aim, Tick } from '/js/traderoute/flight-aims.js' */
/** @import { Flight, LoadingJob } from '/js/traderoute/flight-state.js' */
/** @import { OpenWrite, Word, WriteNews } from '/js/traderoute/open-writes.js' */

/** The address of the member's flight. */
const FLIGHT = '/api/proxy/trade-routes/flight';

/** The HTTP status of a write to a flight that is over. */
const NONE = 404;

/** The first HTTP status of a request the server did not do. */
const REFUSED = 400;

/**
 * How long the page waits for an answer in milliseconds. The frontend gives a write up sooner, so its
 * own answer comes first; a read it repeats may take longer.
 */
const ANSWER_WITHIN = 10_000;

/** The refusals of the flight as it is, which share the HTTP status of an older state. */
const REFUSALS = [
    'TRADE_ROUTE_FLIGHT_CARGO_ABOARD',
    'TRADE_ROUTE_BASE_NOT_USABLE',
    'TRADE_ROUTE_FLIGHT_NOT_PLANNABLE',
];

/**
 * Whether the server says for certain that a write does not count.
 *
 * @param {number} status the HTTP status, 0 without an answer
 * @param {string | undefined} code the problem code
 * @returns {boolean} false where only the flight itself tells: without an answer, after a failure of the
 *     server, on an older state and for a flight that is over
 */
function isRefused(status, code) {
    return (
        REFUSALS.includes(code ?? '') ||
        (status >= REFUSED && !isLost(status) && status !== NONE && status !== CONFLICT)
    );
}

/**
 * How a write ended.
 *
 * @typedef {object} FlightOutcome
 * @property {boolean} ok whether the flight is as the member wanted it
 * @property {'offline' | 'changed' | 'lost' | 'ended' | 'refused' | 'earlier' | 'unknown'} [reason] why not:
 *     `changed` where the server refused it on an older state, `lost` where the flight changed and
 *     nobody knows whether it counted before, `earlier` for a start whose place an earlier one took,
 *     `unknown` while it may still count
 * @property {string | null} [message] the localized reason of the server
 * @property {any} [body] what the server answered
 * @property {OpenWrite} [write] the write whose end is unknown
 */

/**
 * What the store works with.
 *
 * @typedef {object} FlightPorts
 * @property {Pick<KrtFetchApi, 'write' | 'getJson'>} fetch the requests; a read without a body says
 *     that the member flies nothing
 * @property {() => boolean} online whether the browser has a connection
 * @property {(run: () => void, delay: number) => number} later runs something after a delay
 * @property {(handle: number) => void} cancel takes that back
 * @property {() => number} now tells the time in milliseconds
 */

/**
 * What a listener hears.
 *
 * @callback FlightListener
 * @param {Flight | null} flight the flight, or null when the member flies nothing
 * @param {WriteNews & { foreign: boolean }} change whether another device changed it, and what it tells
 *     about the writes of this page that were unknown until now
 * @returns {void}
 */

/**
 * A write on its way.
 *
 * @typedef {OpenWrite & { refused: boolean, message: string | null }} SentWrite with whether the server
 *     refused it for a reason of its own, and that reason
 */

/**
 * Whether two states of the flight show the same.
 *
 * @param {Flight | null} one a state
 * @param {Flight | null} other another one
 * @returns {boolean} true when only the report of a single write differs
 */
function alike(one, other) {
    const seen = (/** @type {Flight | null} */ flight) =>
        JSON.stringify(flight && { ...flight, change: null });
    return seen(one) === seen(other);
}

/** The flight of the member. */
export class FlightStore {
    /** @param {FlightPorts} ports what the store works with */
    constructor(ports) {
        this.ports = ports;
        this.flight = /** @type {Flight | null} */ (null);
        /** Why the last read was refused, null for one that was not or got no answer in time. */
        this.failure = /** @type {KrtReadError | null} */ (null);
        /** Whether the flight was read once. */
        this.known = false;
        /** @type {Set<FlightListener>} */
        this.listeners = new Set();
        /** Settles once every write asked for so far was answered. */
        this.line = /** @type {Promise<unknown>} */ (Promise.resolve());
        /** The read under way. */
        this.reading = /** @type {Promise<boolean> | null} */ (null);
        /** Whether the read under way may miss a change. */
        this.overtaken = false;
        /** The writes whose end nobody told yet. */
        this.open = new OpenWrites();
        /** What the listeners know about them. */
        this.said = /** @type {Word | null} */ (null);
        /** Writes confirmed after their time was up, which count at the next read that begins then. */
        this.confirmed = /** @type {Set<OpenWrite>} */ (new Set());
    }

    /** @returns {boolean} whether nobody knows yet what became of a write */
    get unsure() {
        return this.open.unknown;
    }

    /** @returns {Word | null} what the page has to say about its writes */
    get word() {
        return this.open.word;
    }

    /** @returns {boolean} whether the browser has a connection */
    get online() {
        return this.ports.online();
    }

    /**
     * Hears every change of the flight.
     *
     * @param {FlightListener} listener the listener
     * @returns {() => void} stops hearing
     */
    listen(listener) {
        this.listeners.add(listener);
        return () => this.listeners.delete(listener);
    }

    /**
     * Takes a state of the flight.
     *
     * @param {Flight | null} flight the state
     * @param {boolean} foreign whether it may hold the change of another device
     */
    take(flight, foreign) {
        const before = this.flight;
        const first = !this.known;
        const editing = this.open.running;
        this.flight = flight;
        this.known = true;
        const news = this.open.meet(flight, this.ports.now());
        const told = news.late || news.lost || news.missed || news.gone;
        if (!first && !told && this.word === this.said && alike(before, flight)) return;
        const changed = before?.id !== flight?.id || before?.lastWriteAt !== flight?.lastWriteAt;
        const own = news.late || (editing && before?.routeCounter !== flight?.routeCounter);
        this.tell({ ...news, foreign: foreign && !first && changed && !own });
    }

    /**
     * Tells the listeners.
     *
     * @param {Parameters<FlightListener>[1]} change what is new about the flight
     */
    tell(change) {
        this.said = this.word;
        for (const listener of [...this.listeners]) listener(this.flight, change);
    }

    /** Puts away what the page says about its writes. */
    note() {
        this.open.note();
        this.tell({ ...noNews(), foreign: false });
    }

    /**
     * Takes the state a write brought about.
     *
     * @param {OpenWrite} write the write
     * @param {Flight | null} flight the state
     */
    confirm(write, flight) {
        this.open.confirm(write, flight);
        this.take(flight, false);
    }

    /**
     * Takes what the flight tells about a write once its answer is known or lost. One that may still count
     * stays open. A flight that is over never comes back, so another one the page knows already tells as
     * much as a read.
     *
     * @param {OpenWrite} write the write
     * @param {Flight | null | undefined} read the flight as it was read, undefined where it could not be
     *     read
     * @returns {ReturnType<typeof verdictOn>} whether it counts
     */
    conclude(write, read) {
        const flight = read === undefined && !isAbout(write, this.flight) ? this.flight : read;
        const verdict = verdictOn(write, flight);
        const shown = flight === undefined ? this.flight : flight;
        if (verdict === 'counts') {
            this.confirm(write, shown);
            return verdict;
        }
        this.open.forget((other) => other === write);
        if (flight !== undefined) this.take(flight, false);
        if (verdict === 'open') this.leaveOpen(write);
        return verdict;
    }

    /**
     * Describes a write that is about to be sent.
     *
     * @param {Aim} aim what tells its end
     * @param {string | null} url its address, null for the job of an edit
     * @returns {SentWrite} the write
     */
    sending(aim, url) {
        return {
            aim,
            url,
            sentAt: this.ports.now(),
            status: 0,
            told: null,
            state: 'running',
            noted: false,
            refused: false,
            message: null,
        };
    }

    /**
     * Follows an edit, whose job writes to the flight.
     *
     * @param {Aim} aim what tells its end
     * @returns {OpenWrite} the edit
     */
    follow(aim) {
        const edit = this.sending(aim, null);
        this.open.follow(edit, 'running');
        return edit;
    }

    /**
     * Whether a write may still count.
     *
     * @param {OpenWrite} write the write
     * @returns {boolean} false once its end is known or a later write took its place
     */
    awaits(write) {
        return this.open.awaits(write);
    }

    /**
     * Stops following an edit the server refused.
     *
     * @param {OpenWrite} edit the edit
     */
    unfollow(edit) {
        this.open.forget((write) => write === edit);
    }

    /**
     * Leaves a write open until a state of the flight tells its end, and asks for one when its time is up.
     *
     * @param {OpenWrite} write the write
     */
    leaveOpen(write) {
        this.open.follow(write, 'unknown');
        const left = write.sentAt + OPEN_FOR - this.ports.now();
        this.ports.later(
            () => {
                if (write.state === 'unknown') void this.read();
            },
            Math.max(0, left),
        );
        this.tell({ ...noNews(), foreign: false });
    }

    /**
     * Reads the flight, and once more when something changed meanwhile.
     *
     * @returns {Promise<boolean>} whether the shown flight is the current one
     */
    read() {
        this.overtaken = true;
        this.reading ??= this.readCurrent().finally(() => {
            this.reading = null;
        });
        return this.reading;
    }

    /** @returns {Promise<boolean>} whether the current flight was read */
    async readCurrent() {
        await this.line;
        this.overtaken = false;
        const flight = await this.ask();
        if (this.overtaken) return this.readCurrent();
        if (flight === undefined) return false;
        for (const write of this.confirmed) write.told = true;
        this.confirmed.clear();
        this.take(flight, true);
        return true;
    }

    /** @returns {Promise<Flight | null | undefined>} the flight, undefined when nobody answers */
    async ask() {
        try {
            const flight = await this.within(this.ports.fetch.getJson(FLIGHT), undefined);
            this.failure = null;
            return flight;
        } catch (error) {
            this.failure = /** @type {KrtReadError} */ (error);
            return undefined;
        }
    }

    /**
     * Waits for an answer for a limited time.
     *
     * @template T
     * @param {Promise<T>} answer the answer
     * @param {T} late what stands for it once the time is up
     * @returns {Promise<T>} the answer or its stand-in
     */
    async within(answer, late) {
        /** @type {PromiseWithResolvers<T>} */
        const { promise, resolve } = Promise.withResolvers();
        const timer = this.ports.later(() => resolve(late), ANSWER_WITHIN);
        try {
            return await Promise.race([answer, promise]);
        } finally {
            this.ports.cancel(timer);
        }
    }

    /**
     * Sends a write after the ones before it. When it is not confirmed, the flight is read and compared.
     * Nothing is sent twice. A write that may still arrive stays open until a state of the flight tells
     * its end.
     *
     * @param {'POST' | 'PUT'} method how
     * @param {string} path what of the flight, empty for the flight itself
     * @param {unknown} payload the body
     * @param {Aim} aim what tells its end
     * @param {(body: any) => Flight | null} [flightOf] finds the flight in the answer
     * @returns {Promise<FlightOutcome>} how it ended
     */
    write(method, path, payload, aim, flightOf = (body) => body) {
        const url = `${FLIGHT}${path}`;
        /** @returns {Promise<FlightOutcome>} */
        const run = async () => {
            if (!this.online) {
                return { ok: false, reason: 'offline' };
            }
            this.overtaken = true;
            const sent = this.sending(aim, url);
            const answer = this.ports.fetch.write({
                method,
                url,
                payload,
                toast: false,
                submitter: false,
                onError: (status, problem) => {
                    sent.status = status;
                    sent.message = problem?.detail ?? null;
                    sent.refused = isRefused(status, problem?.code);
                    sent.told = isLost(status) ? null : false;
                    return true;
                },
                onNetworkError: () => true,
            });
            const none = { ok: false, status: 0, body: null };
            const settled = await this.within(answer, none);
            if (settled === none) {
                void answer.then(({ ok }) => {
                    if (ok) this.confirmed.add(sent);
                    return this.read();
                });
            }
            const { ok, body } = settled;
            this.overtaken = true;
            if (ok) {
                this.confirm(sent, flightOf(body));
                return { ok, body };
            }
            return this.settle(sent);
        };
        const outcome = this.line.then(run);
        this.line = outcome.catch(() => {});
        return outcome;
    }

    /**
     * Shows the flight as it is after a write that was not confirmed, and finds out what became of it.
     *
     * @param {SentWrite} sent the write
     * @returns {Promise<FlightOutcome>} how it ended
     */
    async settle(sent) {
        const flight = await this.ask();
        const { message, refused } = sent;
        /** @type {FlightOutcome} */
        const refusal = { ok: false, reason: 'refused', message };
        if (refused && flight === undefined) return refusal;
        const earlier = sent.aim.starts ? this.open.startBefore(sent) : undefined;
        const verdict = this.conclude(sent, flight);
        if (verdict === 'counts') return { ok: true };
        if (earlier?.state === 'arrived') return { ok: false, reason: 'earlier' };
        if (refused) return refusal;
        if (verdict === 'open') return { ok: false, reason: 'unknown', write: sent };
        if (!sent.aim.starts && !isAbout(sent, this.flight)) {
            return { ok: false, reason: 'ended', message };
        }
        return { ok: false, reason: sent.told === false ? 'changed' : 'lost', message };
    }

    /**
     * Starts a flight.
     *
     * @param {{ jobId: string, routeIndex: number, sourceKind: string, savedRouteId?: string | null,
     *     unitRouteId?: string | null }} request the computed route and what it was opened from
     * @param {string | null} replacesFlightId the flight that ends as abandoned for it, null for none
     * @returns {Promise<FlightOutcome>} how it ended
     */
    start(request, replacesFlightId) {
        return this.write('POST', '', { ...request, replacesFlightId }, startAim(replacesFlightId));
    }

    /**
     * Moves the convoy one step.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {1 | -1} by on, or back from a leg
     * @returns {Promise<FlightOutcome>} how it ended
     */
    move(seen, by) {
        const { id, step: fromStep = 0 } = seen;
        const toStep = fromStep + by;
        return this.write('POST', `/${id}/position`, { fromStep, toStep }, stepAim(seen, toStep));
    }

    /**
     * Ticks or unticks a loading job.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {LoadingJob} job the job as they saw it
     * @param {Tick} tick what was traded
     * @returns {Promise<FlightOutcome>} how it ended
     */
    tick(seen, { id, version }, tick) {
        return this.write(
            'PUT',
            `/${seen.id}/loading-jobs/${id}`,
            { ...tick, version },
            tickAim(seen, id, tick),
        );
    }

    /**
     * Writes the marks of the route.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {ApiDto<'RouteMark'>[]} marks all of its marks
     * @returns {Promise<FlightOutcome>} how it ended
     */
    mark(seen, marks) {
        return this.write(
            'PUT',
            `/${seen.id}/marks`,
            { marks, routeCounter: seen.routeCounter },
            marksAim(seen, marks),
        );
    }

    /**
     * Takes over what the ships can do today.
     *
     * @param {Flight} seen the flight as the member saw it
     * @returns {Promise<FlightOutcome>} how it ended
     */
    takeShips(seen) {
        return this.write(
            'POST',
            `/${seen.id}/ships`,
            { routeCounter: seen.routeCounter },
            shipsAim(seen),
        );
    }

    /**
     * Takes an edit back or repeats it.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {'undo' | 'redo'} way which one
     * @returns {Promise<FlightOutcome>} how it ended
     */
    walk(seen, way) {
        const { id, routeCounter } = seen;
        return this.write('POST', `/${id}/${way}`, { routeCounter }, walkAim(seen, way));
    }

    /**
     * Ends a flight.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {'finish' | 'abandon'} how at its last stop, or before
     * @returns {Promise<FlightOutcome>} how it ended
     */
    end(seen, how) {
        return this.write(
            'POST',
            `/${seen.id}/${how}`,
            { routeCounter: seen.routeCounter },
            endAim(seen),
            () => null,
        );
    }
}
