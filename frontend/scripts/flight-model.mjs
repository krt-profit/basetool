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
 * A small model of the server, a net that loses and delays, and a clock, for the random run of the
 * flight writes.
 */

import assert from 'node:assert/strict';
import { flight } from './flight-harness.mjs';
import { job } from './route-harness.mjs';

export const SECOND = 1_000;

/** The longest a request of the net is under way, more than the minute after which the page gives it up. */
const LATEST = 300 * SECOND;

/** The longest the job of an edit runs, and the longest of one that waits for others. */
const PLANNING = 5 * SECOND;
const QUEUED = 300 * SECOND;

/** How many timers one sequence may run. */
const MOST_TIMERS = 3_000;

const JOBS = '/api/proxy/trade-routes/jobs/';
const STALE = { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_CHANGED' } };
const GONE = { status: 404, body: null };
const OVER = { status: 404, body: { code: 'TRADE_ROUTE_NO_FLIGHT' } };

/** What the server answers about a flight the member may not see and while the route tool is off. */
const REFUSALS = {
    hidden: { status: 403, body: { code: 'ACCESS_DENIED', detail: 'denied' } },
    off: { status: 404, body: { code: 'TRADE_ROUTES_DISABLED', detail: 'off' } },
};
const RUNNING = { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNNING' } };
const USED = { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_START_USED' } };

/** Builds a generator of random numbers that starts at a seed (mulberry32). */
export function dice(seed) {
    let state = seed;
    const roll = () => {
        state = (state + 0x6d2b79f5) | 0;
        let mixed = Math.imul(state ^ (state >>> 15), 1 | state);
        mixed = (mixed + Math.imul(mixed ^ (mixed >>> 7), 61 | mixed)) ^ mixed;
        return ((mixed ^ (mixed >>> 14)) >>> 0) / 2 ** 32;
    };
    return {
        chance: (share) => roll() < share,
        upTo: (most) => roll() * most,
        oneOf: (list) => list[Math.floor(roll() * list.length)],
    };
}

/** Builds a clock whose time passes only when the test says so. */
export function clock() {
    const timers = new Map();
    let ran = 0;
    const time = {
        now: 0,
        later: (run, delay) => {
            const handle = Symbol('timer');
            timers.set(handle, { run, at: time.now + delay });
            return handle;
        },
        cancel: (handle) => timers.delete(handle),
        pass: async (span) => {
            const end = time.now + span;
            const next = () =>
                [...timers]
                    .filter(([, { at }]) => at <= end)
                    .reduce((one, other) => (one && one[1].at <= other[1].at ? one : other), null);
            const settle = () => new Promise((resolve) => setImmediate(resolve));
            await settle();
            for (let due = next(); due !== null; due = next()) {
                assert.ok((ran += 1) < MOST_TIMERS, 'the page never comes to rest');
                const [handle, { run, at }] = due;
                timers.delete(handle);
                time.now = at;
                run();
                await settle();
            }
            time.now = end;
        },
    };
    return time;
}

/** The flight on the server. Every write is checked against the version it was made on. */
export class Server {
    constructor() {
        this.writes = 0;
        /** Whether the member reaches the flight: `open`, `hidden` or `off`. */
        this.access = 'open';
        /** The ids of the starts that began a flight. */
        this.used = new Set();
        this.start({ startId: 'first' });
    }

    /**
     * Starts a flight, which takes the place of the one it names. A start whose id began the flight that
     * runs finds that one, and one whose flight is over is refused.
     */
    start({ startId, replacesFlightId = null, jobId = 'job', routeIndex = 0 }) {
        if (this.flight?.startId === startId) return { status: 201, body: this.flight };
        if (this.used.has(startId)) return USED;
        if (this.flight && !this.runs(replacesFlightId)) return RUNNING;
        this.used.add(startId);
        Object.assign(this, { past: [], future: [] });
        this.flight = flight(['a', 'b', 'c', 'd'], {
            id: `flight-${this.writes}`,
            startId,
            startedFrom: { jobId, routeIndex },
        });
        return { ...this.store({}), status: 201 };
    }

    /** Stores what a write changes. */
    store(changed) {
        this.writes += 1;
        const { past, future, writes } = this;
        const steps = { undoSteps: past.length, redoSteps: future.length };
        const lastWriteAt = new Date(writes * SECOND).toISOString();
        this.flight = { ...this.flight, ...changed, ...steps, lastWriteAt };
        return { status: 200, body: this.flight };
    }

    /** Stores another route, which can be taken back. */
    reroute(route) {
        this.past.push(this.flight.route);
        this.future = [];
        return this.store({ route, routeCounter: this.flight.routeCounter + 1 });
    }

    /** Takes a write to the flight. */
    write(url, payload) {
        const [id, what, jobId] = url.split('/flight/')[1]?.split('/') ?? [];
        if (!id) return this.start(payload);
        if (!this.flight || !this.runs(id)) return OVER;
        if (what === 'position') return this.move(payload);
        if (what === 'loading-jobs') return this.tick(jobId, payload);
        if (this.flight.routeCounter !== payload.routeCounter) return STALE;
        if (what === 'marks') return this.reroute({ ...this.flight.route, marks: payload.marks });
        if (what === 'abandon') {
            this.flight = null;
            return { status: 200, body: {} };
        }
        const [from, to] = what === 'undo' ? [this.past, this.future] : [this.future, this.past];
        if (from.length === 0) return STALE;
        to.push(this.flight.route);
        return this.store({ route: from.pop(), routeCounter: payload.routeCounter + 1 });
    }

    /** Whether a flight runs, or none for null. */
    runs(id) {
        return (this.flight?.id ?? null) === id;
    }

    move({ fromStep, toStep, stepCounter }) {
        const { step, stepCounter: counter } = this.flight;
        if (step === toStep) return { status: 200, body: this.flight };
        if (step !== fromStep || counter !== stepCounter) return STALE;
        return this.store({ step: toStep, stepCounter: counter + 1 });
    }

    tick(id, { version, scu = null, price = null }) {
        const { loadingJobs } = this.flight;
        const at = loadingJobs.findIndex((one) => one.id === id);
        if (loadingJobs[at].version !== version) return STALE;
        Object.assign(this, { past: [], future: [] });
        const ticked = { actualScu: scu, actualPrice: price, version: version + 1 };
        return this.store({ loadingJobs: loadingJobs.with(at, { ...loadingJobs[at], ...ticked }) });
    }

    /** Applies the edit of a job: the stops it asks for, of which the server fixes the current one. */
    edit({ base, stops }) {
        const { route, routeCounter, step } = this.flight ?? {};
        if (!this.runs(base.flightId) || routeCounter !== base.routeCounter) return STALE;
        const asked = stops ?? route.stops;
        const planned = flight(asked.map(({ terminalId }) => terminalId)).route;
        const current = Math.ceil(step / 2);
        planned.stops.forEach((stop, index) => {
            stop.pinned = asked[index].pinned === true || index === current;
        });
        planned.marks = route.marks?.filter(({ terminalId }) =>
            planned.stops.some((stop) => stop.terminalId === terminalId),
        );
        return this.reroute(planned);
    }
}

/**
 * Builds the net between a page and the server. While it is bad a request can get lost on its way there or
 * back, take long or break off late, reads fail, and the server can lose the job of an edit.
 *
 * @param {object} parts the dice, the clock, the server, `owner` that finds who sent a write, `applied`
 *     that hears of one the server took, `changed` that hears of every change and `told` that hears of every
 *     answer about the flight that reaches the page
 */
export function net({ luck, time, server, owner, applied, changed, told }) {
    const jobs = new Map();
    const state = { good: false };
    const bad = (share) => !state.good && luck.chance(share);
    const lost = () => ({ status: luck.oneOf([0, 502, 503]), body: null });
    /** Lets the server do something and tells whose it was when the flight changed. */
    const work = (mine, run) => {
        const before = server.flight;
        const answer = run();
        if (server.flight !== before) {
            applied(mine, server.flight);
            changed();
        }
        return answer;
    };
    /** Plans an edit, whose job the server may lose before or after it applied the edit. */
    const plan = (mine, edit) => {
        const { flight: now } = server;
        const { flightId, routeCounter } = edit.base;
        if (!server.runs(flightId) || now.routeCounter !== routeCounter) return STALE;
        const id = `job-${jobs.size}`;
        const running = { status: 200, body: job([], { id, status: 'RUNNING' }) };
        jobs.set(id, running);
        const end = bad(0.2) ? luck.oneOf(['lost before', 'lost after']) : 'told';
        time.later(
            () => {
                const { status, body } =
                    end === 'lost before' ? GONE : work(mine, () => server.edit(edit));
                const done =
                    status === 200
                        ? job([body.route], { id })
                        : job([], { id, result: { refusal: STALE.body.code } });
                jobs.set(id, end === 'told' ? { status: 200, body: done } : GONE);
            },
            luck.upTo(bad(0.2) ? QUEUED : PLANNING),
        );
        return running;
    };
    /** Sends a request: it reaches the server after a while and is answered, or breaks off. */
    const send = (reach) => {
        const { promise, resolve } = Promise.withResolvers();
        const fate = bad(0.45) ? luck.oneOf(['lost there', 'lost back', 'late', 'breaks']) : 'fine';
        const slow = fate === 'late' || fate === 'breaks';
        time.later(
            () => {
                const answer = fate === 'lost there' ? lost() : reach();
                if (fate === 'breaks') time.later(() => resolve(lost()), LATEST);
                else resolve(fate === 'lost back' ? lost() : answer);
            },
            luck.upTo(slow ? LATEST : SECOND),
        );
        return promise.then(structuredClone);
    };
    /** Reads something, which takes a while on both ways. */
    const read = (reach) => {
        const { promise, resolve } = Promise.withResolvers();
        time.later(() => {
            const answer = bad(0.2) ? { status: 503, body: null } : reach();
            time.later(() => resolve(answer), luck.upTo(SECOND));
        }, luck.upTo(SECOND));
        return promise.then(structuredClone);
    };
    /** What a read of the flight finds. That none runs has two answers. */
    const found = () => {
        const { access, flight: body } = server;
        if (access !== 'open') return REFUSALS[access];
        return body || luck.chance(0.5) ? { status: 200, body } : GONE;
    };
    const fetch = {
        getJson: async (url) => {
            const isJob = url.startsWith(JOBS);
            const { status, body } = await read(() =>
                isJob ? jobs.get(url.slice(JOBS.length)) : found(),
            );
            if (!isJob) told(status, body);
            if (status === 200) return body;
            throw Object.assign(new Error('read'), { status, problem: body });
        },
        write: async ({ url, payload, onError, onNetworkError }) => {
            const isEdit = url.startsWith(JOBS);
            const mine = owner(isEdit);
            const reach = () =>
                isEdit ? plan(mine, payload.edit) : work(mine, () => server.write(url, payload));
            const { status, body } = await send(() => REFUSALS[server.access] ?? reach());
            if (!isEdit) told(status, body);
            if (status === 0) onNetworkError();
            else if (status >= 400) onError(status, body, { headers: new Headers() });
            return { ok: status < 300 && status > 0, status, body };
        },
    };
    return { fetch, state };
}
