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

/** The booking form with every collaborator inert but the reader of the provision choices. */
const BOOKING = flattenModule('inventory/inventory-input.js', {
    '/js/kernel/krt-number-format.js': '',
    '/js/kernel/toast.js': 'function showFrontendErrorToast(m) { __ui.errors.push(m); }',
    '/js/kernel/scu-decimal-input.js': '',
    '/js/kernel/krt-number-input.js': '',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = {',
        '    submitForm(options) { __ui.sent = options; },',
        '    ownerOrgUnitRequiredMessage() { return null; },',
        '    catalogueRetiredMessage() { return null; },',
        '};',
    ].join('\n'),
    '/js/kernel/krt-owner-picker.js': '',
    '/js/kernel/krt-page-sections.js': '',
    '/js/inventory/inventory-provision.js': [
        'function provisionReady() { return true; }',
        'function refreshProvisionPicker(...args) { __ui.accepted.push(args.at(-1)); }',
    ].join('\n'),
    '/js/inventory/inventory-input-entries.js': [
        "function currentCatalogMode() { return 'item'; }",
        'function entryRows() { return []; }',
    ].join('\n'),
    '/js/kernel/krt-drafts.js': 'function registerDraftAdapter() {}',
    '/js/kernel/krt-draft-rows.js': 'function rowCountAdapter() {}',
});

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
 * @param {string} [page] a page's script to run on top of the modules
 * @returns {{krtFetch: any, krtPageSections: any, isConflict: Function, document: any,
 *     press: Function | undefined, ui: {errors: string[], questions: string[], reloads: number}}} the modules, the
 *     page's `pressConfirm` and what they showed
 */
