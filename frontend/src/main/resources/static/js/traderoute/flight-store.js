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

/** @import { Flight, LoadingJob } from '/js/traderoute/flight-state.js' */

/** The address of the member's flight. */
const FLIGHT = '/api/proxy/trade-routes/flight';

/** The HTTP status of a write to a flight that is over. */
const NONE = 404;

/** The statuses after which only the server knows whether a write counts: no answer, no flight, an
 * older state. */
const UNSETTLED = [0, NONE, 409];

/** The refusals of the flight as it is, which share the HTTP status of an older state. */
const REFUSALS = [
    'TRADE_ROUTE_FLIGHT_CARGO_ABOARD',
    'TRADE_ROUTE_BASE_NOT_USABLE',
    'TRADE_ROUTE_FLIGHT_NOT_PLANNABLE',
];

/**
 * How a write ended.
 *
 * @typedef {object} FlightOutcome
 * @property {boolean} ok whether the flight is as the member wanted it
 * @property {'offline' | 'changed' | 'ended' | 'refused'} [reason] why it is not
 * @property {string | null} [message] the localized reason of the server
 * @property {any} [body] what the server answered
 */

/**
 * What the store works with.
 *
 * @typedef {object} FlightPorts
 * @property {Pick<KrtFetchApi, 'write' | 'getJson'>} fetch the requests; a read without a body says
 *     that the member flies nothing
 * @property {() => boolean} online whether the browser has a connection
 */

/**
 * What a listener hears.
 *
 * @callback FlightListener
 * @param {Flight | null} flight the flight, or null when the member flies nothing
 * @param {{ foreign: boolean }} change whether another device changed it
 * @returns {void}
 */

/**
 * Tells whether a flight is as an unconfirmed write wants it.
 *
 * @callback Reached
 * @param {Flight | null} flight the flight as the server has it
 * @param {number} status the HTTP status of the write, 0 without an answer
 * @returns {boolean} true when the write counts
 */

/**
 * What a tick states.
 *
 * @typedef {{ ticked: true, scu: number, price: number } | { ticked: false }} Tick
 */

/**
 * Whether a loading job is as a tick states it.
 *
 * @param {LoadingJob | undefined} job the job
 * @param {Tick} tick the tick
 * @returns {boolean} true for the same state with the same values
 */
