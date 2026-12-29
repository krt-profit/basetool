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
 * Regression tests for the concept-ship override of the page `/ship-data` (REQ-P4K-081): a press
 * on a segment posts the state with the override's counter, a saved one toasts and re-renders the
 * list, and the concept rows an administrator opened stay open across every swap of the list. The
 * module runs in a vm context over a small fake DOM; the section seam, the toasts and the delegated
 * handlers are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

let failures = 0;

/**
 * Runs one named async case, recording rather than throwing so every case reports.
 *
 * @param {string} name the case
 * @param {() => void | Promise<void>} fn the case body
 */
async function test(name, fn) {
    try {
        await fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/** The stand-ins of the modules that reach the network, the toasts or the delegated handlers. */
const STUBS = {
    '/js/kernel/autocomplete.js': 'function krtAutocomplete() {}',
    '/js/kernel/toast.js': 'function showFrontendSuccessToast(m) { __page.successes.push(m); }',
    '/js/kernel/unsaved-changes.js': 'function resetUnsavedChanges() {}',
    '/js/kernel/krt-modal.js': 'const krtModal = { close() {} };',
    '/js/kernel/krt-fetch.js': 'const krtFetch = {};',
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[`${type}:${name}`] = handler; } };',
    '/js/kernel/krt-hooks.js': 'const krtHooks = {};',
    '/js/kernel/krt-page-sections.js': [
        'const krtPageSections = { create({sections}) { return { sections,',
        '  write(opts) { __page.writes.push(opts); return Promise.resolve(__page.answer); },',
        '  async refresh(key, opts) { __page.refreshes.push([key, opts]); return [true]; },',
        '}; } };',
    ].join('\n'),
    '/js/catalogue/catalogue-list.js': 'function bindCatalogueList() {}',
};

/** The page's message bootstrap, as `ship-data.html` renders it. */
const I18N = {
    saved: 'Gespeichert.',
    conceptError: 'concept error',
    'conceptSaved.AUTOMATIC': '{0}: Die Quellen entscheiden.',
    'conceptSaved.CONCEPT_SHIP': '{0}: als Konzeptschiff festgelegt.',
    'conceptSaved.FLIGHT_READY': '{0}: als flugbereit festgelegt.',
};

/** The page's conflict-dialog bootstrap; the module hands it to the write unchanged. */
const CONFLICT = { title: 'conflict' };

/**
 * A fake element that answers the simple selectors the module uses: `#id`, `.class`, `[attr]` and
 * `[attr="value"]`.
 */
class FakeElement {
    /**
     * @param {string} tag the tag name
     * @param {Record<string, string>} [attributes] the attributes, `data-*` ones mirrored into
     *     `dataset`
     */
    constructor(tag, attributes = {}) {
        this.tagName = tag.toUpperCase();
        this.attributes = {};
        this.dataset = {};
        this.children = [];
        this.parent = null;
        this.hidden = false;
        Object.entries(attributes).forEach(([name, value]) => this.setAttribute(name, value));
    }

    setAttribute(name, value) {
        this.attributes[name] = String(value);
        if (name.startsWith('data-')) {
            const key = name.slice(5).replace(/-([a-z])/g, (_, c) => c.toUpperCase());
            this.dataset[key] = String(value);
        }
    }

    getAttribute(name) {
        return name in this.attributes ? this.attributes[name] : null;
    }

    /** @param {...FakeElement} nodes the children to append */
    append(...nodes) {
        nodes.forEach((node) => {
            node.parent = this;
            this.children.push(node);
        });
        return this;
    }

    /** @param {...FakeElement} nodes the children that replace the current ones */
    replaceChildren(...nodes) {
        this.children = [];
        return this.append(...nodes);
    }

    matches(selector) {
        if (selector.startsWith('#')) return this.getAttribute('id') === selector.slice(1);
        if (selector.startsWith('.')) {
            return (this.getAttribute('class') || '').split(/\s+/).includes(selector.slice(1));
        }
        const attribute = /^\[([\w-]+)(?:="([^"]*)")?\]$/.exec(selector);
        if (attribute) {
            const value = this.getAttribute(attribute[1]);
            return value !== null && (attribute[2] === undefined || value === attribute[2]);
        }
        return this.tagName === selector.toUpperCase();
    }

    closest(selector) {
        for (let node = this; node; node = node.parent) {
            if (node.matches(selector)) return node;
        }
        return null;
    }

    descendants() {
        return this.children.flatMap((child) => [child, ...child.descendants()]);
    }

    querySelectorAll(selector) {
        return this.descendants().filter((node) => node.matches(selector));
    }

    querySelector(selector) {
        return this.querySelectorAll(selector)[0] || null;
    }
}

/**
 * Renders one ship type's two table rows as `ship-data.html` does for an administrator: the name
 * row with the chevron, and the hidden concept row with the override's segmented control.
 *
 * @param {{ id: string, name: string, version: number, state: string }} type the ship type
 * @returns {FakeElement[]} the name row and the concept row
 */
function shipTypeRows({ id, name, version, state }) {
    const rowId = `sd-concept-${id}`;
    const nameRow = new FakeElement('tr').append(
        new FakeElement('button', {
            'data-trigger': 'shipdata-concept-toggle',
            'aria-expanded': 'false',
            'aria-controls': rowId,
        }),
    );
    const setting = new FakeElement('div', {
        class: 'sd-concept__setting',
        'data-ship-type-id': id,
        'data-version': String(version),
        'data-ship-type-name': name,
    });
    ['AUTOMATIC', 'CONCEPT_SHIP', 'FLIGHT_READY'].forEach((value) =>
        setting.append(
            new FakeElement('button', {
                'data-trigger': 'shipdata-concept-setting',
                'data-value': value,
                'aria-pressed': String(value === state),
            }),
        ),
    );
    const conceptRow = new FakeElement('tr', { id: rowId, class: 'detail-row sd-concept' });
    conceptRow.hidden = true;
    return [nameRow, conceptRow.append(setting)];
}

