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

/** The status line of the route job (REQ-TRADE-074). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { decimal, SECONDS_PER_MINUTE, time } from '/js/traderoute/route-format.js';
import { isEnded } from '/js/traderoute/route-job.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { JobRefusal, RouteJob } from '/js/traderoute/route-job.js' */

const MILLIS_PER_SECOND = 1_000;
const PERCENT = 100;

/** From how many seconds on a wait is told in minutes. */
const TOLD_IN_MINUTES = 120;

/** The reasons to show beside a time, for the refusals whose message says to try again without one. */
const REASONS = new Map([
    ['RATE_LIMIT_EXCEEDED', 'status.tooMany'],
    ['TRADE_ROUTE_BUDGET_EXCEEDED', 'status.budget'],
    ['TRADE_ROUTE_SEARCH_BUSY', 'status.searchBusy'],
    ['TRADE_ROUTE_FAST_LANE_BUSY', 'status.fastLaneBusy'],
    ['TRADE_ROUTE_EDIT_LIMIT_REACHED', 'status.editLimit'],
]);

/** The refusal of a full slot for long searches. */
const LONG_SLOT_FULL = 'TRADE_ROUTE_LONG_SLOT_FULL';

/** The kinds of job that look for whole routes. */
const SEARCHES = ['SEARCH', 'OPTIMISE'];

/**
 * Whether a job is a search over more stops than the short slots take.
 *
 * @param {RouteJob} job the job
 * @param {number} shortSearchStops the most stops of a short search
 * @returns {boolean} true for a long search
 */
export function isLong(job, shortSearchStops) {
    return SEARCHES.includes(job.kind ?? '') && (job.request?.maxStops ?? 0) > shortSearchStops;
}

/**
 * Counts how long a job has run.
 *
 * @param {RouteJob} job the job
 * @param {number} now the current time in milliseconds
 * @returns {number} the seconds since it began to compute, at most up to its end
 */
export function secondsOf({ startedAt, endedAt }, now) {
    if (!startedAt) return 0;
    const until = endedAt ? Date.parse(endedAt) : now;
    return Math.max(0, (until - Date.parse(startedAt)) / MILLIS_PER_SECOND);
}

/**
 * Names what a running job is at.
 *
 * @param {RouteJob} job the job
 * @returns {string} the phase
 */
function phase({ kind, result, improvements = 0 }) {
    if (!SEARCHES.includes(kind ?? '')) return routeText(`phase.${kind}`);
    if (!result) return routeText('phase.twoStops');
    return routeText(improvements > 1 ? 'phase.improved' : 'phase.interim');
}

/**
 * Tells how much of the time is used.
 *
 * @param {number} seconds the seconds so far
 * @param {number} deadline the most seconds
 * @returns {number} the share in percent
 */
function share(seconds, deadline) {
    return deadline > 0 ? (seconds / deadline) * PERCENT : 0;
}

/**
 * Renders a running or waiting job.
 *
 * @param {RouteJob} job the job
 * @param {boolean} long whether it is a long search
 * @param {number} now the current time in milliseconds
 * @returns {KrtHtml} the line with its stop button
 */
function open(job, long, now) {
    const { status, ahead = 0, deadlineSeconds = 0, improvements = 0, request } = job;
    if (status === 'QUEUED') {
        return krtHtml`<span class="krt-spinner" aria-hidden="true"></span><span>${
            long ? routeText('status.waitingLong') : routeText('status.waiting')
        }${ahead > 0 ? ` · ${countText('status.ahead', ahead)}` : ''}</span><button type="button" class="btn btn-ghost" data-route-stop>${routeText(
            'status.cancel',
        )}</button>`;
    }
    const seconds = Math.min(Math.floor(secondsOf(job, now)), deadlineSeconds);
    return krtHtml`<span class="krt-spinner" aria-hidden="true"></span><span>${phase(job)}${
        long ? ` · ${routeText('status.long', request?.maxStops ?? 0)}` : ''
    }</span><div class="meter route-progress" role="progressbar" aria-valuemin="0" aria-valuemax="${deadlineSeconds}" aria-valuenow="${seconds}" aria-label="${routeText(
        'status.progress',
    )}"><i data-krtm-width="${share(seconds, deadlineSeconds)}"></i></div><span class="text-muted" aria-hidden="true">${seconds} s / ${deadlineSeconds} s</span>${
        improvements > 0
            ? krtHtml`<span class="text-muted">${countText('status.improvements', improvements)}</span>`
            : ''
    }<button type="button" class="btn btn-ghost" data-route-stop>${routeText(
        'status.stop',
    )}</button>`;
}

/**
 * Renders that something is asked for.
 *
 * @param {string} key the name of the text
 * @returns {{ tint: 'info', markup: KrtHtml }} the line
 */
export function workingStatus(key) {
    return {
        tint: 'info',
        markup: krtHtml`<span class="krt-spinner" aria-hidden="true"></span><span>${routeText(key)}</span>`,
    };
}

