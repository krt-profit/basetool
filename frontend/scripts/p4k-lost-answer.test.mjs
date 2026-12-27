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
 * Tests of what the P4K import page shows when an upload or an APPLY gets no answer (REQ-P4K-122).
 * The page runs with the real transport, maintenance mode and toasts, because the maintenance mode
 * silences the error toasts for exactly these answers (REQ-FE-040); the DOM, the network, the
 * clock and the timers are fake.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const JOBS_URL = '/admin/p4k-import/jobs';

/** The time the page looks for a job whose request got no answer, in ms. */
const WAIT_MS = 120_000;

/** The size of the sent file, in bytes. */
const SIZE = 700;

/** The answers that leave open whether the job was created; null is a transport failure. */
const LOST_ANSWERS = [502, 504, null];

const SOURCE = flattenModule('catalogue/p4k-import.js', {
    '/js/kernel/just-disabled.js': UI_STUBS['/js/kernel/just-disabled.js'],
    '/js/kernel/krt-html.js': [
        'function krtHtml(strings, ...values) { return { strings, values }; }',
        'krtHtml.set = (el, markup) => { el.markup = markup; };',
    ].join('\n'),
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
    '/js/kernel/krt-modal.js':
        'const krtModal = { open() {}, close() {}, layerRoot() { return document.body; } };',
    '/js/catalogue/p4k-report.js': 'function openReport() {}\nfunction refreshAfterApply() {}',
});

/** An element with what the page, the banner and the toasts use of it. */
class FakeElement {
    constructor(id = '') {
        this.id = id;
        this.className = '';
        this.textContent = '';
        this.hidden = true;
        this.disabled = false;
        this.dataset = {};
        this.children = [];
        this.parent = null;
        this.listeners = {};
        this.attributes = {};
        this.classList = { add() {}, remove() {}, toggle() {} };
    }

    addEventListener(type, listener) {
        this.listeners[type] = listener;
    }

    setAttribute(name, value) {
        this.attributes[name] = String(value);
    }

    getAttribute(name) {
        return this.attributes[name] ?? null;
    }

    appendChild(child) {
        child.remove();
        child.parent = this;
        this.children.push(child);
    }

    remove() {
        if (this.parent) this.parent.children = this.parent.children.filter((c) => c !== this);
        this.parent = null;
    }

    querySelector() {
        return null;
    }
}

/** A file input, whose files go when its value is emptied. */
class FakeFileInput extends FakeElement {
    files = [];

    get value() {
        return this.files.length > 0 ? this.files[0].name : '';
    }

    set value(value) {
        assert.equal(value, '', 'a page can only empty a file input');
        this.files = [];
    }
}

/** Lets the promises of a request and of the reads it causes settle. */
async function settle() {
    for (let round = 0; round < 10; round += 1) {
        await new Promise((resolve) => setImmediate(resolve));
    }
}

/** The import page with a server the test scripts. */
class Page {
    constructor() {
        this.time = 0;
        this.jobs = [];
        this.writes = [];
        this.ticks = new Map();
        this.elements = Object.fromEntries(
            ['pick', 'filename', 'upload-btn', 'upload-note', 'apply-note', 'poll-note'].map(
                (name) => [`krt-p4k-${name}`, new FakeElement(`krt-p4k-${name}`)],
            ),
        );
        this.input = new FakeFileInput('krt-p4k-file');
        this.elements[this.input.id] = this.input;
        this.body = new FakeElement('body');
        const context = vm.createContext({
            console: { warn() {} },
            URLSearchParams,
            AbortController,
            AbortSignal,
            HTMLElement: FakeElement,
            FormData: class {
                append() {}
            },
            Date: { now: () => this.time },
            fetch: (url, init) => this.serve(url, init),
            setTimeout: () => 1,
            clearTimeout() {},
            setInterval: (tick) => {
                this.ticks.set(this.ticks.size + 1, tick);
                return this.ticks.size;
            },
            clearInterval: (id) => this.ticks.set(id, null),
            addEventListener() {},
            krtToastI18n: { errorTitle: 'ERROR', successTitle: 'DONE' },
            krtMaintenanceI18n: {},
            krtP4kImportI18n: {},
            document: {
                readyState: 'loading',
                body: this.body,
                addEventListener() {},
                getElementById: (id) =>
                    this.elements[id] || this.body.children.find((c) => c.id === id) || null,
                querySelector: () => null,
                querySelectorAll: () => [],
                createElement: () => new FakeElement(),
            },
        });
        context.window = context;
        vm.runInContext(SOURCE, context);
        this.run = (code) => vm.runInContext(code, context);
        this.run('init()');
    }

    /** Answers a write as scripted with {@link answer}, and a read with the listed jobs. */
    serve(url, init) {
        if (init.method === 'POST') {
            return new Promise((resolve, reject) => this.writes.push({ resolve, reject }));
        }
        assert.equal(url, JOBS_URL);
        return Promise.resolve(Response.json(this.jobs));
    }

    /** Answers the open write; null lets the transport fail. */
    async answer(status, body = null) {
        const write = this.writes.shift();
        if (status === null) write.reject(new TypeError('Failed to fetch'));
        else write.resolve(Response.json(body, { status }));
        await settle();
    }

