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

/** Tests of following a route job and its status line (REQ-TRADE-041, REQ-TRADE-074). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { job, load } from './route-harness.mjs';

const { ASK_AFTER, LONGEST_PAUSE, RouteJobs, jobStatus, openedStatus, refusalStatus, refusalText } =
    load(
        ['route-job', 'route-status'],
        [
            'ASK_AFTER',
            'LONGEST_PAUSE',
            'RouteJobs',
            'jobStatus',
            'openedStatus',
            'refusalStatus',
            'refusalText',
        ],
    );

/** Waits until every promise that is due has run. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

const running = (extra = {}) => job([], { status: 'RUNNING', result: null, ...extra });

/** A follower with its answers and what it said. */
function follower({ write, reads = [] }) {
    const did = { jobs: [], refused: [], lost: [], timers: [], asked: [], switched: [] };
    const jobs = new RouteJobs({
        fetch: {
            write: async (request) => {
                did.asked.push(request.url);
                return write(request);
            },
            getJson: async (url) => {
                did.asked.push(url);
                const answer = reads.shift();
                if (answer instanceof Error) throw answer;
                return answer;
            },
        },
        later: (run, delay) => did.timers.push({ run, delay }),
        cancel: (handle) => delete did.timers[handle - 1],
        onJob: (state) => did.jobs.push(state.status),
        onRefused: (refusal) => did.refused.push(refusal),
        onLost: (id) => did.lost.push(id),
        onSwitched: (isOff) => did.switched.push(isOff),
    });
    return { jobs, did };
}

const accepted = async () => ({ ok: true, status: 202, body: running() });

/** An error of a read. */
const failure = (status, code) =>
    Object.assign(new Error('read'), { status, problem: code ? { code } : null });

test('a started job is followed until it ends', async () => {
    const { jobs, did } = follower({
        write: accepted,
        reads: [running(), job([])],
    });

    assert.equal(await jobs.start('search', {}), true);
    jobs.signalled();
    await settle();
    jobs.signalled();
    await settle();
    jobs.signalled();
    await settle();

    assert.deepEqual(did.jobs, ['RUNNING', 'RUNNING', 'COMPLETED']);
    assert.equal(did.asked.length, 3);
    assert.equal(did.timers.filter(Boolean).length, 0);
});

test('without a signal the page asks by itself', async () => {
    const { jobs, did } = follower({ write: accepted, reads: [job([])] });
    await jobs.start('search', {});
    const [timer] = did.timers.filter(Boolean);

    assert.equal(timer.delay, ASK_AFTER);
    timer.run();
    await settle();
    assert.deepEqual(did.jobs, ['RUNNING', 'COMPLETED']);
});

test('a refused job tells its reason and the wait from Retry-After', async () => {
    const { jobs, did } = follower({
        write: async ({ onError }) => {
            const headers = new Headers({ 'Retry-After': '17' });
            onError(503, { code: 'TRADE_ROUTE_LONG_SLOT_FULL', detail: 'busy' }, { headers });
            return { ok: false, status: 503, body: null };
        },
    });

    assert.equal(await jobs.start('search', {}), false);
    assert.deepEqual(
        { ...did.refused[0] },
        {
            status: 503,
            code: 'TRADE_ROUTE_LONG_SLOT_FULL',
            message: 'busy',
            retryAfter: 17,
        },
    );
    const text = String(refusalStatus(did.refused[0], 5));
    assert.match(text, /status\.longFull&lt;.*status\.again&lt;17.*status\.longFull\.short&lt;5/);
    assert.match(text, /data-route-retry/);
});

test('a wait is told once, in minutes from two minutes on', () => {
    const told = (code, retryAfter) =>
        refusalText({ status: 429, code, message: 'busy, try later', retryAfter }, 5);
    assert.match(told('RATE_LIMIT_EXCEEDED', 119), /^status\.tooMany\S* status\.again<119/);
    assert.match(told('RATE_LIMIT_EXCEEDED', 120), / status\.again\.minutes<2\|/);
    assert.match(told('RATE_LIMIT_EXCEEDED', 3001), / status\.again\.minutes<51\|/);
    for (const [code, reason] of [
        ['TRADE_ROUTE_BUDGET_EXCEEDED', 'budget'],
        ['TRADE_ROUTE_SEARCH_BUSY', 'searchBusy'],
        ['TRADE_ROUTE_FAST_LANE_BUSY', 'fastLaneBusy'],
        ['TRADE_ROUTE_EDIT_LIMIT_REACHED', 'editLimit'],
    ]) {
        assert.match(told(code, 9), new RegExp(`^status\\.${reason}\\S* status\\.again<9`));
        assert.equal(told(code, null), 'busy, try later');
    }
    assert.match(told('SOMETHING_ELSE', 9), /^busy, try later status\.again<9/);
    assert.equal(told('RATE_LIMIT_EXCEEDED', null), 'busy, try later');
});

test('a job that is gone is lost at once, a failed read is asked again', async () => {
    const { jobs, did } = follower({
        write: accepted,
        reads: [failure(502), running(), failure(404)],
    });
    await jobs.start('search', {});
    for (let round = 0; round < 3; round += 1) {
        did.timers.filter(Boolean).at(-1).run();
        await settle();
    }

    assert.deepEqual(did.jobs, ['RUNNING', 'RUNNING']);
    assert.deepEqual(did.lost, ['job']);
});

/** Lets the page ask by itself some times and names the pauses before it did. */
async function askTimes({ timers }, rounds) {
    const pauses = [];
    for (let round = 0; round < rounds; round += 1) {
        const { run, delay } = timers.filter(Boolean).at(-1);
        pauses.push(delay);
        run();
        await settle();
    }
    return pauses;
}

