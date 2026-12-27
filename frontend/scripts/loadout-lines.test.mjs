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
 * Regression tests for the lines that lead to other members' loadouts (REQ-LOADOUT-035): the rows
 * of one ship type are filled by one request, each line goes to its own ship, and a failed read
 * says so. The transport, the window and the toast are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = {',
        '  get(url) { __page.reads.push(url); return __page.answer(); },',
        '  parseTrustedDocument(html) { return __page.parse(html); },',
        '};',
    ].join('\n'),
    '/js/kernel/toast.js': 'function showFrontendErrorToast(m) { __page.errors.push(m); }',
    '/js/loadout/loadout-window.js': [
        'function initLoadoutWindow() {',
        '  return { open: (url) => __page.opened.push(url), refresh: () => (__page.refreshed += 1) };',
        '}',
    ].join('\n'),
};

/** Wires the lines of a page whose group holds a place for the ships one and two. */
function open(answer) {
    const page = {
        handlers: {},
        reads: [],
        errors: [],
        opened: [],
        refreshed: 0,
        answer,
        parse: (html) => ({
            querySelectorAll: () =>
                html.split(' ').map((ship) => ({
                    getAttribute: () => ship,
                    childNodes: [`line ${ship}`],
                })),
        }),
    };
    const places = {};
    ['one', 'two'].forEach((ship) => {
        places[`[data-loadout-place="${ship}"]`] = {
            children: [],
            replaceChildren(...nodes) {
                this.children = nodes;
            },
        };
    });
    const group = {
        dataset: { loadoutsUrl: '/lines?type=1', loadoutsError: 'failed' },
        querySelector: (selector) => places[selector] || null,
    };
    const listeners = {};
    const context = vm.createContext({
        __page: page,
        CSS: { escape: (text) => text },
        HTMLElement: class {},
        document: { addEventListener: (type, fn) => (listeners[type] = fn), activeElement: null },
    });
    vm.runInContext(flattenModule('loadout/loadout-lines.js', STUBS), context);
    const show = async () => {
        listeners['krt:loadout-lines']({ detail: { group } });
        await new Promise((resolve) => setImmediate(resolve));
    };
    const change = () => listeners['krt:loadouts-changed']();
    const shown = () => Object.values(places).map((place) => place.children.join());
    return { page, group, show, change, shown };
}

const answering = (html) => () => Promise.resolve({ ok: true, text: () => Promise.resolve(html) });

const cases = {
    async 'one request fills the rows, each with the line of its ship'() {
        const { page, show, shown } = open(answering('two gone one'));
        await show();
        assert.deepEqual(page.reads, ['/lines?type=1']);
        assert.deepEqual(shown(), ['line one', 'line two']);
        assert.deepEqual(page.errors, []);
    },
    async 'a failed read says so and leaves the rows'() {
        for (const answer of [
            () => Promise.resolve({ ok: false }),
            () => Promise.reject(new Error('offline')),
        ]) {
            const { page, show, shown } = open(answer);
            await show();
            assert.deepEqual(page.errors, ['failed']);
            assert.deepEqual(shown(), ['', '']);
        }
    },
    async 'rows without an address ask nothing'() {
        const { page, group, show } = open(answering('one'));
        delete group.dataset.loadoutsUrl;
        await show();
        assert.deepEqual(page.reads, []);
    },
    async 'a line opens the window, and a change shows it anew'() {
        const { page, change } = open(answering(''));
        page.handlers['loadout-window-open']({ dataset: { url: '/ship' } });
        change();
        assert.deepEqual(page.opened, ['/ship']);
        assert.equal(page.refreshed, 1);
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
