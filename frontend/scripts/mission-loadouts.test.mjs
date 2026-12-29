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
 * replaces a newer one, and the owner's choices are stored one after the other. The transport is the
 * real one over a scripted fetch; the room, the window and the toasts are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const STUBS = {
    ...UI_STUBS,
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
    '/js/kernel/krt-live-sync.js': '',
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showFrontendSuccessToast(m) { __page.successes.push(m); }',
        'function showKrtConfirm(...texts) { __page.questions.push(texts); return Promise.resolve(false); }',
    ].join('\n'),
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
const lines = (html) => () => Promise.resolve(new Response(html));
const refused = (status) => () => Promise.resolve(new Response('', { status }));
const stored = (choiceVersion) => () => Promise.resolve(Response.json({ choiceVersion }));
const stale = () =>
    Promise.resolve(
        Response.json({ code: 'OPTIMISTIC_LOCK', detail: 'changed elsewhere' }, { status: 409 }),
    );

/**
 * Opens a mission page with the table and the units alpha and bravo.
 *
 * @param {{ readable?: string, answers: Function[], outcomes?: Function[] }} page what the page
 *     tells, what the readings are answered with, and what the choices are
 */
async function open({ readable = 'true', answers, outcomes = [] }) {
    const page = {
        handlers: {},
        reads: [],
        writes: [],
        errors: [],
        successes: [],
        questions: [],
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
        contains: (node) => node === page.pressed && name === 'alpha',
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
        AbortController,
        AbortSignal,
        URL,
        Node: class {},
        addEventListener: (type, fn) => (listeners[type] = fn),
        setTimeout,
        console,
        DOMParser: class {
            parseFromString(html) {
                return page.parse(html);
            }
        },
        fetch(url, init) {
            if (init.method === 'GET') {
                page.reads.push(url);
                return page.answers.shift()();
            }
            page.writes.push({ method: init.method, url, payload: JSON.parse(init.body) });
            return outcomes.shift()();
        },
        CSS: { escape: (text) => text },
        HTMLElement: class {},
        CustomEvent: class {
            constructor(type) {
                this.type = type;
            }
        },
        krtLiveSync: {
            subscribe(topic, callbacks, { since }) {
                const room = { topic, callbacks, since, open: true };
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
            body: { dataset: {} },
        },
    });
    context.window = context;
    vm.runInContext(flattenModule('loadout/mission-loadouts.js', STUBS), context);
    await settle();
    const tell = async (value) => {
        listeners['krt:mission-loadouts']({ detail: { readable: value } });
        await settle();
    };
    const shown = () => places.map((place) => place.children.join());
    const press = () => {
        let finish;
        context.setTimeout = (fn) => {
            finish = fn;
            return 1;
        };
        context.clearTimeout = () => {
            finish = null;
        };
        page.pressed = Object.assign(new context.Node(), { isConnected: true });
        listeners.pointerdown({ isPrimary: true, button: 0, target: page.pressed });
        return () => {
            listeners.pointerup({ isPrimary: true });
            listeners.click({});
            finish();
        };
    };
    return { page, tell, shown, press };
}

/** The select of the unit, as its choice of a loadout finds it. */
const field = (value, version) => ({ value, dataset: { url: '/choice', version } });

const cases = {
    async 'a peer refresh keeps a pressed loadout control until its click'() {
        const { page, shown, press } = await open({
            answers: [lines('alpha=1'), lines('alpha=2')],
        });
        const release = press();
        page.rooms[0].callbacks.onChanged();
        await settle();
        assert.equal(shown()[1], 'alpha=1');
        release();
        await settle();
        assert.equal(shown()[1], 'alpha=2');
    },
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
    async 'the room is joined with the mark of the answer that is shown'() {
        const headers = { 'X-Live-Sync-Mark': '0123456789abcdef.7' };
        const marked = () => Promise.resolve(new Response('table=1', { headers }));
        const { page, tell } = await open({ readable: 'false', answers: [marked] });
        await tell(true);
        assert.deepEqual(
            page.rooms.map((room) => room.since),
            ['0123456789abcdef.7'],
        );
    },
    async 'a refused reader joins no room, a failed reading does'() {
        const outside = await open({ answers: [refused(403)] });
        assert.equal(outside.page.rooms.length, 0);
        const failed = await open({ answers: [refused(500)] });
        assert.equal(failed.page.rooms.length, 1);
    },
    async 'a broken response body leaves the loadouts listening for a later change'() {
        const broken = new Response('', { headers: { 'X-Live-Sync-Mark': 'unread.42' } });
        broken.text = async () => {
            throw new TypeError('connection closed');
        };
        const { page, shown } = await open({
            answers: [async () => broken, lines('table=2 alpha=2')],
        });
        assert.deepEqual(page.errors, ['failed']);
        assert.equal(page.rooms.length, 1);
        assert.equal(page.rooms[0].since, undefined);
        page.rooms[0].callbacks.onChanged();
        await settle();
        assert.deepEqual(shown(), ['table=2', 'alpha=2', '']);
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
        const { page, shown } = await open({
            answers: [lines('table=0'), slow, lines('table=2')],
        });
        page.rooms[0].callbacks.onChanged();
        await settle();
        page.rooms[0].callbacks.onChanged();
        await settle();
        late(await lines('table=1')());
        await settle();
        assert.deepEqual(shown(), ['table=2', '', '']);
    },
    async 'the choice echoes its counter, and the empty one takes it back'() {
        const { page } = await open({
            answers: [lines(''), lines(''), lines('')],
            outcomes: [stored(4), stored(5)],
        });
        await page.handlers['mission-loadout-choose'](field('x', 3));
        await page.handlers['mission-loadout-choose'](field('', 4));
        assert.deepEqual(page.writes, [
            { method: 'PUT', url: '/choice', payload: { loadoutId: 'x', choiceVersion: 3 } },
            { method: 'PUT', url: '/choice', payload: { loadoutId: null, choiceVersion: 4 } },
        ]);
        assert.equal(page.reads.length, 3);
        assert.deepEqual(page.errors, []);
    },
    async 'quick choices are stored one after the other, and the page shows the last one'() {
        let answerFirst = () => {};
        const { page, shown } = await open({
            answers: [lines('table=1'), lines('table=3')],
            outcomes: [() => new Promise((resolve) => (answerFirst = resolve)), stored(2)],
        });
        const first = page.handlers['mission-loadout-choose'](field('x', 0));
        const second = page.handlers['mission-loadout-choose'](field('y', 0));
        await settle();
        assert.equal(page.writes.length, 1);

        page.rooms[0].callbacks.onChanged();
        answerFirst(await stored(1)());
        await Promise.all([first, second]);
        assert.deepEqual(
            page.writes.map(({ payload }) => payload),
            [
                { loadoutId: 'x', choiceVersion: 0 },
                { loadoutId: 'y', choiceVersion: 1 },
            ],
        );
        assert.deepEqual(shown(), ['table=3', '', '']);
        assert.equal(page.reads.length, 2);
        assert.deepEqual(page.questions, []);
    },
    async 'a stale choice names the reason and shows the state of the server without a question'() {
        const { page, shown } = await open({
            answers: [lines('table=1'), lines('table=2')],
            outcomes: [stale],
        });
        await page.handlers['mission-loadout-choose'](field('x', 0));
        assert.deepEqual(page.errors, ['changed elsewhere']);
        assert.deepEqual(page.questions, []);
        assert.deepEqual(shown(), ['table=2', '', '']);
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
