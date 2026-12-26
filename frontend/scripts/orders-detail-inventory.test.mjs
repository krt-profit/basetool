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
 * Tests of the stock a job order unfolds below a material (REQ-MAP-034): a place the starmap shows
 * carries the symbol that opens its stock, any other place its name alone.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-modal.js': UI_STUBS['/js/kernel/krt-modal.js'],
    '/js/kernel/toast.js': UI_STUBS['/js/kernel/toast.js'],
    '/js/kernel/krt-fetch.js': 'const krtFetch = { getJson: (url) => __read(url) };',
    '/js/kernel/krt-number-format.js': 'function formatNumber(value) { return String(value); }',
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value) { return value; }',
    '/js/joborder/orders-detail.js':
        'const cachedInventoryItems = {}; function fillPlaceholders() {} function validateHandoverAmounts() {}',
};

const TEXTS = [
    'MSG_OWNER',
    'MSG_LOCATION',
    'MSG_STOLEN',
    'MSG_QUALITY',
    'MSG_QUANTITY',
    'MSG_SQUADRON',
    'MSG_LOADING_INVENTORY',
    'MSG_EMPTY_INVENTORY',
    'MSG_INVENTORY_LOAD_ERROR',
    'MSG_INVENTORY_BELOW_FLOOR',
    'MSG_INVENTORY_PART_OF',
    'MSG_INVENTORY_UNLINK_TOOLTIP',
    'MSG_UNIT_SCU',
    'MSG_UNIT_PIECE',
];

/** The unfolded row; it knows the places of the markup it was given. */
class UnfoldedRow {
    constructor() {
        this.markup = '';
        /** @type {{ dataset: Record<string, string>, innerHTML: string }[]} */
        this.places = [];
        this.classList = { add() {} };
    }

    set innerHTML(markup) {
        this.markup = String(markup);
        this.places = [
            ...this.markup.matchAll(/data-map-object="([^"]*)" data-map-name="([^"]*)"/g),
        ].map(([, mapObject, mapName]) => ({
            dataset: { mapObject, mapName },
            innerHTML: '',
            hasChildNodes: () => false,
        }));
    }

    querySelectorAll() {
        return this.places;
    }
}

/**
 * Unfolds the stock of a material.
 *
 * @param {object[]} items the stock entries
 * @param {string[] | null} shown the places the starmap shows, or null when it does not answer
 * @returns {Promise<{ row: UnfoldedRow, asked: string[] }>} the row and the starmap's questions
 */
async function unfold(items, shown) {
    const row = new UnfoldedRow();
    /** @type {string[]} */
    const asked = [];
    const context = vm.createContext({
        console,
        URLSearchParams,
        ...Object.fromEntries(TEXTS.map((key) => [key, key])),
        MSG_MAP_LINK: 'Show {0} on the map',
        window: {},
        document: {
            documentElement: { lang: 'de' },
            createElement: () => row,
            getElementById: () => null,
        },
        __read: (/** @type {string} */ url) => {
            if (!url.startsWith('/starmap/shown')) return Promise.resolve(items);
            asked.push(url);
            return shown ? Promise.resolve(shown) : Promise.reject(new Error('down'));
        },
    });
    vm.runInContext(flattenModule('joborder/orders-detail-reports.js', STUBS), context);
    const material = {
        getAttribute: (/** @type {string} */ name) =>
            ({ 'data-order-id': 'order', 'data-material-id': 'gold' })[name] ?? null,
        nextElementSibling: null,
        nextSibling: null,
        parentNode: { insertBefore() {} },
    };
    await vm.runInContext('toggleInventory', context)(material);
    await new Promise((resolve) => setImmediate(resolve));
    return { row, asked };
}

/**
 * Builds a stock entry.
 *
 * @param {string} id the entry
 * @param {{ id: string | null, name: string } | null} location its place
 * @returns {object} the entry
 */
const entry = (id, location) => ({ id, location, quality: 500, amount: 1 });

test('stock at a place the map shows leads to the stock of the place', async () => {
    const { row, asked } = await unfold(
        [
            entry('a', { id: 'lorville', name: 'Lorville' }),
            entry('b', { id: 'hidden', name: 'Hidden Base' }),
            entry('c', { id: 'lorville', name: 'Lorville' }),
        ],
        ['lorville'],
    );

    assert.deepEqual(asked, ['/starmap/shown?id=lorville&id=hidden'], 'each place is asked once');
    const [first, hidden, second] = row.places.map((place) => String(place.innerHTML));
    assert.match(first, /href="&#x2F;starmap\?object=lorville&amp;tab=stock"/);
    assert.match(first, /aria-label="Show Lorville on the map"/);
    assert.equal(second, first, 'every entry of the place has the symbol');
    assert.equal(hidden, '', 'a place the map does not show has none');
});

test('stock without a place, and a silent map, leave the names alone', async () => {
    const nowhere = await unfold([entry('a', null)], []);
    assert.deepEqual(nowhere.asked, [], 'nothing is asked without a place');
    assert.match(nowhere.row.markup, /<td>-<\/td>/);

    const silent = await unfold([entry('a', { id: 'lorville', name: 'Lorville' })], null);
    assert.match(silent.row.markup, /Lorville/);
    assert.equal(String(silent.row.places[0].innerHTML), '');
});
