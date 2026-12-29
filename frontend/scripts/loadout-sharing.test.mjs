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
 * Regression tests for sharing a loadout and for what administrators do about a share
 * (REQ-LOADOUT-037, REQ-LOADOUT-043): nothing is sent without the confirmation, a close carries the
 * number the page showed, and a conflict loads the list anew. The transport, the sections and the
 * toasts are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = {',
        '  swap(opts) { __page.swaps.push(opts); return __page.answer(); },',
        '  async write(opts) {',
        '    __page.writes.push(opts);',
        '    if (__page.refusal) __page.handled = await opts.onError(__page.refusal, __page.problem);',
        '    return { ok: !__page.refusal };',
        '  },',
        '};',
    ].join('\n'),
    '/js/kernel/krt-modal.js':
        'const krtModal = { open(id) { __page.modals.push(id); }, close() {}, topmost() { return __page.covered || null; } };',
    '/js/kernel/krt-page-sections.js': [
        'const krtPageSections = { create() { return {',
        '  refresh(section, opts) { __page.refreshes.push(`${section} ${opts.broadcast}`); return __page.refreshed(); },',
        '  write(opts) { __page.writes.push(opts); return Promise.resolve(__page.writeAnswer); },',
        '}; } };',
    ].join('\n'),
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showFrontendSuccessToast(m) { __page.successes.push(m); }',
        'function showKrtConfirm(...texts) { __page.questions.push(texts); return Promise.resolve(__page.confirmed); }',
    ].join('\n'),
};

/** An element with data and listeners. */
class HTMLElement {
    constructor(dataset = {}) {
        this.dataset = dataset;
        this.listeners = {};
    }

    addEventListener(type, fn) {
        this.listeners[type] = fn;
    }

    closest() {
        return this;
    }
}

/**
 * Runs scripts of the loadout pages.
 *
 * @param {string | string[]} entry the module or modules below `static/js`
 * @returns {{ page: any, run: (code: string) => any }} what the page recorded, and its context
 */
function open(entry) {
    const page = {
        handlers: {},
        writes: [],
        refreshes: [],
        swaps: [],
        modals: [],
        errors: [],
        successes: [],
        questions: [],
        copied: [],
        shown: 0,
        confirmed: true,
        writeAnswer: { ok: true },
        answer: () => Promise.resolve(true),
        refreshed: () => Promise.resolve([true]),
    };
    const container = new HTMLElement({
        loadError: 'load failed',
        closed: 'closed',
        ended: 'ended',
        banned: 'banned',
        lifted: 'lifted',
        banTitle: 'Ban',
        banQuestion: 'Ban them?',
        endTitle: 'End',
        endQuestion: 'End it?',
    });
    const context = vm.createContext({
        __page: page,
        HTMLElement,
        HTMLFormElement: class extends HTMLElement {},
        HTMLAnchorElement: class extends HTMLElement {},
        Element: HTMLElement,
        URL,
        document: { getElementById: () => container, querySelector: () => null },
        location: { pathname: '/page', search: '', origin: 'https://basetool.test' },
        navigator: {
            clipboard: {
                writeText(text) {
                    page.copied.push(text);
                    return page.clipboardError ? Promise.reject(new Error()) : Promise.resolve();
                },
            },
        },
    });
    vm.runInContext(flattenModule(entry, STUBS), context);
    return { page, run: (code) => vm.runInContext(code, context) };
}

/** Opens the owner's controls. */
function openOwner() {
    const it = open(['kernel/krt-page-sections.js', 'loadout/ship-loadout-share.js']);
    it.run(`initSharing({
        sections: krtPageSections.create(),
        text: (name) => name,
        pageUrl: '/page',
        showStored: () => { __page.shown += 1; return Promise.resolve(); },
    })`);
    return it;
}

const ROW = { loadoutId: 'one', openReports: '3', outcome: 'REJECTED' };

