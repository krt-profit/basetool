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
 * Regression tests for the live-sync socket's re-subscribe of topics denied as indeterminate, for
 * rooms with several listeners, for the receiver's signal sections (REQ-FE-015, ADR-0094) and for the sections an edited, unsaved form
 * holds back (REQ-FE-024): the script is run in a vm context with a fake WebSocket, fake timers and
 * a fake page.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const SOURCE = flattenModule('kernel/krt-live-sync.js', {
    ...UI_STUBS,
    '/js/kernel/krt-maintenance.js':
        'const krtMaintenance = { entered: 0, enter() { this.entered += 1; }, observe() { return false; }, isActive() { return false; }, isMaintenanceResponse() { return false; } };',
});

/** Builds a fresh script context with a controllable socket, clock, random source and page. */
function harness(randomValue = 0.5, page = {}) {
    const sockets = [];
    const timers = [];
    class FakeSocket {
        constructor(url) {
            this.url = url;
            this.readyState = 0;
            this.sent = [];
            this.listeners = {};
            sockets.push(this);
        }
        addEventListener(type, fn) {
            this.listeners[type] = fn;
        }
        send(data) {
            this.sent.push(JSON.parse(data));
        }
        fire(type, ev) {
            this.listeners[type](ev);
        }
        open() {
            this.readyState = FakeSocket.OPEN;
            this.fire('open', {});
        }
        message(obj) {
            this.fire('message', { data: JSON.stringify(obj) });
        }
        close(code) {
            this.readyState = 3;
            this.fire('close', { code });
        }
    }
    FakeSocket.OPEN = 1;
    FakeSocket.CONNECTING = 0;
    const math = Object.create(Math);
    math.random = () => randomValue;
    const context = {
        Math: math,
        WebSocket: FakeSocket,
        CustomEvent: class {
            constructor(type, init) {
                this.type = type;
                this.detail = init && init.detail;
            }
        },
        document: Object.assign(
            { querySelector: () => null, querySelectorAll: () => [], addEventListener() {} },
            page,
        ),
        console,
        getComputedStyle: () => ({ display: 'flex' }),
        addEventListener() {},
    };
    context.window = context;
    context.location = { protocol: 'https:', host: 'example.test' };
    context.window.location = context.location;
    context.setTimeout = (fn, ms) => {
        const timer = { fn, ms, live: true };
        timers.push(timer);
        return timer;
    };
    context.clearTimeout = (timer) => {
        if (timer) {
            timer.live = false;
        }
    };
    vm.createContext(context);
    vm.runInContext(SOURCE, context);
    return {
        sync: context.krtLiveSync,
        document: context.document,
        marks: { mark: context.markUnsaved, clear: context.clearUnsaved },
        maintenance: vm.runInContext('krtMaintenance', context),
        sockets,
        live: () => timers.filter((t) => t.live),
        fire(timer) {
            timer.live = false;
            timer.fn();
        },
    };
}

const indeterminate = (topic) => ({ type: 'denied', topic, reason: 'indeterminate' });

test('an indeterminate deny schedules a jittered re-subscribe and re-sends it', () => {
    const h = harness();
    h.sync.subscribe('operation:1', {});
    const ws = h.sockets[0];
    ws.open();
    ws.sent.length = 0;
    ws.message(indeterminate('operation:1'));

    const pending = h.live();
    assert.equal(pending.length, 1);
    assert.ok(pending[0].ms >= 1000 && pending[0].ms <= 31000, `delay ${pending[0].ms}`);
    assert.equal(ws.sent.length, 0);
    h.fire(pending[0]);
    assert.deepEqual(ws.sent, [{ type: 'subscribe', topic: 'operation:1', first: true }]);
});

test('a fallback-first room carries the flag on every subscribe frame it sends', () => {
    const h = harness();
    h.sync.subscribe('bank:1', {}, { fallbackFirst: true });
    const first = h.sockets[0];
    first.open();
    assert.deepEqual(first.sent, [
        { type: 'subscribe', topic: 'bank:1', first: true, fallbackFirst: true },
    ]);

    first.sent.length = 0;
    first.message(indeterminate('bank:1'));
    h.fire(h.live()[0]);
    assert.deepEqual(first.sent, [
        { type: 'subscribe', topic: 'bank:1', first: true, fallbackFirst: true },
    ]);

    first.close(1006);
    h.fire(h.live()[0]);
    const second = h.sockets[1];
    second.open();
    assert.deepEqual(second.sent, [
        { type: 'subscribe', topic: 'bank:1', first: true, fallbackFirst: true },
    ]);
});

