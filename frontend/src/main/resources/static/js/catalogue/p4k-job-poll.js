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
 * The poll of the P4K import's job list (REQ-P4K-122). It is `active` while a listed job waits or
 * runs and until a first list tells, `awaiting` while a job whose request got no answer may still
 * appear, and `idle` otherwise; only the first two read the list on their own.
 */

/** @typedef {ApiDto<'P4kImportJobDto'>} PolledJob */
/** @typedef {'idle' | 'awaiting' | 'active'} JobPollState */

/**
 * Why the poll gave up: the awaited job did not appear in time, or the list could not be read
 * while a job was active or before it was read once.
 *
 * @typedef {'UNCONFIRMED' | 'UNREADABLE'} JobPollEnd
 */

/** @typedef {'PREVIEW' | 'APPLY'} JobKind */

/**
 * How far the wait for a job without an answer is: `open` while it may still appear, `overdue`
 * once its time is over but `onEnd` has not told so, `none` otherwise.
 *
 * @typedef {'none' | 'open' | 'overdue'} JobWait
 */

/**
 * A job about to be requested.
 *
 * @typedef {object} JobAttempt
 * @property {JobKind} kind the kind of its job
 * @property {(job: PolledJob) => boolean} canBe tells whether a listed job of that kind can be its job
 */

/** @typedef {JobAttempt & { previewId: string }} ApplyAttempt */

/**
 * @typedef {object} JobPollConfig
 * @property {() => Promise<unknown>} read reads the job list; anything but a list is a failed read
 * @property {(jobs: PolledJob[]) => void} onJobs receives each list
 * @property {() => void} onApplied an APPLY finished since the last list
 * @property {(attempt: JobAttempt) => void} onSettled the job of an awaited attempt is listed; told
 *     before `onEnd` and `onJobs`
 * @property {(end: JobPollEnd) => void} onEnd the poll gave up
 * @property {() => number} [now] the clock in epoch ms
 */

/** The time between two reads, in ms. */
const JOB_POLL_INTERVAL_MS = 3000;

/** How long the poll waits for a job whose request got no answer, in ms. */
const JOB_POLL_WAIT_MS = 120_000;

/** The failed reads in a row after which the poll gives up on an active or unknown job. */
const JOB_POLL_MAX_FAILED_READS = 20;

/**
 * Tells whether a job is still queued or running.
 *
 * @param {PolledJob} job the job
 * @returns {boolean} true while the job is pending or running
 */
function isActiveJob(job) {
    return job.status === 'PENDING' || job.status === 'RUNNING';
}

/**
 * Creates the poll of a page; it reads nothing before its first `refresh`.
 *
 * @param {JobPollConfig} config how it reads and whom it tells
 */
