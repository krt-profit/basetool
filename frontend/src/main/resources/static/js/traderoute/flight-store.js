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

import { isLost } from '/js/traderoute/lost-answer.js';

/** @import { Flight, LoadingJob } from '/js/traderoute/flight-state.js' */

/** The address of the member's flight. */
const FLIGHT = '/api/proxy/trade-routes/flight';

/** The HTTP status of a write to a flight that is over. */
const NONE = 404;

/** The HTTP status of a write on an older state. */
const CONFLICT = 409;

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
 * @property {'offline' | 'changed' | 'ended' | 'refused' | 'unknown'} [reason] why it is not, or that
 *     nobody knows yet whether it will be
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
 * @property {(run: () => void, delay: number) => number} later runs something after a delay
 * @property {(handle: number) => void} cancel takes that back
 */

/**
 * What a listener hears.
 *
 * @callback FlightListener
 * @param {Flight | null} flight the flight, or null when the member flies nothing
 * @param {{ foreign: boolean, late: boolean, lost: boolean }} change whether another device changed it, and
 *     whether a write of this page that was unknown until now counts, or does not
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
 * What tells the end of a write nobody confirmed.
 *
 * @typedef {object} Aim
 * @property {Reached} reached whether a flight is as the write wants it
 * @property {(flight: Flight | null) => boolean} arrives whether the server would still take the write on a
 *     flight, as it is about the state that flight has
 */

/**
 * A write on its way.
 *
 * @typedef {Aim & { url: string, status: number, refused: boolean, denied: boolean,
 *     message: string | null }} SentWrite with its HTTP status, 0 without an answer, whether the server refused
 *     it, whether it says at all that it does not count, and its reason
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
 * Writes marks so that two lists of the same ones are equal.
 *
 * @param {ApiDto<'RouteMark'>[]} marks the marks
 * @returns {string} what they are about and what is left, in one order
 */
const marksText = (marks) =>
    marks
        .map(({ terminalId, commodityId, side, remainingScu }) =>
            [terminalId, commodityId, side, remainingScu].join(' '),
        )
        .toSorted()
        .join();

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

/**
 * Describes a write to one flight, whose end no other flight can show.
 *
 * @param {Flight} seen the flight the write is about
 * @param {(flight: Flight) => unknown} lock finds the version the write is checked against
 * @param {(flight: Flight, status: number) => boolean} as whether that flight is as the write wants it
 * @returns {Aim} what tells its end
 */
const aimAt = (seen, lock, as) => ({
    reached: (flight, status) => flight !== null && flight.id === seen.id && as(flight, status),
    arrives: (flight) => flight !== null && flight.id === seen.id && lock(flight) === lock(seen),
});

/**
 * Finds a loading job.
 *
 * @param {Flight} flight the flight
 * @param {string | undefined} id the job
 * @returns {LoadingJob | undefined} the job
 */
const jobIn = ({ loadingJobs }, id) => loadingJobs?.find((job) => job.id === id);

/**
 * Finds the version of the route.
 *
 * @param {Flight} flight the flight
 * @returns {number | undefined} the counter of its route
 */