test('a close for a restart (1012) raises the maintenance banner and still reconnects', () => {
    const h = harness();
    h.sync.subscribe('bank:1', {});
    const first = h.sockets[0];
    first.open();

    first.close(1012);

    assert.equal(h.maintenance.entered, 1);
    assert.equal(h.live().length, 1, 'the reconnect stays scheduled');
});

test('an ordinary drop (1006) leaves the maintenance banner alone', () => {
    const h = harness();
    h.sync.subscribe('bank:1', {});
    const first = h.sockets[0];
    first.open();

    first.close(1006);

    assert.equal(h.maintenance.entered, 0);
});

test('a room without the option sends the plain subscribe frame', () => {
    const h = harness();
    h.sync.subscribe('bank:1', {});
    const ws = h.sockets[0];
    ws.open();
    assert.deepEqual(ws.sent, [{ type: 'subscribe', topic: 'bank:1', first: true }]);
});

test('re-subscribe attempts are bounded and then the topic stays denied', () => {
    const h = harness(1);
    h.sync.subscribe('operation:1', {});
    const ws = h.sockets[0];
    ws.open();
    let attempts = 0;
    let last = 0;
    for (let i = 0; i < 20; i += 1) {
        ws.message(indeterminate('operation:1'));
        const pending = h.live();
        if (pending.length === 0) {
            break;
        }
        assert.ok(pending[0].ms >= last || pending[0].ms === 31000, 'delay grows to its ceiling');
        last = pending[0].ms;
        attempts += 1;
        h.fire(pending[0]);
    }
    assert.equal(attempts, 5);
    assert.equal(h.live().length, 0);
});

test('an authorization deny is terminal and schedules nothing', () => {
    const h = harness();
    h.sync.subscribe('operation:1', {});
    const ws = h.sockets[0];
    ws.open();
    ws.message({ type: 'denied', topic: 'operation:1', reason: 'authz' });

    assert.equal(h.live().length, 0);
});

test('a successful subscribe resets the attempt budget and cancels a pending retry', () => {
    const h = harness();
    h.sync.subscribe('operation:1', {});
    const ws = h.sockets[0];
    ws.open();
    for (let i = 0; i < 3; i += 1) {
        ws.message(indeterminate('operation:1'));
        h.fire(h.live()[0]);
    }
    ws.message({ type: 'subscribed', topic: 'operation:1', missed: false });
    assert.equal(h.live().length, 0);
    for (let i = 0; i < 5; i += 1) {
        ws.message(indeterminate('operation:1'));
        assert.equal(h.live().length, 1, `attempt ${i + 1} still scheduled`);
        h.fire(h.live()[0]);
    }
});

test('a socket close cancels the pending retry and the reconnect starts a fresh budget', () => {
    const h = harness();
    h.sync.subscribe('operation:1', {});
    const first = h.sockets[0];
    first.open();
    for (let i = 0; i < 5; i += 1) {
        first.message(indeterminate('operation:1'));
        h.fire(h.live()[0]);
    }
    first.message(indeterminate('operation:1'));
    assert.equal(h.live().length, 0);

    first.close(1006);
    const reconnect = h.live();
    assert.equal(reconnect.length, 1);
    h.fire(reconnect[0]);
    const second = h.sockets[1];
    second.open();
    assert.deepEqual(second.sent, [{ type: 'subscribe', topic: 'operation:1', first: true }]);
    second.message(indeterminate('operation:1'));
    assert.equal(h.live().length, 1);
});

test('a retry does nothing once the topic was unsubscribed', () => {
    const h = harness();
    const handle = h.sync.subscribe('operation:1', {});
    const ws = h.sockets[0];
    ws.open();
    ws.message(indeterminate('operation:1'));
    const timer = h.live()[0];
    handle.unsubscribe();
    ws.sent.length = 0;
    if (timer.live) {
        h.fire(timer);
    }
    assert.equal(ws.sent.length, 0);
});

