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
 * Tests of the P4K import's job poll (REQ-P4K-122): when it reads the list, what ends it, and which
 * answer counts. The test settles each read itself and moves the clock.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { createJobPoll } from '../src/main/resources/static/js/catalogue/p4k-job-poll.js';

/** The reads in a row after which the poll gives up on an active job. */
const MAX_FAILED = 20;

/** The time the poll waits for an unconfirmed job, in ms. */
const WAIT_MS = 120_000;

/** The size of the uploaded catalogue, in bytes. */
const SIZE = 700;

const RUNNING = { id: 'a-1', kind: 'APPLY', status: 'RUNNING', previewJobId: 'p-1' };
const DONE = { ...RUNNING, status: 'SUCCEEDED' };

/** A poll with a fake timer, a fake clock and reads the test answers. */
class Page {
    constructor() {
        this.reads = [];
        this.lists = [];
        this.applied = 0;
        this.ends = [];
        this.settled = [];
        this.time = 0;
        this.armed = null;
        globalThis.window = {
            setInterval: (tick) => {
                assert.equal(this.armed, null, 'one timer at a time');
                this.armed = tick;
                return 7;
            },
            clearInterval: () => {
                this.armed = null;
            },
        };
        this.poll = createJobPoll({
            read: () => new Promise((resolve, reject) => this.reads.push({ resolve, reject })),
            onJobs: (jobs) => this.lists.push(jobs),
            onApplied: () => {
                this.applied += 1;
            },
            onEnd: (end) => this.ends.push(end),
            onSettled: (attempt) => this.settled.push(attempt),
            now: () => this.time,
        });
    }

    /** Answers the oldest open read, or the one at a position, and lets the poll take it. */
    async answer(jobs, at = 0) {
        this.reads.splice(at, 1)[0].resolve(jobs);
        await new Promise((resolve) => setImmediate(resolve));
    }

    /** Fires the timer, as after three seconds. */
    tick() {
        this.time += 3000;
        this.armed();
    }

    /** Reads the list once by hand. */
    async list(jobs) {
        this.poll.refresh();
        await this.answer(jobs);
    }
}

test('without an active job the list is read once', async () => {
    const page = new Page();
    await page.list([DONE]);
    assert.equal(page.poll.state(), 'idle');
    assert.equal(page.armed, null);
    assert.deepEqual(page.lists, [[DONE]]);
    assert.equal(page.applied, 0, 'an APPLY finished before the page opened is no news');
});

test('an active job is followed to its end, which is told once', async () => {
    const page = new Page();
    await page.list([RUNNING]);
    assert.equal(page.poll.state(), 'active');
    page.tick();
    await page.answer([DONE]);
    assert.equal(page.poll.state(), 'idle');
    assert.equal(page.armed, null);
    assert.equal(page.applied, 1);
    assert.deepEqual(page.ends, [], 'an end that was seen needs no message');
});

test('failed reads leave the poll running while a job is active, until there are too many', async () => {
    const page = new Page();
    await page.list([RUNNING]);
    for (let i = 1; i < MAX_FAILED; i += 1) {
        page.tick();
        await page.answer(null);
    }
    assert.ok(page.armed, 'the poll goes on');
    page.tick();
    await page.answer([RUNNING]);
    for (let i = 1; i <= MAX_FAILED; i += 1) {
        assert.ok(page.armed, `the reads before the list count no more (${i})`);
        page.tick();
        page.reads[0].reject(new Error('gone'));
        page.reads.length = 0;
        await new Promise((resolve) => setImmediate(resolve));
    }
    assert.equal(page.armed, null);
    assert.deepEqual(page.ends, ['UNREADABLE']);
});

test('until a first list arrives a failed read is repeated', async () => {
    const page = new Page();
    page.poll.refresh();
    await page.answer(null);
    assert.equal(page.poll.state(), 'active');
    page.tick();
    await page.answer([RUNNING]);
    page.tick();
    await page.answer([DONE]);
    assert.equal(page.applied, 1);
    assert.deepEqual(page.ends, []);
});

test('a list that cannot be read once ends the poll and is told', async () => {
    const page = new Page();
    page.poll.refresh();
    await page.answer(null);
    for (let i = 2; i <= MAX_FAILED; i += 1) {
        assert.ok(page.armed, `the poll goes on (${i})`);
        page.tick();
        await page.answer(null);
    }
    assert.equal(page.armed, null);
    assert.deepEqual(page.ends, ['UNREADABLE']);
});

