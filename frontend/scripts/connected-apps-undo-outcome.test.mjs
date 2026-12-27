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
 * Regression tests for the answers of an undo (REQ-XCH-022). What it did stands on the page and has
 * the focus, and so does the notice of an answer that leaves open whether the undo happened; a
 * refusal shows the backend's own text. The page runs with the real transport, the DOM, the network
 * and the toasts are fake.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const context = vm.createContext({});
vm.runInContext(flattenModule('exchange/connected-apps-undo-outcome.js'), context);
const undoOutcomeUnknown = vm.runInContext('undoOutcomeUnknown', context);

for (const status of [0, 502, 504]) {
    assert.equal(undoOutcomeUnknown(status), true, `${status} leaves the outcome open`);
}
for (const status of [400, 403, 409, 500, 503]) {
    assert.equal(undoOutcomeUnknown(status), false, `${status} is an answer about the undo`);
}

const PAGE = flattenModule('exchange/connected-apps.js', {
    ...UI_STUBS,
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(message) { __ui.errors.push(message); }',
        'function showFrontendSuccessToast() {}',
        'function showKrtConfirm() { __ui.questions += 1; return Promise.resolve(false); }',
    ].join('\n'),
});

/** An element with what the page uses of it. */
class FakeElement {
    dataset = {};
    listeners = {};
    value = '24';
    hidden = true;
    textContent = '';
    children = [];
    focused = 0;

    appendChild(child) {
        this.children.push(child);
    }

    replaceChildren(...children) {
        this.children = children;
    }

    focus() {
        this.focused += 1;
    }

    addEventListener(type, listener) {
        this.listeners[type] = listener;
    }

    closest() {
        return this;
    }

    getAttribute() {
        return 'versekit';
    }

    querySelector() {
        return null;
    }
}

/**
 * Lets a member undo an application's changes on the page.
 *
 * @param {Response} answer what the server answers
 * @returns {Promise<{ urls: string[], errors: string[], questions: number, result: FakeElement }>}
 *     what the page sent and showed
 */
async function undoAnswered(answer) {
    const elements = Object.fromEntries(
        ['ca-host', 'ca-undo-form', 'ca-undo-span', 'ca-undo-result'].map((id) => [
            id,
            new FakeElement(),
        ]),
    );
    const ui = { urls: [], errors: [], questions: 0, result: elements['ca-undo-result'] };
    const page = vm.createContext({
        __ui: ui,
        console: { warn() {} },
        URLSearchParams,
        AbortController,
        AbortSignal,
        Element: FakeElement,
        HTMLElement: FakeElement,
        HTMLFormElement: FakeElement,
        setTimeout,
        clearTimeout,
        addEventListener() {},
        fetch(url) {
            ui.urls.push(url);
            return Promise.resolve(ui.urls.length === 1 ? answer : new Response(''));
        },
        document: {
            addEventListener() {},
            createElement: () => new FakeElement(),
            getElementById: (id) => elements[id] || null,
            querySelector: () => null,
            querySelectorAll: () => [],
        },
    });
    page.window = page;
    vm.runInContext(PAGE, page);
    elements['ca-host'].listeners.click({ target: new FakeElement() });
    elements['ca-undo-form'].listeners.submit({ preventDefault() {} });
    for (let round = 0; round < 10; round += 1) {
        await new Promise((resolve) => setImmediate(resolve));
    }
    assert.equal(ui.urls[0], '/connected-apps/versekit/undo');
    assert.equal(
        ui.urls.filter((url) => url.endsWith('/undo')).length,
        1,
        'the page sends one undo',
    );
    return ui;
}

const RUNNING = 'Another undo is still running.';
const refused = await undoAnswered(
    Response.json({ code: 'EXCHANGE_UNDO_RUNNING', detail: RUNNING }, { status: 409 }),
);
assert.deepEqual(refused.errors, [RUNNING], 'a refused undo shows its own text');
assert.equal(refused.result.hidden, true, 'a refused undo has no result');

const lost = await undoAnswered(new Response('', { status: 502 }));
assert.deepEqual(lost.errors, [], 'a lost answer is no failure');
assert.equal(lost.questions, 0, 'a lost answer asks nothing');
assert.equal(lost.result.hidden, false, 'a lost answer leaves a notice on the page');
assert.deepEqual(
    lost.result.children.map((child) => child.textContent),
    ['data-unknown-title', 'data-unknown-body'],
    'the notice says what is open and what to do',
);
assert.equal(lost.result.className, 'alert alert-warning ca-undo-result');
assert.equal(lost.result.focused, 1, 'the notice has the focus');

const done = await undoAnswered(Response.json({ restored: 2, skipped: [], endedShares: 0 }));
assert.equal(done.result.hidden, false, 'the page shows what the undo did');
assert.equal(done.result.className, 'alert alert-success ca-undo-result');
assert.equal(done.result.focused, 1, 'the result has the focus, not the page');
