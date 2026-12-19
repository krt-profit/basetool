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
 * Regression tests for the reputation page's tab „Org-Einheit" (REQ-REP-007): the minimum standing
 * offers the chosen scope's ladder and is disabled without a scope, „+ n weitere" opens and folds a
 * row's other holders, and a re-rendered list keeps an opened row open, follows a scope the empty
 * state's reset cleared, and refreshes the filter chips and the filter badge. The page module runs
 * in a vm context over a small fake DOM; the section seam, the list filter and the filter chips and
 * panel are stand-ins that record what the page hands them.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-page-sections.js':
        'const krtPageSections = { create(opts) { __page.sections = opts; return {}; } };',
    '/js/kernel/krt-list-filter.js': 'function bindListFilter(opts) { __page.filter = opts; }',
    '/js/kernel/krt-filter-chips.js':
        'const krtFilterChips = { refresh(root) { __page.chips.push(root); } };',
    '/js/kernel/krt-filter-panel.js':
        'const krtFilterPanel = { refresh(id) { __page.panels.push(id); } };',
};

/** The ladders of the two scopes the filter offers, lowest standing first. */
const LADDERS = { security: ['neutral', 'liked', 'trusted'], hauling: ['neutral', 'trusted'] };

/** An element of the fake DOM that answers the few selectors the page uses by name. */
class FakeElement {
    /**
     * @param {string[]} [selectors] the selectors `closest` finds it by
     * @param {Record<string, string>} [attributes] its attributes
     */
    constructor(selectors = [], attributes = {}) {
        this.selectors = new Set(selectors);
        this.attributes = { ...attributes };
        this.dataset = {};
        this.hidden = false;
        this.textContent = '';
        this.parent = null;
        this.listeners = {};
    }

    getAttribute(name) {
        return name in this.attributes ? this.attributes[name] : null;
    }

    setAttribute(name, value) {
        this.attributes[name] = String(value);
    }

    addEventListener(type, listener) {
        (this.listeners[type] ||= []).push(listener);
    }

    /**
     * Dispatches an event to the element's own listeners.
     *
     * @param {string} type the event type
     * @param {FakeElement} [target] the event's target
     */
    fire(type, target = this) {
        (this.listeners[type] || []).forEach((listener) => listener({ target }));
    }

    closest(selector) {
        for (let node = this; node; node = node.parent) {
            if (node.selectors.has(selector)) return node;
        }
        return null;
    }

    contains(node) {
        for (let current = node; current; current = current.parent) {
            if (current === this) return true;
        }
        return false;
    }
}

/** A button of the fake DOM, so the page's `instanceof HTMLButtonElement` holds. */
class FakeButton extends FakeElement {}

/** The minimum-standing select: its options are values, and appending a fragment adds its own. */
class FakeSelect extends FakeElement {
    /** @param {string[]} values the option values */
    constructor(values) {
        super();
        this.values = [...values];
        this.value = '';
        this.disabled = false;
    }

    get options() {
        const values = this.values;
        return {
            get length() {
                return values.length;
            },
            set length(n) {
                values.length = n;
            },
        };
    }

    /** @param {{ values: string[] }} fragment the cloned ladder */
    append(fragment) {
        this.values.push(...fragment.values);
    }
}

/**
 * Loads the page over a list with one row of six holders, the first four shown.
 *
 * @returns {object} the harness: the page's records, the controls, the list, a swap and a click
 */
