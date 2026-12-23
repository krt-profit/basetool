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
 * Regression tests for the category filter of the trading lists: the chosen category and the
 * restored one (REQ-TRADE-047).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const SOURCE = flattenModule('catalogue/category-filter.js');

let failures = 0;

/**
 * Loads the module against a page.
 *
 * @param {{ value: string, options: { value: string }[] } | null} select the page's select
 */
function load(select) {
    const context = vm.createContext({
        document: { getElementById: (id) => (id === 'categoryFilter' ? select : null) },
    });
    vm.runInContext(SOURCE, context);
    return {
        chosen: vm.runInContext('chosenCategory', context),
        restore: vm.runInContext('restoreCategory', context),
    };
}

/**
 * A select with the "all" option and two categories.
 *
 * @param {string} value the chosen value
 */
function categorySelect(value) {
    return { value, options: [{ value: '' }, { value: 'metal' }, { value: 'gas' }] };
}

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

test('the chosen category is its id, all categories are null', () => {
    assert.equal(load(categorySelect('gas')).chosen(), 'gas');
    assert.equal(load(categorySelect('')).chosen(), null);
    assert.equal(load(null).chosen(), null);
});

test('a saved category is restored only while the page offers it', () => {
    const select = categorySelect('');
    const filter = load(select);
    for (const stale of ['gone', null, undefined, 7]) {
        filter.restore(stale);
        assert.equal(select.value, '', String(stale));
    }
    filter.restore('metal');
    assert.equal(select.value, 'metal');
    load(null).restore('metal');
});

if (failures > 0) {
    console.error(`${failures} test(s) failed`);
    process.exit(1);
}
