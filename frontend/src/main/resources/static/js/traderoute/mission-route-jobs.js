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

/** Runs a route job to its end for an action that needs its result (REQ-TRADE-105). */

import { answerWithin } from '/js/traderoute/answer-time.js';
import { timers } from '/js/traderoute/browser-flight.js';
import { ReadFailure } from '/js/traderoute/last-wish.js';
import { isLost } from '/js/traderoute/lost-answer.js';
import { sayOnPage, takeBackOnPage } from '/js/traderoute/page-notice.js';
import { isEnded, RouteJobs } from '/js/traderoute/route-job.js';
import { withWait } from '/js/traderoute/route-status.js';
import { routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RouteJob } from '/js/traderoute/route-job.js' */
/** @import { ComputedRoute } from '/js/traderoute/route-work.js' */
/** @import { RouteFetch } from '/js/traderoute/route-write.js' */

/** What stands for the answer to a request nobody answers in time. */
const NO_ANSWER = { ok: false, status: 0, body: null };

/**
 * The requests of a job, each with a limited time for its answer. The job itself may run longer.
 *
 * @type {RouteFetch}
 */
const timedFetch = {
    write: (options) => answerWithin(routeFetch.write(options), NO_ANSWER, timers),
    getJson: async (url, options) => {
        const job = await answerWithin(routeFetch.getJson(url, options), null, timers);
        if (job === null) throw new Error('No answer in time');
        return job;
    },
};

/**
 * Names the first route of an ended job.
 *
 * @param {RouteJob} job the job
 * @returns {ComputedRoute | null} the route, or null when it could not be computed
 */
export function firstRoute({ id, status, result }) {
    const computed =
        status === 'COMPLETED' &&
        (result?.routes ?? []).length > 0 &&
        result?.deviations?.computable !== false;
    return computed && id ? { jobId: id, routeIndex: 0 } : null;
}

/**
 * Starts a job and waits for its route.
 *
 * @param {string} url where the job starts
 * @param {unknown} [payload] the body of the request
 * @returns {Promise<{ job: RouteJob, route: ComputedRoute }>} the ended job with its route
 * @throws {ReadFailure} when there is none
 */
export function computeRoute(url, payload) {
    return new Promise((resolve, reject) => {
        const fail = (/** @type {string | null | undefined} */ reason) => {
            reject(new ReadFailure(reason ?? routeText('mission.notComputable')));
        };
        const jobs = new RouteJobs({
            fetch: timedFetch,
            ...timers,
            onJob: (job) => {
                if (!isEnded(job)) return;
                const route = firstRoute(job);
                if (route) resolve({ job, route });
                else fail(null);
            },
            onRefused: (refusal) => {
                const reason = isLost(refusal.status) ? 'mission.lost' : 'mission.notComputable';
                fail(withWait(refusal, routeText(reason)));
            },
            onLost: () => fail(routeText('mission.lost')),
            onSwitched: (isOff) => {
                const text = routeText('status.off');
                if (isOff) sayOnPage(text);
                else takeBackOnPage(text);
            },
        });
        void jobs.startAt(url, payload, (body) => body);
    });
}
