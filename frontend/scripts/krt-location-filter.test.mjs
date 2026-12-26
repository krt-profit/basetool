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
 * Regression tests for the location filter that the hangar, the personal inventory and the refinery
 * list share (REQ-HANGAR-045, REQ-INV-076, REQ-REFINERY-031): a swapped list brings the places it
 * offers along, and the control keeps the member's choice.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** An option of the control or of the offer a list carries. */
class FakeOption {
    /**
     * @param {string} value the option's value
     * @param {string} textContent the option's label
     * @param {boolean} [selected] whether the server rendered it as chosen
     */
    constructor(value, textContent, selected = false) {
        this.value = value;
        this.textContent = textContent;
        this.selected = selected;
    }

    hasAttribute(name) {
        return name === 'selected' && this.selected;
    }

    cloneNode() {
        return new FakeOption(this.value, this.textContent, this.selected);
    }
}

/** The filter's control; it counts how often its options are replaced. */
class FakeSelect {
    /**
     * @param {FakeOption[]} options the options
     * @param {string} value the chosen value
     */
    constructor(options, value) {
        this.options = options;
        this.value = value;
        this.replaced = 0;
    }

    replaceChildren(...options) {
        this.options = options;
        this.replaced += 1;
    }
}

const ALL = ['', 'Alle Orte'];
const AREA18 = ['l-1', 'Area18'];
const ORISON = ['l-2', 'Orison'];

/**
 * Binds the filter over a control and a list.
 *
 * @param {string[][]} shown the control's options
 * @param {string} chosen the control's choice
 * @returns {object} the control and a swap of the list with a new offer
 */
function load(shown, chosen) {
    const select = new FakeSelect(
        shown.map(([value, label]) => new FakeOption(value, label)),
        chosen,
    );
    let offer = null;
    const results = {
        querySelector: (selector) => (selector === 'template[data-location-offer]' ? offer : null),
    };
    const form = {
        querySelector: (selector) => (selector === 'select[data-location-filter]' ? select : null),
    };
    const listeners = [];
    const context = vm.createContext({
        document: {
            addEventListener(type, fn) {
                if (type === 'krt:swapped') listeners.push(fn);
            },
        },
    });
    vm.runInContext(flattenModule('kernel/krt-location-filter.js', {}), context);
    vm.runInContext('bindLocationFilter', context)(form, results);
    /**
     * Swaps a list in.
     *
     * @param {(string | boolean)[][] | null} options the offer the list carries
     * @param {object} [container] the swapped container
     */
    function swap(options, container = results) {
        offer = options && {
            content: {
                querySelectorAll: () =>
                    options.map(
                        ([value, label, selected]) => new FakeOption(value, label, selected),
                    ),
            },
        };
        listeners.forEach((fn) => fn({ detail: { container } }));
    }
    return { select, swap };
}

/**
 * Reads the control's option values.
 *
 * @param {FakeSelect} select the control
 * @returns {string[]} the values in order
 */
function values(select) {
    return select.options.map((option) => option.value);
}

let failures = 0;

/**
 * Runs one named case, recording rather than throwing so every case reports.
 *
 * @param {string} name the case
 * @param {() => void} fn the case body
 */
function test(name, fn) {
    try {
        fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

test('a swapped list brings a new place along and the choice stays', () => {
    const h = load([ALL, AREA18], 'l-1');
    h.swap([ALL, [...AREA18, true], ORISON]);
    assert.deepEqual(values(h.select), ['', 'l-1', 'l-2']);
    assert.equal(h.select.value, 'l-1');
});

test('an unchanged offer leaves the open control alone', () => {
    const h = load([ALL, AREA18], '');
    h.swap([ALL, AREA18]);
    assert.equal(h.select.replaced, 0);
});

test('a choice made while the list loaded survives the swap', () => {
    const h = load([ALL, AREA18, ORISON], 'l-2');
    h.swap([ALL, [...AREA18, true], ORISON, ['l-3', 'Lorville']]);
    assert.equal(h.select.value, 'l-2');
});

test("a choice that left the offer gives way to the list's own", () => {
    const h = load([ALL, AREA18], 'l-1');
    h.swap([ALL, ORISON]);
    assert.deepEqual(values(h.select), ['', 'l-2']);
    assert.equal(h.select.value, '');
    h.swap([ALL, [...AREA18, true]]);
    assert.equal(h.select.value, '', '„Alle Orte" is still offered and stays chosen');
});

test('another container, or a list without an offer, changes nothing', () => {
    const h = load([ALL, AREA18], 'l-1');
    h.swap([ALL, ORISON], {});
    h.swap(null);
    assert.deepEqual(values(h.select), ['', 'l-1']);
    assert.equal(h.select.value, 'l-1');
});

if (failures > 0) {
    console.error(`${failures} case(s) failed`);
    process.exit(1);
}
