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

/** Tests what a member reads after a write of the route tool, on the transport itself (REQ-TRADE-111, REQ-FE-040). */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';
import { miniDocument } from './mini-dom.mjs';
import { TEXTS } from './route-harness.mjs';
import { settle } from './route-page.mjs';

const LOST = 'lost<{0}|{1}>';
const WRITE = '/api/proxy/trade-routes/saved';

/** The answer of a server with a problem. */
const problem = (status, body = {}, headers = {}) =>
    new Response(JSON.stringify({ status, detail: 'try again', ...body }), {
        status,
        headers: { 'Content-Type': 'application/problem+json', ...headers },
    });

/** Every way in which the application does not answer. */
const SILENT = {
    'no connection': () => Promise.reject(new TypeError('Failed to fetch')),
    'a 502': () => problem(502),
    'a 504': () => problem(504),
    'a 503 with the header of the edge': () => problem(503, {}, { 'X-Basetool-Maintenance': '1' }),
    'a 503 with the problem of the edge': () =>
        problem(503, { type: 'https://basetool.test/problems/maintenance' }),
};

/** Loads the write module with the transport, the maintenance mode and the messages of the app. */
function kernel(answer) {
    const document = miniDocument(
        '<p hidden data-page-notice></p><div id="dialog"><p hidden data-dialog-notice></p></div>',
    );
    const shown = new Set();
    const window = {
        krtRouteI18n: TEXTS,
        krtToastI18n: { errorTitle: 'Error', successTitle: 'Done' },
        krtFetchI18n: {},
        krtMaintenanceI18n: {},
        krtModal: {
            open: (id) => shown.add(id),
            close: (id) => shown.delete(id),
            isOpen: (id) => shown.has(id),
            layerRoot: () => document.body,
        },
        location: { origin: 'https://basetool.test', href: 'https://basetool.test/trade-routes' },
        krtI18nText: (value) => value,
        addEventListener() {},
        dispatchEvent() {},
        setTimeout() {},
        clearTimeout() {},
    };
    Object.assign(globalThis, {
        document,
        window,
        location: window.location,
        fetch: async () => answer(),
    });
    const { routeFetch, openOwnDialog } = vm.runInThisContext(
        bundleModule('traderoute/writing-page.js', {
            '/js/traderoute/writing-page.js': `import { openOwnDialog } from '/js/traderoute/own-dialog.js';\nimport { routeFetch } from '/js/traderoute/route-write.js';\n`,
            '/js/kernel/krt-modal.js': 'export const krtModal = window.krtModal;',
        }),
    );
    const send = async (options = {}) => {
        const result = await routeFetch.write({
            method: 'POST',
            url: WRITE,
            payload: {},
            errorMessage: 'refused',
            submitter: false,
            ...options,
        });
        await settle();
        return result;
    };
    const shownIn = (selector) => {
        const line = document.querySelector(selector);
        return line.hidden ? null : line.textContent;
    };
    const messages = () =>
        document.querySelectorAll('.error-toast p').map((message) => message.textContent);
    return {
        document,
        messages,
        openOwnDialog,
        dialogLine: () => shownIn('[data-dialog-notice]'),
        pageLine: () => shownIn('[data-page-notice]'),
        banner: () => document.getElementById('krt-maintenance-banner')?.dataset.state,
        dismiss: () => shown.clear(),
        send,
    };
}

for (const [name, answer] of Object.entries(SILENT)) {
    test(`${name}: an open dialog says at once that the outcome is unknown`, async () => {
        const { send, openOwnDialog, dialogLine, pageLine, banner, messages } = kernel(answer);
        const dialog = openOwnDialog('dialog');
        await send({ dialog });

        assert.equal(banner(), 'down');
        assert.deepEqual([dialogLine(), pageLine(), messages()], [LOST, null, []]);
    });

    test(`${name}: without a dialog the page says so at once`, async () => {
        const { send, pageLine, banner, messages } = kernel(answer);
        await send();
        assert.deepEqual([banner(), pageLine(), messages()], ['down', LOST, []]);
    });

    test(`${name}: a dialog closed meanwhile leaves the message to the page`, async () => {
        const { send, openOwnDialog, dialogLine, pageLine, dismiss } = kernel(answer);
        const dialog = openOwnDialog('dialog');
        dismiss();
        await send({ dialog });
        assert.deepEqual([dialogLine(), pageLine()], [null, LOST]);
    });
}

test('a failed or busy application leaves the outcome open as well', async () => {
    for (const status of [500, 503]) {
        const { send, pageLine, banner, messages } = kernel(() => problem(status));
        await send();
        assert.deepEqual([banner(), pageLine(), messages()], [undefined, LOST, []]);
    }
});

test('a refusal of the application is told as one', async () => {
    for (const status of [400, 409]) {
        const { send, pageLine, messages } = kernel(() => problem(status));
        await send();
        assert.deepEqual([pageLine(), messages()], [null, ['try again']], String(status));
    }
});

test('a request that stores nothing leaves every answer to its caller', async () => {
    const heard = [];
    const { send, pageLine, messages } = kernel(() => problem(504));
    await send({ stores: false, onError: (status) => heard.push(status) });
    assert.deepEqual([heard, pageLine(), messages()], [[504], null, []]);
});

test('a write that holds ends like an answered one', async () => {
    const heard = [];
    for (const answer of [SILENT['no connection'], SILENT['a 504'], () => problem(409)]) {
        const { document, send, pageLine, messages } = kernel(answer);
        const result = await send({
            successMessage: 'stored',
            onSuccess: (body) => heard.push(body),
            reread: async () => ({ id: 'r1' }),
        });
        assert.deepEqual([result.ok, result.body], [true, { id: 'r1' }]);
        assert.deepEqual([pageLine(), messages()], [null, []]);
        assert.match(document.body.textContent, /stored/);
    }
    assert.deepEqual(heard, [{ id: 'r1' }, { id: 'r1' }, { id: 'r1' }]);
});

test('a write that does not hold stays unknown or refused', async () => {
    for (const reread of [async () => null, () => Promise.reject(new Error('read'))]) {
        const lost = kernel(SILENT['a 504']);
        assert.equal((await lost.send({ reread })).ok, false);
        assert.equal(lost.pageLine(), LOST);

        const refused = kernel(() => problem(409));
        await refused.send({ reread });
        assert.deepEqual([refused.pageLine(), refused.messages()], [null, ['try again']]);
    }
});

test('a refusal that no earlier request explains is not read after', async () => {
    let reads = 0;
    const { send, messages } = kernel(() => problem(400));
    await send({ reread: async () => (reads += 1) });
    assert.deepEqual([reads, messages()], [0, ['try again']]);
});
