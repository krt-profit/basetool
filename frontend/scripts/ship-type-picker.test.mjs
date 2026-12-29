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
 * Checks ship type selection and manufacturer marks (REQ-P4K-022, REQ-HANGAR-002, REQ-HANGAR-020).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** A ship-type option carrying its manufacturer. */
class FakeOption {
    /**
     * @param {string} value the ship-type id, empty for the empty choice
     * @param {string | null} manufacturerId the manufacturer of the type
     */
    constructor(value, manufacturerId) {
        this.value = value;
        this.manufacturerId = manufacturerId;
        this.parentElement = null;
    }

    getAttribute(name) {
        return name === 'data-manufacturer-id' ? this.manufacturerId : null;
    }
}

/** An option group that, like the browser's, re-parents the options it is given. */
class FakeGroup {
    /**
     * @param {string} label the group's label
     * @param {FakeOption[]} options the group's options
     */
    constructor(label, options) {
        this.label = label;
        this.children = [];
        this.parentElement = null;
        this.replaceChildren(...options);
    }

    get childElementCount() {
        return this.children.length;
    }

    querySelectorAll() {
        return this.children;
    }

    replaceChildren(...options) {
        this.children = options;
        options.forEach((option) => {
            option.parentElement = this;
        });
    }
}

/**
 * A select that, like the browser's, lists the options of its groups among its own and holds only a
 * value one of its current options carries.
 */
class FakeSelect {
    /** @param {(FakeOption | FakeGroup)[]} children the options and option groups */
    constructor(children) {
        this.children = [];
        this.chosen = '';
        this.listeners = {};
        this.replaceChildren(...children);
    }

    get options() {
        return this.children.flatMap((child) =>
            child instanceof FakeGroup ? child.children : [child],
        );
    }

    get selectedIndex() {
        return this.options.findIndex((option) => option.value === this.chosen);
    }

    get value() {
        return this.chosen ?? '';
    }

    set value(v) {
        this.chosen = this.options.some((o) => o.value === v) ? v : null;
    }

    get selectedOptions() {
        const option = this.options.find((o) => o.value === this.chosen);
        return option ? [option] : [];
    }

    querySelectorAll(selector) {
        return selector === 'optgroup'
            ? this.children.filter((child) => child instanceof FakeGroup)
            : this.options;
    }

    replaceChildren(...children) {
        this.children = children;
        children.forEach((child) => {
            child.parentElement = this;
        });
        if (!this.options.some((o) => o.value === this.chosen)) this.chosen = '';
    }

    addEventListener(type, listener) {
        (this.listeners[type] ??= []).push(listener);
    }

    dispatchEvent(event) {
        (this.listeners[event.type] ?? []).forEach((listener) => listener(event));
    }

    fire(type) {
        this.dispatchEvent(new Event(type));
    }
}

/** A server-rendered manufacturer mark. */
class FakeMark {
    /** @param {string} id the manufacturer id */
    constructor(id) {
        this.id = id;
        this.hidden = true;
    }

    getAttribute() {
        return this.id;
    }
}

/**
 * Builds a picker over two manufacturers.
 *
 * @param {(FakeOption | FakeGroup)[]} [types] the ship-type options after the empty choice; one
 *     type per manufacturer by default
 */
function picker(types = [new FakeOption('t-1', 'm-1'), new FakeOption('t-2', 'm-2')]) {
    const manufacturer = new FakeSelect([
        new FakeOption('', null),
        new FakeOption('m-1', null),
        new FakeOption('m-2', null),
    ]);
    const shipType = new FakeSelect([new FakeOption('', null), ...types]);
    const marks = [new FakeMark('m-1'), new FakeMark('m-2')];
    const preview = { querySelectorAll: () => marks };
    const context = vm.createContext({ Event });
    vm.runInContext(flattenModule('hangar/ship-type-picker.js'), context);
    const choose = vm.runInContext('bindShipTypePicker', context)(manufacturer, shipType, preview);
    const shown = () => marks.filter((m) => !m.hidden).map((m) => m.id);
    let changes = 0;
    shipType.addEventListener('change', () => {
        changes += 1;
    });
    return { manufacturer, shipType, choose, shown, changes: () => changes };
}

/** Builds a picker whose types sit in a flight-ready and a concept-ship group. */
function groupedPicker() {
    return picker([
        new FakeGroup('ready', [new FakeOption('t-1', 'm-1'), new FakeOption('t-2', 'm-2')]),
        new FakeGroup('concept', [new FakeOption('t-3', 'm-1')]),
    ]);
}

/**
 * Lists a select's children as their values, each group as its label and its options' values.
 *
 * @param {FakeSelect} select the select
 */
function layout(select) {
    return select.children.map((child) =>
        child instanceof FakeGroup
            ? [child.label, child.children.map((o) => o.value)]
            : child.value,
    );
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

test('the manufacturer filter narrows the ship types and shows its mark', () => {
    const p = picker();
    p.manufacturer.value = 'm-2';
    p.manufacturer.fire('change');
    assert.deepEqual(
        p.shipType.options.map((o) => o.value),
        ['', 't-2'],
    );
    assert.deepEqual(p.shown(), ['m-2']);
});

test("the edit dialog selects and marks the ship's type although the filter hid it", () => {
    const p = picker();
    p.manufacturer.value = 'm-2';
    p.manufacturer.fire('change');
    p.choose('t-1');
    assert.equal(p.manufacturer.value, '', 'the filter is cleared');
    assert.equal(p.shipType.value, 't-1', "the ship's own type is selected");
    assert.deepEqual(p.shown(), ['m-1'], "the mark is the type's manufacturer");
});

test('the add dialog starts without a type and without a mark', () => {
    const p = picker();
    p.choose('t-2');
    p.choose('');
    assert.equal(p.shipType.value, '');
    assert.deepEqual(p.shown(), []);
});

test('the manufacturer filter keeps the option groups and leaves out a group it empties', () => {
    const p = groupedPicker();
    p.manufacturer.value = 'm-2';
    p.manufacturer.fire('change');
    assert.deepEqual(layout(p.shipType), ['', ['ready', ['t-2']]]);
    p.manufacturer.value = '';
    p.manufacturer.fire('change');
    assert.deepEqual(layout(p.shipType), ['', ['ready', ['t-1', 't-2']], ['concept', ['t-3']]]);
});

test('restoring the manufacturer filter keeps the chosen type when moving options selects a sibling', () => {
    const p = groupedPicker();
    p.shipType.value = 't-1';
    const replace = p.shipType.replaceChildren.bind(p.shipType);
    p.shipType.replaceChildren = (...children) => {
        replace(...children);
        p.shipType.value = 't-2';
    };
    p.manufacturer.fire('change');
    assert.equal(p.shipType.value, 't-1');
    assert.deepEqual(p.shown(), ['m-1']);
    assert.equal(p.changes(), 0);
});

test('a filter that hides the chosen type clears it and fires change', () => {
    const p = groupedPicker();
    p.choose('t-3');
    p.manufacturer.value = 'm-2';
    p.manufacturer.fire('change');
    assert.equal(p.shipType.value, '');
    assert.equal(p.shipType.selectedIndex, 0);
    assert.equal(p.changes(), 1);
});

test('a filter that keeps the chosen type fires no change', () => {
    const p = groupedPicker();
    p.choose('t-2');
    p.manufacturer.value = 'm-2';
    p.manufacturer.fire('change');
    assert.equal(p.shipType.value, 't-2');
    assert.equal(p.changes(), 0);
});

if (failures > 0) {
    console.error(`${failures} ship-type picker test(s) failed`);
    process.exit(1);
}