test('a job the server just created is followed also when the next read fails', async () => {
    const page = new Page();
    await page.list([]);
    page.poll.followNew();
    await page.answer(null);
    assert.equal(page.poll.state(), 'active');
    page.tick();
    await page.answer([RUNNING]);
    page.tick();
    await page.answer([DONE]);
    assert.equal(page.applied, 1);
    assert.equal(page.armed, null);
});

test('the wait for an unconfirmed APPLY ends with its job, not with another one', async () => {
    const page = new Page();
    const earlier = { ...DONE, id: 'a-0' };
    const other = { ...DONE, id: 'a-9', previewJobId: 'p-9' };
    await page.list([earlier]);
    page.poll.awaitUnconfirmed(page.poll.attempt('p-1'));
    await page.answer([earlier, other]);
    assert.equal(page.poll.state(), 'awaiting');
    page.tick();
    await page.answer([DONE, earlier, other]);
    assert.equal(page.poll.state(), 'idle');
    assert.equal(page.applied, 2);
    assert.deepEqual(page.ends, []);
});

test('a job listed between the request and its lost answer is the awaited one', async () => {
    const page = new Page();
    await page.list([]);
    const attempt = page.poll.attempt('p-1');
    await page.list([DONE]);
    page.poll.awaitUnconfirmed(attempt);
    await page.answer([DONE]);
    assert.equal(page.poll.state(), 'idle');
    assert.deepEqual(page.ends, []);
});

test('two APPLYs without an answer are both awaited, and a missing one is told', async () => {
    const page = new Page();
    page.poll.awaitUnconfirmed(page.poll.attempt('p-1'));
    await page.answer([]);
    page.poll.awaitUnconfirmed(page.poll.attempt('p-2'));
    await page.answer([{ ...DONE, id: 'a-2', previewJobId: 'p-2' }]);
    assert.equal(page.poll.state(), 'awaiting', 'the first is still missing');
    page.time = WAIT_MS;
    page.tick();
    assert.deepEqual(page.ends, ['UNCONFIRMED']);
});

test('a job ends the wait of one attempt of its preview only, also in later lists', async () => {
    const page = new Page();
    page.poll.awaitUnconfirmed(page.poll.attempt('p-1'));
    await page.answer([]);
    page.poll.awaitUnconfirmed(page.poll.attempt('p-1'));
    const first = { ...DONE, id: 'a-1', previewJobId: 'p-1' };
    await page.answer([first]);
    assert.equal(page.poll.state(), 'awaiting', 'the second is still missing');
    page.tick();
    await page.answer([first]);
    assert.equal(page.poll.state(), 'awaiting', 'the same job answers nobody else');
    page.tick();
    await page.answer([{ ...DONE, id: 'a-2', previewJobId: 'p-1' }, first]);
    assert.equal(page.poll.state(), 'idle');
    assert.deepEqual(page.ends, []);
});

test('the wait for an unconfirmed upload ends with a new preview, not with a listed one or an APPLY', async () => {
    const page = new Page();
    const earlier = { id: 'p-1', kind: 'PREVIEW', status: 'SUCCEEDED', fileSizeBytes: SIZE };
    await page.list([earlier]);
    page.poll.awaitUnconfirmed(page.poll.uploadAttempt(SIZE));
    await page.answer([DONE, earlier]);
    assert.equal(page.poll.state(), 'awaiting');
    assert.equal(page.poll.waitFor('PREVIEW'), 'open');
    assert.equal(page.poll.waitFor('APPLY'), 'none');
    page.tick();
    await page.answer([{ ...earlier, id: 'p-2' }, DONE, earlier]);
    assert.equal(page.poll.state(), 'idle');
    assert.equal(page.poll.waitFor('PREVIEW'), 'none');
    assert.deepEqual(page.ends, []);
});

test('only a preview of the size of the uploaded file ends the wait, also in the first list', async () => {
    const page = new Page();
    page.poll.refresh();
    await page.answer(null);
    page.poll.awaitUnconfirmed(page.poll.uploadAttempt(SIZE));
    const others = [
        { id: 'p-1', kind: 'PREVIEW', status: 'SUCCEEDED', fileSizeBytes: SIZE + 1 },
        { id: 'p-2', kind: 'PREVIEW', status: 'SUCCEEDED', fileSizeBytes: null },
    ];
    await page.answer(others);
    assert.equal(page.poll.waitFor('PREVIEW'), 'open');
    page.tick();
    await page.answer([{ ...others[0], id: 'p-3', fileSizeBytes: SIZE }, ...others]);
    assert.equal(page.poll.waitFor('PREVIEW'), 'none');
});