/**
 * Joins a room and records what the listener hears.
 *
 * @param {object} sync the script's API
 * @param {string} topic the room
 * @returns {{heard: string[], unsubscribe(): void}} the calls by name and the way out
 */
function listener(sync, topic) {
    const heard = [];
    const { unsubscribe } = sync.subscribe(topic, {
        onSubscribed: () => heard.push('subscribed'),
        onResync: () => heard.push('resync'),
        onChanged: (sections) => heard.push(`changed ${sections}`),
        onPresence: (sections) => heard.push(`presence ${Object.keys(sections)}`),
        onDenied: () => heard.push('denied'),
    });
    return { heard, unsubscribe };
}

/** Joins one room with two listeners on an open, acknowledged socket. */
function sharedRoom() {
    const h = harness();
    const first = listener(h.sync, 'order:1');
    const second = listener(h.sync, 'order:1');
    const ws = h.sockets[0];
    ws.open();
    ws.message({ type: 'subscribed', topic: 'order:1', missed: false });
    return { h, ws, first, second };
}

test('two listeners of one room share a subscribe frame and both hear it', () => {
    const { ws, first, second } = sharedRoom();
    ws.message({ type: 'changed', topic: 'order:1', sections: ['money'] });

    assert.deepEqual(ws.sent, [{ type: 'subscribe', topic: 'order:1', first: true }]);
    assert.deepEqual(first.heard, ['subscribed', 'changed money']);
    assert.deepEqual(second.heard, first.heard);
});

test('a listener that leaves a shared room leaves the other one in it', () => {
    const { h, ws, first, second } = sharedRoom();
    first.unsubscribe();
    first.unsubscribe();
    ws.message({ type: 'changed', topic: 'order:1', sections: ['money'] });

    assert.deepEqual(first.heard, ['subscribed']);
    assert.deepEqual(second.heard, ['subscribed', 'changed money']);
    assert.deepEqual(Array.from(h.sync.subscribedTopics()), ['order:1']);
});

test('the last listener that leaves frees the room', () => {
    const { h, ws, first, second } = sharedRoom();
    first.unsubscribe();
    second.unsubscribe();
    assert.deepEqual(Array.from(h.sync.subscribedTopics()), []);

    ws.sent.length = 0;
    const third = listener(h.sync, 'order:1');
    first.unsubscribe();
    assert.deepEqual(ws.sent, [{ type: 'subscribe', topic: 'order:1', first: true }]);
    ws.message({ type: 'subscribed', topic: 'order:1', missed: false });
    assert.deepEqual(third.heard, ['subscribed']);
});

test('a resync and a denial reach every listener of a room', () => {
    const { h, ws, first, second } = sharedRoom();
    ws.close(1006);
    h.fire(h.live()[0]);
    const next = h.sockets[1];
    next.open();
    next.message({ type: 'subscribed', topic: 'order:1' });
    next.message({ type: 'denied', topic: 'order:1', reason: 'authz' });

    assert.deepEqual(first.heard, ['subscribed', 'subscribed', 'resync', 'denied']);
    assert.deepEqual(second.heard, first.heard);
});

test('a listener that joins an acknowledged room learns its state without a frame', async () => {
    const { h, ws, first } = sharedRoom();
    ws.message({ type: 'presence', topic: 'order:1', sections: { money: [] } });
    ws.sent.length = 0;
    const late = listener(h.sync, 'order:1');
    const gone = listener(h.sync, 'order:1');
    gone.unsubscribe();
    assert.deepEqual(late.heard, [], 'not before the subscription is handed out');
    await null;

    assert.deepEqual(late.heard, ['subscribed', 'resync', 'presence money']);
    assert.deepEqual(gone.heard, []);
    assert.deepEqual(ws.sent, []);
    assert.deepEqual(first.heard, ['subscribed', 'presence money']);
});

const INSTANCE = '0123456789abcdef';

/**
 * Names a mark of the running server instance.
 *
 * @param {number} ticks its ticks
 * @returns {string} the mark
 */
const at = (ticks) => `${INSTANCE}.${ticks}`;