function isAs(job, tick) {
    if (!job) return false;
    return tick.ticked
        ? job.actualScu === tick.scu && Number(job.actualPrice) === tick.price
        : (job.actualScu ?? null) === null;
}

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
        /** Whether the server may change the route for an edit of this page. */
        this.awaited = false;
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
        this.flight = flight;
        this.known = true;
        if (!first && alike(before, flight)) return;
        const changed = before?.id !== flight?.id || before?.lastWriteAt !== flight?.lastWriteAt;
        const own = this.awaited && before?.routeCounter !== flight?.routeCounter;
        if (own) this.awaited = false;
        for (const listener of [...this.listeners]) {
            listener(flight, { foreign: foreign && !first && changed && !own });
        }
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
        this.take(flight, true);
        return true;
    }

    /** @returns {Promise<Flight | null | undefined>} the flight, undefined when nobody answers */
    async ask() {
        try {
            return await this.ports.fetch.getJson(FLIGHT);
        } catch (_ignored) {
            return undefined;
        }
    }

    /**
     * Sends a write after the ones before it. When nobody knows whether it counts, the flight is read
     * and compared; nothing is sent twice and nothing is kept for later.
     *
     * @param {'POST' | 'PUT'} method how
     * @param {string} path what of the flight, empty for the flight itself
     * @param {unknown} payload the body
     * @param {{ flightOf?: (body: any) => Flight | null, reached?: Reached }} [how] finds the flight in
     *     the answer, and whether a flight is as the write wants it
     * @returns {Promise<FlightOutcome>} how it ended
     */
    write(method, path, payload, { flightOf = (body) => body, reached = () => false } = {}) {
        /** @returns {Promise<FlightOutcome>} */
        const run = async () => {
            if (!this.ports.online()) {
                return { ok: false, reason: 'offline' };
            }
            this.overtaken = true;
            /** @type {string | null} */
            let message = null;
            let refused = false;
            const { ok, status, body } = await this.ports.fetch.write({
                method,
                url: `${FLIGHT}${path}`,
                payload,
                toast: false,
                submitter: false,
                onError: (_status, problem) => {
                    message = problem?.detail ?? null;
                    refused = REFUSALS.includes(problem?.code);
                    return true;
                },
                onNetworkError: () => true,
            });
            this.overtaken = true;
            if (ok) {
                this.take(flightOf(body), false);
                return { ok, body };
            }
            if (refused || !UNSETTLED.includes(status)) {
                return { ok: false, reason: 'refused', message };
            }
            return this.settle(status, message, reached);
        };
        const outcome = this.line.then(run);
        this.line = outcome.catch(() => {});
        return outcome;
    }

    /**
     * Finds out what became of a write that was not confirmed.
     *
     * @param {number} status the HTTP status, 0 without an answer
     * @param {string | null} message the reason of the server
     * @param {Reached} reached whether a flight is as the write wants it
     * @returns {Promise<FlightOutcome>} how it ended
     */
    async settle(status, message, reached) {
        const flight = await this.ask();
        if (flight === undefined) return { ok: false, reason: 'offline' };
        this.take(flight, false);
        if (reached(flight, status)) return { ok: true };
        if (flight === null) return { ok: false, reason: 'ended', message };
        return { ok: false, reason: status === 0 ? 'offline' : 'changed', message };
    }

    /**
     * Starts a flight in the place of the shown one, which ends as abandoned.
     *
     * @param {{ jobId: string, routeIndex: number, sourceKind: string, savedRouteId?: string | null,
     *     unitRouteId?: string | null }} request the computed route and what it was opened from
     * @returns {Promise<FlightOutcome>} how it ended
     */
    start(request) {
        const replacesFlightId = this.flight?.id ?? null;
        return this.write(
            'POST',
            '',
            { ...request, replacesFlightId },
            {
                reached: (flight, status) =>
                    status === 0 && flight !== null && flight.id !== replacesFlightId,
            },
        );
    }

    /** @returns {string} the path of the shown flight */
    path() {
        return `/${this.flight?.id}`;
    }

    /**
     * Moves the convoy one step.
     *
     * @param {1 | -1} by on, or back from a leg
     * @returns {Promise<FlightOutcome>} how it ended
     */
    move(by) {
        const fromStep = this.flight?.step ?? 0;
        const toStep = fromStep + by;
        return this.write(
            'POST',
            `${this.path()}/position`,
            { fromStep, toStep },
            { reached: (flight) => flight?.step === toStep },
        );
    }

    /**
     * Ticks or unticks a loading job.
     *
     * @param {LoadingJob} job the job as it shows
     * @param {Tick} tick what was traded
     * @returns {Promise<FlightOutcome>} how it ended
     */
    tick({ id, version }, tick) {
        return this.write(
            'PUT',
            `${this.path()}/loading-jobs/${id}`,
            { ...tick, version },
            {
                reached: (flight) =>
                    isAs(
                        flight?.loadingJobs?.find((job) => job.id === id),
                        tick,
                    ),
            },
        );
    }

    /**
     * Sends a write that echoes the counter of the route.
     *
     * @param {'POST' | 'PUT'} method how
     * @param {string} what the last part of the address
     * @param {object} [payload] what else the body holds
     * @param {Parameters<FlightStore['write']>[3]} [how] reads the answer
     * @returns {Promise<FlightOutcome>} how it ended
     */
    writeRoute(method, what, payload = {}, how = {}) {
        const { routeCounter } = this.flight ?? {};
        return this.write(method, `${this.path()}/${what}`, { ...payload, routeCounter }, how);
    }

    /**
     * Ends the flight.
     *
     * @param {'finish' | 'abandon'} how at its last stop, or before
     * @returns {Promise<FlightOutcome>} how it ended
     */
    end(how) {
        const { id } = this.flight ?? {};
        return this.writeRoute(
            'POST',
            how,
            {},
            { flightOf: () => null, reached: (flight) => flight?.id !== id },
        );
    }
}
