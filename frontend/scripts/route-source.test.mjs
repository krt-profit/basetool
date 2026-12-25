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

/** Tests of what a route opened from a store offers and how it is written back (REQ-TRADE-067, REQ-TRADE-106, REQ-TRADE-110). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { job, load, route, stop } from './route-harness.mjs';

const { RouteHistory, draftOf, plannerButtons, readWork, storeWork, updateSource, workOf } = load(
    ['route-source'],
    [
        'RouteHistory',
        'draftOf',
        'plannerButtons',
        'readWork',
        'storeWork',
        'updateSource',
        'workOf',
    ],
);

const SHOWN = route([stop('a', []), stop('b', [])]);
const SAVED = {
    kind: 'saved',
    id: 'r1',
    name: 'Gold',
    note: null,
    code: null,
    contentVersion: 3,
    stored: 'job:0',
};
const SHARED = {
    kind: 'shared',
    id: null,
    name: 'Gold',
    note: null,
    code: 'ABC',
    contentVersion: null,
    stored: null,
};

/** Builds a working state opened from a source, with an edit step when asked for. */
function opened(source, { edit = false } = {}) {
    const work = workOf(draftOf({}), source && { ...source });
    work.job = job([SHOWN]);
    if (edit) {
        work.edits[0] = new RouteHistory(50);
        work.edits[0].add({ job: job([SHOWN], { id: 'edit' }), index: 0, asked: null, what: 'x' });
    }
    return work;
}

const named = (work) =>
    plannerButtons(work).map(({ key, kind, disabled }) =>
        [key, kind === 'btn--cta' ? 'cta' : '', disabled ? 'off' : ''].filter(Boolean).join(' '),
    );

test('each source offers its own actions before an edit', () => {
    assert.deepEqual(named(opened(null)), ['action.save cta', 'action.share']);
    assert.deepEqual(named(opened(SAVED)), [
        'action.saved cta off',
        'action.share',
        'action.searchAgain',
    ]);
    assert.deepEqual(named(opened(SHARED)), ['action.saveOwn cta']);
});

test('after an edit a saved route is updated or saved anew, a shared one only saved', () => {
    assert.deepEqual(named(opened(SAVED, { edit: true })), [
        'action.update cta',
        'action.saveNew',
        'action.share',
    ]);
    assert.deepEqual(named(opened(SHARED, { edit: true })), ['action.saveOwn cta']);
    assert.deepEqual(named(opened(null, { edit: true })), ['action.save cta', 'action.share']);
});

test('a running job locks what stores a route', () => {
    const work = opened(SAVED);
    work.job = { ...work.job, id: 'next', status: 'RUNNING' };

    assert.deepEqual(named(work), [
        'action.update cta off',
        'action.saveNew off',
        'action.share off',
    ]);
});

/** Updates the source of an edited route, whose write is answered with one answer. */
async function update({ status = 200, body = {} }) {
    const work = opened(SAVED, { edit: true });
    const asked = [];
    const heard = [];
    await updateSource(
        work,
        { jobId: 'edit', routeIndex: 0 },
        {
            fetch: {
                write: async ({ method, url, payload, onSuccess, onError }) => {
                    asked.push({ method, url, payload });
                    if (status < 400) {
                        onSuccess(body);
                        return { ok: true, body };
                    }
                    heard.push(onError(status, body, {}) ? 'handled' : 'default');
                    return { ok: false, status, body };
                },
            },
            onStored: () => heard.push('stored'),
            onConflict: (kind) => heard.push(kind),
        },
    );
    return { asked, heard, work };
}

test('an update sends the version the route was opened with and keeps the new one', async () => {
    const { asked, heard, work } = await update({ body: { id: 'r1', contentVersion: 4 } });

    assert.deepEqual(asked, [
        {
            method: 'PUT',
            url: '/api/proxy/trade-routes/saved/r1/content',
            payload: { source: { jobId: 'edit', routeIndex: 0 }, contentVersion: 3 },
        },
    ]);
    assert.deepEqual(heard, ['stored']);
    assert.equal(work.source.contentVersion, 4);
    assert.ok(named(work).includes('action.saved cta off'));
    work.edits[0].undo();
    assert.ok(named(work).includes('action.update cta'));
});

test('a changed and a deleted route keep the working state and say which it is', async () => {
    const changed = await update({ status: 409 });
    assert.deepEqual(changed.heard, ['changed', 'handled']);
    assert.equal(changed.work.source.contentVersion, 3);
    assert.equal(changed.work.edits[0].length, 1);

    const deleted = await update({ status: 404, body: { code: 'NOT_FOUND' } });
    assert.deepEqual(deleted.heard, ['deleted', 'handled']);
});

test('an expired computation is no deleted route', async () => {
    const { heard } = await update({ status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED' } });

    assert.deepEqual(heard, ['default']);
});

test('the tab keeps the version of its source', () => {
    const held = new Map();
    storeWork(() => ({ setItem: (key, value) => held.set(key, value) }), opened(SAVED));

    const read = readWork(() => ({ getItem: (key) => held.get(key) }), 50);
    assert.deepEqual(read.source, SAVED);
});