function harness(answers, page = '') {
    const ui = { errors: [], questions: [], reloads: 0 };
    const context = {
        console: { warn() {}, log() {}, error() {} },
        Response,
        Headers,
        FormData: class {},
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
    vm.runInContext(page, context);
    return {
        krtFetch: context.krtFetch,
        krtPageSections: context.krtPageSections,
        isConflict: context.isConflict,
        document: context.document,
        press: context.pressConfirm,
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

/**
 * Sends the booking form with one allocation row and answers it.
 *
 * @param {object} problem the problem body of the 409
 * @returns {{errors: string[], accepted: boolean[]}} the messages, and for each new read of the
 *     provision choices whether it takes a peer's version unmarked
 */
function answerBooking(problem) {
    const ui = { errors: [], accepted: [] };
    const listeners = {};
    const form = {
        querySelectorAll: () => [],
        querySelector: () => null,
        addEventListener: (type, listener) => (listeners[type] = listener),
    };
    const context = {
        __ui: ui,
        INV_ADD_MSG: { failed: 'Failed' },
        HTMLSelectElement: class {},
        document: {
            addEventListener() {},
            getElementById: (id) => (id === 'inventory-input-form' ? form : null),
            querySelector: () => null,
            querySelectorAll: (selector) =>
                selector === '#jobOrderAllocRows [data-alloc-row]'
                    ? [{ querySelector: () => null }]
                    : [],
        },
    };
    context.window = context;
    vm.runInContext(BOOKING, vm.createContext(context));
    listeners.submit({ preventDefault() {} });
    ui.sent.onError(409, problem);
    return ui;
}

await test('a held entry leaves the booked promise at the version the member saw', async () => {
    const held = answerBooking(HELD);
    assert.deepEqual([...held.errors], ['Held by another write']);
    assert.deepEqual([...held.accepted], []);
    const changed = answerBooking(CHANGED);
    assert.deepEqual([...changed.errors], ['Changed by a peer']);
    assert.deepEqual([...changed.accepted], [true]);
});

/**
 * Reads functions of a page's script; Prettier puts the closing brace of each at its own indent.
 *
 * @param {string} path the script below `static/js`
 * @param {string[]} names the functions
 * @returns {string} their source text
 */
function functionsOf(path, names) {
    const source = readFileSync(`${SCRIPTS}${path}`, 'utf8');
    return names
        .map((name) => {
            const found = source.match(
                new RegExp(`^( *)(?:async )?function ${name}\\([\\s\\S]*?^\\1}`, 'm'),
            );
            assert.ok(found, `${path} has no function ${name}`);
            return found[0];
        })
        .join('\n');
}

/** Lets the scripted answers and everything that waits for them run to their end. */
async function settled() {
    for (let turn = 0; turn < 50; turn += 1) {
        await new Promise((resolve) => setImmediate(resolve));
    }
}

const FORM = "const form = { getAttribute: () => '/x', hasAttribute: () => false };";

/** The pages that answer a refused write themselves: the functions, what they need and the call. */
const OWN_ANSWERS = [
    {
        path: 'inventory/inventory-common.js',
        names: ['assocSend'],
        setup: `const assocI18n = { failed: 'generic', conflict: 'changed' };
            const inventoryConflictI18n = {};
            const popover = { querySelector: () => null };
            class HTMLElement {}
            function refreshAllocationSnapshot() { __ui.errors.push('took the new version'); }`,
        call: "assocSend('1', 'PATCH', { field: 'JOB_ORDER' }, {}, popover);",
    },
    {
        path: 'inventory/inventory-note-modal.js',
        names: ['runNoteUpdate'],
        setup: `const noteI18n = { generic: 'generic' };
            const noteSeam = krtPageSections.create({});
            function showInventoryToast(_type, text) { __ui.errors.push(text); }`,
        call: "runNoteUpdate({ getAttribute: () => '1' }, '1', 'typed');",
    },
    {
        path: 'catalogue/mission-data.js',
        names: ['persistMissionOrder'],
        setup: `const MISSION_MSG = { error: 'generic' };
            const MISSION_CONFLICT = {};
            const missionData = { write: krtFetch.write, refresh: async () => {} };`,
        call: "persistMissionOrder([{ dataset: { id: '1' } }], '/x');",
    },
    {
        path: 'catalogue/p4k-import.js',
        names: ['uploadRefused', 'toastError'],
        setup: "function i18n() { return { error: 'generic' }; }",
        call: `uploadRefused(409, ${JSON.stringify(HELD)});`,
    },
    {
        path: 'joborder/orders-create.js',
        names: ['_submitOrderCreate'],
        setup: FORM,
        call: "_submitOrderCreate(form, 'invalid', 'generic', null);",
    },
    {
        path: 'operation/operation-detail.js',
        names: ['handlePayoutPaidToggle'],
        setup: `const MSG_PAYOUT_PAID_FORBIDDEN = 'forbidden';
            const MSG_PAYOUT_PAID_ERROR = 'generic';
            const operationHooks = {};
            const checkbox = { checked: true, getAttribute: () => '1' };
            function payoutPaidUrl() { return '/x'; }
            function canUnsetPaidOut() { return true; }`,
        call: `handlePayoutPaidToggle(checkbox).then(() => {
                if (checkbox.checked) __ui.errors.push('the switch still shows the refused value');
            });`,
    },
    {
        path: 'refinery/refinery-orders-create.js',
        names: ['_refineryCreateErrorMessage', '_submitRefineryCreate'],
        setup: `${FORM}
            const MSG_RFC_MATERIAL_INVALID = 'invalid';
            const MSG_RFC_CREATE_FAILED = 'generic';`,
        call: '_submitRefineryCreate(form, null);',
    },
    {
        path: 'refinery/refinery-orders-details.js',
        names: ['_submitRefinery'],
        setup: `${FORM}
            const REFINERY_DETAIL_MSG = {};`,
        call: "_submitRefinery({ form, errorMessage: 'generic' });",
    },
];

for (const { path, names, setup, call } of OWN_ANSWERS) {
    await test(`${path} shows the message of a held entry`, async () => {
        const page = [setup, functionsOf(path, names), call].join('\n');
        const h = harness([refusal(HELD)], page);
        await settled();
        assert.deepEqual([...h.ui.errors], ['Held by another write']);
        assert.deepEqual([...h.ui.questions], []);
    });
}

await test('a held entry leaves the P4K review case open and its action can be pressed again', async () => {
    const page = `const OPEN_CASE_TOASTS = {};
        const CONFLICT_TOASTS = {};
        const sections = krtPageSections.create({});
        const detail = {
            review: { version: 1 },
            options: { candidates: [{ action: 'MERGE_ITEM', targetId: 'target' }] },
        };
        const caseId = 'case';
        const selected = 0;
        const t = (key) => key;
        const pageUrl = (path) => path;
        const onConflict = () => __ui.calls.push('reload');
        const onApplied = () => __ui.calls.push('applied');
        const close = () => __ui.calls.push('close');
        ${functionsOf('catalogue/p4k-review-detail.js', ['apply'])}
        window.pressConfirm = apply;`;
    const h = harness([refusal(HELD), new Response('{}'), refusal(CHANGED)], page);
    const button = { disabled: false };
    h.ui.calls = [];
    const press = async () => {
        assert.equal(button.disabled, false);
        h.press(button);
        await settled();
    };
    await press();
    assert.deepEqual([...h.ui.errors], ['Held by another write']);
    assert.deepEqual([...h.ui.questions], []);
    assert.deepEqual(h.ui.calls, []);
    await press();
    assert.deepEqual(h.ui.calls, ['close', 'applied']);
    await press();
    assert.deepEqual([...h.ui.errors], ['Held by another write', 'conflict']);
    assert.deepEqual(h.ui.calls, ['close', 'applied', 'reload']);
});

/** The scripts that may read a 409 or a lock code themselves: how often, and why. */
const OWN_READERS = {
    'exchange/connected-apps-confirm.js': { reads: 1, reason: 'answers OPTIMISTIC_LOCK alone' },
    'kernel/krt-conflict.js': { reads: 2, reason: 'tells the two refusals apart' },
    'kernel/krt-fetch.js': { reads: 2, reason: 'answers both' },
    'identity/member-roles.js': { reads: 1, reason: 'reverts for OPTIMISTIC_LOCK alone' },
    'joborder/orders-money-holder-identity.js': {
        reads: 1,
        reason: 'answers OPTIMISTIC_LOCK alone',
    },
    'joborder/orders-money-preview.js': { reads: 3, reason: 'shows the detail of any refusal' },
    'joborder/orders-money-recovery.js': {
        reads: 3,
        reason: 'tells which refusal proves that a money command was not booked',
    },
    'loadout/ship-loadout-draft.js': { reads: 1, reason: 'answers OPTIMISTIC_LOCK alone' },
    'mission/mission-create.js': { reads: 1, reason: 'answers MISSION_TEMPLATE_STALE alone' },
    'mission/mission-detail-tabs.js': { reads: 3, reason: 'saves in several steps' },
    'traderoute/flight-aims.js': {
        reads: 1,
        reason: 'counts no refused take-over of ship values, whatever refused it',
    },
    'traderoute/route-storing.js': { reads: 1, reason: 'answers OPTIMISTIC_LOCK alone' },
    'traderoute/route-write.js': { reads: 1, reason: 'answers OPTIMISTIC_LOCK alone' },
};

/** The scripts whose request saves in several steps, so a held entry may leave earlier ones saved. */
const SEVERAL_WRITES = ['identity/member-edit.js', 'settings/admin-settings.js'];

/**
 * Counts how often the code of each script, comments aside, matches a pattern.
 *
 * @param {RegExp} pattern the global pattern
 * @returns {Record<string, number>} the matches by path below `static/js`, without the scripts that
 *     have none
 */
function matchesByScript(pattern) {
    return Object.fromEntries(
        readdirSync(SCRIPTS, { recursive: true })
            .map((path) => String(path).replaceAll('\\', '/'))
            .filter((path) => path.endsWith('.js') && !path.startsWith('vendor/'))
            .map((path) => {
                const code = readFileSync(`${SCRIPTS}${path}`, 'utf8')
                    .replace(/\/\*[\s\S]*?\*\//g, '')
                    .replace(/^\s*\/\/.*$/gm, '');
                return [path, (code.match(pattern) || []).length];
            })
            .filter(([, count]) => count > 0),
    );
}

await test('no script compares the status itself beyond the listed places', async () => {
    assert.deepEqual(
        matchesByScript(/\b409\b|['"](?:OPTIMISTIC|PESSIMISTIC)_LOCK['"]/g),
        Object.fromEntries(Object.entries(OWN_READERS).map(([path, { reads }]) => [path, reads])),
    );
});

await test('only the known requests in several steps ask for a held entry', async () => {
    assert.deepEqual(
        Object.keys(matchesByScript(/\bseveralWrites: true\b/g)).sort(),
        SEVERAL_WRITES,
    );
});

if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
