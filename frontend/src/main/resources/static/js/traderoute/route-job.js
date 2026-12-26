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

/** Starts a route job, follows it to its end and stops it (REQ-TRADE-039 to REQ-TRADE-042). */

import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'RouteJob'>} RouteJob */

/** The address of the route jobs. */
const JOBS = '/api/proxy/trade-routes/jobs';

/**
 * Names the address that starts a kind of job.
 *
 * @param {string} kind the kind, such as `search`
 * @returns {string} the address
 */
export const jobsUrl = (kind) => `${JOBS}/${kind}`;

/** After how many milliseconds without a signal the page asks by itself. */
export const ASK_AFTER = 2_000;

/** How many reads in a row may fail before the job counts as lost. */
const PATIENCE = 5;

/** The refusal of a job that cannot be read any more. */
export const JOB_EXPIRED = 'TRADE_ROUTE_JOB_EXPIRED';

/** The HTTP status of a job that cannot be read any more. */
const GONE = 404;

/** The statuses of a job that still changes. */
const OPEN = ['QUEUED', 'RUNNING'];

/**
 * Why the backend did not start a job or store a route.
 *
 * @typedef {object} JobRefusal
 * @property {number} status the HTTP status, 0 without an answer
 * @property {string | null} code the problem code
 * @property {string | null} message the localized reason
 * @property {number | null} retryAfter how many seconds to wait, from `Retry-After`
 */

/**
 * Reads why the backend refused a request.
 *
 * @param {number} status the HTTP status
 * @param {{ code?: string, detail?: string, message?: string } | null} body the problem
 * @param {Pick<Response, 'headers'>} response the answer
 * @returns {JobRefusal} the refusal
 */
export function refusalOf(status, body, response) {
    const wait = Number(response.headers.get('Retry-After'));
    return {
        status,
        code: body?.code ?? null,
        message: body?.detail ?? body?.message ?? null,
        retryAfter: wait > 0 ? wait : null,
    };
}

/**
 * What the follower works with.
 *
 * @typedef {object} JobPorts
 * @property {Pick<KrtFetchApi, 'write' | 'getJson'>} fetch the requests
 * @property {(run: () => void, delay: number) => number} later runs something after a delay
 * @property {(handle: number) => void} cancel takes that back
 * @property {(job: RouteJob) => void} onJob hears of every state of the job
 * @property {(refusal: JobRefusal) => void} onRefused hears why a job did not start
 * @property {(jobId: string, gone: boolean) => void} onLost hears that the job cannot be read any more, and
 *     whether the server has it no more
 */

/**
 * Whether a job is over.
 *
 * @param {RouteJob} job the job
 * @returns {boolean} false while its result can still change
 */
export function isEnded({ status }) {
    return !OPEN.includes(status ?? '');
}

/**
 * Whether the backend still holds a job, which storing or sharing its route needs.
 *
 * @param {Pick<KrtFetchApi, 'getJson'>} fetch the requests
 * @param {string} jobId the job
 * @returns {Promise<boolean>} false for a job that is gone; a read that fails otherwise says nothing
 */
export async function isHeld(fetch, jobId) {
    try {
        await fetch.getJson(`${JOBS}/${jobId}`);
        return true;
    } catch (error) {
        return /** @type {{ status?: number }} */ (error).status !== GONE;
    }
}

/** How many followers the page made, which tells their reads apart. */
let followers = 0;

/** Follows one job at a time. */
export class RouteJobs {
    /** @param {JobPorts} ports what the follower works with */
    constructor(ports) {
        this.ports = ports;
        followers += 1;
        /** Lets a newer read replace an older one of this follower and of no other. */
        this.readKey = `trade-route-job-${followers}`;
        /** The id of the followed job. */
        this.followed = /** @type {string | null} */ (null);
        /** The run of the follower, which an answer has to belong to. */
        this.turn = 0;
        /** The planned question. */
        this.planned = /** @type {number | null} */ (null);
        this.failures = 0;
    }