/**
 * A page whose head carries a mark, with parts that carry their own.
 *
 * @param {string | null} mark the page's mark
 * @param {Record<string, string | null>} [parts] the marks of the parts by selector, null for a part
 *     that came with the page
 * @returns {object} the fake document parts
 */
function markedPage(mark, parts = {}) {
    const meta = mark ? { getAttribute: () => mark } : null;
    const part = (own) => ({ closest: () => (own ? { getAttribute: () => own } : null) });
    return {
        querySelector: (sel) => (sel === 'meta[name="krt-live-sync-mark"]' ? meta : null),
        querySelectorAll: (sel) => (sel in parts ? [part(parts[sel])] : []),
    };
}

/**
 * Joins a room on a marked page and answers the subscribe.
 *
 * @param {object} answer the fields of the relay's answer beside type and topic
 * @returns {object} the harness, the socket and the first listener
 */
function markedRoom(answer) {
    const h = harness(0.5, markedPage(at(100)));
    const first = listener(h.sync, 'order:1');
    const ws = h.sockets[0];
    ws.open();
    ws.message({ type: 'subscribed', topic: 'order:1', ...answer });
    return { h, ws, first };
}

test('the first join names the mark of the page and reads again only when a change was missed', () => {
    const current = markedRoom({ missed: false, mark: at(500) });
    assert.deepEqual(current.ws.sent, [
        { type: 'subscribe', topic: 'order:1', first: true, since: at(100) },
    ]);
    assert.deepEqual(current.first.heard, ['subscribed']);

    const missed = markedRoom({ missed: true, mark: at(500) });
    assert.deepEqual(missed.first.heard, ['subscribed', 'resync']);
});

test('a related order refreshes its preview on a gap and on a change, not on every join', () => {
    const h = harness(0.5, markedPage(at(100)));
    const source = flattenModule('joborder/orders-money-preview.js', {
        '/js/kernel/krt-fetch.js': '',
        '/js/kernel/krt-live-sync.js': '',
        '/js/kernel/krt-number-format.js': 'function separatorsFor() { return {}; }',
        '/js/joborder/joborder-hooks.js': '',
    });
    const bind = vm.runInNewContext(`${source}\nbindMoneyPeer()`, {
        document: { documentElement: { lang: 'en' } },
        krtLiveSync: h.sync,
    });
    const reads = [];
    bind('1', (changed) => reads.push(changed));
    const ws = h.sockets[0];
    ws.open();
    ws.message({ type: 'subscribed', topic: 'order:1', missed: false, mark: at(200) });
    assert.deepEqual(reads, []);
    ws.message({ type: 'changed', topic: 'order:1', sections: ['money'], mark: at(300) });
    assert.deepEqual(reads, [true]);
    bind('2', (changed) => reads.push(changed));
    ws.message({ type: 'subscribed', topic: 'order:2', missed: true, mark: at(400) });
    assert.deepEqual(reads, [true, false]);
});

test('an answer that does not say whether a change was missed counts as missed', () => {
    const { first } = markedRoom({});

    assert.deepEqual(first.heard, ['subscribed', 'resync']);
});

test('a first join without a mark says that it is one', () => {
    const h = harness(0.5, markedPage(null));
    listener(h.sync, 'order:1');
    h.sockets[0].open();

    assert.deepEqual(h.sockets[0].sent, [{ type: 'subscribe', topic: 'order:1', first: true }]);
});

test('a join after a lost connection names no mark and reads again once', () => {
    const { h, ws, first } = markedRoom({ missed: false, mark: at(500) });
    ws.close(1006);
    h.fire(h.live()[0]);
    const next = h.sockets[1];
    next.open();
    next.message({ type: 'subscribed', topic: 'order:1', missed: true, mark: at(900) });

    assert.deepEqual(next.sent, [{ type: 'subscribe', topic: 'order:1' }]);
    assert.deepEqual(first.heard, ['subscribed', 'subscribed', 'resync']);
});

test('a first join whose connection broke before the answer still names its mark', () => {
    const h = harness(0.5, markedPage(at(100)));
    listener(h.sync, 'order:1');
    h.sockets[0].open();
    h.sockets[0].close(1006);
    h.fire(h.live()[0]);
    h.sockets[1].open();

    assert.deepEqual(h.sockets[1].sent, [
        { type: 'subscribe', topic: 'order:1', first: true, since: at(100) },
    ]);
});

