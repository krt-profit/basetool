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
 * Tests for the admin page „Handelsrouten" (REQ-TRADE-167): switching off asks first, a cancelled
 * question writes nothing, a save moves the echoed version and a refused one keeps the input; a
 * finished sync run reloads the data jobs, and another admin's flip shows unless the switch is
 * being edited.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { fakePage } from './fake-page.mjs';
import { flattenModule } from './flatten-module.mjs';

const SOURCE = flattenModule('traderoute/trade-route-admin.js', {
    '/js/traderoute/route-write.js': `const routeFetch = {
        write(opts) {
            __ui.writes.push(opts.payload);
            if (__ui.answer) opts.onSuccess(__ui.answer);
            return Promise.resolve(Boolean(__ui.answer));
        },
    };`,
    '/js/kernel/toast.js': `function showKrtConfirm() {
        __ui.questions += 1;
        return Promise.resolve(__ui.confirms);
    }`,
    '/js/kernel/krt-page-sections.js': `const krtPageSections = {
        create(config) { __ui.sections[config.topicClass] = config; return {}; },
    };`,
    '/js/kernel/krt-unsaved-marks.js': `const UNSAVED_CLEARED_EVENT = 'krt:unsaved-cleared';`,
});

let failures = 0;

/**
 * Runs one named case, recording rather than throwing so every case reports.
 *
 * @param {string} name the case
 * @param {() => Promise<void>} fn the case body
 */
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
 * Opens the page over a stored switch.
 *
 * @param {{ stored: boolean, confirms?: boolean, answer?: object }} open the stored switch, the
 *     answer to the question and to the write
 * @returns {{ ui: object, form: object, state: object, checkbox: object, page: object }} the page
 */
function open({ stored, confirms = true, answer }) {
    const page = fakePage({ path: '/admin/trade-routes' });
    const ui = { writes: [], questions: 0, confirms, answer, sections: {}, released: 0 };
    const form = page.element('trade-route-settings-form');
    const checkbox = page.element('trade-route-enabled');
    const state = page.element('trade-route-state');
    state.setAttribute('data-version', '4');
    state.setAttribute('data-enabled', String(stored));
    checkbox.checked = stored;
    page.document.dispatchEvent = (event) => {
        if (event.type === 'krt:unsaved-cleared') ui.released += 1;
    };
    vm.runInContext(
        SOURCE,
        vm.createContext({
            __ui: ui,
            tradeRouteAdminI18n: {},
            tradeRouteAdminConflict: {},
            CustomEvent,
            ...page.globals,
        }),
    );
    return { ui, form, state, checkbox, page };
}

/**
 * Clicks the switch to a position.
 *
 * @param {{ checkbox: object }} opened the page
 * @param {boolean} chosen the position
 */
function choose({ checkbox }, chosen) {
    checkbox.checked = chosen;
    checkbox.fire('change');
}

/**
 * Presses „Speichern".
 *
 * @param {{ ui: object, form: object }} opened the page
 * @returns {Promise<object[]>} every payload written so far
 */
async function submit({ ui, form }) {
    form.fire('submit');
    await new Promise((resolve) => setImmediate(resolve));
    return plain(ui.writes);
}

/**
 * Chooses a switch position and saves it.
 *
 * @param {{ stored: boolean, chosen: boolean, confirms?: boolean, answer?: object }} choice the
 *     stored and the chosen switch, the answer to the question and to the write
 * @returns {Promise<{ ui: object, form: object, state: object, checkbox: object, page: object }>}
 *     the page after the save
 */
async function save({ chosen, ...stored }) {
    const opened = open(stored);
    choose(opened, chosen);
    await submit(opened);
    return opened;
}

/**
 * Applies another admin's flip as the live update's swap does.
 *
 * @param {object} opened the page
 * @param {boolean} enabled the switch as it is stored now
 * @param {() => void} [meanwhile] what the admin does while the swap loads
 * @returns {Promise<void>} once the page has taken the update
 */
function flipByAnother({ ui, state }, enabled, meanwhile = () => {}) {
    return ui.sections.TRADE_ROUTES_ADMIN.receiver.refresh(['switch'], async () => {
        meanwhile();
        state.setAttribute('data-version', '5');
        state.setAttribute('data-enabled', String(enabled));
        return [true];
    });
}

/**
 * Copies a payload out of the script's realm.
 *
 * @template T
 * @param {T} value the payload
 * @returns {T} the copy
 */
const plain = (value) => JSON.parse(JSON.stringify(value));

