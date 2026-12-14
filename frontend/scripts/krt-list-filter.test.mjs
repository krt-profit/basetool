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
 * Regression tests for the kernel's list filter form, which „Meine Schiffe", the admin member hangar
 * and both tabs of the reputation page share (REQ-HANGAR-002, REQ-HANGAR-011, REQ-REP-006,
 * REQ-REP-007, REQ-FE-001): the search
 * filters a pause after the last keystroke, every other control at once, and the empty state's
 * action clears the form; each swaps the list in place with the address bar kept, never a
 * navigation.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-fetch.js': 'const krtFetch = { swap(opts) { __ui.swaps.push(opts); } };',
};

/** The list's own path, here the admin member hangar's. */
const LIST = '/admin/members/m-1/hangar';

/** The pause the search waits for, in milliseconds. */
const PAUSE = 300;

/** A form control with the properties the filter reads and resets. */
class FakeInput {
    /**
     * @param {string} type the input type
     * @param {string} name the control's name
     * @param {string} value the control's value
     * @param {string} [id] the control's id
     */
    constructor(type, name, value, id = '') {
        this.type = type;
        this.name = name;
        this.value = value;
        this.id = id;
        this.checked = false;
    }
}

/** A select of the filter form; its value is one of its options' values. */
class FakeSelect {
    /**
     * @param {string} name the control's name
     * @param {string[]} values the option values in order
     * @param {string} value the selected value
     */
    constructor(name, values, value) {
        this.type = 'select-one';
        this.name = name;
        this.options = values.map((v) => ({ value: v }));
        this.value = value;
        this.id = '';
    }
}

/** A filter form holding the toolbar's controls, which dispatches the events it is given. */
class FakeForm {
    /** @param {FakeInput[]} controls the form's controls */
    constructor(controls) {
        this.controls = controls;
        this.listeners = {};
    }

    addEventListener(type, fn) {
        (this.listeners[type] ||= []).push(fn);
    }

    querySelectorAll(selector) {
        if (selector === 'select') return this.controls.filter((c) => c instanceof FakeSelect);
        const type = /input\[type="(\w+)"\]/.exec(selector);
        return type ? this.controls.filter((c) => c.type === type[1]) : [];
    }

    fire(type, target) {
        const event = {
            target,
            defaultPrevented: false,
            preventDefault() {
                this.defaultPrevented = true;
            },
        };
        (this.listeners[type] || []).forEach((fn) => fn(event));
        return event;
    }
}

/** Collects a form's successful controls in order, as the browser's FormData does. */
class FakeFormData {
    /** @param {FakeForm} form the form */
    constructor(form) {
        this.pairs = form.controls
            .filter((c) => !['radio', 'checkbox'].includes(c.type) || c.checked)
            .map((c) => [c.name, c.value]);
    }

    entries() {
        return this.pairs[Symbol.iterator]();
    }
}

/** An element of the rendered list; the empty state's action answers its own selector. */
class FakeListElement {
    /**
     * @param {string | null} testid the element's test id
     * @param {string | null} href the link's address
     */
    constructor(testid, href) {
        this.testid = testid;
        this.href = href;
    }

    closest(selector) {
        return selector === `[data-testid="${this.testid}"]` ? this : null;
    }

    getAttribute(name) {
        return name === 'href' ? this.href : null;
    }
}

/**
 * Binds the filter over a fresh list toolbar: the search, the kind segment, the hidden-loaner
 * switch, a select with an „Alle" choice, one without, and the page size.
 *
 * @returns {object} the harness: the recorded swaps, the controls, the form, a click on the list
 *     and the clock
 */