test('listeners that share a first join name the oldest state among them', () => {
    const h = harness(0.5, markedPage(at(100)));
    h.sync.subscribe('order:1', {}, { since: at(300) });
    h.sync.subscribe('order:1', {}, { since: at(200) });
    h.sockets[0].open();

    assert.deepEqual(h.sockets[0].sent, [
        { type: 'subscribe', topic: 'order:1', first: true, since: at(200) },
    ]);
});

test('a listener of another server instance leaves the shared join without a mark', () => {
    const h = harness(0.5, markedPage(at(100)));
    h.sync.subscribe('order:1', {});
    h.sync.subscribe('order:1', {}, { since: 'fedcba9876543210.50' });
    h.sockets[0].open();

    assert.deepEqual(h.sockets[0].sent, [{ type: 'subscribe', topic: 'order:1', first: true }]);
});

test('a late listener reads again when its state is older than the last change', async () => {
    const { h, ws } = markedRoom({ missed: false, mark: at(500) });
    ws.message({ type: 'changed', topic: 'order:1', sections: ['money'], mark: at(700) });
    const join = (since) => {
        const heard = [];
        h.sync.subscribe('order:1', { onResync: () => heard.push('resync') }, { since });
        return heard;
    };
    const older = join(at(699));
    const newer = join(at(700));
    const unknown = join(null);
    await null;

    assert.deepEqual(older, ['resync']);
    assert.deepEqual(newer, []);
    assert.deepEqual(unknown, ['resync']);
});

test('a late listener with the state the room was joined for reads nothing', async () => {
    const { h } = markedRoom({ missed: false, mark: at(500) });
    const late = listener(h.sync, 'order:1');
    await null;

    assert.deepEqual(late.heard, ['subscribed']);
});

test('a change heard before the answer is not read twice', () => {
    const h = harness(0.5, markedPage(at(100)));
    const first = listener(h.sync, 'order:1');
    const ws = h.sockets[0];
    ws.open();
    ws.message({ type: 'changed', topic: 'order:1', sections: ['money'], mark: at(400) });
    const late = listener(h.sync, 'order:1');
    const current = [];
    h.sync.subscribe('order:1', { onResync: () => current.push('resync') }, { since: at(400) });
    ws.message({ type: 'subscribed', topic: 'order:1', missed: false, mark: at(399) });

    assert.deepEqual(first.heard, ['changed money', 'subscribed']);
    assert.deepEqual(late.heard, ['subscribed', 'resync']);
    assert.deepEqual(current, []);
});

test('a receiver names the oldest mark of its own parts, not the page’s', () => {
    const page = markedPage(at(100), { '#crew': at(400), '#stock': at(300) });
    const h = harness(0.5, page);
    h.sync.createReceiver({
        topic: 'order:1',
        sections: { crew: '#crew', stock: '#stock', absent: '#absent' },
    });
    h.sockets[0].open();

    assert.equal(h.sockets[0].sent[0].since, at(300));
});

test('a receiver with a part that came with the page names the page’s mark', () => {
    const h = harness(0.5, markedPage(at(100), { '#crew': at(400), '#stock': null }));
    h.sync.createReceiver({ topic: 'order:1', sections: { crew: '#crew', stock: '#stock' } });
    h.sockets[0].open();

    assert.equal(h.sockets[0].sent[0].since, at(100));
});

test('a reader that always fails and joins its room anew reads once per announced change', () => {
    const h = harness(0.5, {
        ...markedPage(at(100)),
        querySelector: (sel) => (sel === '#crew' ? fakeContainer() : null),
        getElementById: () => null,
    });
    let reads = 0;
    const receiver = h.sync.createReceiver({
        topic: 'order:1',
        sections: { crew: { container: '#crew', refreshWhileModalOpen: true } },
        refresh() {
            reads += 1;
            receiver.retarget('order:1');
        },
    });
    const ws = h.sockets[0];
    ws.open();
    let answered = 0;
    const settle = () => {
        for (let round = 0; round < 10; round += 1) {
            for (; answered < ws.sent.length; answered += 1) {
                ws.message({ type: 'subscribed', topic: 'order:1', missed: true, mark: at(500) });
            }
            h.live().forEach((timer) => h.fire(timer));
        }
    };
    settle();
    assert.equal(reads, 1);

    ws.message({ type: 'changed', topic: 'order:1', sections: ['crew'], mark: at(600) });
    settle();
    assert.equal(reads, 2);
    assert.equal(ws.sent.length, 1);
});