test('a list asked for before the upload but received after it can hold its preview', async () => {
    const job = { id: 'p-1', kind: 'PREVIEW', status: 'SUCCEEDED', fileSizeBytes: SIZE };
    for (const lost of [false, true]) {
        const page = new Page();
        page.poll.refresh();
        const attempt = page.poll.uploadAttempt(SIZE);
        if (!lost) await page.answer([job]);
        page.poll.awaitUnconfirmed(attempt);
        if (lost) await page.answer([job]);
        await page.answer([job]);
        assert.equal(page.poll.waitFor('PREVIEW'), 'none');
        assert.deepEqual(page.ends, []);
    }
});

test('each attempt is told once its job is listed, and before the end of another one', async () => {
    const page = new Page();
    const told = [];
    page.settled.push = (attempt) => told.push(attempt);
    page.ends.push = (end) => told.push(end);
    const apply = page.poll.attempt('p-1');
    const upload = page.poll.uploadAttempt(SIZE);
    page.poll.awaitUnconfirmed(apply);
    await page.answer([]);
    page.time = 1;
    page.poll.awaitUnconfirmed(upload);
    page.time = WAIT_MS;
    await page.answer([{ id: 'p-2', kind: 'PREVIEW', status: 'SUCCEEDED', fileSizeBytes: SIZE }]);
    assert.equal(told.length, 2);
    assert.ok(told[0] === upload);
    assert.equal(told[1], 'UNCONFIRMED');
});

test('an expired wait is overdue until it is told', async () => {
    const page = new Page();
    page.poll.awaitUnconfirmed(page.poll.uploadAttempt(SIZE));
    await page.answer([RUNNING]);
    page.time = WAIT_MS;
    assert.equal(page.poll.waitFor('PREVIEW'), 'overdue');
    page.tick();
    await page.answer([DONE]);
    assert.deepEqual(page.ends, ['UNCONFIRMED']);
    assert.equal(page.poll.waitFor('PREVIEW'), 'none');
});

test('a preview does not end the wait for an APPLY', async () => {
    const page = new Page();
    page.poll.awaitUnconfirmed(page.poll.attempt('p-1'));
    await page.answer([{ id: 'p-2', kind: 'PREVIEW', status: 'SUCCEEDED' }]);
    assert.equal(page.poll.state(), 'awaiting');
});

test('the wait expires, stops the poll and says so', async () => {
    const page = new Page();
    page.poll.awaitUnconfirmed(page.poll.attempt('p-1'));
    await page.answer(null);
    assert.ok(page.armed, 'a failed read does not end the wait');
    page.time = WAIT_MS - 3001;
    page.tick();
    await page.answer([]);
    assert.ok(page.armed, 'the time is not over');
    page.tick();
    assert.equal(page.armed, null);
    assert.equal(page.reads.length, 0);
    assert.deepEqual(page.ends, ['UNCONFIRMED']);
});

test('an expired wait is told once the other jobs are done', async () => {
    const page = new Page();
    const other = { ...RUNNING, id: 'a-9', previewJobId: 'p-9' };
    page.poll.awaitUnconfirmed(page.poll.attempt('p-1'));
    await page.answer([other]);
    page.time = WAIT_MS;
    page.tick();
    await page.answer([other]);
    assert.deepEqual(page.ends, []);
    page.tick();
    await page.answer([{ ...other, status: 'FAILED' }]);
    assert.deepEqual(page.ends, ['UNCONFIRMED']);
});

test('an older answer that arrives late changes nothing', async () => {
    const page = new Page();
    page.poll.refresh();
    page.poll.refresh();
    await page.answer([RUNNING], 1);
    await page.answer([]);
    assert.deepEqual(page.lists, [[RUNNING]]);
    assert.equal(page.poll.state(), 'active');
});

test('an answer from before the created job does not end the following of it', async () => {
    const page = new Page();
    page.poll.refresh();
    page.poll.followNew();
    await page.answer([]);
    await page.answer(null);
    assert.equal(page.poll.state(), 'active');
    assert.deepEqual(page.lists, []);
});

test('a page that is being left reads nothing more and says nothing', async () => {
    const page = new Page();
    await page.list([RUNNING]);
    page.tick();
    page.poll.leave();
    await page.answer([DONE]);
    page.poll.refresh();
    page.poll.followNew();
    page.poll.awaitUnconfirmed(page.poll.attempt('p-1'));
    assert.equal(page.armed, null);
    assert.equal(page.reads.length, 0);
    assert.equal(page.lists.length, 1);
    assert.deepEqual(page.ends, []);
});