const cases = {
    async 'sharing asks first and then shows the running share'() {
        const { page } = openOwner();
        page.confirmed = false;
        await page.handlers['loadout-share'](new HTMLElement(ROW));
        assert.equal(page.writes.length, 0);
        assert.equal(page.questions[0][0], 'shareTitle');

        page.confirmed = true;
        await page.handlers['loadout-share'](new HTMLElement(ROW));
        assert.equal(page.writes[0].method, 'PUT');
        assert.equal(page.writes[0].url, '/page/one/share');
        assert.equal(page.shown, 1);
    },
    async 'ending a share asks first and deletes it'() {
        const { page } = openOwner();
        await page.handlers['loadout-share-end'](new HTMLElement(ROW));
        assert.equal(page.questions[0][0], 'endConfirm');
        assert.equal(page.questions.length, 1);
        assert.equal(page.writes[0].method, 'DELETE');
    },
    async 'a refused share says why and shows no outcome'() {
        const { page } = openOwner();
        page.writeAnswer = { ok: false };
        await page.handlers['loadout-share'](new HTMLElement(ROW));
        assert.equal(page.writes[0].onConflict({ detail: 'banned by an admin' }), true);
        assert.deepEqual(page.errors, ['banned by an admin']);
        assert.equal(page.shown, 0);
    },
    async 'the copied link is absolute, and a refused clipboard is reported'() {
        const { page } = openOwner();
        const button = new HTMLElement({ link: '/loadouts/code/R1KQ' });
        await page.handlers['loadout-share-copy'](button);
        assert.deepEqual(page.copied, ['https://basetool.test/loadouts/code/R1KQ']);
        assert.deepEqual(page.successes, ['linkCopied']);

        page.clipboardError = true;
        await page.handlers['loadout-share-copy'](button);
        assert.deepEqual(page.errors, ['linkError']);
    },
    async 'closing reports sends the number the page showed and loads the list anew'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        await page.handlers['loadout-reports-close'](new HTMLElement(ROW));
        await new Promise((resolve) => setImmediate(resolve));
        assert.equal(page.writes[0].url, '/admin/loadout-reports/shares/one/close');
        assert.equal(page.writes[0].payload.outcome, 'REJECTED');
        assert.equal(page.writes[0].payload.openReports, 3);
        assert.deepEqual(page.refreshes, ['reports false']);
    },
    async 'closing the reports of a value names the value in full'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        await page.handlers['value-reports-close'](
            new HTMLElement({
                shipTypeId: 'type',
                value: 'ALPHA',
                buildVersion: '4.8.0',
                formulaVersion: '2',
                openReports: '4',
                outcome: 'CONFIRMED',
            }),
        );
        assert.equal(
            JSON.stringify(page.writes[0].payload),
            '{"reported":{"shipTypeId":"type","value":"ALPHA","buildVersion":"4.8.0","formulaVersion":2},"outcome":"CONFIRMED","openReports":4}',
        );
    },
    async 'a conflict and a target that is gone name themselves and load the list anew'() {
        for (const status of [404, 409]) {
            const { page } = open('loadout/admin-loadout-reports.js');
            page.refusal = status;
            await page.handlers['loadout-sharing-lift'](new HTMLElement({ memberId: 'moth' }));
            assert.equal(page.handled, true);
            assert.deepEqual(page.errors, ['load failed']);
            assert.deepEqual(page.refreshes, ['reports false']);
        }
    },
    async 'another failure and a held entry are left to the transport and keep the list'() {
        for (const [status, problem] of [
            [500, {}],
            [409, { code: 'PESSIMISTIC_LOCK' }],
        ]) {
            const { page } = open('loadout/admin-loadout-reports.js');
            page.refusal = status;
            page.problem = problem;
            await page.handlers['loadout-sharing-lift'](new HTMLElement({ memberId: 'moth' }));
            assert.equal(page.handled, false);
            assert.deepEqual(page.refreshes, []);
        }
    },
    async 'a ban and an ended share need the confirmation, and the ban names the member'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        page.confirmed = false;
        const button = new HTMLElement({ memberId: 'm1', name: 'Moth', loadoutId: 'one' });
        await page.handlers['loadout-sharing-ban'](button);
        await page.handlers['loadout-member-share-end'](button);
        assert.equal(page.writes.length, 0);
        assert.equal(page.questions[0][0], 'Ban: Moth');

        page.confirmed = true;
        await page.handlers['loadout-sharing-ban'](button);
        await page.handlers['loadout-member-share-end'](button);
        assert.deepEqual(
            page.writes.map((write) => `${write.method} ${write.url}`),
            ['PUT /admin/loadout-reports/bans/m1', 'DELETE /admin/loadout-reports/shares/one'],
        );
    },
    async 'the reports of a value open once they are loaded'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        await page.handlers['value-reports-open'](new HTMLElement({ url: '/reports' }));
        assert.equal(page.swaps[0].url, '/reports');
        assert.deepEqual(page.modals, ['value-reports-modal']);
    },
    async 'the reports of a value stay away from a dialog that opened meanwhile'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        const pressed = page.handlers['value-reports-open'](new HTMLElement({ url: '/reports' }));
        page.covered = {};
        await pressed;
        assert.deepEqual(page.modals, []);
    },
    async 'the reports of a value that cannot be read open nothing'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        page.answer = () => Promise.resolve(false);
        await page.handlers['value-reports-open'](new HTMLElement({ url: '/reports' }));
        assert.deepEqual(page.modals, []);
    },
    async 'only the reports of the value pressed last open'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        const answers = [];
        page.answer = () => new Promise((resolve) => answers.push(resolve));
        const [first, second] = ['/first', '/second'].map((url) =>
            page.handlers['value-reports-open'](new HTMLElement({ url })),
        );
        answers[0](true);
        await first;
        assert.deepEqual(page.modals, []);
        answers[1](true);
        await second;
        assert.deepEqual(page.modals, ['value-reports-modal']);
    },
    async 'a second press sends nothing until the list is loaded anew'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        const press = () =>
            page.handlers['loadout-sharing-lift'](new HTMLElement({ memberId: 'm' }));
        let show;
        page.refreshed = () => new Promise((resolve) => (show = resolve));
        const first = press();
        await new Promise((resolve) => setImmediate(resolve));
        assert.equal(page.refreshes.length, 1);
        const second = press();
        assert.equal(page.writes.length, 1);
        show([true]);
        await Promise.all([first, second]);
        const third = press();
        assert.equal(page.writes.length, 2);
        await new Promise((resolve) => setImmediate(resolve));
        show([true]);
        await third;
    },
    async 'different actions and different values are sent beside each other'() {
        const { page } = open('loadout/admin-loadout-reports.js');
        const value = (name) =>
            new HTMLElement({ shipTypeId: 'type', value: name, openReports: '1' });
        await Promise.all([
            page.handlers['loadout-sharing-lift'](new HTMLElement({ memberId: 'm' })),
            page.handlers['loadout-sharing-ban'](new HTMLElement({ memberId: 'm' })),
            page.handlers['value-reports-close'](value('ALPHA')),
            page.handlers['value-reports-close'](value('DPS')),
        ]);
        assert.deepEqual(
            page.writes
                .map(({ method, url, payload }) => [method, url, payload?.reported.value].join(' '))
                .sort(),
            [
                'DELETE /admin/loadout-reports/bans/m ',
                'POST /admin/loadout-reports/values/close ALPHA',
                'POST /admin/loadout-reports/values/close DPS',
                'PUT /admin/loadout-reports/bans/m ',
            ],
        );
    },
    async 'a second press on sharing asks and sends once'() {
        const { page } = openOwner();
        const press = () => page.handlers['loadout-share'](new HTMLElement(ROW));
        await Promise.all([press(), press()]);
        assert.equal(page.questions.length, 1);
        assert.equal(page.writes.length, 1);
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
