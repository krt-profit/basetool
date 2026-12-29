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
 * administrator's own visibility toggle writes through the section seam and re-renders the list or
 * the table after the success, so the frame it causes does not wait behind the pill. The page module
 * runs with the real section seam and live-sync receiver in a vm context, over a fake socket that
 * delivers the frames, fake timers and a small fake DOM; the transport's swap is a stand-in that
 * renders the fragment the way the server does and moves the focus of a removed element to the body,
 * as a browser does, and its write a stand-in that records the request.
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
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast() {}',
        'function showFrontendSuccessToast(m) { __page.successes.push(m); }',
        'function showKrtConfirm() { return Promise.resolve(true); }',
    ].join('\n'),
    '/js/kernel/autocomplete.js': 'function krtAutocomplete() {}',
    '/js/kernel/unsaved-changes.js': 'function resetUnsavedChanges() {}',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = {',
        '  swap(opts, canApply) { return __page.swap(opts, canApply); },',
        '  write(opts) { return __page.write(opts); },',
        '};',
        'const krtSessionGate = { redirect() {} };',
    ].join('\n'),
    '/js/kernel/event-delegation.js': 'const krtEvents = { on() {} };',
    '/js/catalogue/catalogue-list.js': 'function bindCatalogueList() {}',
};

