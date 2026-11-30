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
 * Regression tests for the page „Loaner-Matrix" (REQ-HANGAR-025, REQ-HANGAR-029): „Jetzt lesen"
 * names a read blocked by a running sync or import, a peer's change waits while a type picker
 * holds chips the administrator has not saved, and the messages keep a name's `$&` as written.
 * The modules run in a vm context over a small fake DOM; the section seam, the toasts and the
 * other tabs' modules are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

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

/** The stand-ins of the modules the page wires but these cases do not drive. */
const STUBS = {
    '/js/kernel/event-delegation.js': 'const krtEvents = { on() {} };',
    '/js/kernel/krt-fetch.js': 'const krtFetch = { getJson() { return Promise.resolve([]); } };',
    '/js/kernel/krt-html.js': 'function krtHtml() { return ""; }\nkrtHtml.set = () => {};',
    '/js/kernel/krt-searchable-select.js': 'function krtSearchableSelect() {}',
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showFrontendSuccessToast(m) { __page.successes.push(m); }',
    ].join('\n'),
    '/js/kernel/krt-page-sections.js': [
        'const krtPageSections = { create(cfg) { __page.config = cfg;',
        '  return { write(opts) { __page.writes.push(opts); return Promise.resolve({ ok: false }); },',
        '    refresh() {} }; } };',
    ].join('\n'),
    '/js/catalogue/loaner-texts.js': 'function initLoanerTexts() {}',
    '/js/catalogue/loaner-revision-apply.js': 'function initLoanerRevisionApply() {}',
    '/js/catalogue/loaner-revision-rollback.js': 'function initLoanerRevisionRollback() {}',
    '/js/catalogue/loaner-pairs.js': 'function initLoanerPairs() {}',
};

/** A fake element that answers `[attr]` and `[attr="value"]` selectors in a descendant chain. */
class FakeElement {
    /**
     * @param {Record<string, string>} [attributes] the attributes, `data-*` ones mirrored into
     *     `dataset`
     */
    constructor(attributes = {}) {
        this.attributes = {};
        this.dataset = {};
        this.children = [];
        this.parent = null;
        this.hidden = false;
        this.listeners = {};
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

    addEventListener(type, listener) {
        this.listeners[type] = listener;
    }

    /** @param {...FakeElement} nodes the children to append */
    append(...nodes) {
        nodes.forEach((node) => {
            node.parent = this;
            this.children.push(node);
        });
        return this;
    }

    remove() {
        this.parent.children = this.parent.children.filter((child) => child !== this);
        this.parent = null;
    }

    matches(selector) {
        const attribute = /^\[([\w-]+)(?:="([^"]*)")?\]$/.exec(selector);
        if (!attribute) return false;
        const value = this.getAttribute(attribute[1]);
        return value !== null && (attribute[2] === undefined || value === attribute[2]);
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
        const parts = selector.trim().split(/\s+/);
        const last = parts.pop();
        return this.descendants().filter((node) => {
            if (!node.matches(last)) return false;
            let scope = node.parent;
            for (let i = parts.length - 1; i >= 0; i -= 1) {
                while (scope && scope !== this && !scope.matches(parts[i])) scope = scope.parent;
                if (!scope || scope === this) return false;
                scope = scope.parent;
            }
            return true;
        });
    }

    querySelector(selector) {
        return this.querySelectorAll(selector)[0] || null;
    }
}

/**
 * Builds a type picker as the server renders it, with the chips it holds.
 *
 * @param {string[]} chosen the ship types the server rendered as chips
 * @returns {{ picker: FakeElement, chips: FakeElement }} the picker and its chip list
 */
function picker(chosen) {
    const chips = new FakeElement({
        'data-loaner-picker-chips': '',
        'data-chosen': chosen.join(' '),
    });
    chips.append(...chosen.map((id) => new FakeElement({ 'data-ship-type-id': id })));
    return { picker: new FakeElement({ 'data-loaner-picker': '' }).append(chips), chips };
}

/** Loads the page module with a „Jetzt lesen" button and returns what it recorded. */
function page() {
    const state = { errors: [], successes: [], writes: [], config: null };
    const button = new FakeElement({ id: 'loaner-read-now' });
    const document = {
        addEventListener() {},
        getElementById: (id) => (id === 'loaner-read-now' ? button : null),
        querySelectorAll: () => [],
    };
    const context = vm.createContext({
        __page: state,
        document,
        window: { location: { pathname: '/admin/loaner-matrix', search: '' } },
        LOANER_MATRIX_MSG: {
            readBusy: 'busy',
            readError: 'error',
            readNew: 'Neue Revision mit {0} Zeilen',
            refreshError: 'unreachable',
            pickerRemove: '{0} entfernen',
        },
    });
    vm.runInContext(flattenModule('catalogue/loaner-matrix.js', STUBS), context);
    button.listeners.click();
    return { state, context };
}

test('a read blocked by a running sync or import names it in the busy toast', () => {
    const { state } = page();
    assert.equal(state.writes.length, 1);
    const handled = state.writes[0].onConflict({ code: 'CATALOGUE_SYNC_RUNNING' });
    assert.notEqual(handled, false);
    assert.deepEqual(state.errors, ['busy']);
});

test('a peer change waits while an open picker holds chips nobody saved', () => {
    const { state } = page();
    const { picker: open, chips } = picker(['nautilus', 'polaris']);
    const section = new FakeElement({ id: 'loaner-texts' }).append(
        new FakeElement({ 'data-loaner-editor': '' }).append(open),
    );
    const busy = state.config.receiver.busyTest;
    assert.equal(busy('loaner-texts', section), false, 'an untouched picker lets it through');
    chips.children[1].remove();
    assert.equal(busy('loaner-texts', section), true, 'a removed chip holds it back');
});

test('a picker in a closed editor holds no peer change back', () => {
    const { state } = page();
    const { picker: closed, chips } = picker(['nautilus']);
    const editor = new FakeElement({ 'data-loaner-editor': '' }).append(closed);
    editor.hidden = true;
    chips.children[0].remove();
    const section = new FakeElement({ id: 'loaner-texts' }).append(editor);
    assert.equal(state.config.receiver.busyTest('loaner-texts', section), false);
});

test('a name with a replacement pattern stays as written in a message', () => {
    const { context } = page();
    const format = vm.runInContext('formatLoanerMessage', context);
    assert.equal(format('„{0}" gilt wieder, {1}', 'A$&B', 3), '„A$&B" gilt wieder, 3');
    assert.equal(format('{0} · {0}', 'x'), 'x · x');
});

if (failures > 0) {
    console.error(`${failures} loaner matrix test(s) failed`);
    process.exit(1);
}