/**
 * Renders that the route tool is switched off while a job is followed.
 *
 * @returns {{ tint: 'warning', markup: KrtHtml }} the line
 */
export function switchedOffStatus() {
    return { tint: 'warning', markup: krtHtml`<span>${routeText('status.off')}</span>` };
}

/**
 * Renders the state of a job.
 *
 * @param {RouteJob} job the job
 * @param {number} shortSearchStops the most stops of a short search
 * @param {number} now the current time in milliseconds
 * @returns {{ tint: 'info' | 'success' | 'warning' | 'danger', markup: KrtHtml }} the line
 */
export function jobStatus(job, shortSearchStops, now) {
    const long = isLong(job, shortSearchStops);
    if (!isEnded(job)) return { tint: 'info', markup: open(job, long, now) };
    const { status, result, deadlineSeconds = 0 } = job;
    if (status === 'ABORTED' || status === 'DISCARDED') {
        return {
            tint: 'danger',
            markup: krtHtml`<span>${routeText(
                `status.${status}`,
            )}</span><button type="button" class="btn btn-ghost" data-route-retry>${routeText(
                'retry',
            )}</button>`,
        };
    }
    const seconds = decimal(secondsOf(job, now), 1);
    const routes = result?.routes?.length ?? 0;
    const end =
        status === 'DEADLINE'
            ? routeText('status.DEADLINE', deadlineSeconds)
            : routeText(`status.${status}`, seconds);
    return {
        tint: status === 'COMPLETED' ? 'success' : 'warning',
        markup: krtHtml`<span>${[
            end,
            countText('status.routes', routes) + (long ? ` (${routeText('status.longDone')})` : ''),
            routeText('status.data', dataTime(result)),
        ].join(' · ')}</span>`,
    };
}

/**
 * Says when the prices of a result were last synced (REQ-TRADE-008).
 *
 * @param {{ dataAt?: string } | null | undefined} result the result
 * @returns {string} the time, or that nobody knows it
 */
export function dataTime(result) {
    return result?.dataAt ? time(result.dataAt) : routeText('data.unknown');
}

/**
 * Renders the state of an opened stored route (REQ-TRADE-109).
 *
 * @param {RouteJob} job the ended job that planned its cargo anew
 * @param {'saved' | 'unit' | 'mission' | 'shared'} source the kind of stored route
 * @returns {{ tint: 'success' | 'warning', markup: KrtHtml }} the line
 */
export function openedStatus({ result }, source) {
    const stops = result?.routes?.[0]?.stops?.length ?? 0;
    const computed = result?.deviations?.computable !== false;
    return {
        tint: computed ? 'success' : 'warning',
        markup: krtHtml`<span>${[
            computed ? routeText('opened.planned', stops) : routeText('opened.stored', stops),
            routeText('status.data', dataTime(result)),
            routeText(`opened.${source}`),
        ].join(' · ')}</span>`,
    };
}

/**
 * Says when to try again.
 *
 * @param {number} seconds how long to wait
 * @returns {string} the sentence
 */
function again(seconds) {
    return seconds < TOLD_IN_MINUTES
        ? routeText('status.again', seconds)
        : routeText('status.again.minutes', Math.ceil(seconds / SECONDS_PER_MINUTE));
}

/**
 * Says why the server refused a request and, where it names a time, when to try again.
 *
 * @param {Pick<JobRefusal, 'code' | 'message' | 'retryAfter'>} refusal the refusal
 * @param {string} failed the text for one without a reason
 * @returns {string} the reason with the time to wait
 */
export function withWait({ code, message, retryAfter }, failed) {
    if (retryAfter === null) return message ?? failed;
    const reason = REASONS.get(code ?? '');
    return `${reason ? routeText(reason) : (message ?? failed)} ${again(retryAfter)}`;
}

/**
 * Says why a job did not start.
 *
 * @param {JobRefusal} refusal the refusal
 * @param {number} shortSearchStops the most stops of a short search
 * @returns {string} the reason
 */
export function refusalText(refusal, shortSearchStops) {
    const failed = routeText('status.failed');
    if (refusal.code !== LONG_SLOT_FULL) return withWait(refusal, failed);
    const full = withWait({ ...refusal, message: routeText('status.longFull') }, failed);
    return `${full} ${routeText('status.longFull.short', shortSearchStops)}`;
}

/**
 * Renders why a job did not start.
 *
 * @param {JobRefusal} refusal the refusal
 * @param {number} shortSearchStops the most stops of a short search
 * @returns {KrtHtml} the reason with a button to try again
 */
export function refusalStatus(refusal, shortSearchStops) {
    return krtHtml`<span>${refusalText(refusal, shortSearchStops)}</span><button type="button" class="btn btn-ghost" data-route-retry>${routeText(
        'retry',
    )}</button>`;
}
