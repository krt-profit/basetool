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

import { beginAsk } from '/js/traderoute/latest-ratings.js';
import { lossOf } from '/js/traderoute/lost-answer.js';
import { addressPart } from '/js/traderoute/route-address.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RouteFetch } from '/js/traderoute/route-write.js' */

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

/** The longest pause between two questions while the route tool is switched off, in milliseconds. */
export const LONGEST_PAUSE = 30_000;

/** How many reads in a row may fail before the job counts as lost. */
const PATIENCE = 5;

/** The refusal of a job that cannot be read any more. */
export const JOB_EXPIRED = 'TRADE_ROUTE_JOB_EXPIRED';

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
 * @property {RouteFetch} fetch the requests
 * @property {(run: () => void, delay: number) => number} later runs something after a delay
 * @property {(handle: number) => void} cancel takes that back
 * @property {(job: RouteJob) => void} onJob hears of every state of the job
 * @property {(refusal: JobRefusal) => void} onRefused hears why a job did not start
 * @property {(jobId: string, gone: boolean) => void} onLost hears that the job cannot be read any more, and
 *     whether the server has it no more
 * @property {(isOff: boolean) => void} onSwitched hears that the route tool was switched off while the
 *     job is followed, and that a later read no longer says so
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
        await fetch.getJson(`${JOBS}/${addressPart(jobId)}`);
        return true;
    } catch (error) {
        return lossOf(error) !== 'gone';
    }
}

/**
 * The number of the request that began each job of this page. A job computes on the data of its start,
 * so a later state holds no newer rating (REQ-TRADE-131). It may leave one out that too few members stand
 * for by then, which the page takes from the next read of the ratings.
 *
 * @type {Map<string, number>}
 */
const begunAt = new Map();

/**
 * Finds when the page asked for a job.
 *
 * @param {RouteJob} job the job
 * @returns {number} the number of the request, 0 for a job from before the page was opened
 */
export function askedFor({ id }) {
    return begunAt.get(id ?? '') ?? 0;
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
        /** How many reads in a row found the route tool switched off. */
        this.offReads = 0;
    }

    /** @returns {boolean} whether the route tool was switched off when the followed job was last read */
    get isOff() {
        return this.offReads > 0;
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
        const asked = beginAsk();
        const answer = await this.ports.fetch.write({
            method: 'POST',
            url,
            payload,
            toast: false,
            submitter: false,
            stores: false,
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
        const job = jobOf(answer.body);
        begunAt.set(/** @type {string} */ (job.id), asked);
        this.take(job);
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
        this.offReads = 0;
        this.unplan();
    }

    /** Stops the followed job; it keeps the best it found. */
    async stop() {
        const { followed, turn } = this;
        if (followed === null) return;
        const answer = await this.ports.fetch.write({
            method: 'POST',
            url: `${JOBS}/${addressPart(followed)}/stop`,
            errorMessage: routeText('status.stop.failed'),
            toast: false,
            submitter: false,
            reread: async () => {
                const job = await this.ports.fetch.getJson(`${JOBS}/${addressPart(followed)}`);
                return isEnded(job) ? job : null;
            },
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
            const job = await this.ports.fetch.getJson(`${JOBS}/${addressPart(followed)}`, {
                key: this.readKey,
            });
            if (turn === this.turn) this.take(job);
        } catch (error) {
            const { name } = /** @type {Error} */ (error);
            if (turn === this.turn && name !== 'AbortError') this.failed(followed, error);
        }
    }

    /**
     * Takes a state of the followed job.
     *
     * @param {RouteJob} job the job
     */
    take(job) {
        this.failures = 0;
        this.endOff();
        this.followed = isEnded(job) ? null : /** @type {string} */ (job.id);
        this.plan();
        this.ports.onJob(job);
    }

    /**
     * Takes a read that failed: the job is gone, or the page asks again. A switched-off route tool says
     * nothing about the job, so the page asks until the tool answers.
     *
     * @param {string} jobId the job
     * @param {unknown} error the failure
     */
    failed(jobId, error) {
        const loss = lossOf(error);
        if (loss === 'off') {
            this.failures = 0;
            this.offReads += 1;
            this.plan();
            if (this.offReads === 1) this.ports.onSwitched(true);
            return;
        }
        this.endOff();
        this.failures += 1;
        const gone = loss === 'gone';
        if (gone || this.failures > PATIENCE) {
            this.leave();
            this.ports.onLost(jobId, gone);
        } else this.plan();
    }

    /** Says that the last read no longer found the route tool switched off, if one did. */
    endOff() {
        if (!this.isOff) return;
        this.offReads = 0;
        this.ports.onSwitched(false);
    }

    /**
     * Plans the next question of the page itself, in case no signal comes. The pauses grow while the
     * route tool is switched off.
     */
    plan() {
        this.unplan();
        if (this.followed !== null) {
            const pause = Math.min(ASK_AFTER * 2 ** this.offReads, LONGEST_PAUSE);
            this.planned = this.ports.later(() => this.ask(), pause);
        }
    }

    /** Takes the planned question back. */
    unplan() {
        if (this.planned !== null) this.ports.cancel(this.planned);
        this.planned = null;
    }
}