    /**
     * Starts a job and follows it.
     *
     * @param {string} kind the last part of the address, such as `search`
     * @param {unknown} payload the request
     * @returns {Promise<boolean>} whether it started
     */
    async start(kind, payload) {
        return this.startAt(jobsUrl(kind), payload, (body) => body);
    }

    /**
     * Starts the job an address answers with and follows it. A refusal leaves the page with the job
     * it followed before.
     *
     * @param {string} url the address
     * @param {unknown} payload the request
     * @param {(body: any) => RouteJob} jobOf finds the job in the answer
     * @returns {Promise<boolean>} whether it started
     */
    async startAt(url, payload, jobOf) {
        const { followed } = this;
        this.leave();
        const { turn } = this;
        /** @type {JobRefusal} */
        let refusal = { status: 0, code: null, message: null, retryAfter: null };
        const answer = await this.ports.fetch.write({
            method: 'POST',
            url,
            payload,
            toast: false,
            submitter: false,
            onError: (status, body, response) => {
                refusal = refusalOf(status, body, response);
                return true;
            },
            onNetworkError: () => true,
        });
        if (turn !== this.turn) return false;
        if (!answer.ok) {
            if (followed !== null) this.follow(followed);
            this.ports.onRefused(refusal);
            return false;
        }
        this.take(jobOf(answer.body));
        return true;
    }

    /**
     * Follows a job that runs already or ended.
     *
     * @param {string} jobId the job
     */
    follow(jobId) {
        this.leave();
        this.followed = jobId;
        this.ask();
    }

    /** Stops following. The job itself goes on. */
    leave() {
        this.turn += 1;
        this.followed = null;
        this.failures = 0;
        this.unplan();
    }

    /** Stops the followed job; it keeps the best it found. */
    async stop() {
        const { followed, turn } = this;
        if (followed === null) return;
        const answer = await this.ports.fetch.write({
            method: 'POST',
            url: `${JOBS}/${followed}/stop`,
            errorMessage: routeText('status.stop.failed'),
            toast: false,
            submitter: false,
        });
        if (turn === this.turn && answer.ok) this.take(answer.body);
    }

    /** Hears the signal that some job of the member changed. */
    signalled() {
        if (this.followed !== null) this.ask();
    }

    /** Reads the followed job now. */
    async ask() {
        const { followed, turn } = this;
        if (followed === null) return;
        this.unplan();
        try {
            const job = await this.ports.fetch.getJson(`${JOBS}/${followed}`, {
                key: this.readKey,
            });
            if (turn === this.turn) this.take(job);
        } catch (error) {
            const { name, status } = /** @type {Error & { status: number }} */ (error);
            if (turn === this.turn && name !== 'AbortError') this.failed(followed, status);
        }
    }

    /**
     * Takes a state of the followed job.
     *
     * @param {RouteJob} job the job
     */
    take(job) {
        this.failures = 0;
        this.followed = isEnded(job) ? null : /** @type {string} */ (job.id);
        this.plan();
        this.ports.onJob(job);
    }

    /**
     * Takes a read that failed: the job is gone, or the page asks again.
     *
     * @param {string} jobId the job
     * @param {number} status the HTTP status
     */
    failed(jobId, status) {
        this.failures += 1;
        const gone = status === GONE;
        if (gone || this.failures > PATIENCE) {
            this.leave();
            this.ports.onLost(jobId, gone);
        } else this.plan();
    }

    /** Plans the next question of the page itself, in case no signal comes. */
    plan() {
        this.unplan();
        if (this.followed !== null) {
            this.planned = this.ports.later(() => this.ask(), ASK_AFTER);
        }
    }

    /** Takes the planned question back. */
    unplan() {
        if (this.planned !== null) this.ports.cancel(this.planned);
        this.planned = null;
    }
}