const routeOf = ({ routeCounter }) => routeCounter;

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
        /**
         * The writes that may still arrive, by their address.
         *
         * @type {Map<string, SentWrite>}
         */
        this.open = new Map();
        /** Whether the listeners know of an open write. */
        this.unsureSaid = false;
    }

    /** @returns {boolean} whether nobody knows yet what became of a write */
    get unsure() {
        return this.open.size > 0;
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
        this.flight = flight;
        this.known = true;
        const { late, lost } = this.arrivedIn(flight);
        if (!first && !late && this.unsure === this.unsureSaid && alike(before, flight)) return;
        const changed = before?.id !== flight?.id || before?.lastWriteAt !== flight?.lastWriteAt;
        const own = this.awaited && before?.routeCounter !== flight?.routeCounter;
        if (own) this.awaited = false;
        this.tell({ foreign: foreign && !first && changed && !own && !late, late, lost });
    }

    /**
     * Tells the listeners.
     *
     * @param {Parameters<FlightListener>[1]} change what is new about the flight
     */
    tell(change) {
        this.unsureSaid = this.unsure;
        for (const listener of [...this.listeners]) listener(this.flight, change);
    }

    /**
     * Forgets the open writes whose end a state of the flight tells.
     *
     * @param {Flight | null} flight the state
     * @returns {{ late: boolean, lost: boolean }} whether one of them counts, and whether one does not
     */
    arrivedIn(flight) {
        let [late, lost] = [false, false];
        for (const [url, sent] of this.open) {
            const counts = sent.reached(flight, sent.status);
            if (!counts && sent.arrives(flight)) continue;
            this.open.delete(url);
            late ||= counts;
            lost ||= !counts;
        }
        return { late, lost };
    }

    /**
     * Takes the state a write brought about, which settles an earlier one to the same address as well.
     *
     * @param {string} url the address of the write
     * @param {Flight | null} flight the state
     */
    confirm(url, flight) {
        if (flight === null) this.open.clear();
        else this.open.delete(url);
        this.take(flight, false);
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
            return await this.within(this.ports.fetch.getJson(FLIGHT), undefined);
        } catch (_ignored) {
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
            /** @type {SentWrite} */
            const sent = {
                ...aim,
                url,
                status: 0,
                refused: false,
                denied: false,
                message: null,
            };
            const answer = this.ports.fetch.write({
                method,
                url,
                payload,
                toast: false,
                submitter: false,
                onError: (status, problem) => {
                    sent.message = problem?.detail ?? null;
                    sent.refused = isRefused(status, problem?.code);
                    sent.denied = !isLost(status);
                    return true;
                },
                onNetworkError: () => true,
            });
            const none = { ok: false, status: 0, body: null };
            const settled = await this.within(answer, none);
            if (settled === none) {
                void answer.then(() => {
                    if (sent.denied && this.open.get(url) === sent) this.open.delete(url);
                    return this.read();
                });
            }
            const { ok, status, body } = settled;
            this.overtaken = true;
            if (ok) {
                this.confirm(url, flightOf(body));
                return { ok, body };
            }
            sent.status = status;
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
        if (flight !== undefined) {
            if (sent.reached(flight, sent.status)) {
                this.confirm(sent.url, flight);
                return { ok: true };
            }
            this.take(flight, false);
        }
        const { message } = sent;
        if (sent.refused) return { ok: false, reason: 'refused', message };
        if (flight === undefined || (!sent.denied && sent.arrives(flight))) {
            this.open.set(sent.url, sent);
            this.tell({ foreign: false, late: false, lost: false });
            return { ok: false, reason: 'unknown' };
        }
        return { ok: false, reason: flight === null ? 'ended' : 'changed', message };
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
        return this.write(
            'POST',
            '',
            { ...request, replacesFlightId },
            {
                reached: (flight, status) =>
                    isLost(status) && flight !== null && flight.id !== replacesFlightId,
                arrives: (flight) => (flight?.id ?? null) === replacesFlightId,
            },
        );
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
        return this.write(
            'POST',
            `/${id}/position`,
            { fromStep, toStep },
            aimAt(
                seen,
                ({ step }) => step,
                ({ step }) => step === toStep,
            ),
        );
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
            aimAt(
                seen,
                (flight) => jobIn(flight, id)?.version,
                (flight) => isAs(jobIn(flight, id), tick),
            ),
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
            aimAt(seen, routeOf, ({ route }) => marksText(route?.marks ?? []) === marksText(marks)),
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
            aimAt(
                seen,
                routeOf,
                ({ shipStates }, status) =>
                    status !== CONFLICT && !shipStates?.some(({ valuesChanged }) => valuesChanged),
            ),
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
        const { id, routeCounter, undoSteps = 0, redoSteps = 0 } = seen;
        const by = way === 'undo' ? 1 : -1;
        return this.write(
            'POST',
            `/${id}/${way}`,
            { routeCounter },
            aimAt(
                seen,
                routeOf,
                (flight) =>
                    flight.undoSteps === undoSteps - by && flight.redoSteps === redoSteps + by,
            ),
        );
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
            {
                ...aimAt(seen, routeOf, () => false),
                reached: (flight) => flight === null,
            },
            () => null,
        );
    }
}