function load() {
    const byId = new Map();
    const documentListeners = {};
    const page = { sections: null, filter: null, chips: [], panels: [] };

    const form = new FakeElement();
    form.querySelector = (selector) => {
        const match = /^template\[data-ladder-for="([^"]+)"\]$/.exec(selector);
        const ladder = match ? LADDERS[match[1]] : undefined;
        return ladder ? { content: { cloneNode: () => ({ values: [...ladder] }) } } : null;
    };
    const scope = new FakeElement();
    scope.value = '';
    const min = new FakeSelect(['']);
    min.disabled = true;
    min.dataset.ladderFor = '';
    const hint = new FakeElement();
    const results = new FakeElement();
    results.dataset = {
        liveSyncTopic: 'reputation-units',
        listUrl: '/reputation/unit',
        less: 'Weniger anzeigen',
    };
    results.toggles = [];
    results.querySelectorAll = () => results.toggles;
    [
        ['reputation-unit-results', results],
        ['reputation-unit-filter-form', form],
        ['reputation-unit-scope', scope],
        ['reputation-unit-min', min],
        ['reputation-unit-min-hint', hint],
    ].forEach(([id, element]) => byId.set(id, element));

    /**
     * Renders the list the way the server does: one standing line with its „+ 2 weitere" toggle
     * and the hidden chip line of the other holders.
     *
     * @returns {{ toggle: FakeButton, more: FakeElement }} the line's toggle and its hidden chips
     */
    function render() {
        const row = new FakeElement(['[data-standing-id]']);
        row.dataset = { factionId: 'crusader', scopeId: 'security', standingId: 'trusted' };
        row.parent = results;
        const toggle = new FakeButton(['button.chip-more[aria-controls]'], {
            'aria-controls': 'reputation-unit-more-crusader-trusted',
            'aria-expanded': 'false',
        });
        toggle.dataset = { more: '+ 2 weitere' };
        toggle.textContent = '+ 2 weitere';
        toggle.parent = row;
        const more = new FakeElement();
        more.hidden = true;
        byId.set('reputation-unit-more-crusader-trusted', more);
        results.toggles = [toggle];
        return { toggle, more };
    }

    const context = vm.createContext({
        __page: page,
        HTMLElement: FakeElement,
        HTMLButtonElement: FakeButton,
        CSS: { escape: (value) => value },
        location: { pathname: '/reputation/unit', search: '' },
        document: {
            getElementById: (id) => byId.get(id) || null,
            addEventListener(type, listener) {
                (documentListeners[type] ||= []).push(listener);
            },
        },
    });
    let rendered = render();
    vm.runInContext(flattenModule('reputation/reputation-unit.js', STUBS), context);

    return {
        page,
        form,
        scope,
        min,
        hint,
        get toggle() {
            return rendered.toggle;
        },
        get more() {
            return rendered.more;
        },
        /** Clicks the row's „+ n weitere" toggle. */
        click() {
            results.fire('click', rendered.toggle);
        },
        /** Re-renders the list in place, as a filter or a peer's change does. */
        swap() {
            rendered = render();
            (documentListeners['krt:swapped'] || []).forEach((listener) =>
                listener({ detail: { container: results } }),
            );
        },
        /**
         * Chooses a scope in the scope filter.
         *
         * @param {string} value the scope's id, empty for „Alle"
         */
        chooseScope(value) {
            scope.value = value;
            scope.fire('change');
        },
    };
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

test('the page joins the global unit room and binds the list filter to its search', () => {
    const h = load();
    assert.equal(h.page.sections.topicClass, 'REPUTATION_UNITS');
    assert.deepEqual(Object.keys(h.page.sections.sections), ['standings']);
    assert.equal(h.page.sections.topic, 'reputation-units');
    assert.equal(h.page.filter.searchId, 'reputation-unit-search');
    assert.equal(h.page.filter.listPath, '/reputation/unit');
});

test('a chosen scope offers its ladder as the minimum; „Alle" disables the minimum again', () => {
    const h = load();
    h.chooseScope('security');
    assert.deepEqual(h.min.values, ['', 'neutral', 'liked', 'trusted']);
    assert.equal(h.min.disabled, false);
    assert.equal(h.min.value, '');
    assert.equal(h.hint.hidden, true, 'the hint is gone once a scope is chosen');

    h.min.value = 'liked';
    h.chooseScope('hauling');
    assert.deepEqual(h.min.values, ['', 'neutral', 'trusted']);
    assert.equal(h.min.value, '', 'another scope starts the minimum over');

    h.chooseScope('');
    assert.deepEqual(h.min.values, ['']);
    assert.equal(h.min.disabled, true);
    assert.equal(h.hint.hidden, false);
});

test('„+ n weitere" opens the other holders and „Weniger anzeigen" folds them', () => {
    const h = load();
    h.click();
    assert.equal(h.more.hidden, false);
    assert.equal(h.toggle.getAttribute('aria-expanded'), 'true');
    assert.equal(h.toggle.textContent, 'Weniger anzeigen');

    h.click();
    assert.equal(h.more.hidden, true);
    assert.equal(h.toggle.getAttribute('aria-expanded'), 'false');
    assert.equal(h.toggle.textContent, '+ 2 weitere');
});

test('a re-rendered list keeps an opened row open and refreshes the chips and the badge', () => {
    const h = load();
    h.click();
    h.swap();
    assert.equal(h.more.hidden, false, 'the new row of other holders is open');
    assert.equal(h.toggle.getAttribute('aria-expanded'), 'true');
    assert.deepEqual(h.page.chips, [h.form]);
    assert.deepEqual(h.page.panels, ['reputation-unit-filter-panel']);

    h.click();
    h.swap();
    assert.equal(h.more.hidden, true, 'a folded row stays folded');
});

test("a re-render after the empty state's reset follows the cleared scope", () => {
    const h = load();
    h.chooseScope('security');
    h.scope.value = '';
    h.swap();
    assert.deepEqual(h.min.values, ['']);
    assert.equal(h.min.disabled, true);

    h.chooseScope('hauling');
    h.swap();
    assert.deepEqual(
        h.min.values,
        ['', 'neutral', 'trusted'],
        'an unchanged scope keeps its ladder',
    );
});

if (failures > 0) {
    console.error(`${failures} case(s) failed`);
    process.exit(1);
}
