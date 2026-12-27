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
 * Tests of the answer to a write another write kept waiting too long (`PESSIMISTIC_LOCK`,
 * REQ-FE-003): the real transport and the page-section module run in a vm context over a scripted
 * fetch, and a scan of the scripts names every reader of a 409 that goes past `isConflict`.
 */

import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const STUBS = {
    ...UI_STUBS,
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __ui.errors.push(m); }',
        'function showFrontendSuccessToast() {}',
        'function showKrtConfirm(title) { __ui.questions.push(title); return Promise.resolve(true); }',
    ].join('\n'),
    '/js/kernel/krt-live-sync.js': 'const krtLiveSync = {};',
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
};

const SOURCE = [
    flattenModule('kernel/krt-page-sections.js', STUBS),
    'window.krtPageSections = krtPageSections;',
    'window.isConflict = isConflict;',
].join('\n');

const SCRIPTS = fileURLToPath(new URL('../src/main/resources/static/js/', import.meta.url));

let failures = 0;

/** Runs one named async case, recording rather than throwing so every case reports. */
async function test(name, fn) {
    try {
        await fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/**
 * Builds a 409 answer.
 *
 * @param {object} body the problem body
 * @returns {Response} the answer
 */
function refusal(body) {
    return new Response(JSON.stringify(body), {
        status: 409,
        headers: { 'Content-Type': 'application/problem+json' },
    });
}

/**
 * Builds a fresh script context whose fetch gives the scripted answers in order.
 *
 * @param {Array<Response | Error>} answers the answers; an error rejects like a lost connection
 * @returns {{krtFetch: any, krtPageSections: any, isConflict: Function, document: any,
 *     ui: {errors: string[], questions: string[], reloads: number}}} the modules and what they showed
 */
function harness(answers) {
    const ui = { errors: [], questions: [], reloads: 0 };
    const context = {
        console: { warn() {}, log() {}, error() {} },
        Response,
        Headers,
        AbortController,
        AbortSignal,
        URL,
        CustomEvent: class {},
        ErrorEvent: class {},
        addEventListener() {},
        dispatchEvent() {},
        setTimeout: () => 0,
        __ui: ui,
        document: {
            querySelector: () => null,
            querySelectorAll: () => [],
            addEventListener() {},
            dispatchEvent() {},
            createElement: () => ({ setAttribute() {} }),
            head: { appendChild() {} },
            body: { dataset: {} },
        },
        fetch() {
            const next = answers.shift();
            return next instanceof Error ? Promise.reject(next) : Promise.resolve(next);
        },
        location: {
            origin: 'https://example.test',
            assign() {},
            reload() {
                ui.reloads += 1;
            },
        },
        krtFetchI18n: {
            conflictTitle: 'Someone was faster',
            conflictDetail: 'Changed meanwhile',
            lockHeld: 'Not saved, try again',
        },
    };
    context.window = context;
    vm.createContext(context);
    vm.runInContext(SOURCE, context);
    return {
        krtFetch: context.krtFetch,
        krtPageSections: context.krtPageSections,
        isConflict: context.isConflict,
        document: context.document,
        ui,
    };
}

const HELD = { code: 'PESSIMISTIC_LOCK', detail: 'Held by another write' };
const CHANGED = { code: 'OPTIMISTIC_LOCK', detail: 'Changed by a peer' };

await test('a held entry shows its message with the section and asks nothing', async () => {
    const h = harness([refusal(HELD)]);
    const submitter = { disabled: false };
    const result = await h.krtFetch.write({
        url: '/x',
        submitter,
        conflictSectionLabel: 'Schedule',
    });
    assert.equal(result.ok, false);
    assert.equal(result.status, 409);
    assert.deepEqual([...h.ui.errors], ['Schedule: Held by another write']);
    assert.deepEqual([...h.ui.questions], []);
    assert.equal(h.ui.reloads, 0);
    assert.equal(submitter.disabled, false);
});

await test('a held entry gives the pressed control back with the focus it lost', async () => {
    const h = harness([refusal(HELD), refusal(HELD)]);
    const pressed = { disabled: false, focus: () => (h.document.activeElement = pressed) };
    h.document.activeElement = h.document.body;
    await h.krtFetch.write({ url: '/x', submitter: pressed });
    assert.equal(pressed.disabled, false);
    assert.equal(h.document.activeElement, pressed);
    const elsewhere = {};
    h.document.activeElement = elsewhere;
    await h.krtFetch.write({ url: '/x', submitter: pressed });
    assert.equal(h.document.activeElement, elsewhere);
});

await test('a held entry without a detail says that nothing was saved', async () => {
    const h = harness([refusal({ code: 'PESSIMISTIC_LOCK', message: 'other' })]);
    await h.krtFetch.write({ url: '/x', conflict: { reloadDetailFallback: 'Changed meanwhile' } });
    assert.deepEqual([...h.ui.errors], ['Not saved, try again']);
});

await test('a held entry leaves the typed text and its unsaved mark', async () => {
    const h = harness([refusal(HELD)]);
    const marks = new Set(['data-krt-unsaved']);
    const form = {
        value: 'typed',
        hasAttribute: (name) => marks.has(name),
        removeAttribute: (name) => marks.delete(name),
    };
    await h.krtFetch.submitForm({ form, url: '/x', method: 'POST', formData: {} });
    assert.equal(form.value, 'typed');
    assert.equal(marks.has('data-krt-unsaved'), true);
    assert.equal(h.ui.reloads, 0);
});

await test('a changed entry still asks and reloads on the answer', async () => {
    const h = harness([refusal(CHANGED)]);
    await h.krtFetch.write({ url: '/x' });
    assert.deepEqual([...h.ui.errors], ['Changed by a peer']);
    assert.deepEqual([...h.ui.questions], ['Someone was faster']);
    assert.equal(h.ui.reloads, 1);
});

await test('a request that saves in several steps asks for a held entry as well', async () => {
    const h = harness([refusal(HELD), refusal({ code: 'PESSIMISTIC_LOCK' })]);
    await h.krtFetch.write({ url: '/x', severalWrites: true });
    await h.krtPageSections.create({}).write({ url: '/x', severalWrites: true });
    assert.deepEqual([...h.ui.questions], ['Someone was faster', 'Someone was faster']);
    assert.deepEqual([...h.ui.errors], ['Held by another write', 'Changed meanwhile']);
});

await test('a lost connection asks nothing', async () => {
    const h = harness([new TypeError('Failed to fetch')]);
    const result = await h.krtFetch.write({ url: '/x', errorMessage: 'Offline' });
    assert.equal(result.ok, false);
    assert.equal(h.ui.errors.length, 1);
    assert.deepEqual([...h.ui.questions], []);
});

await test('a page section keeps a held entry away from onConflict', async () => {
    const h = harness([refusal(HELD), refusal(HELD), refusal(CHANGED), refusal({ code: 'TAKEN' })]);
    const sections = h.krtPageSections.create({});
    const seen = [];
    const own = {
        url: '/x',
        onConflict: (body) => seen.push(`conflict ${body.code}`),
        onError: (status, body) => {
            seen.push(`error ${status} ${body.code}`);
            return false;
        },
    };
    await sections.write({ ...own });
    await sections.submitForm({ ...own, method: 'POST', formData: {} });
    assert.deepEqual([...h.ui.errors], ['Held by another write', 'Held by another write']);
    await sections.write({ ...own });
    await sections.write({ ...own });
    assert.deepEqual(seen, [
        'error 409 PESSIMISTIC_LOCK',
        'error 409 PESSIMISTIC_LOCK',
        'conflict OPTIMISTIC_LOCK',
        'conflict TAKEN',
    ]);
    assert.deepEqual([...h.ui.questions], []);
});

await test('only a 409 whose entry was not held is a conflict', async () => {
    const { isConflict } = harness([]);
    assert.equal(isConflict(409, CHANGED), true);
    assert.equal(isConflict(409, { code: 'TAKEN' }), true);
    assert.equal(isConflict(409, null), true);
    assert.equal(isConflict(409, HELD), false);
    assert.equal(isConflict(404, null), false);
});

/** The scripts that may read a 409 or a lock code themselves, each with its reason. */
const OWN_READERS = {
    'kernel/krt-conflict.js': 'tells the two refusals apart',
    'kernel/krt-fetch.js': 'answers both',
    'identity/member-roles.js': 'reverts for OPTIMISTIC_LOCK alone',
    'inventory/inventory-input.js': 'only re-reads the provisions and shows the detail',
    'joborder/orders-money-holder-identity.js': 'answers OPTIMISTIC_LOCK alone',
    'joborder/orders-money-preview.js': 'shows the detail of any refusal',
    'joborder/orders-money-recovery.js': 'decides about a money command, not about typed text',
    'mission/mission-create.js': 'answers MISSION_TEMPLATE_STALE alone',
    'mission/mission-detail-tabs.js': 'saves in several steps',
};

/** The scripts whose request saves in several steps, so a held entry may leave earlier ones saved. */
const SEVERAL_WRITES = ['identity/member-edit.js', 'settings/admin-settings.js'];

/**
 * Lists the scripts whose code, comments aside, matches a pattern.
 *
 * @param {RegExp} pattern the pattern
 * @returns {string[]} the sorted paths below `static/js`
 */
function scriptsMatching(pattern) {
    return readdirSync(SCRIPTS, { recursive: true })
        .map((path) => String(path).replaceAll('\\', '/'))
        .filter((path) => path.endsWith('.js') && !path.startsWith('vendor/'))
        .filter((path) => {
            const code = readFileSync(`${SCRIPTS}${path}`, 'utf8')
                .replace(/\/\*[\s\S]*?\*\//g, '')
                .replace(/^\s*\/\/.*$/gm, '');
            return pattern.test(code);
        })
        .sort();
}

await test('every other script asks isConflict instead of comparing the status', async () => {
    assert.deepEqual(
        scriptsMatching(/\b409\b|['"](?:OPTIMISTIC|PESSIMISTIC)_LOCK['"]/),
        Object.keys(OWN_READERS).sort(),
    );
});

await test('only the known requests in several steps ask for a held entry', async () => {
    assert.deepEqual(scriptsMatching(/\bseveralWrites: true\b/), SEVERAL_WRITES);
});

if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
