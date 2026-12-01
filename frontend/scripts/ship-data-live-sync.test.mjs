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
 * Regression tests for the frames of the global `catalogue` room on the page `/ship-data`
 * (REQ-ADMIN-001, REQ-FE-015): a `catalogue` frame, which a ship type's or a manufacturer's
 * visibility change sends, re-renders the ship-type list on its page and the manufacturer table, a
 * `loaners` frame the ship-type list alone, the change waits behind the pill while the focus is in
 * the manufacturer table, and the manufacturer search applies again to the re-rendered table. The
 * page module runs with the real section seam and live-sync receiver in a vm context, over a fake
 * socket that delivers the frames, fake timers and a small fake DOM; the transport's swap is a
 * stand-in that renders the fragment the way the server does.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

let failures = 0;

/**
 * Runs one named case, recording rather than throwing so every case reports.
 *
 * @param {string} name the case
 * @param {() => Promise<void>} fn the case body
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

/**
 * The stand-ins of the modules that reach the network, the toasts or the delegated handlers; the
 * section seam, the live-sync receiver and the unsaved marks run as shipped.
 */
const STUBS = {
    ...UI_STUBS,
    '/js/kernel/autocomplete.js': 'function krtAutocomplete() {}',
    '/js/kernel/unsaved-changes.js': 'function resetUnsavedChanges() {}',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = { swap(opts) { return __page.swap(opts); } };',
        'const krtSessionGate = { redirect() {} };',
    ].join('\n'),
    '/js/kernel/event-delegation.js': 'const krtEvents = { on() {} };',
    '/js/catalogue/catalogue-list.js': 'function bindCatalogueList() {}',
};

