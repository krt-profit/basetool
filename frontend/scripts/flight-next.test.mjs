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

/** Tests of building on from the end of a flight on a page without the planner (REQ-TRADE-071). */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';
import { TEXTS } from './route-harness.mjs';

const WORK = 'trade_route_work';
const STEPS = 50;

const NEXT = bundleModule('traderoute/flight-next.js', {
    '/js/kernel/toast.js': `
export const showFrontendErrorToast = (text) => window.said.push(text);
export const showKrtConfirm = async (...asked) => { window.confirms.push(asked); return window.sure; };
`,
});

/** Loads the module into a tab. */
function tab(kept = null, sure = true) {
    const stored = new Map(kept ? [[WORK, JSON.stringify(kept)]] : []);
    const window = {
        krtRouteI18n: TEXTS,
        krtI18nText: (value) => value,
        said: [],
        confirms: [],
        sure,
        visited: [],
        location: { assign: (url) => window.visited.push(url) },
        sessionStorage: {
            getItem: (key) => stored.get(key) ?? null,
            setItem: (key, value) => stored.set(key, value),
        },
    };
    const context = vm.createContext({ window, document: {}, structuredClone });
    const { buildInPlanner } = vm.runInContext(NEXT, context);
    return { window, buildInPlanner, work: () => JSON.parse(stored.get(WORK) ?? 'null') };
}

const REQUEST = {
    ships: [{ shipTypeId: 'cutlass', count: 2, budget: 5000 }],
    startTerminalId: 'a',
    endTerminalId: 'b',
    forcedTerminalIds: ['a'],
    excludedTerminalIds: ['b', 'c'],
    objective: 'MAX_PROFIT',
    maxStops: 4,
};

test('the planner opens with the start screen at the last terminal', async () => {
    const { window, buildInPlanner, work } = tab();
    assert.equal(await buildInPlanner(REQUEST, 'b', STEPS), true);
    assert.deepEqual(window.visited, ['/trade-routes']);
    const { draft, built, job, source } = work();
    assert.deepEqual(built, draft);
    assert.deepEqual([job, source], [null, null]);
    assert.deepEqual(
        [draft.startTerminalId, draft.endTerminalId, draft.forcedTerminalIds],
        ['b', null, []],
    );
    assert.deepEqual(draft.excludedTerminalIds, ['c'], 'the start is no excluded terminal');
    assert.equal(draft.maxStops, 4);
    assert.equal(window.confirms.length, 0);
});

test('it asks before it discards the steps of the planner in this tab', async () => {
    const shown = { id: 'j1', status: 'DONE', result: { routes: [{}] } };
    const kept = {
        draft: { ships: [] },
        job: shown,
        edits: { 0: { steps: [{ what: 'moved', job: shown, index: 0 }], at: 1 } },
    };
    const refused = tab(kept, false);
    assert.equal(await refused.buildInPlanner(REQUEST, 'b', STEPS), false);
    assert.equal(refused.window.confirms.length, 1);
    assert.deepEqual(refused.window.visited, []);
    assert.deepEqual(refused.work(), kept, 'nothing is lost');

    const sure = tab(kept);
    assert.equal(await sure.buildInPlanner(REQUEST, 'b', STEPS), true);
    assert.equal(sure.work().job, null);

    const unedited = tab({ ...kept, edits: {} }, false);
    assert.equal(await unedited.buildInPlanner(REQUEST, 'b', STEPS), true);
});

test('a browser that keeps nothing stays where it is and says so', async () => {
    const { window, buildInPlanner } = tab();
    window.sessionStorage.setItem = () => {
        throw new Error('full');
    };
    assert.equal(await buildInPlanner(REQUEST, 'b', STEPS), false);
    assert.deepEqual(window.visited, []);
    assert.match(window.said[0], /^flight\.on\.unkept/);
});