/**
 * A form that keeps its attributes, so the unsaved mark can be set and cleared on it.
 *
 * @param {object[]} [controls] the nodes inside the form
 * @returns {{hasAttribute(name: string): boolean, setAttribute(name: string): void,
 *     removeAttribute(name: string): void, contains(node: object): boolean}} the fake form
 */
function fakeForm(controls = []) {
    const attributes = new Set();
    return {
        hasAttribute: (name) => attributes.has(name),
        setAttribute: (name) => attributes.add(name),
        removeAttribute: (name) => attributes.delete(name),
        contains: (node) => controls.includes(node),
    };
}

/**
 * A container that answers the unsaved-form query from the forms it holds.
 *
 * @param {object[]} [forms] the fake forms inside the container
 * @param {object[]} [others] further nodes inside the container, outside every form
 * @returns {object} the fake container
 */
function fakeContainer(forms = [], others = []) {
    return {
        closest: () => null,
        contains: (node) => others.includes(node) || forms.some((form) => form.contains(node)),
        matches: () => false,
        querySelector: (sel) =>
            sel === 'form[data-krt-unsaved]'
                ? forms.find((form) => form.hasAttribute('data-krt-unsaved')) || null
                : null,
    };
}

/**
 * A page with an order section and a signal section, a toggleable open modal, a capturing pill and
 * document listeners that `dispatchEvent` reaches. The order section holds a form with a save
 * button and, outside the form, a filter field.
 *
 * @returns {{page: object, modal: {open: boolean, asks: boolean}, pills: object[], orderForm: object,
 *     saveButton: object, filterField: object}} the fake page and its state
 */
function sectionPage() {
    const modal = { open: false, asks: false };
    const pills = [];
    const saveButton = {};
    const filterField = {};
    const orderForm = fakeForm([saveButton]);
    const containers = {
        '#order': fakeContainer([orderForm], [filterField]),
        '#deleted': fakeContainer(),
    };
    const listeners = {};
    const page = {
        addEventListener: (type, fn) => {
            (listeners[type] ||= []).push(fn);
        },
        dispatchEvent: (event) => {
            (listeners[event.type] || []).forEach((fn) => fn(event));
            return true;
        },
        querySelectorAll: (sel) => {
            if (containers[sel]) return [containers[sel]];
            if (!sel.startsWith('.krt-modal-overlay')) return [];
            const seesQuestions = !sel.includes(':not(.krt-confirm-overlay)');
            return modal.open || (modal.asks && seesQuestions) ? [{}] : [];
        },
        querySelector: (sel) => containers[sel] || null,
        getElementById: (id) => pills.find((pill) => pill.id === id && !pill.removed) || null,
        createElement: () => {
            const pill = {
                listeners: {},
                removed: false,
                remove() {
                    pill.removed = true;
                },
            };
            pill.addEventListener = (type, fn) => {
                pill.listeners[type] = fn;
            };
            return pill;
        },
        body: { appendChild: (el) => pills.push(el) },
        activeElement: null,
    };
    return { page, modal, pills, orderForm, saveButton, filterField };
}

/** Builds a receiver on `refinery-order:1` over {@link sectionPage} that records its refreshes. */
function signalReceiver() {
    const fake = sectionPage();
    const h = harness(0.5, fake.page);
    const refreshed = [];
    const receiver = h.sync.createReceiver({
        topic: 'refinery-order:1',
        sections: {
            order: { container: '#order' },
            deleted: { container: '#deleted', signal: true },
        },
        refresh: (keys) => refreshed.push(Array.from(keys)),
    });
    const ws = h.sockets[0];
    ws.open();
    ws.message({ type: 'subscribed', topic: 'refinery-order:1', missed: false });
    const flush = () => h.live().forEach((timer) => h.fire(timer));
    const change = (...sections) =>
        ws.message({ type: 'changed', topic: 'refinery-order:1', sections });
    return { h, ws, fake, receiver, refreshed, flush, change };
}