/** One simple selector: a tag, an id, classes and attributes, each optional. */
const COMPOUND = /^([a-z]+)?((?:#[\w-]+|\.[\w-]+|\[[\w-]+(?:="[^"]*")?\])*)$/i;

/** One part of a simple selector. */
const PART = /#([\w-]+)|\.([\w-]+)|\[([\w-]+)(?:="([^"]*)")?\]/g;

/**
 * A fake element that answers the simple selectors the scripts use, alone or in a descendant chain.
 */
class FakeElement {
    /**
     * @param {string} tag the tag name
     * @param {Record<string, string>} [attributes] its attributes
     */
    constructor(tag, attributes = {}) {
        this.tagName = tag.toUpperCase();
        this.attributes = { ...attributes };
        this.children = [];
        this.parent = null;
        this.textContent = '';
        this.value = '';
        this.style = { display: '', setProperty() {} };
        this.listeners = {};
    }

    get id() {
        return this.attributes.id || '';
    }

    set id(value) {
        this.attributes.id = value;
    }

    setAttribute(name, value) {
        this.attributes[name] = String(value);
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

    /** @param {FakeElement} node the child to append */
    appendChild(node) {
        this.append(node);
        return node;
    }

    /** @param {...FakeElement} nodes the children that replace the present ones */
    replaceChildren(...nodes) {
        this.children.forEach((child) => {
            child.parent = null;
        });
        this.children = [];
        return this.append(...nodes);
    }

    remove() {
        if (this.parent) {
            this.parent.children = this.parent.children.filter((child) => child !== this);
            this.parent = null;
        }
    }

    contains(node) {
        for (let current = node; current; current = current.parent) {
            if (current === this) return true;
        }
        return false;
    }

    matches(selector) {
        const compound = COMPOUND.exec(selector);
        if (!compound) {
            throw new Error(`the fake DOM does not answer the selector ${selector}`);
        }
        if (compound[1] && compound[1].toUpperCase() !== this.tagName) {
            return false;
        }
        return Array.from(compound[2].matchAll(PART)).every(([, id, cls, attr, value]) => {
            if (id) return this.id === id;
            if (cls) return (this.getAttribute('class') || '').split(/\s+/).includes(cls);
            const actual = this.getAttribute(attr);
            return actual !== null && (value === undefined || actual === value);
        });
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

    getElementsByTagName(tag) {
        return this.descendants().filter((node) => node.tagName === tag.toUpperCase());
    }
}

/** The manufacturers the fake server knows, in the order it renders them. */
const MANUFACTURERS = ['Aegis Dynamics', 'Drake Interplanetary'];

/**
 * Renders the manufacturer table as the server does, with a toggle in every row.
 *
 * @returns {FakeElement} the table
 */
function manufacturerTable() {
    const head = new FakeElement('tr').append(new FakeElement('th'));
    const rows = MANUFACTURERS.map((name) => {
        const cell = new FakeElement('td');
        cell.textContent = name;
        return new FakeElement('tr', { 'data-testid': 'manufacturer-row' }).append(
            cell,
            new FakeElement('td').append(new FakeElement('button', { type: 'submit' })),
        );
    });
    return new FakeElement('table', { id: 'manufacturersTable' }).append(head, ...rows);
}

/** A fake socket the receiver subscribes through; a case delivers the relay's frames. */
class FakeSocket {
    constructor() {
        this.readyState = FakeSocket.CONNECTING;
        this.listeners = {};
        FakeSocket.last = this;
    }

    addEventListener(type, listener) {
        this.listeners[type] = listener;
    }

    send() {}

    open() {
        this.readyState = FakeSocket.OPEN;
        this.listeners.open({});
    }

    /** @param {object} frame the relay's message */
    deliver(frame) {
        this.listeners.message({ data: JSON.stringify(frame) });
    }
}
FakeSocket.CONNECTING = 0;
FakeSocket.OPEN = 1;

/**
 * Loads the page module over the ship-type list and the manufacturer table, joined to the
 * `catalogue` room.
 *
 * @param {string} search the page's query string
 */
function page(search = '') {
    const meta = new FakeElement('meta', {
        name: 'krt-live-sync-sections',
        'data-topic-class': 'CATALOGUE',
        content: 'catalogue,loaners',
    });
    const results = new FakeElement('div', { id: 'ship-types-results' });
    const manufacturers = new FakeElement('div', { id: 'manufacturers-results' }).append(
        manufacturerTable(),
    );
    const filter = new FakeElement('input', { id: 'filterManufacturers' });
    const body = new FakeElement('body').append(meta, results, filter, manufacturers);

    /** @type {Array<{ url: string, container: string, fragmentValue: string }>} */
    const swaps = [];
    /** @type {Array<{ fn: Function, live: boolean }>} */
    const timers = [];
    /** @type {Record<string, Function[]>} */
    const listeners = {};
    const document = {
        body,
        activeElement: body,
        addEventListener(type, listener) {
            (listeners[type] ??= []).push(listener);
        },
        dispatchEvent(event) {
            (listeners[event.type] ?? []).forEach((listener) => listener(event));
            return true;
        },
        querySelector: (selector) => body.querySelector(selector),
        querySelectorAll: (selector) => body.querySelectorAll(selector),
        getElementById: (id) => body.querySelector(`#${id}`),
        createElement: (tag) => new FakeElement(tag),
    };
    class CustomEvent {
        constructor(type, init = {}) {
            this.type = type;
            this.detail = init.detail;
        }
    }
    const math = Object.create(Math);
    math.random = () => 0;
    const context = {
        console,
        Math: math,
        WebSocket: FakeSocket,
        CustomEvent,
        document,
        location: { pathname: '/ship-data', search, protocol: 'https:', host: 'example.test' },
        shipDataI18n: {},
        shipDataConflict: {},
        shipDataResetUrl: '/ship-data/reset-fitted',
        setTimeout(fn) {
            const timer = { fn, live: true };
            timers.push(timer);
            return timer;
        },
        clearTimeout(timer) {
            if (timer) {
                timer.live = false;
            }
        },
        __page: {
            /**
             * Answers a swap the way the transport does: the fragment the server renders replaces
             * the container's content and the swap is announced.
             *
             * @param {{ url: string, container: string, fragmentValue: string }} opts the swap
             * @returns {Promise<boolean>} true
             */
            swap(opts) {
                swaps.push({
                    url: opts.url,
                    container: opts.container,
                    fragmentValue: opts.fragmentValue,
                });
                const container = body.querySelector(opts.container);
                if (opts.fragmentValue === 'manufacturers') {
                    container.replaceChildren(manufacturerTable());
                }
                document.dispatchEvent(new CustomEvent('krt:swapped', { detail: { container } }));
                return Promise.resolve(true);
            },
        },
    };
    context.window = context;
    vm.createContext(context);
    vm.runInContext(flattenModule('catalogue/ship-data.js', STUBS), context);
    FakeSocket.last.open();
    FakeSocket.last.deliver({ type: 'subscribed', topic: 'catalogue' });

    return {
        document,
        swaps,
        filter,
        manufacturers,
        /**
         * Delivers a `changed` frame of the `catalogue` room and runs the receiver's coalescing.
         *
         * @param {string[]} sections the changed sections
         */
        frame(sections) {
            FakeSocket.last.deliver({ type: 'changed', topic: 'catalogue', sections });
            timers
                .filter((timer) => timer.live)
                .forEach((timer) => {
                    timer.live = false;
                    timer.fn();
                });
        },
        /** @returns {FakeElement | null} the live-sync pill */
        pill: () => body.querySelector('#krt-livesync-pill'),
        /** @returns {Record<string, string>} each manufacturer row's display, by name */
        displays: () =>
            Object.fromEntries(
                manufacturers
                    .querySelectorAll('[data-testid="manufacturer-row"]')
                    .map((row) => [row.children[0].textContent, row.style.display]),
            ),
    };
}

await test('a catalogue frame re-renders the ship-type list on its page and the manufacturer table', async () => {
    const p = page('?query=Cut&page=1');

    p.frame(['catalogue']);

    assert.deepEqual(p.swaps, [
        {
            url: '/ship-data?query=Cut&page=1',
            container: '#ship-types-results',
            fragmentValue: 'results',
        },
        { url: '/ship-data', container: '#manufacturers-results', fragmentValue: 'manufacturers' },
    ]);
});

await test('a loaners frame re-renders the ship-type list alone', async () => {
    const p = page();

    p.frame(['loaners']);

    assert.deepEqual(p.swaps, [
        { url: '/ship-data', container: '#ship-types-results', fragmentValue: 'results' },
    ]);
});

await test('a catalogue frame waits behind the pill while the manufacturer table holds the focus', async () => {
    const p = page();
    p.document.activeElement = p.manufacturers.querySelector('button');

    p.frame(['catalogue']);

    assert.deepEqual(p.swaps, []);
    assert.notEqual(p.pill(), null);

    p.document.activeElement = p.document.body;
    p.pill().listeners.click();

    assert.deepEqual(
        p.swaps.map((swap) => swap.container),
        ['#ship-types-results', '#manufacturers-results'],
    );
});

await test('the manufacturer search applies again to the re-rendered table', async () => {
    const p = page();
    p.filter.value = 'drake';

    p.frame(['catalogue']);

    assert.deepEqual(p.displays(), {
        'Aegis Dynamics': 'none',
        'Drake Interplanetary': '',
    });
});

if (failures > 0) {
    console.error(`${failures} ship data live-sync test(s) failed`);
    process.exit(1);
}
