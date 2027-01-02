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
import { job, LIMITS, load, route, stop } from './route-harness.mjs';

const {
    RouteHistory,
    draftOf,
    pageButtons,
    plannerButtons,
    readWork,
    storeWork,
    updateSource,
    workOf,
} = load(
    ['route-source', 'route-restore'],
    [
        'RouteHistory',
        'draftOf',
        'pageButtons',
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
    stored: 'job:0',
};
const UNIT = {
    kind: 'unit',
    id: 'u1',
    name: 'Gold',
    note: null,
    code: null,
    contentVersion: 5,
    stored: 'job:0',
    unitId: 'alpha',
    manageable: true,
};

const MISSION = {
    kind: 'mission',
    id: 'r1',
    name: 'Gold',
    note: null,
    code: null,
    contentVersion: 7,
    stored: 'job:0',
    missionId: 'm1',
    units: ['alpha'],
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
    plannerButtons(work, LIMITS.searchStops).map(({ key, kind, disabled }) =>
        [key, kind === 'btn--cta' ? 'cta' : '', disabled ? 'off' : ''].filter(Boolean).join(' '),
    );

test('each source offers its own actions before an edit', () => {
    assert.deepEqual(named(opened(null)), [
        'action.save cta',
        'action.fly',
        'action.share',
        'action.unit',
    ]);
    assert.deepEqual(named(opened(SAVED)), [
        'action.fly cta',
        'action.share',
        'action.unit',
        'action.searchAgain',
        'action.optimise',
    ]);
    assert.deepEqual(named(opened(SHARED)), ['action.saveOwn cta', 'action.fly', 'action.unit']);
    for (const manageable of [true, false]) {
        assert.deepEqual(named(opened({ ...UNIT, manageable })), [
            'action.fly cta',
            'action.saveOwn',
            'action.share',
        ]);
    }
    assert.deepEqual(named(opened(MISSION)), [
        'action.updateMission cta',
        'action.saveOwn',
        'action.share',
    ]);
});

test('the page of a unit or shared route offers the flight, a copy, the planner and the own ship', () => {
    const offered = (source) => pageButtons(opened(source)).map(({ key }) => key);
    const change = ['action.edit', 'action.ownShip'];
    const ofUnit = ['action.fly', 'action.saveOwn', ...change, 'action.share'];

    assert.deepEqual(offered({ ...UNIT, manageable: true }), ofUnit);
    assert.deepEqual(offered({ ...UNIT, manageable: false }), ofUnit);
    assert.deepEqual(offered(SHARED), ['action.saveOwn', 'action.fly', ...change, 'action.unit']);
});

test('a saved route is searched around its fixed stops only while one is free and few enough', () => {
    const optimise = (stops) => {
        const work = opened(SAVED);
        work.job = job([route(stops)]);
        return plannerButtons(work, 3).find(({ id }) => id === 'optimise');
    };
    const pinned = (id) => stop(id, [], { pinned: true });

    assert.equal(optimise([pinned('a'), stop('b', []), pinned('c')]).disabled, false);
    const fixed = optimise([pinned('a'), pinned('b')]);
    assert.equal(fixed.disabled, true);
    assert.match(fixed.reason, /optimise\.fixed/);
    const long = optimise(['a', 'b', 'c', 'd'].map((id) => stop(id, [])));
    assert.equal(long.disabled, true);
    assert.match(long.reason, /optimise\.long<3/);
});

test('an edited unit route is updated by who may manage it and saved anew by everyone', () => {
    assert.deepEqual(named(opened(UNIT, { edit: true })), [
        'action.updateUnit cta',
        'action.unitNew',
        'action.saveOwn',
        'action.fly',
    ]);
    assert.deepEqual(named(opened({ ...UNIT, manageable: false }, { edit: true })), [
        'action.saveOwn cta',
        'action.unitNew',
        'action.fly',
    ]);
});

test('after an edit a saved route is updated or saved anew, a shared one only saved', () => {
    assert.deepEqual(named(opened(SAVED, { edit: true })), [
        'action.update cta',
        'action.saveNew',
        'action.fly',
        'action.share',
        'action.unit',
    ]);
    assert.deepEqual(named(opened(SHARED, { edit: true })), ['action.saveOwn cta', 'action.fly']);
    assert.deepEqual(named(opened(null, { edit: true })), [
        'action.save cta',
        'action.fly',
        'action.share',
        'action.unit',
    ]);
});

test('a running job locks what stores a route', () => {
    const work = opened(SAVED);
    work.job = { ...work.job, id: 'next', status: 'RUNNING' };

    assert.deepEqual(named(work), [
        'action.update cta off',
        'action.saveNew off',
        'action.fly off',
        'action.share off',
        'action.unit off',
    ]);
});

test('a route page offers the flight of its route', () => {
    const keys = (source) => pageButtons(opened(source)).map(({ key }) => key);
    assert.deepEqual(keys(UNIT), [
        'action.fly',
        'action.saveOwn',
        'action.edit',
        'action.ownShip',
        'action.share',
    ]);
    assert.deepEqual(keys(SHARED), [
        'action.saveOwn',
        'action.fly',
        'action.edit',
        'action.ownShip',
        'action.unit',
    ]);
});

test('a route with a single stop cannot be flown', () => {
    const work = opened(null);
    work.job = job([route([stop('a', [])])]);
    assert.ok(named(work).includes('action.fly off'));
});

/** Updates the source of an edited route, whose write is answered with one answer. */
async function update({ status = 200, body = {}, source = SAVED }) {
    const work = opened(source, { edit: true });
    const asked = [];
    const heard = [];
    await updateSource(
        work,
        work.source,
        { route: { jobId: 'edit', routeIndex: 0 }, content: null },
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
    assert.ok(named(work).includes('action.fly cta'));
    work.edits[0].undo();
    assert.ok(named(work).includes('action.update cta'));
});

test('an update of a unit route keeps its unit and hears whether it may still be managed', async () => {
    const { asked, work } = await update({
        source: UNIT,
        body: {
            id: 'u1',
            name: 'Gold',
            contentVersion: 6,
            unit: { id: 'alpha' },
            manageable: true,
        },
    });

    assert.equal(asked[0].url, '/api/proxy/trade-routes/unit/u1/content');
    assert.deepEqual(asked[0].payload, {
        source: { jobId: 'edit', routeIndex: 0 },
        contentVersion: 5,
    });
    assert.deepEqual(work.source, { ...UNIT, contentVersion: 6, stored: 'edit:0' });
});

test('a mission route is written back to its mission with the fleet it has', async () => {
    const { asked, work } = await update({
        source: MISSION,
        body: {
            summary: {
                id: 'r1',
                name: 'Gold',
                contentVersion: 8,
                ships: [{ unitId: 'alpha' }, { unitId: 'beta' }],
            },
        },
    });

    assert.deepEqual(named(opened(MISSION, { edit: true })), [
        'action.updateMission cta',
        'action.saveOwn',
        'action.share',
    ]);
    assert.equal(asked[0].url, '/api/proxy/missions/m1/trade-routes/r1/content');
    assert.deepEqual(work.source, {
        ...MISSION,
        contentVersion: 8,
        stored: 'edit:0',
        units: ['alpha', 'beta'],
    });
});

test('a changed fleet and a mission that is over are no conflict of the content', async () => {
    for (const code of ['TRADE_ROUTE_FLEET_CHANGED', 'TRADE_ROUTE_MISSION_FINISHED']) {
        const { heard } = await update({ source: MISSION, status: 409, body: { code } });

        assert.deepEqual(heard, ['default']);
    }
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
