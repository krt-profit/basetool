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
 * alone, and an address that names a filter wins. The swapped list brings the offer of its own
 * scope, as the server does: the places of the own orders or of the unit's, and a chosen place
 * outside it as an unlisted one.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const SOURCE = flattenModule('refinery/refinery-orders-index.js', {
    '/js/kernel/krt-fetch.js': 'const krtFetch = { swap(opts) { __ui.swaps.push(opts); } };',
    '/js/kernel/krt-page-sections.js': 'const krtPageSections = { create() {} };',
    '/js/kernel/krt-filter-chips.js': 'const krtFilterChips = { refresh() {} };',
});

const KEY = 'refinery_orders_filter';
const ARC_L1 = 'arc-l1';
const CRU_L1 = 'cru-l1';

/** A place only the own orders lie at. */
const OWN_ONLY = 'mic-l1';

/** The places the server offers by whether only the own orders are listed. */
const OFFERS = { false: [ARC_L1, CRU_L1], true: [ARC_L1, OWN_ONLY] };

/** An option as the server renders it. */
class FakeOption {
    /**
     * @param {string} value the place's id, empty for every place
     * @param {string[]} [marks] the attributes the option carries
     */
    constructor(value, marks = []) {
        this.value = value;
        this.textContent = value;
        this.marks = marks;
    }

    hasAttribute(name) {
        return this.marks.includes(name);
    }

    cloneNode() {
        return new FakeOption(this.value, this.marks);
    }
}

/**
 * The options the server renders for a scope and a chosen place.
 *
 * @param {boolean} onlyMine whether only the own orders are listed
 * @param {string} chosen the chosen place, empty for every place
 * @returns {FakeOption[]} the options in order
 */
function offerOf(onlyMine, chosen) {
    const places = OFFERS[onlyMine];
    const unlisted =
        chosen && !places.includes(chosen)
            ? [new FakeOption(chosen, ['selected', 'data-location-unlisted'])]
            : [];
    return [
        new FakeOption(''),
        ...unlisted,
        ...places.map((place) => new FakeOption(place, place === chosen ? ['selected'] : [])),
    ];
}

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
        name: 'locationId',
        value: place,
        options: offerOf(false, place),
        replaceChildren(...options) {
            this.options = options;
        },
    };
    const listeners = {};
    const form = {
        addEventListener: (type, fn) => {
            listeners[type] = fn;
        },
        querySelectorAll: () => views,
        querySelector: (selector) =>
            ({
                'input[name="onlyMine"]': onlyMine,
                'select[name="locationId"]': location,
                'select[data-location-filter]': location,
            })[selector] ?? null,
        entries: () => [
            ['view', views.find((v) => v.checked).value],
            ['q', ''],
            ['locationId', location.value],
            ...(onlyMine.checked ? [['onlyMine', 'true']] : []),
        ],
    };
    let offer = null;
    const results = {
        querySelector: (selector) => (selector === 'template[data-location-offer]' ? offer : null),
    };
    const ui = { swaps: [] };
    const documentListeners = [];
    let answered = 0;
    /** Answers the loads that are open with the list and the offer the server renders for each. */
    function answer() {
        while (answered < ui.swaps.length) {
            const query = new URL(ui.swaps[answered].url, 'https://example.test').searchParams;
            answered += 1;
            const options = offerOf(
                query.get('onlyMine') === 'true',
                query.get('locationId') ?? '',
            );
            offer = { content: { querySelectorAll: () => options } };
            documentListeners.forEach((fn) => fn({ detail: { container: results } }));
        }
    }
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
                addEventListener(type, fn) {
                    if (type === 'krt:swapped') documentListeners.push(fn);
                },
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
        onlyMine,
        answer,
        change: (target = location) => listeners.change({ target }),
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

test('a remembered place only the own orders lie at is loaded with them and kept', () => {
    const stored = { view: 'RUNNING', onlyMine: true, locationId: OWN_ONLY };
    const p = page({ stored });
    p.answer();

    assert.deepEqual(p.loaded(), [
        `/refinery-orders?view=RUNNING&onlyMine=true&locationId=${OWN_ONLY}`,
    ]);
    assert.equal(p.location.value, OWN_ONLY);
    p.change({ type: 'radio', name: 'view' });
    assert.deepEqual(p.stored(), stored);
    assert.equal(p.loaded().at(-1).includes(`locationId=${OWN_ONLY}`), true);
});

test('a remembered place the own orders do not lie at either gives way to every place', () => {
    const stored = { view: 'RUNNING', onlyMine: true, locationId: 'gone' };
    const p = page({ stored });
    p.answer();

    assert.deepEqual(p.loaded(), [
        '/refinery-orders?view=RUNNING&onlyMine=true&locationId=gone',
        '/refinery-orders?view=RUNNING&onlyMine=true',
    ]);
    assert.equal(p.location.value, '');
    assert.deepEqual(
        p.location.options.map((option) => option.value),
        ['', ARC_L1, OWN_ONLY],
    );
    p.change({ type: 'radio', name: 'view' });
    assert.deepEqual(p.stored(), stored, 'the place may be offered again');
});

test('a choice made while the remembered place still loads wins', () => {
    const p = page({ stored: { view: 'RUNNING', onlyMine: true, locationId: OWN_ONLY } });
    p.location.value = ARC_L1;
    p.change();
    p.answer();

    assert.equal(p.location.value, ARC_L1);
    assert.equal(p.stored().locationId, ARC_L1);
    assert.equal(p.loaded().length, 2);
});

test('a link that names another filter keeps the remembered place without showing it', () => {
    for (const search of ['?view=READY', '?q=Gold']) {
        const p = page({
            search,
            view: search === '?view=READY' ? 'READY' : 'RUNNING',
            stored: { view: 'RUNNING', onlyMine: false, locationId: ARC_L1 },
        });

        assert.equal(p.location.value, '', search);
        assert.deepEqual(p.loaded(), [], search);
        assert.equal(p.stored().locationId, ARC_L1, search);
        p.change({ type: 'radio', name: 'view' });
        assert.equal(p.stored().locationId, ARC_L1, search);
    }
});

test('the choice of every place is remembered', () => {
    const p = page({ stored: { view: 'RUNNING', onlyMine: false, locationId: ARC_L1 } });
    p.location.value = '';
    p.change();

    assert.equal(p.stored().locationId, '');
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
