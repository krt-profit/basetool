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
 * Checks the member's undo through the real transport and the administrator's preview (REQ-XCH-022).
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

const UNDO_STUBS = {
    ...UI_STUBS,
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
};

const PAGE = flattenModule('exchange/connected-apps.js', {
    ...UNDO_STUBS,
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

/** Builds the controls a page reads by ID. */
function fakeElements(...ids) {
    return Object.fromEntries(ids.map((id) => [id, new FakeElement()]));
}

/**
 * Lets a member undo an application's changes on the page.
 *
 * @param {Response} answer what the server answers
 * @param {boolean} movedFocus whether the member focused another control during the request
 * @returns {Promise<{ urls: string[], errors: string[], questions: number, result: FakeElement, span: FakeElement }>}
 *     what the page sent and showed
 */
async function undoAnswered(answer, movedFocus = false) {
    const elements = fakeElements('ca-host', 'ca-undo-form', 'ca-undo-span', 'ca-undo-result');
    const body = new FakeElement();
    const ui = {
        urls: [],
        errors: [],
        questions: 0,
        result: elements['ca-undo-result'],
        span: elements['ca-undo-span'],
    };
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
            body,
            activeElement: movedFocus ? new FakeElement() : body,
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
const refusal = () =>
    Response.json({ code: 'EXCHANGE_UNDO_RUNNING', detail: RUNNING }, { status: 409 });
const refused = await undoAnswered(refusal());
assert.deepEqual(refused.errors, [RUNNING], 'a refused undo shows its own text');
assert.equal(refused.result.hidden, true, 'a refused undo has no result');
assert.equal(refused.span.focused, 1, 'a refusal returns lost focus to the period');
const moved = await undoAnswered(refusal(), true);
assert.equal(moved.span.focused, 0, 'a refusal leaves the focus on another control');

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

const ADMIN_PAGE = flattenModule('exchange/admin-exchange-clients.js', {
    ...UNDO_STUBS,
    '/js/kernel/krt-page-sections.js': 'const krtPageSections = { create() {} };',
    '/js/kernel/krt-fetch.js': 'const krtFetch = { write, getJson };',
    '/js/kernel/toast.js': 'const showKrtConfirm = ask;',
});

const LOCAL_START = '2026-10-12T10:00';
const SCOPE = { members: 2, entries: 3, since: new Date(LOCAL_START).toISOString() };

/** Opens the admin dialog and lets the test decide when checks and confirmations answer. */
function adminUndo(lang = 'de') {
    const controls = fakeElements(
        'xc-undo-modal',
        'xc-undo-form',
        'xc-undo-since',
        'xc-undo-resource',
        'xc-undo-installation',
        'xc-undo-check',
        'xc-undo-submit',
        'xc-undo-client',
        'xc-undo-preview',
        'xc-undo-i18n',
    );
    const form = controls['xc-undo-form'];
    const resource = controls['xc-undo-resource'];
    form.reportValidity = () => true;
    form.setAttribute = (name, value) => (form[name] = value);
    form.getAttribute = (name) => form[name];
    const installation = controls['xc-undo-installation'];
    installation.appendChild(new FakeElement());
    installation.options = installation.children;
    installation.remove = (index) => installation.options.splice(index, 1);
    const loads = [];
    controls['xc-undo-i18n'].dataset.preview = '{0} / {1} / {2}';
    const requests = [];
    const confirmations = [];
    const starts = [];
    const listeners = {};
    vm.runInNewContext(ADMIN_PAGE, {
        async write(opts) {
            requests.push(opts);
            if (opts.submitter === controls['xc-undo-submit']) {
                opts.submitter.disabled = true;
                const completion = Promise.withResolvers();
                starts.push(completion);
                await completion.promise;
                opts.submitter.disabled = false;
            }
        },
        getJson() {
            const load = Promise.withResolvers();
            loads.push(load);
            return load.promise;
        },
        ask() {
            const question = Promise.withResolvers();
            confirmations.push(question);
            return question.promise;
        },
        AbortController,
        Element: FakeElement,
        HTMLFormElement: FakeElement,
        HTMLInputElement: FakeElement,
        HTMLSelectElement: FakeElement,
        HTMLButtonElement: FakeElement,
        document: {
            documentElement: { lang },
            createElement: () => new FakeElement(),
            getElementById: (id) => controls[id],
            addEventListener(type, handler) {
                listeners[type] = handler;
            },
        },
    });
    function open(client = 'versekit') {
        const button = new FakeElement();
        button.getAttribute = () => client;
        listeners.click({ target: button });
        resource.value = 'SHIP';
    }
    open();
    return {
        requests,
        confirmations,
        loads,
        installation,
        changeTime() {
            controls['xc-undo-since'].value = LOCAL_START;
            controls['xc-undo-since'].listeners.change();
        },
        preview: controls['xc-undo-preview'],
        submit: controls['xc-undo-submit'],
        open,
        close: () => controls['xc-undo-modal'].listeners['krt:modal-closing']?.(),
        choose(value) {
            resource.value = value;
            resource.listeners.change();
        },
        check() {
            controls['xc-undo-check'].listeners.click();
            return requests.at(-1);
        },
        start: () => form.listeners.submit({ preventDefault() {} }),
        async confirm(ok = true) {
            confirmations.at(-1).resolve(ok);
            await new Promise(setImmediate);
        },
        async finish() {
            starts.at(-1).resolve();
            await new Promise(setImmediate);
        },
    };
}

for (const lang of ['en', 'de']) {
    const dialog = adminUndo(lang);
    dialog.changeTime();
    dialog.check().onSuccess(SCOPE);
    const { preview } = dialog;
    assert.deepEqual(
        [preview.textContent, preview.hidden, preview.focused],
        [`2 / 3 / ${new Date(SCOPE.since).toLocaleString(lang)}`, false, 1],
        'the localized preview is visible and focused',
    );
}
const empty = adminUndo();
empty.check().onSuccess({ entries: 0 });
assert.equal(empty.preview.focused, 1, 'an empty preview gets the focus too');
assert.equal(empty.submit.disabled, true);

for (const replace of [
    (dialog) => dialog.changeTime(),
    (dialog) => {
        dialog.close();
        dialog.open('another-client');
    },
]) {
    const dialog = adminUndo();
    replace(dialog);
    dialog.choose('');
    const [old, current] = dialog.loads;
    current.resolve([{ installationId: 'current' }]);
    old.resolve([{ installationId: 'old' }]);
    await new Promise(setImmediate);
    assert.deepEqual(
        dialog.installation.options.slice(1).map((option) => option.value),
        ['current'],
        'only the current client and time determine the installations',
    );
}

for (const invalidate of [
    (dialog) => dialog.changeTime(),
    (dialog) => {
        dialog.installation.value = 'another-installation';
        dialog.installation.listeners.change();
    },
    (dialog) => dialog.choose(''),
    (dialog) => {
        dialog.choose('');
        dialog.choose('SHIP');
    },
    (dialog) => dialog.close(),
    (dialog) => {
        dialog.close();
        dialog.open();
    },
]) {
    const pending = adminUndo();
    const check = pending.check();
    invalidate(pending);
    check.onSuccess(SCOPE);
    assert.equal(pending.preview.hidden, true, 'a stale check stays hidden');
    assert.equal(pending.preview.focused, 0, 'a stale check leaves focus alone');
    assert.equal(pending.submit.disabled, true, 'a stale check cannot enable start');

    const asking = adminUndo();
    asking.check().onSuccess(SCOPE);
    asking.start();
    invalidate(asking);
    await asking.confirm();
    assert.equal(asking.requests.length, 1, 'a stale confirmation cannot start a run');
}

const rechecked = adminUndo();
rechecked.check().onSuccess(SCOPE);
rechecked.start();
rechecked.choose('');
rechecked.check().onSuccess(SCOPE);
await rechecked.confirm();
assert.equal(rechecked.requests.length, 2, 'a confirmation cannot authorize a newer check');

const ready = adminUndo();
const checked = ready.check();
checked.onSuccess(SCOPE);
ready.start();
await ready.confirm();
assert.equal(ready.requests.length, 2);
assert.equal(ready.requests[1].url, '/admin/exchange-clients/versekit/undo');
assert.deepEqual(ready.requests[1].payload, checked.payload, 'the checked scope is sent');
ready.close();
ready.open('another-client');
await ready.finish();
assert.equal(ready.submit.disabled, true, 'a completed start leaves a new dialog unchecked');

const overlap = adminUndo();
overlap.check().onSuccess(SCOPE);
overlap.start();
await overlap.confirm();
overlap.close();
overlap.open('another-client');
overlap.check().onSuccess(SCOPE);
assert.equal(overlap.submit.disabled, true, 'a new check cannot release an ongoing start');
overlap.start();
assert.equal(overlap.confirmations.length, 1, 'a pending start blocks another question');
await overlap.finish();
assert.equal(overlap.submit.disabled, false, 'the new client is ready after the first start');
overlap.start();
overlap.start();
assert.equal(overlap.confirmations.length, 2, 'only one confirmation opens per start');
await overlap.confirm(false);
assert.equal(overlap.submit.disabled, false, 'a cancelled start can be tried again');
overlap.start();
await overlap.confirm();
assert.equal(overlap.requests.length, 4);
assert.equal(overlap.requests.at(-1).url, '/admin/exchange-clients/another-client/undo');
assert.equal(overlap.submit.disabled, true, 'the second start keeps the button disabled');
await overlap.finish();

for (const failure of [
    (request) => request.onError?.(400),
    (request) => request.onNetworkError?.(new Error('offline')),
]) {
    const dialog = adminUndo();
    const previous = dialog.check();
    dialog.changeTime();
    assert.equal(await failure(previous), true, 'an obsolete preview error stays silent');
    const current = dialog.check();
    assert.ok(!(await failure(current)), 'a current preview error reaches the transport');
}