    /** Chooses a file as the browser does. */
    async choose(name) {
        this.input.files = [{ name, size: SIZE }];
        this.input.listeners.change();
        await settle();
    }

    /** Lets time pass and the poll read the list. */
    async pass(ms) {
        this.time += ms;
        [...this.ticks.values()].filter(Boolean).forEach((tick) => tick());
        await settle();
    }

    element(name) {
        return this.elements[`krt-p4k-${name}`];
    }

    toasts() {
        return this.body.children
            .filter((child) => child.className.includes('notification-toast'))
            .map((toast) => toast.children[1].textContent);
    }

    banner() {
        return this.body.children.find((child) => child.id === 'krt-maintenance-banner');
    }
}

const EARLIER = { id: 'p-0', kind: 'PREVIEW', status: 'SUCCEEDED', fileSizeBytes: SIZE };

/** Opens the page and sends a chosen catalogue. */
async function uploadPage() {
    const page = new Page();
    page.jobs = [EARLIER];
    await page.choose('sent.json.zst');
    page.run('upload()');
    await settle();
    return page;
}

for (const status of LOST_ANSWERS) {
    const answer = status === null ? 'no answer' : `a ${status}`;

    test(`after ${answer} the page says that the upload may exist, until its job is listed`, async () => {
        const page = await uploadPage();
        await page.answer(status);

        assert.equal(page.element('upload-note').hidden, false);
        assert.equal(page.banner().dataset.state, 'back', 'the list was read meanwhile');
        assert.deepEqual(page.toasts(), []);
        assert.equal(page.element('upload-btn').disabled, true);
        assert.equal(page.element('filename').textContent, 'sent.json.zst');

        await page.pass(3000);
        assert.equal(page.element('upload-note').hidden, false, 'one read does not end the wait');
        assert.equal(page.element('upload-btn').disabled, true);

        page.jobs = [{ ...EARLIER, id: 'p-1' }, EARLIER];
        await page.pass(3000);
        assert.equal(page.element('upload-note').hidden, true);
        assert.equal(page.element('filename').textContent, '', 'the file arrived');
        assert.equal(page.element('upload-btn').disabled, true);
        assert.equal(page.element('poll-note').hidden, true);
    });

    test(`after ${answer} the page says that the APPLY may exist, until its job is listed`, async () => {
        const page = new Page();
        page.jobs = [EARLIER];
        page.run('jobPoll.refresh(); applyTargetId = "p-0"; confirmApply()');
        await settle();
        await page.answer(status);

        assert.equal(page.element('apply-note').hidden, false);
        assert.equal(page.element('upload-note').hidden, true);
        assert.deepEqual(page.toasts(), []);
        await page.pass(3000);
        assert.equal(page.element('apply-note').hidden, false);

        const apply = { id: 'a-1', kind: 'APPLY', status: 'SUCCEEDED', previewJobId: 'p-0' };
        page.jobs = [apply, EARLIER];
        await page.pass(3000);
        assert.equal(page.element('apply-note').hidden, true);
    });
}

test('when the two minutes are over the page says so, and the same file can be sent again', async () => {
    const page = await uploadPage();
    await page.answer(504);
    await page.pass(WAIT_MS);

    assert.equal(page.element('upload-note').hidden, true);
    assert.equal(page.element('poll-note').hidden, false);
    assert.equal(page.element('filename').textContent, 'sent.json.zst');
    assert.equal(page.element('upload-btn').disabled, false);
});

test('an arrived upload drops its file also when a lost APPLY is told in the same moment', async () => {
    const page = new Page();
    page.jobs = [EARLIER];
    page.run('jobPoll.refresh(); applyTargetId = "p-0"; confirmApply()');
    await settle();
    await page.answer(504);
    await page.choose('sent.json.zst');
    page.run('upload()');
    await settle();
    page.time = WAIT_MS - 1;
    await page.answer(504);
    page.jobs = [{ ...EARLIER, id: 'p-1' }, EARLIER];
    await page.pass(1);

    assert.equal(page.element('filename').textContent, '');
    assert.equal(page.element('upload-btn').disabled, true);
    assert.equal(page.element('poll-note').hidden, false, 'the APPLY is still missing');
});

test('a refused upload shows its reason as a toast and may be sent again at once', async () => {
    const page = await uploadPage();
    await page.answer(400, { detail: 'no LIVE catalogue' });

    assert.deepEqual(page.toasts(), ['no LIVE catalogue']);
    assert.equal(page.element('upload-note').hidden, true);
    assert.equal(page.element('upload-btn').disabled, false);
});

for (const [code, detail, toast] of [
    ['PESSIMISTIC_LOCK', 'held by another write', 'held by another write'],
    ['P4K_JOB_ACTIVE', 'other text', 'krtP4kImportI18n.applyActive'],
]) {
    test(`an APPLY answered 409 ${code} says "${toast}"`, async () => {
        const page = new Page();
        page.jobs = [EARLIER];
        page.run('jobPoll.refresh(); applyTargetId = "p-0"; confirmApply()');
        await settle();
        await page.answer(409, { code, detail });

        assert.deepEqual(page.toasts(), [toast]);
        assert.equal(page.element('apply-note').hidden, true);
    });
}