function load() {
    const search = new FakeInput('search', 'search', '', 'member-hangar-ship-filter');
    const kinds = ['', 'SHIP', 'LOANER'].map((value) => new FakeInput('radio', 'kind', value));
    kinds[0].checked = true;
    const hidden = new FakeInput('checkbox', 'hidden', 'true');
    const faction = new FakeSelect('faction', ['', 'f-1', 'f-2'], '');
    const sort = new FakeSelect('sort', ['name', 'count'], 'name');
    const size = new FakeInput('hidden', 'size', '50');
    const form = new FakeForm([search, ...kinds, hidden, faction, sort, size]);
    const listListeners = [];
    const results = {
        addEventListener(type, fn) {
            if (type === 'click') listListeners.push(fn);
        },
        contains: (el) => el instanceof FakeListElement,
    };
    let now = 0;
    let nextId = 1;
    const timers = new Map();
    const ui = { swaps: [] };
    const context = vm.createContext({
        __ui: ui,
        URLSearchParams,
        FormData: FakeFormData,
        setTimeout(fn, ms) {
            const id = nextId++;
            timers.set(id, { fn, at: now + ms });
            return id;
        },
        clearTimeout(id) {
            timers.delete(id);
        },
    });
    vm.runInContext(flattenModule('kernel/krt-list-filter.js', STUBS), context);
    vm.runInContext(
        'bindListFilter',
        context,
    )({
        form,
        results,
        searchId: 'member-hangar-ship-filter',
        listPath: LIST,
    });
    /**
     * Moves the clock on, running every timer that falls due.
     *
     * @param {number} ms the milliseconds to pass
     */
    function advance(ms) {
        now += ms;
        for (const [id, timer] of [...timers]) {
            if (timer.at <= now) {
                timers.delete(id);
                timer.fn();
            }
        }
    }
    /**
     * Clicks an element of the list.
     *
     * @param {FakeListElement} target the clicked element
     * @returns {{ defaultPrevented: boolean }} the click
     */
    function click(target) {
        const event = {
            target,
            defaultPrevented: false,
            preventDefault() {
                this.defaultPrevented = true;
            },
        };
        listListeners.forEach((fn) => fn(event));
        return event;
    }
    /**
     * Types a term into the search box.
     *
     * @param {string} term the box's new value
     */
    function type(term) {
        search.value = term;
        form.fire('input', search);
    }
    return { ui, form, search, kinds, hidden, faction, sort, advance, click, type };
}

/**
 * Reads the swaps as their list addresses.
 *
 * @param {{ swaps: object[] }} ui the recorded transport
 * @returns {string[]} the swapped addresses in order
 */
function urls(ui) {
    return ui.swaps.map((s) => s.url);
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

test('the search waits for the pause, then swaps the list in place with every filter', () => {
    const h = load();
    h.kinds[0].checked = false;
    h.kinds[2].checked = true;
    h.type('Cutlass');
    h.advance(PAUSE - 1);
    assert.deepEqual(urls(h.ui), [], 'no swap within the pause');
    h.advance(1);
    assert.deepEqual(urls(h.ui), [`${LIST}?search=Cutlass&kind=LOANER&sort=name&size=50`]);
    assert.equal(h.ui.swaps[0].history, true, 'the address bar keeps the filter');
});

test('a keystroke within the pause restarts it, so one swap follows the last one', () => {
    const h = load();
    h.type('Cut');
    h.advance(PAUSE - 100);
    h.type('Cutlass');
    h.advance(PAUSE - 1);
    assert.deepEqual(urls(h.ui), []);
    h.advance(1);
    assert.deepEqual(urls(h.ui), [`${LIST}?search=Cutlass&sort=name&size=50`]);
});

test('another control filters at once and takes the pending search with it', () => {
    const h = load();
    h.type('Cutlass');
    h.kinds[0].checked = false;
    h.kinds[1].checked = true;
    h.form.fire('change', h.kinds[1]);
    assert.deepEqual(urls(h.ui), [`${LIST}?search=Cutlass&kind=SHIP&sort=name&size=50`]);
    h.advance(PAUSE);
    assert.equal(h.ui.swaps.length, 1, 'the pending pause is dropped');
});

test("the search box's own change event does not filter a second time", () => {
    const h = load();
    h.form.fire('change', h.search);
    assert.deepEqual(urls(h.ui), []);
});

test('submitting the form filters at once and never navigates', () => {
    const h = load();
    h.search.value = 'Polaris';
    const submit = h.form.fire('submit', null);
    assert.equal(submit.defaultPrevented, true);
    assert.deepEqual(urls(h.ui), [`${LIST}?search=Polaris&sort=name&size=50`]);
});

test("the empty state's action clears every control and swaps its own address in place", () => {
    const h = load();
    h.search.value = 'Nothing';
    h.kinds[0].checked = false;
    h.kinds[2].checked = true;
    h.hidden.checked = true;
    h.faction.value = 'f-2';
    h.sort.value = 'count';
    const click = h.click(new FakeListElement('empty-state-action', `${LIST}?size=50`));
    assert.equal(click.defaultPrevented, true, 'the link does not navigate');
    assert.equal(h.search.value, '');
    assert.deepEqual(
        h.kinds.map((k) => k.checked),
        [true, false, false],
        'the kind is back on „Alle"',
    );
    assert.equal(h.hidden.checked, false);
    assert.equal(h.faction.value, '', 'a select with an „Alle" choice is back on it');
    assert.equal(h.sort.value, 'count', 'a select without one keeps its choice');
    assert.deepEqual(urls(h.ui), [`${LIST}?size=50`]);
});

test('a click elsewhere in the list is left to its own handler', () => {
    const h = load();
    const click = h.click(new FakeListElement('member-hangar-edit', null));
    assert.equal(click.defaultPrevented, false);
    assert.deepEqual(urls(h.ui), []);
});

if (failures > 0) {
    console.error(`${failures} case(s) failed`);
    process.exit(1);
}