await test('switching on writes the seen version without a question', async () => {
    const { ui, state, page } = await save({
        stored: false,
        chosen: true,
        answer: { enabled: true, version: 5 },
    });
    assert.equal(ui.questions, 0);
    assert.deepEqual(plain(ui.writes), [{ enabled: true, version: 4 }]);
    assert.equal(state.getAttribute('data-version'), '5');
    assert.equal(state.getAttribute('data-enabled'), 'true');
    assert.equal(ui.released, 1);
    assert.equal(page.element('trade-route-state-on').hidden, false);
    assert.equal(page.element('trade-route-state-off').hidden, true);
});

await test('switching off asks first and writes after the yes', async () => {
    const { ui, page } = await save({
        stored: true,
        chosen: false,
        answer: { enabled: false, version: 5 },
    });
    assert.equal(ui.questions, 1);
    assert.deepEqual(plain(ui.writes), [{ enabled: false, version: 4 }]);
    assert.equal(page.element('trade-route-state-off').hidden, false);
});

await test('a cancelled question writes nothing and shows the stored switch', async () => {
    const { ui, checkbox } = await save({ stored: true, chosen: false, confirms: false });
    assert.equal(ui.writes.length, 0);
    assert.equal(checkbox.checked, true);
    assert.equal(ui.released, 1);
});

await test('a refused save keeps the choice and the seen version', async () => {
    const { ui, state, checkbox } = await save({ stored: false, chosen: true });
    assert.equal(checkbox.checked, true);
    assert.equal(state.getAttribute('data-version'), '4');
    assert.equal(state.getAttribute('data-enabled'), 'false');
    assert.equal(ui.released, 0);
});

await test("another admin's flip shows on an untouched page and the next save echoes it", async () => {
    const opened = open({ stored: false });
    const { ui, checkbox } = opened;
    const live = ui.sections.TRADE_ROUTES_ADMIN;
    assert.equal(live.topic, 'traderoutes-admin');
    assert.deepEqual(plain(live.sections), {
        switch: { container: '#trade-route-switch', fragmentValue: 'state' },
    });
    assert.equal(live.receiver.coalesceMs, 1500);
    assert.equal(live.pageUrl(), '/admin/trade-routes');
    assert.equal(live.receiver.busyTest(), false);

    await flipByAnother(opened, true);

    assert.equal(checkbox.checked, true);
    choose(opened, false);
    assert.deepEqual(await submit(opened), [{ enabled: false, version: 5 }]);
    assert.equal(ui.questions, 1);
});

await test('an edit in progress holds the update back until it is undone', async () => {
    const opened = open({ stored: false });
    const { ui } = opened;
    const { busyTest } = ui.sections.TRADE_ROUTES_ADMIN.receiver;

    choose(opened, true);
    assert.equal(busyTest(), true);
    assert.equal(ui.released, 0);

    choose(opened, false);
    assert.equal(busyTest(), false);
    assert.equal(ui.released, 1);
});

await test('an edit made while the update loads stays and saves the version it began on', async () => {
    const opened = open({ stored: false });

    await flipByAnother(opened, false, () => choose(opened, true));

    assert.equal(opened.checkbox.checked, true);
    assert.deepEqual(await submit(opened), [{ enabled: true, version: 4 }]);
});

await test('an edit undone after the update begins anew on the loaded version', async () => {
    const opened = open({ stored: false });
    await flipByAnother(opened, false, () => choose(opened, true));

    choose(opened, false);
    choose(opened, true);

    assert.deepEqual(await submit(opened), [{ enabled: true, version: 5 }]);
});

await test('an update that stores the edited choice ends the edit', async () => {
    const opened = open({ stored: false });

    await flipByAnother(opened, true, () => choose(opened, true));

    assert.equal(opened.ui.sections.TRADE_ROUTES_ADMIN.receiver.busyTest(), false);
    assert.deepEqual(await submit(opened), [{ enabled: true, version: 5 }]);
});

await test('a saved edit is over, so the next one begins on the saved version', async () => {
    const opened = open({ stored: false, answer: { enabled: true, version: 5 } });
    choose(opened, true);
    await submit(opened);

    choose(opened, false);

    assert.deepEqual(await submit(opened), [
        { enabled: true, version: 4 },
        { enabled: false, version: 5 },
    ]);
});

await test('a finished sync run reloads the card of the data jobs from this page', async () => {
    const { ADMIN_DASHBOARD: jobs } = open({ stored: false }).ui.sections;
    assert.equal(jobs.topic, 'admin-dashboard');
    assert.deepEqual(plain(jobs.sections), {
        'sync-status': { container: '#trade-route-jobs', fragmentValue: 'jobs' },
    });
    assert.deepEqual(plain(jobs.receiver), { coalesceMs: 1500 });
    assert.equal(jobs.pageUrl(), '/admin/trade-routes');
});

if (failures > 0) {
    process.exitCode = 1;
}
