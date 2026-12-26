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
 * Tests for the writes of „Mein Inventar": each reloads the list under the place and the search the
 * address names (REQ-INV-076).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { fakePage } from './fake-page.mjs';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const SOURCE = flattenModule('personalinventory/personal-inventory.js', {
    ...UI_STUBS,
    '/js/kernel/krt-fetch.js': `const krtFetch = {
        swap(opts) { __ui.swaps.push(opts.url); return Promise.resolve(true); },
        bindSwap() {},
        write(opts) { __ui.writes.push(opts.url); opts.onSuccess(null); return Promise.resolve(); },
    };`,
    '/js/kernel/event-delegation.js': 'const krtEvents = { on() {} };',
    '/js/kernel/safe-url.js':
        'function assignFormAction() {}\nfunction safeSameOriginUrl(url) { return url; }',
    '/js/kernel/krt-drafts.js': 'function setDraftKey() {}\nfunction registerDraftAdapter() {}',
    '/js/kernel/krt-list-filter.js': 'function bindListFilter() {}',
    '/js/kernel/krt-location-filter.js': 'function bindLocationFilter() {}',
});

const SEARCH = '?q=Med%20Pen&locationId=5a1c1f5e-0d3a-4a34-9d6e-3f1f0a4d2b11&page=1';

let failures = 0;

/** Runs one named case, recording rather than throwing so every case reports. */
function test(name, fn) {
    try {
        fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/**
 * Submits one of the page's dialogs over a filtered list.
 *
 * @param {string} formId the dialog's form
 * @param {string} action the form's address
 * @returns {{ writes: string[], swaps: string[] }} the addresses written to and loaded
 */
function submit(formId, action) {
    const page = fakePage({ path: '/personal-inventory', search: SEARCH });
    const ui = { swaps: [], writes: [] };
    page.element('krt-pi-location-id').value = 'orison';
    page.element(formId).setAttribute('action', action);
    vm.runInContext(SOURCE, vm.createContext({ __ui: ui, ...page.globals }));
    page.document.fire('submit', { target: page.element(formId) });
    return ui;
}

for (const [name, formId, action] of [
    ['a new entry', 'krt-pi-form', '/personal-inventory/items'],
    ['a changed entry', 'krt-pi-form', '/personal-inventory/items/1/update'],
    ['a deleted entry', 'krt-pi-delete-form', '/personal-inventory/items/1/delete'],
]) {
    test(`${name} reloads the list with its place, search and page`, () => {
        const ui = submit(formId, action);
        assert.deepEqual(ui.writes, [action]);
        assert.deepEqual(ui.swaps, [`/personal-inventory${SEARCH}`]);
    });
}

if (failures > 0) {
    process.exitCode = 1;
}