/** One simple selector: a tag, an id, classes and attributes, each optional. */
const COMPOUND = /^([a-z]+)?((?:#[\w-]+|\.[\w-]+|\[[\w-]+(?:="[^"]*")?\])*)$/i;

/** A simple selector that leaves out what matches another one. */
const EXCEPT = /^(.+):not\((.+)\)$/;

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

    get classList() {
        return {
            contains: (name) => (this.getAttribute('class') || '').split(/\s+/).includes(name),
        };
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

    closest(selector) {
        for (let current = this; current; current = current.parent) {
            if (current.matches(selector)) return current;
        }
        return null;
    }

    contains(node) {
        for (let current = node; current; current = current.parent) {
            if (current === this) return true;
        }
        return false;
    }

    matches(selector) {
        const except = EXCEPT.exec(selector);
        if (except) return this.matches(except[1]) && !this.matches(except[2]);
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
const MANUFACTURERS = [
    { id: 'aegis-id', name: 'Aegis Dynamics' },
    { id: 'drake-id', name: 'Drake Interplanetary' },
];

/** The ship types the fake server lists on the page, in the order it renders them. */
const SHIP_TYPES = [
    { id: 'cutlass-id', name: 'Cutlass Black' },
    { id: 'polaris-id', name: 'Polaris' },
];

/**
 * Renders the visibility toggle of a shown entry as the server does: its next press hides it.
 *
 * @param {string} action the toggle's endpoint
 * @returns {FakeElement} the toggle's form
 */
function visibilityToggle(action) {
    const hidden = new FakeElement('input', { type: 'hidden', name: 'hidden' });
    hidden.value = 'true';
    return new FakeElement('form', {
        action,
        method: 'post',
        class: 'js-visibility-toggle m-0',
    }).append(hidden, new FakeElement('button', { type: 'submit' }));
}

/**
 * Renders a table as the server does, a name cell and a visibility toggle in every row.
 *
 * @param {string} id the table's id
 * @param {string} rowTestId the rows' `data-testid`
 * @param {Array<{ id: string, name: string }>} entries the entries the table lists
 * @param {string} endpoint the path segment of the entries' toggles below `/ship-data`
 * @returns {FakeElement} the table
 */
function toggleTable(id, rowTestId, entries, endpoint) {
    const head = new FakeElement('tr').append(new FakeElement('th'));
    const rows = entries.map((entry) => {
        const cell = new FakeElement('td');
        cell.textContent = entry.name;
        return new FakeElement('tr', { 'data-testid': rowTestId }).append(
            cell,
            new FakeElement('td').append(
                visibilityToggle(`/ship-data/${endpoint}/${entry.id}/visibility`),
            ),
        );
    });
    return new FakeElement('table', { id }).append(head, ...rows);
}

/** @returns {FakeElement} the manufacturer table as the server renders it */
function manufacturerTable() {
    return toggleTable('manufacturersTable', 'manufacturer-row', MANUFACTURERS, 'manufacturers');
}

/** @returns {FakeElement} the ship-type list's table as the server renders it */
function shipTypeTable() {
    return toggleTable('shipTypesTable', 'ship-type-row', SHIP_TYPES, 'ship-types');
}

/** A fake socket the receiver subscribes through; a case delivers the relay's frames. */
class FakeSocket {
    constructor() {
        this.readyState = FakeSocket.CONNECTING;
        this.listeners = {};
        this.sent = [];
        FakeSocket.last = this;
    }

    addEventListener(type, listener) {
        this.listeners[type] = listener;
    }

    /** @param {string} data the frame the page sends to the relay */
    send(data) {
        this.sent.push(JSON.parse(data));
    }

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
    const results = new FakeElement('div', { id: 'ship-types-results' }).append(shipTypeTable());
    const manufacturers = new FakeElement('div', { id: 'manufacturers-results' }).append(
        manufacturerTable(),
    );
    const filter = new FakeElement('input', { id: 'filterManufacturers' });
    const body = new FakeElement('body').append(meta, results, filter, manufacturers);

    /** @type {Array<{ url: string, container: string, fragmentValue: string }>} */
    const swaps = [];
    /** @type {Set<string>} the containers whose reads fail */
    const failing = new Set();
    /** @type {object[]} */
    const writes = [];
    /** @type {string[]} */
    const successes = [];
    /** The answer of the transport's write, a 204 unless a case refuses it. */
    const write = { answer: { ok: true, status: 204, body: null } };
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
        shipDataI18n: { saved: 'Gespeichert.', toggleError: 'toggle error' },
        shipDataConflict: { title: 'conflict' },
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
            successes,
            /**
             * Answers a swap the way the transport does: the fragment the server renders replaces
             * the container's content, the focus of a removed element falls back to the body and
             * the swap is announced.
             *
             * @param {{ url: string, container: string, fragmentValue: string }} opts the swap
             * @returns {Promise<boolean>} whether the read reached the page
             */
            swap(opts, canApply) {
                if (failing.has(opts.container)) return Promise.resolve(false);
                if (opts.fragmentValue === 'manufacturers') document.beforeManufacturers?.();
                if (canApply && !canApply()) return Promise.resolve(false);
                swaps.push({
                    url: opts.url,
                    container: opts.container,
                    fragmentValue: opts.fragmentValue,
                });
                const container = body.querySelector(opts.container);
                container.replaceChildren(
                    opts.fragmentValue === 'manufacturers' ? manufacturerTable() : shipTypeTable(),
                );
                if (!body.contains(document.activeElement)) {
                    document.activeElement = body;
                }
                document.dispatchEvent(new CustomEvent('krt:swapped', { detail: { container } }));
                return Promise.resolve(true);
            },
            /**
             * Records a write and answers it.
             *
             * @param {object} opts the write
             * @returns {Promise<object>} the configured answer
             */
            write(opts) {
                writes.push(opts);
                return Promise.resolve(write.answer);
            },
        },
    };
    context.window = context;
    vm.createContext(context);
    vm.runInContext(flattenModule('catalogue/ship-data.js', STUBS), context);
    FakeSocket.last.open();
    FakeSocket.last.deliver({ type: 'subscribed', topic: 'catalogue', missed: false });

    /** @param {string[]} sections the changed sections of the catalogue room */
    const announce = (sections) =>
        FakeSocket.last.deliver({ type: 'changed', topic: 'catalogue', sections });
    const flush = () => {
        timers
            .filter((timer) => timer.live)
            .forEach((timer) => {
                timer.live = false;
                timer.fn();
            });
    };

    return {
        announce,
        flush,
        failing,
        document,
        swaps,
        writes,
        successes,
        write,
        filter,
        manufacturers,
        /**
         * @param {string} endpoint the path segment of the toggle below `/ship-data`
         * @param {string} id the entry's id
         * @returns {FakeElement} the entry's visibility toggle as the page shows it now
         */
        toggle: (endpoint, id) =>
            body.querySelector(`form[action="/ship-data/${endpoint}/${id}/visibility"]`),
        /**
         * Submits a form the way a press on its button does, with the button focused.
         *
         * @param {FakeElement} form the form
         */
        submit(form) {
            document.activeElement = form.querySelector('button');
            document.dispatchEvent({ type: 'submit', target: form, preventDefault() {} });
        },
        /** @returns {object[]} the `changed` frames the page sent to its peers */
        changedFrames: () => FakeSocket.last.sent.filter((frame) => frame.type === 'changed'),
        /**
         * Delivers a `changed` frame of the `catalogue` room and runs the receiver's coalescing.
         *
         * @param {string[]} sections the changed sections
         */
        frame(sections) {
            announce(sections);
            flush();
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

await test('focus acquired during a manufacturer read defers its response', async () => {
    const p = page();
    p.document.beforeManufacturers = () => {
        p.document.activeElement = p.manufacturers.querySelector('button');
    };
    p.frame(['catalogue']);
    assert.deepEqual(
        p.swaps.map((swap) => swap.container),
        ['#ship-types-results'],
    );
    assert.notEqual(p.pill(), null);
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

/** Lets the write's answer and the swaps after it reach the page. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

await test('a ship-type toggle leaves a pending manufacturer change and its search intact', async () => {
    const p = page('?query=Cut&page=1');
    p.filter.value = 'drake';
    p.announce(['catalogue']);
    p.submit(p.toggle('ship-types', 'cutlass-id'));
    await settle();
    p.flush();

    assert.deepEqual(p.displays(), { 'Aegis Dynamics': 'none', 'Drake Interplanetary': '' });
    assert.deepEqual(
        p.swaps.map((swap) => swap.container),
        ['#ship-types-results', '#manufacturers-results'],
    );
    assert.equal(p.pill(), null);
});

await test('a focused manufacturer still waits when a local ship-type refresh finishes', async () => {
    const p = page();
    p.submit(p.toggle('ship-types', 'cutlass-id'));
    p.frame(['catalogue']);
    const button = p.manufacturers.querySelector('button');
    p.document.activeElement = button;
    await settle();

    assert.equal(p.document.activeElement, button);
    assert.notEqual(p.pill(), null);
    p.document.activeElement = p.document.body;
    p.pill().listeners.click();
    assert.deepEqual(
        p.swaps.map((swap) => swap.container),
        ['#ship-types-results', '#manufacturers-results'],
    );
    assert.equal(p.pill(), null);
});

await test('a failed local read keeps both deferred catalogue updates', async () => {
    const p = page();
    p.failing.add('#ship-types-results');
    p.submit(p.toggle('ship-types', 'cutlass-id'));
    p.frame(['catalogue']);
    p.document.activeElement = p.document.body;
    await settle();
    assert.deepEqual(p.swaps, []);
    assert.notEqual(p.pill(), null);

    p.failing.clear();
    p.pill().listeners.click();
    assert.deepEqual(
        p.swaps.map((swap) => swap.container),
        ['#ship-types-results', '#manufacturers-results'],
    );
    assert.equal(p.pill(), null);
});

await test("a manufacturer's visibility toggle writes through the seam and re-renders the manufacturer table", async () => {
    const p = page('?query=Cut&page=1');
    const form = p.toggle('manufacturers', 'aegis-id');

    p.submit(form);
    await settle();

    assert.equal(p.writes.length, 1);
    const [write] = p.writes;
    assert.equal(write.method, 'POST');
    assert.equal(write.url, '/ship-data/manufacturers/aegis-id/visibility?hidden=true');
    assert.ok(write.submitter === form.querySelector('button'));
    assert.equal(write.toast, false, 'the page toasts the saved toggle itself');
    assert.equal(write.errorMessage, 'toggle error');
    assert.equal(write.conflict.title, 'conflict');
    assert.deepEqual(p.successes, ['Gespeichert.']);
    assert.deepEqual(p.swaps, [
        { url: '/ship-data', container: '#manufacturers-results', fragmentValue: 'manufacturers' },
    ]);
    assert.deepEqual(p.changedFrames(), [], 'the backend announces the change to the peers');
});

await test("a ship type's visibility toggle writes through the seam and re-renders the list on its page", async () => {
    const p = page('?query=Cut&page=1');

    p.submit(p.toggle('ship-types', 'polaris-id'));
    await settle();

    assert.deepEqual(
        p.writes.map((write) => write.url),
        ['/ship-data/ship-types/polaris-id/visibility?hidden=true'],
    );
    assert.deepEqual(p.successes, ['Gespeichert.']);
    assert.deepEqual(p.swaps, [
        {
            url: '/ship-data?query=Cut&page=1',
            container: '#ship-types-results',
            fragmentValue: 'results',
        },
    ]);
    assert.deepEqual(p.changedFrames(), [], 'the backend announces the change to the peers');
});

for (const [where, endpoint, id] of [
    ['manufacturer table', 'manufacturers', 'drake-id'],
    ['ship-type list', 'ship-types', 'cutlass-id'],
]) {
    await test(`an early catalogue frame survives a focused toggle in the ${where}`, async () => {
        const p = page();
        p.submit(p.toggle(endpoint, id));
        p.frame(['catalogue']);
        assert.deepEqual(p.swaps, []);
        assert.notEqual(p.pill(), null);
        await settle();
        p.flush();

        assert.deepEqual(p.swaps.map((swap) => swap.container).sort(), [
            '#manufacturers-results',
            '#ship-types-results',
        ]);
        assert.equal(p.pill(), null);
    });

    await test(`the catalogue frame of an own toggle in the ${where} does not wait behind the pill`, async () => {
        const p = page();
        p.submit(p.toggle(endpoint, id));
        await settle();
        p.swaps.length = 0;

        p.frame(['catalogue']);

        assert.equal(p.pill(), null);
        assert.deepEqual(
            p.swaps.map((swap) => swap.container),
            ['#ship-types-results', '#manufacturers-results'],
        );
    });
}

await test('a refused toggle neither toasts nor re-renders', async () => {
    const p = page();
    p.write.answer = { ok: false, status: 409, body: null };

    p.submit(p.toggle('manufacturers', 'aegis-id'));
    await settle();

    assert.deepEqual(p.successes, []);
    assert.deepEqual(p.swaps, []);
});

if (failures > 0) {
    console.error(`${failures} ship data live-sync test(s) failed`);
    process.exit(1);
}