test('receivers sharing one updates button release only the sections ready to refresh', () => {
    const fake = sectionPage();
    const h = harness(0.5, fake.page);
    const refreshed = [];
    const receive = (key) =>
        h.sync.createReceiver({
            sections: { [key]: { container: `#${key}` } },
            refresh: (keys) => refreshed.push(...keys),
        });
    const first = receive('order');
    const second = receive('deleted');
    fake.modal.open = true;
    first.apply(null);
    second.apply(null);
    assert.equal(fake.pills.length, 1);
    const [pill] = fake.pills;
    fake.modal.open = false;
    h.document.activeElement = fake.filterField;
    pill.listeners.click();
    assert.deepEqual(refreshed, ['deleted']);
    assert.equal(pill.removed, false);
    h.document.activeElement = null;
    pill.listeners.click();
    assert.deepEqual(refreshed, ['deleted', 'order']);
    assert.equal(pill.removed, true);
});

test('a resync refreshes every section except a signal section', () => {
    const r = signalReceiver();
    r.ws.message({ type: 'subscribed', topic: 'refinery-order:1', missed: false });
    r.flush();
    assert.deepEqual(r.refreshed, [['order']]);
});

test('switching rooms releases the old room’s pill and drops only its queued changes', () => {
    const r = signalReceiver();
    r.change('order');
    r.fake.modal.open = true;
    r.change('order');
    r.receiver.retarget('refinery-order:2');
    r.fake.modal.open = false;
    r.ws.message({ type: 'subscribed', topic: 'refinery-order:2', missed: false });
    r.flush();
    assert.equal(r.fake.pills[0].removed, true);
    assert.deepEqual(r.refreshed, []);
    r.ws.message({ type: 'changed', topic: 'refinery-order:2', sections: ['order'] });
    r.flush();
    assert.deepEqual(r.refreshed, [['order']]);
});

test('a late response from a room left and rejoined cannot update the section', () => {
    const h = harness(0.5, sectionPage().page);
    let mayWrite;
    const receiver = h.sync.createReceiver({
        topic: 'order:1',
        sections: { money: '#order' },
        refresh(_keys, canApply) {
            mayWrite = () => canApply('money');
        },
    });
    h.sockets[0].open();
    receiver.apply(['money']);
    h.live().forEach((timer) => h.fire(timer));
    receiver.retarget('order:1');
    assert.equal(mayWrite(), true);
    receiver.retarget('order:2');
    receiver.retarget('order:1');
    assert.equal(mayWrite(), false);
});

test('a signal section is applied while a modal defers the others', () => {
    const r = signalReceiver();
    r.fake.modal.open = true;
    r.ws.message({ type: 'changed', topic: 'refinery-order:1', sections: ['deleted', 'order'] });
    r.flush();
    assert.deepEqual(r.refreshed, [['deleted']]);
    assert.equal(r.fake.pills.length, 1);
});

test('a question on the page holds no section back', () => {
    const r = signalReceiver();
    r.fake.modal.asks = true;
    r.ws.message({ type: 'changed', topic: 'refinery-order:1', sections: ['order'] });
    r.flush();
    assert.deepEqual(r.refreshed, [['order']]);
    assert.equal(r.fake.pills.length, 0);
});

test('a subscribe denial and its pill never refresh a signal section', () => {
    const r = signalReceiver();
    r.ws.message({ type: 'denied', topic: 'refinery-order:1', reason: 'forbidden' });
    assert.equal(r.fake.pills.length, 1);
    r.fake.pills[0].listeners.click();
    assert.deepEqual(r.refreshed, [['order']]);
});

test('a resync defers a section holding an edited, unfocused form behind the pill', () => {
    const r = signalReceiver();
    r.h.marks.mark(r.fake.orderForm);
    r.ws.message({ type: 'subscribed', topic: 'refinery-order:1', missed: false });
    r.flush();
    assert.deepEqual(r.refreshed, []);
    assert.equal(r.fake.pills.length, 1);
});