const switchedOff = (count) =>
    Array.from({ length: count }, () => failure(404, 'TRADE_ROUTES_DISABLED'));

test('a job is not lost however long the route tool is switched off', async () => {
    const { jobs, did } = follower({
        write: accepted,
        reads: [...switchedOff(20), running(), job([])],
    });
    await jobs.start('search', {});
    const pauses = await askTimes(did, 22);

    assert.deepEqual([did.jobs, did.lost], [['RUNNING', 'RUNNING', 'COMPLETED'], []]);
    assert.deepEqual(did.switched, [true, false]);
    assert.deepEqual(pauses.slice(0, 3), [ASK_AFTER, 2 * ASK_AFTER, 4 * ASK_AFTER]);
    assert.equal(Math.max(...pauses), LONGEST_PAUSE);
    assert.equal(pauses.at(-1), ASK_AFTER);
});

test('a job that expired while the route tool was switched off is lost', async () => {
    const { jobs, did } = follower({
        write: accepted,
        reads: [...switchedOff(6), failure(404, 'TRADE_ROUTE_JOB_EXPIRED')],
    });
    await jobs.start('search', {});
    await askTimes(did, 7);

    assert.deepEqual([did.lost, did.switched], [['job'], [true, false]]);
});

test('a server that fails after the route tool was switched off loses the job after five more reads', async () => {
    const failures = (count) => Array.from({ length: count }, () => failure(502));
    const { jobs, did } = follower({
        write: accepted,
        reads: [...failures(4), ...switchedOff(1), ...failures(6)],
    });
    await jobs.start('search', {});
    await askTimes(did, 5);
    assert.equal(jobs.isOff, true);
    const [pause] = await askTimes(did, 2);
    assert.deepEqual([pause, jobs.isOff, did.switched], [2 * ASK_AFTER, false, [true, false]]);
    assert.equal(did.timers.findLast(Boolean).delay, ASK_AFTER);
    await askTimes(did, 3);
    assert.deepEqual(did.lost, []);
    await askTimes(did, 1);

    assert.deepEqual(did.lost, ['job']);
});

test('the answer of a job the page left is dropped', async () => {
    let answer;
    const { jobs, did } = follower({
        write: () =>
            new Promise((resolve) => {
                answer = resolve;
            }),
    });
    const started = jobs.start('search', {});
    jobs.leave();
    answer({ ok: true, status: 202, body: running() });

    assert.equal(await started, false);
    assert.deepEqual(did.jobs, []);
});

test('a waiting long search shows its place in the queue', () => {
    const waiting = running({
        status: 'QUEUED',
        ahead: 2,
        request: { maxStops: 6 },
    });
    const text = String(jobStatus(waiting, 5, 0).markup);

    assert.match(text, /status\.waitingLong/);
    assert.match(text, /status\.ahead&lt;2/);
    assert.match(text, /status\.cancel/);
});

test('a running search shows its phase, its time and its intermediate results', () => {
    const startedAt = '2026-01-01T00:00:00Z';
    const now = Date.parse(startedAt) + 12_400;
    const first = String(jobStatus(running({ startedAt }), 5, now).markup);
    const better = String(
        jobStatus(running({ startedAt, improvements: 3, result: { routes: [{}] } }), 5, now).markup,
    );

    assert.match(first, /phase\.twoStops/);
    assert.match(first, /12 s &#x2F; 60 s|12 s \/ 60 s/);
    assert.match(first, /aria-valuemax="60" aria-valuenow="12"[^>]*><i data-krtm-width="20"/);
    assert.match(better, /phase\.improved/);
    assert.match(better, /status\.improvements&lt;3/);
});

test('an ended search tells how it ended', () => {
    const times = {
        startedAt: '2026-01-01T00:00:00Z',
        endedAt: '2026-01-01T00:00:03.500Z',
    };
    const state = (status) => jobStatus(job([{}, {}], { ...times, status }), 5, 0);

    assert.equal(state('COMPLETED').tint, 'success');
    assert.match(
        String(state('COMPLETED').markup),
        /status\.COMPLETED&lt;3,5.*status\.routes&lt;2/,
    );
    assert.match(String(state('STOPPED').markup), /status\.STOPPED&lt;3,5/);
    assert.match(String(state('DEADLINE').markup), /status\.DEADLINE&lt;60/);
    assert.equal(state('ABORTED').tint, 'danger');
    assert.match(String(state('ABORTED').markup), /data-route-retry/);
});

test('an opened route tells what happens to its snapshot', () => {
    const opened = (computable) =>
        job([{ stops: [{}, {}] }], {
            result: { routes: [{ stops: [{}, {}] }], deviations: { computable } },
        });

    assert.match(
        String(openedStatus(opened(true), 'saved').markup),
        /opened\.planned&lt;2.*opened\.saved/,
    );
    assert.match(
        String(openedStatus(opened(false), 'shared').markup),
        /opened\.stored.*opened\.shared/,
    );
    assert.equal(openedStatus(opened(false), 'shared').tint, 'warning');
});

test('two followers read under keys of their own', async () => {
    const keys = [];
    const follower = () =>
        new RouteJobs({
            fetch: {
                getJson: async (_url, { key }) => {
                    keys.push(key);
                    return { id: 'x', status: 'RUNNING' };
                },
            },
            later: () => 0,
            cancel: () => {},
            onJob: () => {},
        });
    follower().follow('x');
    follower().follow('y');

    assert.equal(new Set(keys).size, 2);
});
