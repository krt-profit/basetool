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
 * Regression tests for the form that opens a share code (REQ-TRADE-088, REQ-TRADE-090): it leads to
 * the page of the code's kind, and says why a code opens nothing. The transport is a recording
 * stand-in.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[`${type} ${name}`] = handler; } };',
    '/js/kernel/krt-modal.js':
        'const krtModal = { open(id, opts) { __page.opened.push([id, opts.focus.id]); } };',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = { write(opts) {',
        '  __page.writes.push(opts);',
        '  return Promise.resolve(__page.answer);',
        '} };',
    ].join('\n'),
};

/** Opens a page with the form. */
function open(answer) {
    const field = {
        id: 'share-code',
        value: 'r1kq-2m9x-0d',
        dataset: { unknown: 'unknown', tooMany: 'too many', failed: 'failed' },
        focus() {
            page.focused = true;
        },
    };
    const problem = { textContent: '', hidden: true };
    const page = { handlers: {}, opened: [], writes: [], addresses: [], answer, field, problem };
    const context = vm.createContext({
        __page: page,
        document: { getElementById: (id) => (id === 'share-code' ? field : problem) },
        location: { assign: (address) => page.addresses.push(address) },
        encodeURIComponent,
    });
    vm.runInContext(flattenModule('sharing/open-code.js', STUBS), context);
    const submit = () =>
        page.handlers['submit share-code-submit'](
            {},
            {
                submitter: null,
                preventDefault() {
                    page.prevented = true;
                },
            },
        );
    return { page, submit };
}

const refused = (status, body) => ({ ok: false, status, body });

const cases = {
    async 'a code leads to the page of its kind, and travels in the body'() {
        for (const [kind, address] of [
            ['LOADOUT', '/loadouts/code/R1KQ2M9X0D'],
            ['ROUTE', '/trade-routes/code/R1KQ2M9X0D'],
        ]) {
            const { page, submit } = open({
                ok: true,
                status: 200,
                body: { kind, code: 'R1KQ2M9X0D' },
            });
            await submit();
            assert.deepEqual(page.addresses, [address]);
            assert.equal(page.writes[0].payload.code, 'r1kq-2m9x-0d');
            assert.ok(!page.writes[0].url.includes('2m9x'));
            assert.equal(page.prevented, true);
            assert.equal(page.problem.hidden, true);
        }
    },
    async 'a code that opens nothing says why and keeps what was typed'() {
        for (const [answer, reason] of [
            [refused(404, { code: 'NOT_FOUND', detail: 'Share not found' }), 'unknown'],
            [refused(429, { code: 'RATE_LIMIT_EXCEEDED', detail: 'slow down' }), 'too many'],
            [refused(503, { code: 'OTHER', detail: 'Pause.' }), 'Pause.'],
            [refused(0, null), 'failed'],
        ]) {
            const { page, submit } = open(answer);
            await submit();
            assert.equal(page.problem.textContent, reason);
            assert.equal(page.problem.hidden, false);
            assert.equal(page.field.value, 'r1kq-2m9x-0d');
            assert.equal(page.focused, true);
            assert.equal(page.addresses.length, 0);
        }
    },
    async 'the dialog opens empty, without the last reason'() {
        const { page, submit } = open(refused(404, { code: 'NOT_FOUND' }));
        await submit();
        page.handlers['click share-code-open']();
        assert.equal(page.field.value, '');
        assert.equal(page.problem.hidden, true);
        assert.equal(page.opened.join(), 'share-code-modal,share-code');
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
