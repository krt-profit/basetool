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

/** Tests of building a route stop by stop (REQ-TRADE-068 to REQ-TRADE-070). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { CHOICES, job, load, route, SHIPS, stop } from './route-harness.mjs';

const names = [
    'RouteChoices',
    'RouteEditor',
    'RoutePlanner',
    'StartScreen',
    'draftOf',
    'editMarkup',
    'readWork',
    'routeTabs',
    'startBuilding',
    'stateOf',
    'storeWork',
    'workOf',
];
const {
    RouteChoices,
    RouteEditor,
    RoutePlanner,
    StartScreen,
    draftOf,
    editMarkup,
    readWork,
    routeTabs,
    startBuilding,
    stateOf,
    storeWork,
    workOf,
} = load(['route-choices', 'route-planner', 'route-restore'], names);

const settle = () => new Promise((resolve) => setImmediate(resolve));
const over = (ids) => route(ids.map((id) => stop(id, [])));

/** Builds the start screen of a route from terminal a whose edits are answered in their order. */
function site(answers = []) {
    const asked = [];
    const work = workOf(draftOf({ startTerminalId: 'a', excludedTerminalIds: ['b'] }));
    work.saved = ['old:0'];
    startBuilding(work, structuredClone(work.draft));
    const fetch = {
        write: async ({ url, payload }) => {
            const kind = url.replace('/api/proxy/trade-routes/jobs/', '');
            asked.push({ kind, payload });
            return { ok: true, body: kind === 'candidates' ? {} : answers.shift() };
        },
    };
    const parts = new Map();
    const partOf = (selector) => {
        if (!parts.has(selector)) {
            parts.set(selector, {
                addEventListener: () => {},
                querySelector: () => null,
            });
        }
        return parts.get(selector);
    };
    const root = {
        hidden: true,
        addEventListener: () => {},
        contains: () => false,
        querySelector: partOf,
        querySelectorAll: (selector) => [partOf(selector)],
        toggleAttribute: () => {},
    };
    const ports = { fetch, later: () => 0, cancel: () => {}, storage: () => ({}) };
    const editor = new RouteEditor(work, new RouteChoices(CHOICES, SHIPS), {
        ...ports,
        changeDraft: (change) => {
            work.draft = change(work.draft);
        },
        onStep: () => screen.render(),
        onWaiting: () => {},
        onRefused: () => {},
        onFailed: () => {},
    });
    const screen = new StartScreen(root, editor, ports);
    screen.render();
    return { asked, editor, partOf, root, screen, work };
}

test('the start screen ranks the second stop without a base', () => {
    const { asked, partOf, root, work } = site();

    assert.equal(root.hidden, false);
    assert.equal(partOf('[data-route-start="name"]').textContent, 'Terminal a');
    const [{ kind, payload }] = asked;
    assert.equal(kind, 'candidates');
    assert.equal(payload.edit.base, undefined);
    assert.equal(payload.edit.request.startTerminalId, 'a');
    assert.deepEqual(payload.edit.stops, [{ terminalId: 'a', pinned: true }]);
    assert.equal(payload.position, 1);
    assert.equal(payload.holdEarlierCargo, false);
    assert.equal(stateOf(work), null);
    assert.deepEqual(work.saved, []);
});

test('the second stop makes the first route, and undo returns to the ranking', async () => {
    const { asked, editor, root, screen, work } = site([job([over(['a', 'b'])], { id: 'first' })]);
    screen.take('b');
    await settle();

    const { payload } = asked.find(({ kind }) => kind === 'replan');
    assert.equal(payload.edit.base, undefined);
    assert.deepEqual(payload.edit.stops, [
        { terminalId: 'a', pinned: true },
        { terminalId: 'b', pinned: true },
    ]);
    assert.deepEqual(payload.edit.request.excludedTerminalIds, []);
    assert.deepEqual(work.draft.excludedTerminalIds, []);
    assert.equal(stateOf(work).job.id, 'first');
    assert.equal(root.hidden, true);

    editor.act('undo');
    assert.equal(stateOf(work), null);
    assert.equal(root.hidden, false);
    assert.equal(asked.at(-1).kind, 'candidates');
    editor.act('redo');
    assert.equal(stateOf(work).job.id, 'first');
});

test('a built route names its stops and offers no computed one', () => {
    const { editor } = site();
    editor.history().add({ job: job([over(['a', 'b'])]), index: 0, asked: null, what: 'x' });
    const shown = over(['a', 'b', 'c']);
    const state = {
        history: editor.history(),
        locked: false,
        searchStops: 6,
        routeStops: 10,
        endTerminalId: 'c',
        nameOf: () => '',
    };
    const built = editMarkup(shown, { ...state, built: true });

    assert.deepEqual([0, 1, 2].map(built.role), ['start', 'appended', 'end']);
    assert.doesNotMatch(String(built.bar), /edit\.restore/);
    assert.match(String(built.bar), /edit\.sinceStart/);
    const computed = editMarkup(shown, { ...state, built: false });
    assert.equal(computed.role(0), null);
    assert.match(String(computed.bar), /edit\.restore/);
    const tab = String(routeTabs([shown], 0, [0], true));
    assert.match(tab, /tab\.built/);
    assert.doesNotMatch(tab, /marker\.edited/);
});

test('the tab keeps what a route is built from', () => {
    const { work } = site();
    const held = new Map();
    storeWork(() => ({ setItem: (key, value) => held.set(key, value) }), work);

    const read = readWork(() => ({ getItem: (key) => held.get(key) }), 50);
    assert.equal(read.built.startTerminalId, 'a');
});

/** Builds what the planner's own part of building works with. */
function planner(request, { discards = true } = {}) {
    const heard = [];
    const work = workOf(draftOf({ ships: [{ shipTypeId: 's', count: 1 }], ...request }));
    return {
        heard,
        work,
        form: { askForStart: (text) => heard.push(text) },
        view: {
            ask: async (kind, payload, onStarted) => {
                heard.push(kind);
                heard.push(payload.edit.stops.map(({ terminalId }) => terminalId).join(''));
                onStarted();
                return true;
            },
            jobs: { leave: () => {} },
            keep: () => {},
            render: () => heard.push('drawn'),
        },
        editor: { leave: () => {} },
        showGap: () => false,
        mayDiscard: async () => discards,
        renderSource: () => {},
        build: RoutePlanner.prototype.build,
        connect: RoutePlanner.prototype.connect,
        showBuilt: RoutePlanner.prototype.showBuilt,
    };
}

test('building without a start starts no job and says so at the field', async () => {
    const desk = planner({});
    await desk.build();

    assert.deepEqual(desk.heard, ['missing.start<{0}|{1}>']);
    assert.equal(desk.work.built, null);
});

test('with an end the first route has start and end', async () => {
    const desk = planner({ startTerminalId: 'a', endTerminalId: 'c' });
    await desk.build();

    assert.deepEqual(desk.heard, ['replan', 'ac']);
    assert.equal(desk.work.built.endTerminalId, 'c');
});

test('a kept edit stops building', async () => {
    const desk = planner({ startTerminalId: 'a' }, { discards: false });
    await desk.build();

    assert.deepEqual(desk.heard, []);
    assert.equal(desk.work.built, null);
});