test('a pill click leaves a section with an edited form deferred', () => {
    const r = signalReceiver();
    r.h.marks.mark(r.fake.orderForm);
    r.ws.message({ type: 'subscribed', topic: 'refinery-order:1', missed: false });
    r.fake.pills[0].listeners.click();
    r.flush();
    assert.deepEqual(r.refreshed, []);
});

test('saving or discarding the form runs the deferred refresh', () => {
    const r = signalReceiver();
    r.h.marks.mark(r.fake.orderForm);
    r.ws.message({ type: 'changed', topic: 'refinery-order:1', sections: ['order'] });
    r.flush();
    assert.deepEqual(r.refreshed, []);
    r.h.marks.clear(r.fake.orderForm);
    assert.deepEqual(r.refreshed, [['order']]);
});

test('the focus on the cleared form’s own button does not hold its section back', () => {
    const r = signalReceiver();
    r.h.marks.mark(r.fake.orderForm);
    r.ws.message({ type: 'changed', topic: 'refinery-order:1', sections: ['order'] });
    r.flush();
    r.h.document.activeElement = r.fake.saveButton;
    r.h.marks.clear(r.fake.orderForm);
    assert.deepEqual(r.refreshed, [['order']]);
});

test('a receiver recheck respects focus until the control disappears', () => {
    const r = signalReceiver();
    r.h.document.activeElement = r.fake.saveButton;
    r.change('order');
    r.receiver.flushReadyDeferred(r.fake.orderForm);
    assert.deepEqual(r.refreshed, []);
    assert.equal(r.fake.pills.length, 1);
    r.h.document.activeElement = null;
    r.receiver.flushReadyDeferred();
    assert.deepEqual(r.refreshed, [['order']]);
    assert.equal(r.fake.pills[0].removed, true);
});

test('the focus elsewhere in the section still holds it back once the form is cleared', () => {
    const r = signalReceiver();
    r.h.marks.mark(r.fake.orderForm);
    r.ws.message({ type: 'changed', topic: 'refinery-order:1', sections: ['order'] });
    r.flush();
    r.h.document.activeElement = r.fake.filterField;
    r.h.marks.clear(r.fake.orderForm);
    assert.deepEqual(r.refreshed, []);
    assert.equal(r.fake.pills.length, 1);
});

test('clearing an unmarked form refreshes nothing', () => {
    const r = signalReceiver();
    r.h.marks.clear(r.fake.orderForm);
    r.flush();
    assert.deepEqual(r.refreshed, []);
});

test('a finished own refresh drops the change it has covered and the pill', () => {
    const r = signalReceiver();
    r.fake.modal.open = true;
    r.change('order');
    assert.equal(r.fake.pills.length, 1);
    r.receiver.beginRefresh()(['order']);
    assert.equal(r.fake.pills[0].removed, true);
    r.fake.modal.open = false;
    r.fake.pills[0].listeners.click();
    assert.deepEqual(r.refreshed, []);
});

test('a change that arrives during an own refresh stays held back', () => {
    const r = signalReceiver();
    r.fake.modal.open = true;
    r.change('order');
    const finish = r.receiver.beginRefresh();
    r.change('order');
    finish(['order']);
    assert.equal(r.fake.pills[0].removed, false);
    r.fake.modal.open = false;
    r.fake.pills[0].listeners.click();
    assert.deepEqual(r.refreshed, [['order']]);
});

test('an own refresh that failed keeps the change held back', () => {
    const r = signalReceiver();
    r.fake.modal.open = true;
    r.change('order');
    r.receiver.beginRefresh()([]);
    assert.equal(r.fake.pills[0].removed, false);
});

test('an own refresh covers a change that waits for its coalescing delay', () => {
    const r = signalReceiver();
    r.change('order');
    r.receiver.beginRefresh()(['order']);
    r.fake.modal.open = true;
    r.flush();
    assert.deepEqual(r.refreshed, []);
    assert.equal(r.fake.pills.length, 0);
});

test('a change that waits for its delay keeps its age when it is held back', () => {
    const r = signalReceiver();
    r.change('order');
    const finish = r.receiver.beginRefresh();
    r.fake.modal.open = true;
    r.flush();
    assert.equal(r.fake.pills.length, 1);
    finish(['order']);
    assert.equal(r.fake.pills[0].removed, true);
});
