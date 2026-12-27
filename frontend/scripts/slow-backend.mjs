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

/** A backend whose answers arrive late and in any order, for the random runs of the route pages. */

import { job, route, stop } from './route-harness.mjs';
import { later, READS } from './route-page.mjs';

const ROUTES = '/api/proxy/trade-routes';

/** The request behind every job. */
export const REQUEST = {
    ships: [{ shipTypeId: 'cutlass', count: 1, reservedScu: 0 }],
    maxStops: 3,
};

/** The answer for a job the backend holds no more. */
export const EXPIRED = {
    status: 404,
    body: { code: 'TRADE_ROUTE_JOB_EXPIRED', detail: 'expired' },
};

const UNITS = { body: [{ unit: { id: 'alpha', name: 'Alpha' }, routes: 1, limit: 100 }] };

/** Makes repeatable random numbers below a limit. */
export function randomFrom(seed) {
    let state = seed;
    return (limit) => {
        state = (Math.imul(state, 1_103_515_245) + 12_345) >>> 0;
        return Math.floor((state / 2 ** 32) * limit);
    };
}

/** Makes a route that is told by the terminals of its stops, or by a title of its own. */
export const routeAt = (ids, title = ids.join('-')) =>
    route(
        ids.map((id) => stop(id, [])),
        { title },
    );

/** The backend whose slow answers arrive when the run says so, and whose jobs expire. */
export class SlowBackend {
    constructor(quick, slow) {
        this.quick = { [`GET ${ROUTES}/unit`]: () => ({ body: [] }), ...READS, ...quick };
        this.slow = [
            [/^GET .*\/jobs\/\w+$/, (_payload, call) => this.held(call.split('/').at(-1))],
            [/\/unit\/targets$/, () => UNITS],
            ...slow,
        ];
        this.open = [];
        /** The titles of the routes of each job. */
        this.titles = {};
        /** The jobs as a later read finds them. */
        this.jobs = {};
        this.expired = new Set();
        /** The expired jobs the page heard of. */
        this.reported = new Set();
        this.answers = new Proxy({}, { get: (_target, call) => this.answerTo(String(call)) });
    }

    /** Finds what answers a call: at once, or late with what its kind of call finds. */
    answerTo(call) {
        const kind = this.slow.find(([pattern]) => pattern.test(call));
        if (!kind) return this.quick[call];
        return (sent) => {
            const payload = structuredClone(sent);
            const waiting = later();
            const find = () => kind[1](payload, call);
            this.open.push({ call, payload, find, arrive: waiting.arrive });
            return waiting.answer;
        };
    }

    /** Makes a job that found some routes, with an id of its own. */
    found(...routes) {
        const id = `job${Object.keys(this.titles).length + 1}`;
        this.titles[id] = routes.map(({ title }) => title);
        this.jobs[id] = job(routes, { id, request: REQUEST });
        return { status: 202, body: this.jobs[id] };
    }

    /** Makes a job that still runs and only a later read finds ended. */
    running(...routes) {
        const { status, body } = this.found(...routes);
        return { status, body: { ...body, status: 'RUNNING', result: undefined } };
    }

    /** Answers the read of a job. */
    held(id) {
        if (!this.expired.has(id)) return { body: this.jobs[id] ?? {} };
        this.reported.add(id);
        return EXPIRED;
    }

    /** Plans the stops of an edit anew, unless the job it starts from expired. */
    replanned({ edit: { base, stops } }) {
        if (base && this.held(base.jobId) === EXPIRED) return EXPIRED;
        return this.found(routeAt(stops.map(({ terminalId }) => terminalId)));
    }

    /** Lets every job expire that was made so far. */
    expire() {
        for (const id of Object.keys(this.titles)) this.expired.add(id);
    }
}
