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
 * Regression tests for the unit rows a mission draft stores and restores (REQ-FE-041,
 * REQ-MISSION-036, REQ-MISSION-037): a unit that left out a ship type missions refuse keeps the
 * hint naming that type through the template editor's and the mission create's draft, while the
 * values the create sends carry no hint. The planning rows run in a vm context over fake row
 * elements; the stored draft passes through JSON as `sessionStorage` holds it.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const HINT = 'Typ nicht wählbar: Hull C';
const ESCORT = 'type-escort';

/** Inert stand-ins for the kernel modules that bind document listeners when they load. */
const ROW_STUBS = {
    '/js/kernel/krt-number-input.js': 'const krtNumberInput = { enhanceWithin() {} };',
    '/js/kernel/krt-reorder.js':
        'const krtReorder = { attach() { return { syncBounds() {} }; } };\n' +
        "function formatReorderAnnouncement() { return ''; }",
};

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

/** An element with attributes that answers the selectors the module asks from fixed lists. */
class FakeElement {
    constructor(lists = {}) {
        this.lists = lists;
        this.attributes = new Map();
        this.dataset = {};
        this.parentElement = null;
        this.hidden = false;
        this.textContent = '';
        this.id = '';
    }

    getAttribute(name) {
        return this.attributes.get(name) ?? null;
    }

    setAttribute(name, value) {
        this.attributes.set(name, String(value));
    }

    removeAttribute(name) {
        this.attributes.delete(name);
    }

    hasAttribute(name) {
        return this.attributes.has(name);
    }

    querySelector(selector) {
        return this.lists[selector]?.[0] ?? null;
    }

    querySelectorAll(selector) {
        return this.lists[selector] ?? [];
    }
}

/** A planning-row input named by its `data-plan-field`. */
class FakeInput extends FakeElement {
    constructor(field, type = 'text') {
        super();
        this.dataset.planField = field;
        this.type = type;
        this.value = '';
        this.checked = false;
    }
}

/** A planning-row select offering fixed option values. */
class FakeSelect extends FakeElement {
    constructor(field, offered) {
        super();
        this.dataset.planField = field;
        this.options = offered.map((value) => ({ value }));
        this.value = '';
    }
}

/** Builds a unit row as both pages render it: the hint sits beside the ship-type select. */
function unitRow() {
    const shipType = new FakeSelect('shipTypeId', ['', ESCORT]);
    const frequency = new FakeInput('frequency');
    frequency.setAttribute('data-number-input', '');
    const hint = new FakeElement();
    hint.dataset.planText = 'refusedShipType';
    hint.hidden = true;
    hint.parentElement = new FakeElement({ '[data-plan-field], [name]': [shipType] });
    return new FakeElement({
        '[data-plan-field], [name]': [
            new FakeInput('name'),
            shipType,
            frequency,
            new FakeInput('note'),
            new FakeInput('highValueUnit', 'checkbox'),
        ],
        '[data-plan-text]': [hint],
    });
}

/**
 * Opens the unit rows of a page in a fresh context.
 *
 * @returns {{ rows: object, list: object }} the module's row editor and its fake row container
 */
function openUnitRows() {
    const list = {
        id: 'units',
        children: [],
        parentElement: null,
        append(row) {
            row.parentElement = list;
            list.children.push(row);
        },
        replaceChildren() {
            list.children = [];
        },
        addEventListener() {},
    };
    const context = vm.createContext({
        HTMLElement: FakeElement,
        HTMLInputElement: FakeInput,
        HTMLSelectElement: FakeSelect,
        list,
        template: { content: { firstElementChild: { cloneNode: unitRow } } },
    });
    vm.runInContext(flattenModule('mission/mission-planning-rows.js', ROW_STUBS), context);
    const rows = vm.runInContext(
        "createMissionPlanningRows(list, template, { liveRegion: null, currentShipType: () => ({ name: '', chip: '' }), onMove() {} })",
        context,
    );
    return { rows, list };
}

/**
 * Runs a draft reader of the given module in a fresh context.
 *
 * @param {string} module the reader's module, relative to `static/js`
 * @param {string} call the reader call over `extra`
 * @param {unknown} extra the stored draft part
 */
function readDraft(module, call, extra) {
    const context = vm.createContext({ extra });
    vm.runInContext(flattenModule(module), context);
    return JSON.parse(JSON.stringify(vm.runInContext(call, context)));
}

/** The unit rows a template applied: an escort with its type, a hauler that left out its type. */
const UNITS = [
    { name: 'Escort', shipTypeId: ESCORT, highValueUnit: false },
    {
        name: 'Hauler',
        shipTypeId: null,
        note: 'Cargo',
        highValueUnit: true,
        frequency: 131.5,
        refusedShipType: HINT,
    },
];

/**
 * @param {object} list the fake row container
 * @returns {{ text: string, hidden: boolean }[]} each row's refused-type hint as it shows
 */
function hints(list) {
    return list.children.map((row) => {
        const [hint] = row.querySelectorAll('[data-plan-text]');
        return { text: hint.textContent, hidden: hint.hidden };
    });
}

test('a template draft keeps the hint naming the type a unit left out and its restore shows it', () => {
    const saved = openUnitRows();
    saved.rows.fill(UNITS);
    const stored = JSON.parse(
        JSON.stringify({ parts: ['units'], rows: { units: saved.rows.draftValues() } }),
    );

    const draft = readDraft(
        'mission/mission-template-draft.js',
        "readMissionTemplateDraft(extra, ['units'], ['units'])",
        stored,
    );
    const restored = openUnitRows();
    restored.rows.fill(draft.rows.units);

    assert.deepEqual(draft.rows.units[1], {
        name: 'Hauler',
        shipTypeId: null,
        frequency: 131.5,
        note: 'Cargo',
        highValueUnit: true,
        refusedShipType: HINT,
    });
    assert.deepEqual(hints(restored.list), [
        { text: '', hidden: true },
        { text: HINT, hidden: false },
    ]);
});

test('a mission create draft keeps the hint naming the type a unit left out and its restore shows it', () => {
    const saved = openUnitRows();
    saved.rows.fill(UNITS);
    const stored = JSON.parse(
        JSON.stringify({ templateId: 'tpl-1', rows: { unit: saved.rows.draftValues() } }),
    );

    const draft = readDraft(
        'mission/mission-create-draft.js',
        "readMissionCreateDraft(extra, ['unit'])",
        stored,
    );
    const restored = openUnitRows();
    restored.rows.fill(draft.rows.unit);

    assert.deepEqual(hints(restored.list), [
        { text: '', hidden: true },
        { text: HINT, hidden: false },
    ]);
});

test('the values a create sends carry no hint', () => {
    const { rows } = openUnitRows();
    rows.fill(UNITS);
    assert.deepEqual(JSON.parse(JSON.stringify(rows.values())), [
        { name: 'Escort', shipTypeId: ESCORT, frequency: null, note: null, highValueUnit: false },
        { name: 'Hauler', shipTypeId: null, frequency: 131.5, note: 'Cargo', highValueUnit: true },
    ]);
});

if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
