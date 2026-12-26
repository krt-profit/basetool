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
 * Regression tests for the loadouts of a mission's ships (REQ-MISSION-039, REQ-MISSION-040): one
 * request fills the tab and the units, a refusal leaves nothing behind, an older answer never
 * replaces a newer one, and the owner's choice echoes its counter. The transport, the room, the
 * window and the toast are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-live-sync.js': '',
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = {',
        '  get(url) { __page.reads.push(url); return __page.answers.shift()(); },',
        '  write(request) { __page.writes.push(request); return Promise.resolve({ ok: true }); },',
        '  parseTrustedDocument(html) { return __page.parse(html); },',
        '};',
    ].join('\n'),
    '/js/kernel/toast.js': 'function showFrontendErrorToast(m) { __page.errors.push(m); }',
    '/js/loadout/loadout-window.js': [
        'function initLoadoutWindow() {',
        '  return {',
        '    open: (url) => __page.opened.push(url),',
        '    refresh: () => (__page.refreshed += 1),',
        '    close: () => (__page.closed += 1),',
        '  };',
        '}',
    ].join('\n'),
};

const settle = () => new Promise((resolve) => setImmediate(resolve));
const lines = (html) => () =>
    Promise.resolve({ ok: true, status: 200, text: () => Promise.resolve(html) });
const refused = (status) => () => Promise.resolve({ ok: false, status });

/** Opens a mission page with the table and the units alpha and bravo. */
async function open({ readable = 'true', answers }) {
    const page = {
        handlers: {},
        reads: [],
        writes: [],
        errors: [],
        opened: [],
        refreshed: 0,
        closed: 0,
        rooms: [],
        withheld: 0,
        answers,
        parse: (html) => ({
            querySelectorAll: () =>
                html
                    .split(' ')
                    .filter(Boolean)
                    .map((name) => ({
                        getAttribute: () => name.split('=')[0],
                        childNodes: [name],
                    })),
        }),
    };
    const places = ['table', 'alpha', 'bravo'].map((name) => ({
        name,
        children: [],
        getAttribute: () => name,
        contains: () => false,
        replaceChildren(...nodes) {
            this.children = nodes;
        },
    }));
    const listeners = {};
    const pane = {
        dataset: { url: '/lines', topic: 'mission-loadouts:7', readable, loadError: 'failed' },
    };
    const context = vm.createContext({
        __page: page,
        CSS: { escape: (text) => text },
        HTMLElement: class {},
        CustomEvent: class {
            constructor(type) {
                this.type = type;
            }
        },
        krtLiveSync: {
            subscribe(topic, callbacks) {
                const room = { topic, callbacks, open: true };
                page.rooms.push(room);
                return { unsubscribe: () => (room.open = false) };
            },
        },
        document: {
            activeElement: null,
            getElementById: () => pane,
            addEventListener: (type, fn) => (listeners[type] = fn),
            dispatchEvent: (event) => (page.withheld += event.type === 'krt:loadouts-withheld'),
            querySelectorAll: () => places,
            querySelector: (selector) => places.find((p) => selector.includes(`"${p.name}"`)),
        },
    });
    vm.runInContext(flattenModule('loadout/mission-loadouts.js', STUBS), context);
    await settle();
    const tell = async (value) => {
        listeners['krt:mission-loadouts']({ detail: { readable: value } });
        await settle();
    };
    const shown = () => places.map((place) => place.children.join());
    return { page, tell, shown };
}

const cases = {
    async 'one request fills the table and the units'() {
        const { page, shown } = await open({ answers: [lines('table=1 alpha=1')] });
        assert.deepEqual(page.reads, ['/lines']);
        assert.deepEqual(shown(), ['table=1', 'alpha=1', '']);
        assert.deepEqual(
            page.rooms.map((room) => room.topic),
            ['mission-loadouts:7'],
        );
    },
    async 'outside the circle nothing is asked and no room is joined'() {
        const { page, shown } = await open({ readable: 'false', answers: [] });
        assert.deepEqual(page.reads, []);
        assert.equal(page.rooms.length, 0);
        assert.deepEqual(shown(), ['', '', '']);
    },
    async 'who joins the circle reads the loadouts without a reload'() {
        const { page, tell, shown } = await open({
            readable: 'false',
            answers: [lines('table=1 bravo=1')],
        });
        await tell(true);
        assert.deepEqual(shown(), ['table=1', '', 'bravo=1']);
        assert.equal(page.rooms.length, 1);
    },
    async 'a peer change shows the loadouts and an open window anew'() {
        const { page, shown } = await open({
            answers: [lines('table=1 alpha=1 bravo=1'), lines('table=2 alpha=2')],
        });
        page.rooms[0].callbacks.onChanged();
        await settle();
        assert.deepEqual(shown(), ['table=2', 'alpha=2', '']);
        assert.equal(page.refreshed, 1);
    },
    async 'a refusal removes everything, leaves the room and tells the page'() {
        for (const status of [403, 404]) {
            const { page, shown } = await open({
                answers: [lines('table=1 alpha=1'), refused(status)],
            });
            page.rooms[0].callbacks.onChanged();
            await settle();
            assert.deepEqual(shown(), ['', '', '']);
            assert.equal(page.rooms[0].open, false);
            assert.equal(page.withheld, 1);
            assert.equal(page.closed, 1);
            assert.deepEqual(page.errors, []);
        }
    },
    async 'a failed reading says so and leaves what stands'() {
        const { page, shown } = await open({
            answers: [lines('table=1'), refused(500), () => Promise.reject(new Error('offline'))],
        });
        page.rooms[0].callbacks.onChanged();
        await settle();
        page.rooms[0].callbacks.onResync();
        await settle();
        assert.deepEqual(shown(), ['table=1', '', '']);
        assert.deepEqual(page.errors, ['failed', 'failed']);
    },
    async 'an older answer never replaces a newer one'() {
        let late = () => {};
        const slow = () => new Promise((resolve) => (late = resolve));
        const { page, shown } = await open({ answers: [slow, lines('table=2')] });
        page.rooms[0].callbacks.onChanged();
        await settle();
        late(await lines('table=1')());
        await settle();
        assert.deepEqual(shown(), ['table=2', '', '']);
    },
    async 'the choice echoes its counter, and the empty one takes it back'() {
        const { page } = await open({ answers: [lines(''), lines(''), lines('')] });
        const field = { value: 'x', dataset: { url: '/choice', version: '3' } };
        await page.handlers['mission-loadout-choose'](field);
        await page.handlers['mission-loadout-choose']({ ...field, value: '' });
        assert.deepEqual(
            page.writes.map(({ method, url, payload }) => [method, url, { ...payload }]),
            [
                ['PUT', '/choice', { loadoutId: 'x', choiceVersion: 3 }],
                ['PUT', '/choice', { loadoutId: null, choiceVersion: 3 }],
            ],
        );
        assert.equal(page.reads.length, 3);
    },
    async 'a refused choice names the reason and shows the state of the server'() {
        const { page } = await open({ answers: [lines(''), lines('table=2')] });
        await page.handlers['mission-loadout-choose']({ value: 'x', dataset: { version: '0' } });
        page.writes[0].onConflict({ detail: 'finished' });
        assert.deepEqual(page.errors, ['finished']);
        assert.equal(page.reads.length, 2);
    },
};
let failures = 0;
for (const [name, run] of Object.entries(cases)) {
    try {
        await run();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}
if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