/** The two ship types the list shows. */
const TYPES = [
    { id: 'polaris-id', name: 'Polaris', version: 4, state: 'AUTOMATIC' },
    { id: 'idris-id', name: 'Idris-P', version: 0, state: 'FLIGHT_READY' },
];

/** Loads the module over the list of {@link TYPES} and returns the page's handles. */
function page() {
    const results = new FakeElement('div', { id: 'ship-types-results' });
    const root = new FakeElement('main').append(results);
    results.append(...TYPES.flatMap(shipTypeRows));

    const state = {
        handlers: {},
        successes: [],
        writes: [],
        refreshes: [],
        answer: { ok: true },
    };
    /** @type {Record<string, Function[]>} */
    const listeners = {};
    const document = {
        addEventListener(type, listener) {
            (listeners[type] ??= []).push(listener);
        },
        querySelector: (selector) => root.querySelector(selector),
        querySelectorAll: (selector) => root.querySelectorAll(selector),
        getElementById: (id) => root.querySelector(`#${id}`),
    };
    const context = vm.createContext({
        __page: state,
        document,
        window: { location: { pathname: '/ship-data', search: '' } },
        shipDataI18n: I18N,
        shipDataConflict: CONFLICT,
        shipDataResetUrl: '/ship-data/reset-fitted',
    });
    vm.runInContext(flattenModule('catalogue/ship-data.js', STUBS), context);

    /** @param {FakeElement} element the element a press activates, as a click does */
    const press = (element) => {
        state.handlers[`click:${element.getAttribute('data-trigger')}`](element);
    };
    /**
     * @param {string} id the ship type's id
     * @param {string} value the segment's state
     */
    const segment = (id, value) =>
        root.querySelector(`#sd-concept-${id}`).querySelector(`[data-value="${value}"]`);
    /** @param {string} id the ship type's id */
    const toggle = (id) => root.querySelector(`[aria-controls="sd-concept-${id}"]`);
    /** @param {string} id the ship type's id */
    const conceptRow = (id) => root.querySelector(`#sd-concept-${id}`);
    /**
     * Swaps the list for freshly rendered rows, as paging, search or a peer's change does, and
     * announces the swap the way the transport does.
     */
    const swapList = () => {
        results.replaceChildren(...TYPES.flatMap(shipTypeRows));
        (listeners['krt:swapped'] ?? []).forEach((listener) =>
            listener({ type: 'krt:swapped', detail: { container: results } }),
        );
    };
    return { state, press, segment, toggle, conceptRow, swapList };
}

/** Lets the write's answer reach the module. */
const settle = () => new Promise((resolve) => setTimeout(resolve, 0));

await test('a press on another segment posts that state with the override counter', async () => {
    const p = page();
    p.press(p.segment('polaris-id', 'CONCEPT_SHIP'));
    assert.equal(p.state.writes.length, 1);
    const [write] = p.state.writes;
    assert.equal(write.method, 'POST');
    assert.equal(write.url, '/ship-data/ship-types/polaris-id/concept-override');
    assert.deepEqual(JSON.parse(JSON.stringify(write.payload)), {
        state: 'CONCEPT_SHIP',
        version: 4,
    });
    assert.equal(write.submitter, p.segment('polaris-id', 'CONCEPT_SHIP'));
    assert.equal(write.toast, false, 'the module toasts the saved state itself');
    assert.equal(write.errorMessage, 'concept error');
    assert.equal(write.conflict, CONFLICT, 'a stale counter opens the conflict confirm');
});

await test('a press on the segment already set writes nothing', async () => {
    const p = page();
    p.press(p.segment('idris-id', 'FLIGHT_READY'));
    assert.equal(p.state.writes.length, 0);
});

await test('a saved override toasts its state for the ship and re-renders the list', async () => {
    const p = page();
    p.press(p.segment('idris-id', 'AUTOMATIC'));
    await settle();
    assert.deepEqual(p.state.successes, ['Idris-P: Die Quellen entscheiden.']);
    assert.deepEqual(JSON.parse(JSON.stringify(p.state.refreshes)), [
        [['catalogue', 'loaners'], { broadcast: false }],
    ]);
});

await test('a refused override shows no success and leaves the list as it is', async () => {
    const p = page();
    p.state.answer = { ok: false };
    p.press(p.segment('polaris-id', 'FLIGHT_READY'));
    await settle();
    assert.deepEqual(p.state.successes, []);
    assert.deepEqual(p.state.refreshes, []);
});

await test('a concept row opened before a swap of the list is open again after it', async () => {
    const p = page();
    p.press(p.toggle('polaris-id'));
    assert.equal(p.conceptRow('polaris-id').hidden, false);
    p.swapList();
    assert.equal(p.conceptRow('polaris-id').hidden, false);
    assert.equal(p.toggle('polaris-id').getAttribute('aria-expanded'), 'true');
    assert.equal(p.conceptRow('idris-id').hidden, true, 'an unopened row stays closed');
});

await test('a concept row closed again before a swap stays closed after it', async () => {
    const p = page();
    p.press(p.toggle('polaris-id'));
    p.press(p.toggle('polaris-id'));
    p.swapList();
    assert.equal(p.conceptRow('polaris-id').hidden, true);
    assert.equal(p.toggle('polaris-id').getAttribute('aria-expanded'), 'false');
});

if (failures > 0) {
    console.error(`${failures} ship data concept test(s) failed`);
    process.exit(1);
}
