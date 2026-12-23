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
 * Tests for the remembered filter of the refinery list (REQ-REFINERY-031, REQ-UI-017): segment,
 * own-orders switch and place are stored and restored, a place the list does not offer is left
 * alone, and an address that names a filter wins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const SOURCE = flattenModule('refinery/refinery-orders-index.js', {
    '/js/kernel/krt-fetch.js': 'const krtFetch = { swap(opts) { __ui.swaps.push(opts); } };',
    '/js/kernel/krt-page-sections.js': 'const krtPageSections = { create() {} };',
    '/js/kernel/krt-filter-chips.js': 'const krtFilterChips = { refresh() {} };',
    '/js/kernel/krt-location-filter.js': 'function bindLocationFilter() {}',
});

const KEY = 'refinery_orders_filter';
const ARC_L1 = 'arc-l1';
const CRU_L1 = 'cru-l1';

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
 * Loads the page script over a toolbar with the segments, the own-orders switch and the place.
 *
 * @param {{ search?: string, stored?: object, view?: string, place?: string }} options the address,
 *     the remembered filter and what the server rendered as chosen
 */
function page({ search = '', stored, view = 'RUNNING', place = '' } = {}) {
    const storage = new Map(stored ? [[KEY, JSON.stringify(stored)]] : []);
    const views = ['RUNNING', 'READY', 'COMPLETED', 'ALL'].map((value) => ({
        value,
        checked: value === view,
    }));
    const onlyMine = { checked: false };
    const location = {
        value: place,
        options: ['', ARC_L1, CRU_L1].map((value) => ({ value })),
    };
    const listeners = {};
    const form = {
        addEventListener: (type, fn) => {
            listeners[type] = fn;
        },
        querySelectorAll: () => views,
        querySelector: (selector) =>
            ({ 'input[name="onlyMine"]': onlyMine, 'select[name="locationId"]': location })[
                selector
            ] ?? null,
        entries: () => [
            ['view', views.find((v) => v.checked).value],
            ['q', ''],
            ['locationId', location.value],
            ...(onlyMine.checked ? [['onlyMine', 'true']] : []),
        ],
    };
    const results = { querySelector: () => null };
    const ui = { swaps: [] };
    vm.runInContext(
        SOURCE,
        vm.createContext({
            __ui: ui,
            URLSearchParams,
            FormData: class {
                constructor(target) {
                    this.entries = target.entries;
                }
            },
            document: {
                addEventListener() {},
                getElementById: (id) =>
                    ({ 'refinery-filter-form': form, 'refinery-orders-results': results })[id] ??
                    null,
            },
            window: { location: { search }, setInterval() {}, setTimeout() {} },
            clearTimeout() {},
            localStorage: {
                getItem: (key) => storage.get(key) ?? null,
                setItem: (key, value) => storage.set(key, value),
            },
        }),
    );
    return {
        location,
        change: () => listeners.change({ target: { type: 'select-one' } }),
        loaded: () => ui.swaps.map((swap) => swap.url),
        stored: () => JSON.parse(storage.get(KEY)),
    };
}

test('the remembered place is chosen and the list loaded with it', () => {
    const p = page({ stored: { view: 'READY', onlyMine: true, locationId: ARC_L1 } });

    assert.equal(p.location.value, ARC_L1);
    assert.deepEqual(p.loaded(), [
        `/refinery-orders?view=READY&locationId=${ARC_L1}&onlyMine=true`,
    ]);
});

test('a link with a place beats the remembered choice and is remembered', () => {
    const p = page({
        search: `?locationId=${CRU_L1}`,
        place: CRU_L1,
        stored: { view: 'READY', onlyMine: true, locationId: ARC_L1 },
    });

    assert.equal(p.location.value, CRU_L1);
    assert.deepEqual(p.loaded(), []);
    assert.deepEqual(p.stored(), { view: 'RUNNING', onlyMine: false, locationId: CRU_L1 });
});

test('a changed place loads the list at once and is remembered', () => {
    const p = page();
    p.location.value = CRU_L1;
    p.change();

    assert.deepEqual(p.loaded(), [`/refinery-orders?view=RUNNING&locationId=${CRU_L1}`]);
    assert.deepEqual(p.stored(), { view: 'RUNNING', onlyMine: false, locationId: CRU_L1 });
});

test('a remembered place the list does not offer is neither chosen nor forgotten', () => {
    const stored = { view: 'READY', onlyMine: false, locationId: 'gone' };
    const p = page({ stored });

    assert.equal(p.location.value, '');
    assert.deepEqual(p.loaded(), ['/refinery-orders?view=READY']);
    assert.deepEqual(p.stored(), stored);
});

if (failures > 0) {
    process.exitCode = 1;
}
