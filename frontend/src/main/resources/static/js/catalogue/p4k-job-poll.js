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

/**
 * A job about to be requested.
 *
 * @typedef {object} JobAttempt
 * @property {string | null} previewId the preview an APPLY applies, null for an upload
 * @property {Set<string>} listed the jobs listed when it was sent
 */

/** @typedef {JobAttempt & { previewId: string }} ApplyAttempt */

/**
 * @typedef {object} JobPollConfig
 * @property {() => Promise<unknown>} read reads the job list; anything but a list is a failed read
 * @property {(jobs: PolledJob[]) => void} onJobs receives each list
 * @property {() => void} onApplied an APPLY finished since the last list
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
 * Tells whether a job can be the one an attempt created.
 *
 * @param {PolledJob} job the listed job
 * @param {JobAttempt} attempt the attempt
 * @returns {boolean} true for a job of the attempt's kind that was not listed when it was sent
 */
function answersAttempt(job, attempt) {
    if (attempt.listed.has(job.id || '')) return false;
    if (attempt.previewId === null) return job.kind === 'PREVIEW';
    return job.kind === 'APPLY' && job.previewJobId === attempt.previewId;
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
    /** @type {(JobAttempt & { until: number })[]} */
    let awaited = [];
    /** @type {Set<string>} */
    let listedJobs = new Set();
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
        return awaited.some((attempt) => now() < attempt.until) ? 'awaiting' : 'idle';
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
        if (left || number <= outdatedUpTo) return;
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
     * Moves the state on by a list.
     *
     * @param {PolledJob[]} jobs the listed jobs
     * @returns {boolean} whether an APPLY finished since the list before, seen active or not
     */
    function follow(jobs) {
        const applies = jobs.filter((job) => job.kind === 'APPLY');
        listedJobs = new Set(jobs.map((job) => job.id || ''));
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
        const oldest = awaited.findIndex((attempt) => answersAttempt(job, attempt));
        if (oldest < 0) return;
        awaited.splice(oldest, 1);
        awaited.forEach((attempt) => attempt.listed.add(job.id || ''));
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
         * Notes what is listed before an APPLY is requested.
         *
         * @param {string} previewId the preview it applies
         * @returns {ApplyAttempt} the attempt
         */
        attempt(previewId) {
            return { previewId, listed: new Set(listedJobs) };
        },

        /**
         * Notes what is listed before a catalogue is uploaded.
         *
         * @returns {JobAttempt} the attempt
         */
        uploadAttempt() {
            return { previewId: null, listed: new Set(listedJobs) };
        },

        /**
         * Waits for a job nobody confirmed, beside those already awaited; a job that can answer an
         * attempt ends the wait of the oldest one it can answer.
         *
         * @param {JobAttempt} attempt the attempt
         */
        awaitUnconfirmed(attempt) {
            awaited.push({ ...attempt, until: now() + JOB_POLL_WAIT_MS });
            expect();
        },

        /** Ends the poll for good, because the page is being left. */
        leave() {
            left = true;
            stopPolling();
        },
    };
}
