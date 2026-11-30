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
 * Regression tests for the tab „Paare" of the page „Loaner-Matrix" (REQ-HANGAR-038,
 * REQ-HANGAR-040): a pair's setting is written only by a press on a segment, never while the
 * keyboard moves through the control, and the list of granting types moves with ↑/↓, Home and End
 * as one tab stop whose selection the address bar keeps. The module runs in a vm context over a
 * small fake DOM; the transport, the toasts and the delegated handlers are recording stand-ins.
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

/** The stand-ins of the modules that reach the network, the toasts or the delegated handlers. */
const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[`${type}:${name}`] = handler; } };',
    '/js/kernel/krt-fetch.js': 'const krtFetch = { getJson() { return Promise.resolve([]); } };',
    '/js/kernel/krt-searchable-select.js': 'function krtSearchableSelect() {}',
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showFrontendSuccessToast(m) { __page.successes.push(m); }',
    ].join('\n'),
};

/** The base of every fake element, so the module's `instanceof HTMLElement` checks hold. */
class HTMLElement {}

/**
 * A fake element that answers the simple selectors the module uses: `[attr]`, `[attr="value"]`
 * and a tag name, alone or in a descendant chain.
 */
class FakeElement extends HTMLElement {
    /**
     * @param {string} tag the tag name
     * @param {Record<string, string>} [attributes] the attributes, `data-*` ones mirrored into
     *     `dataset`
     */
    constructor(tag, attributes = {}) {
        super();
        this.tagName = tag.toUpperCase();
        this.attributes = {};
        this.dataset = {};
        this.children = [];
        this.parent = null;
        this.hidden = false;
        this.tabIndex = -1;
        this.focused = false;
        const classes = new Set();
        this.classList = {
            toggle(name, on) {
                if (on) classes.add(name);
                else classes.delete(name);
            },
            contains: (name) => classes.has(name),
        };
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

    focus() {
        this.focused = true;
    }

    matches(selector) {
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
 * Builds the tab „Paare" with two granting types; the first holds one pair of the article set to
 * „Automatisch" and one own entry set to „Gewähren".
 *
 * @param {string} [search] the page's query string
 */
function page(search = '') {
    const root = new FakeElement('div');
    const panel = new FakeElement('section', { 'data-loaner-pairs-panel': '' });
    const list = new FakeElement('div', { 'data-loaner-pairs-types': '', role: 'tablist' });
    const types = ['kraken', 'idris'].map(
        (id) =>
            new FakeElement('button', {
                'data-trigger': 'loaner-pairs-select',
                'data-granting-id': id,
                role: 'tab',
            }),
    );
    list.append(...types);
    const details = ['kraken', 'idris'].map(
        (id) =>
            new FakeElement('section', { 'data-loaner-pairs-detail': '', 'data-granting-id': id }),
    );
    /**
     * @param {string} loaner the loaner type id
     * @param {string} source the pair's source
     * @param {string} setting the pair's setting
     */
    const pair = (loaner, source, setting) => {
        const row = new FakeElement('tr', {
            'data-loaner-pair': '',
            'data-ship-type-id': 'kraken',
            'data-loaner-type-id': loaner,
            'data-version': '3',
            'data-source': source,
            'data-pair-label': `Kraken → ${loaner}`,
        });
        const group = new FakeElement('div', { role: 'group' });
        ['AUTOMATIC', 'GRANT', 'DO_NOT_GRANT'].forEach((value) =>
            group.append(
                new FakeElement('button', {
                    'data-trigger': 'loaner-pair-setting',
                    'data-value': value,
                    'aria-pressed': String(value === setting),
                }),
            ),
        );
        return row.append(group);
    };
    details[0].append(
        pair('polaris', 'ARTICLE', 'AUTOMATIC'),
        pair('carrack', 'OWN_ENTRY', 'GRANT'),
    );
    panel.append(list, ...details);
    root.append(panel);

    const state = { handlers: {}, errors: [], successes: [], writes: [], url: null };
    /** @type {Record<string, Function[]>} */
    const listeners = {};
    const document = {
        addEventListener(type, listener) {
            (listeners[type] ??= []).push(listener);
        },
        querySelectorAll: (selector) => root.querySelectorAll(selector),
        querySelector: (selector) => root.querySelector(selector),
    };
    const window = {
        location: { href: `https://basetool.test/admin/loaner-matrix/pairs${search}`, search },
        history: {
            state: null,
            replaceState(_state, _title, url) {
                state.url = url;
            },
        },
    };
    const context = vm.createContext({
        __page: state,
        document,
        window,
        HTMLElement,
        URL,
        URLSearchParams,
        LOANER_MATRIX_MSG: {
            pairSaved: '{0}: {1}',
            pairSettingGRANT: 'gewährt',
            pairCovered: 'covered',
            pairError: 'error',
            pairPickFirst: 'pick',
            pairLabel: '{0} → {1}',
        },
        LOANER_MATRIX_CONFLICT: {},
    });
    vm.runInContext(flattenModule('catalogue/loaner-pairs.js', STUBS), context);
    const sections = {
        write(opts) {
            state.writes.push(opts);
            return Promise.resolve({ ok: true });
        },
        refresh() {},
    };
    vm.runInContext('initLoanerPairs', context)(sections);

    /**
     * Fires a document event at a target, as the browser bubbles it to the document listeners.
     *
     * @param {string} type the event type
     * @param {FakeElement} target the event's target
     * @param {Record<string, unknown>} [extra] further event properties
     * @returns {{ defaultPrevented: boolean }} the event
     */
    const fire = (type, target, extra = {}) => {
        const event = {
            type,
            target,
            defaultPrevented: false,
            preventDefault() {
                event.defaultPrevented = true;
            },
            ...extra,
        };
        (listeners[type] ?? []).forEach((listener) => listener(event));
        return event;
    };
    /** @param {FakeElement} element the element a press activates, as a click does */
    const press = (element) => {
        const name = element.getAttribute('data-trigger');
        const handler = state.handlers[`click:${name}`];
        if (handler) handler(element, { type: 'click', target: element });
    };
    const segment = (loaner, value) =>
        root
            .querySelectorAll(`[data-loaner-type-id="${loaner}"]`)[0]
            .querySelectorAll(`[data-value="${value}"]`)[0];
    return { state, types, details, fire, press, segment };
}

test('moving through a setting with the arrow keys writes nothing', () => {
    const p = page();
    const automatic = p.segment('polaris', 'AUTOMATIC');
    ['ArrowRight', 'ArrowRight', 'ArrowLeft', 'End', 'Home'].forEach((key) => {
        p.fire('keydown', automatic, { key });
    });
    p.fire('change', automatic);
    assert.equal(p.state.writes.length, 0);
});

test('a press on another segment writes that setting once', () => {
    const p = page();
    p.press(p.segment('polaris', 'DO_NOT_GRANT'));
    assert.equal(p.state.writes.length, 1);
    assert.deepEqual(JSON.parse(JSON.stringify(p.state.writes[0].payload)), {
        shipTypeId: 'kraken',
        loanerTypeId: 'polaris',
        setting: 'DO_NOT_GRANT',
        version: 3,
    });
});

test('a press on the segment already set writes nothing', () => {
    const p = page();
    p.press(p.segment('carrack', 'GRANT'));
    assert.equal(p.state.writes.length, 0);
});

test('„Gewähren" on a pair the article grants is refused without a write', () => {
    const p = page();
    p.press(p.segment('polaris', 'GRANT'));
    assert.equal(p.state.writes.length, 0);
    assert.deepEqual(p.state.errors, ['covered']);
});

test('the list of granting types is one tab stop on the selected row', () => {
    const p = page();
    assert.deepEqual(
        p.types.map((row) => row.tabIndex),
        [0, -1],
    );
    assert.equal(p.types[0].getAttribute('aria-selected'), 'true');
    assert.deepEqual(
        p.details.map((detail) => detail.hidden),
        [false, true],
    );
});

test('↓ selects the next granting type, focuses it and keeps it in the address bar', () => {
    const p = page();
    const event = p.fire('keydown', p.types[0], { key: 'ArrowDown' });
    assert.equal(event.defaultPrevented, true);
    assert.equal(p.types[1].getAttribute('aria-selected'), 'true');
    assert.equal(p.types[1].focused, true);
    assert.deepEqual(
        p.types.map((row) => row.tabIndex),
        [-1, 0],
    );
    assert.deepEqual(
        p.details.map((detail) => detail.hidden),
        [true, false],
    );
    assert.equal(p.state.url, '/admin/loaner-matrix/pairs?type=idris');
});

test('Home and End jump to the first and the last granting type', () => {
    const p = page();
    p.fire('keydown', p.types[0], { key: 'End' });
    assert.equal(p.types[1].getAttribute('aria-selected'), 'true');
    p.fire('keydown', p.types[1], { key: 'Home' });
    assert.equal(p.types[0].getAttribute('aria-selected'), 'true');
});

test('a link to a granting type opens the tab on it', () => {
    const p = page('?type=idris');
    assert.equal(p.types[1].getAttribute('aria-selected'), 'true');
    assert.deepEqual(
        p.details.map((detail) => detail.hidden),
        [true, false],
    );
});

if (failures > 0) {
    console.error(`${failures} loaner pairs test(s) failed`);
    process.exit(1);
}