export function createJobPoll(config) {
    const now = config.now || Date.now;
    /** @type {number | null} */
    let timer = null;
    let left = false;
    let active = true;
    let failedReads = 0;
    /** @type {{ attempt: JobAttempt, until: number }[]} */
    let awaited = [];
    /**
     * The number of the earliest read that listed a job, by job id.
     *
     * @type {Map<string, number>}
     */
    const firstListed = new Map();
    /** @type {Set<string>} */
    const settledBy = new Set();
    /** @type {Set<string> | null} */
    let finishedApplies = null;
    let asked = 0;
    let outdatedUpTo = 0;

    /**
     * Names what the poll does.
     *
     * @returns {JobPollState} the state
     */
    function state() {
        if (active && failedReads < JOB_POLL_MAX_FAILED_READS) return 'active';
        return awaited.some(isOpen) ? 'awaiting' : 'idle';
    }

    /**
     * Tells whether the time of an awaited attempt is not over.
     *
     * @param {{ until: number }} wait the awaited attempt
     * @returns {boolean} true while its job may still appear
     */
    function isOpen({ until }) {
        return now() < until;
    }

    function startPolling() {
        if (timer === null) timer = window.setInterval(tick, JOB_POLL_INTERVAL_MS);
    }

    /** Disarms the timer and says so when a job was still expected; idempotent. */
    function stopPolling() {
        if (timer !== null) {
            window.clearInterval(timer);
            timer = null;
        }
        /** @type {JobPollEnd | null} */
        let end = active ? 'UNREADABLE' : null;
        if (awaited.length > 0) end = 'UNCONFIRMED';
        awaited = [];
        active = false;
        failedReads = 0;
        if (end && !left) config.onEnd(end);
    }

    function tick() {
        if (state() === 'idle') stopPolling();
        else refresh();
    }

    /** Reads the list now; of two answers under way the one asked for last counts. */
    function refresh() {
        if (left) return;
        asked += 1;
        const number = asked;
        config.read().then(
            (jobs) => receive(number, jobs),
            () => receive(number, null),
        );
    }

    /**
     * Takes the answer of a read.
     *
     * @param {number} number the read's number
     * @param {unknown} jobs the list, or anything else for a failed read
     */
    function receive(number, jobs) {
        if (left) return;
        if (Array.isArray(jobs)) noteListed(number, jobs);
        if (number <= outdatedUpTo) return;
        outdatedUpTo = number;
        if (!Array.isArray(jobs)) {
            failedReads += 1;
            if (state() === 'idle') stopPolling();
            else startPolling();
            return;
        }
        failedReads = 0;
        const applied = follow(jobs);
        if (state() === 'idle') stopPolling();
        else startPolling();
        config.onJobs(jobs);
        if (applied) config.onApplied();
    }

    /**
     * Notes which read listed a job first; an outdated list counts, too, since it tells what
     * existed before a later attempt.
     *
     * @param {number} number the read's number
     * @param {PolledJob[]} jobs the listed jobs
     */
    function noteListed(number, jobs) {
        jobs.forEach((job) => {
            const id = job.id || '';
            firstListed.set(id, Math.min(number, firstListed.get(id) ?? number));
        });
    }

    /**
     * Moves the state on by a list.
     *
     * @param {PolledJob[]} jobs the listed jobs
     * @returns {boolean} whether an APPLY finished since the list before, seen active or not
     */
    function follow(jobs) {
        const applies = jobs.filter((job) => job.kind === 'APPLY');
        active = jobs.some(isActiveJob);
        jobs.forEach(settleOldest);
        const finished = applies.filter((job) => !isActiveJob(job)).map((job) => job.id || '');
        const known = finishedApplies || new Set(finished);
        finishedApplies = new Set([...known, ...finished]);
        return finished.some((id) => !known.has(id));
    }

    /**
     * Ends the wait of the oldest attempt a job answers; the job answers no other one.
     *
     * @param {PolledJob} job a listed job
     */
    function settleOldest(job) {
        const id = job.id || '';
        if (settledBy.has(id)) return;
        const oldest = awaited.findIndex(
            ({ attempt }) => job.kind === attempt.kind && attempt.canBe(job),
        );
        if (oldest < 0) return;
        const [{ attempt }] = awaited.splice(oldest, 1);
        settledBy.add(id);
        config.onSettled(attempt);
    }

    /** Arms the timer and reads the list anew; an answer still under way predates the news. */
    function expect() {
        if (left) return;
        failedReads = 0;
        outdatedUpTo = asked;
        startPolling();
        refresh();
    }

    return {
        state,
        refresh,

        /** Follows a job the server just created until a list tells its state. */
        followNew() {
            active = true;
            expect();
        },

        /**
         * Prepares an APPLY about to be requested. Its job is one of the same preview that no read
         * asked for before has listed.
         *
         * @param {string} previewId the preview it applies
         * @returns {ApplyAttempt} the attempt
         */
        attempt(previewId) {
            const askedBefore = asked;
            return {
                kind: 'APPLY',
                previewId,
                canBe: (job) =>
                    job.previewJobId === previewId &&
                    (firstListed.get(job.id || '') ?? 0) > askedBefore,
            };
        },

        /**
         * Prepares an upload about to be sent. Its job is a preview of a file of the same size that
         * no list received before holds.
         *
         * @param {number} size the size of the file in bytes
         * @returns {JobAttempt} the attempt
         */
        uploadAttempt(size) {
            const listedBefore = new Set(firstListed.keys());
            return {
                kind: 'PREVIEW',
                canBe: (job) => job.fileSizeBytes === size && !listedBefore.has(job.id || ''),
            };
        },

        /**
         * Waits for a job nobody confirmed, beside those already awaited; a job that can answer an
         * attempt ends the wait of the oldest one it can answer.
         *
         * @param {JobAttempt} attempt the attempt
         */
        awaitUnconfirmed(attempt) {
            awaited.push({ attempt, until: now() + JOB_POLL_WAIT_MS });
            expect();
        },

        /**
         * Tells how far the wait for the jobs of a kind is.
         *
         * @param {JobKind} kind the kind
         * @returns {JobWait} `open` while one of them may still appear
         */
        waitFor(kind) {
            const waits = awaited.filter(({ attempt }) => attempt.kind === kind);
            if (waits.length === 0) return 'none';
            return waits.some(isOpen) ? 'open' : 'overdue';
        },

        /** Ends the poll for good, because the page is being left. */
        leave() {
            left = true;
            stopPolling();
        },
    };
}
