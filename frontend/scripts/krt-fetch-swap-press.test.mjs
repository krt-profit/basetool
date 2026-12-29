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
 * Regression tests for the write of krtFetch.swap — the press guard (REQ-FE-038, ADR-0405) and the
 * scroll position it keeps (REQ-FE-039), and for the loading bar it shows while the fragment loads: the transport and krt-press.js run in a vm context over one
 * fake container, with scripted pointer events, a scripted fetch, a scriptable window scroll and
 * manual timers, so the moment of each fragment write is observable.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const SOURCE = flattenModule('kernel/krt-fetch.js', {
    ...UI_STUBS,
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
});

const MOUSE = { isPrimary: true, pointerId: 1, pointerType: 'mouse' };

let failures = 0;

/** Runs one named async case, recording rather than throwing so every case reports. */
async function test(name, fn) {
    try {
        await fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/** Lets every pending promise reaction of the context run. */
function idle() {
    return new Promise((resolve) => setImmediate(resolve));
}

/**
 * Builds a fresh script context with one swappable container, `#section`, holding `inside`.
 * Each fragment request answers with the body `fragment <n>`, n counting the requests from 1.
 *
 * @param {number} [status] the status every request answers with
 * @param {Record<string, string>} [headers] the headers every request answers with
 * @param {Error} [failure] the transport error for each request
 */
function harness(status = 200, headers = {}, failure) {
    class FakeNode {
        isConnected = true;
    }
    class FakeSelect extends FakeNode {}
    const inside = new FakeNode();
    const select = new FakeSelect();
    const outside = new FakeNode();
    const writes = [];
    const navigations = [];
    const swapped = [];
    const scrolls = [];
    const timers = [];
    const listeners = new Map();
    let requests = 0;
    const indicator = { hidden: true, style: {} };
    const attributes = {};
    const container = {
        id: 'section',
        setAttribute(name, value) {
            attributes[name] = value;
        },
        set innerHTML(markup) {
            writes.push(String(markup));
        },
        contains: (node) => node === inside || node === select,
        querySelectorAll: () => [],
        addEventListener() {},
    };
    const context = {
        console: { warn() {}, log() {}, error() {} },
        AbortController,
        AbortSignal,
        URL,
        Promise,
        Map,
        Set,
        Error,
        Node: FakeNode,
        HTMLSelectElement: FakeSelect,
        CustomEvent: class {
            constructor(type, options) {
                this.type = type;
                this.detail = options && options.detail;
            }
        },
        document: {
            querySelector: (selector) => (selector === '#section' ? container : null),
            querySelectorAll: () => [],
            addEventListener() {},
            dispatchEvent: (event) => swapped.push(event.type),
            createElement: () => ({ setAttribute() {} }),
            head: { appendChild() {} },
            body: { dataset: {} },
        },
        addEventListener(type, fn) {
            if (!listeners.has(type)) {
                listeners.set(type, []);
            }
            listeners.get(type).push(fn);
        },
        setTimeout(fn, ms) {
            const timer = { fn, ms, live: true };
            timers.push(timer);
            return timer;
        },
        clearTimeout(timer) {
            if (timer) {
                timer.live = false;
            }
        },
        fetch() {
            if (failure) return Promise.reject(failure);
            requests += 1;
            const body = `fragment ${requests}`;
            return Promise.resolve({
                ok: status < 400,
                status,
                redirected: false,
                headers: new Headers(headers),
                text: () => Promise.resolve(body),
            });
        },
        scrollY: 0,
        scrollTo(x, y) {
            scrolls.push([x, y]);
        },
    };
    context.window = context;
    context.location = { origin: 'https://example.test', assign: (url) => navigations.push(url) };
    vm.createContext(context);
    vm.runInContext(SOURCE, context);

    /**
     * Dispatches an event to the window listeners of one type.
     *
     * @param {string} type the event type
     * @param {object} [event] the event's fields
     */
    function fire(type, event = {}) {
        for (const fn of listeners.get(type) || []) {
            fn(event);
        }
    }

    return {
        writes,
        navigations,
        attributes,
        swapped,
        scrolls,
        /** Moves the window's vertical scroll position, as a user's scroll does. */
        scrollWindow(y) {
            context.scrollY = y;
        },
        live: () => timers.filter((timer) => timer.live),
        /** Runs the timers that are due now and lets their effects settle. */
        async runTimers() {
            const due = timers.splice(0).filter((timer) => timer.live);
            due.forEach((timer) => timer.fn());
            await idle();
        },
        swap: (opts = {}, canApply) =>
            context.krtFetch.swap(
                { url: '/page', container: '#section', indicator, ...opts },
                canApply,
            ),
        place: (html) => context.krtFetch.place(container, html),
        indicator,
        press: (target = inside, extra = {}) =>
            fire('pointerdown', { ...MOUSE, button: 0, target, ...extra }),
        release: () => fire('pointerup', { isPrimary: true }),
        cancel: () => fire('pointercancel', { isPrimary: true }),
        /** Moves a pointer, by default the mouse with no button down. */
        move: (extra = {}) => fire('pointermove', { ...MOUSE, buttons: 0, ...extra }),
        drop: () => fire('dragend'),
        click: () => fire('click'),
        blur: () => fire('blur'),
        change: (target) => fire('change', { target }),
        compose: (target = inside) => fire('compositionstart', { target }),
        confirm: () => fire('compositionend'),
        /** Takes the focus from a field; the browser may tell no end of its composition. */
        leave: (target = inside) => fire('focusout', { target }),
        inside,
        select,
        outside,
    };
}

await test('a swap during a press inside its container writes only after the click', async () => {
    const h = harness();
    h.press();
    const swap = h.swap();
    await idle();
    assert.deepEqual(h.writes, []);

    h.release();
    h.click();
    await idle();
    assert.deepEqual(h.writes, [], 'the click handlers run before the write');

    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.deepEqual(h.swapped, ['krt:swapping', 'krt:swapped']);
    assert.equal(await swap, true);
});

await test('a fragment the page holds waits for the press as well', async () => {
    const h = harness();
    h.press();
    const placed = h.place('answer');
    await idle();
    assert.deepEqual(h.writes, []);
    h.release();
    h.click();
    await h.runTimers();
    await placed;
    assert.deepEqual(h.writes, ['answer']);
    assert.deepEqual(h.swapped, ['krt:swapping', 'krt:swapped']);
});

await test('an ended press settles in the macrotask after its click', async () => {
    const h = harness();
    h.press();
    const swap = h.swap();
    await idle();
    h.release();
    assert.deepEqual(
        h.live().map((timer) => timer.ms),
        [100],
    );
    h.click();
    assert.deepEqual(
        h.live().map((timer) => timer.ms),
        [0],
    );
    await h.runTimers();
    assert.equal(await swap, true);
});

await test('a press without a click releases the swap after the grace period', async () => {
    const h = harness();
    h.press();
    const swap = h.swap();
    await idle();
    h.release();
    await idle();
    assert.deepEqual(h.writes, []);
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.equal(await swap, true);
});

await test('a press outside the container holds nothing', async () => {
    const h = harness();
    h.press(h.outside);
    assert.equal(await h.swap(), true);
    assert.deepEqual(h.writes, ['fragment 1']);
});

await test('a secondary button or a second pointer holds nothing', async () => {
    for (const extra of [{ button: 2 }, { isPrimary: false }]) {
        const h = harness();
        h.press(h.inside, extra);
        assert.equal(await h.swap(), true);
        assert.deepEqual(h.writes, ['fragment 1']);
    }
});

await test('a pointercancel or a window blur ends the press', async () => {
    for (const end of ['cancel', 'blur']) {
        const h = harness();
        h.press();
        const swap = h.swap();
        await idle();
        assert.deepEqual(h.writes, [], end);
        h[end]();
        await h.runTimers();
        assert.deepEqual(h.writes, ['fragment 1'], end);
        assert.equal(await swap, true, end);
    }
});

await test('the end of a drag ends a press the browser tells no other end of', async () => {
    const h = harness();
    h.press();
    const swap = h.swap();
    await idle();
    h.drop();
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.equal(await swap, true);
});

await test('a mouse that moves without a button ends a press released out of sight', async () => {
    const h = harness();
    h.press();
    const swap = h.swap();
    await idle();
    h.move();
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.equal(await swap, true);
});

await test('a move that tells no release keeps holding the press', async () => {
    const touch = { pointerId: 2, pointerType: 'touch' };
    const pen = { pointerId: 3, pointerType: 'pen' };
    for (const [pressed, moved] of [
        [{}, { buttons: 1 }],
        [{}, { pointerId: 4 }],
        [touch, touch],
        [touch, {}],
        [pen, pen],
        [pen, {}],
    ]) {
        const h = harness();
        h.press(h.inside, pressed);
        h.swap();
        await idle();
        h.move(moved);
        await h.runTimers();
        assert.deepEqual(h.writes, [], JSON.stringify([pressed, moved]));
    }
});

await test('a mouse that turns out to be held down goes on with its press', async () => {
    const h = harness();
    h.press();
    const swap = h.swap();
    await idle();
    h.move();
    h.move({ buttons: 1 });
    await h.runTimers();
    assert.deepEqual(h.writes, [], 'the button is still down');
    h.release();
    h.click();
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.equal(await swap, true);
});

await test('only the move of the same mouse takes the end of a press back, never a told end', async () => {
    const other = { buttons: 1, pointerId: 4 };
    const right = { buttons: 2 };
    for (const [end, moved] of [
        ['move', other],
        ['move', right],
        ['release', { buttons: 1 }],
        ['cancel', { buttons: 1 }],
        ['drop', { buttons: 1 }],
        ['blur', { buttons: 1 }],
    ]) {
        const h = harness();
        h.press();
        h.swap();
        await idle();
        h.move();
        h[end]();
        h.move(moved);
        await h.runTimers();
        assert.deepEqual(h.writes, ['fragment 1'], JSON.stringify([end, moved]));
    }
});

await test('a move over the open dropdown of a pressed select keeps it open', async () => {
    const h = harness();
    h.press(h.select);
    h.swap();
    await idle();
    h.move();
    await h.runTimers();
    assert.deepEqual(h.writes, []);
});

await test('a move between the release and its click leaves the click its time', async () => {
    const h = harness();
    h.press();
    h.swap();
    await idle();
    h.release();
    h.move();
    assert.deepEqual(
        h.live().map((timer) => timer.ms),
        [100],
    );
});

await test('a choice in the pressed select ends a press without a pointerup', async () => {
    const h = harness();
    h.press(h.select);
    h.change(h.select);
    const swap = h.swap();
    await idle();
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.equal(await swap, true);
});

await test('a change of another control keeps holding the press', async () => {
    const h = harness();
    h.press();
    h.change(h.select);
    h.swap();
    await idle();
    await h.runTimers();
    assert.deepEqual(h.writes, []);
});

await test('a newer swap during the hold wins and the held one writes nothing', async () => {
    const h = harness();
    h.press();
    const older = h.swap();
    await idle();
    const newer = h.swap();
    await idle();
    h.release();
    h.click();
    await h.runTimers();
    assert.equal(await older, false);
    assert.equal(await newer, true);
    assert.deepEqual(h.writes, ['fragment 2']);
    assert.deepEqual(h.swapped, ['krt:swapping', 'krt:swapped']);
});

await test('a guard can defer a swap after a press without advancing the mark', async () => {
    const h = harness(200, { 'X-Live-Sync-Mark': '0123456789abcdef.7' });
    const errors = [];
    let busy = false;
    h.press();
    const swap = h.swap({ onError: () => errors.push('failed') }, () => !busy);
    await idle();
    h.release();
    h.click();
    busy = true;
    await h.runTimers();
    assert.equal(await swap, false);
    assert.deepEqual(h.writes, []);
    assert.deepEqual(h.attributes, {});
    assert.deepEqual(h.swapped, []);
    assert.deepEqual(h.scrolls, []);
    assert.deepEqual(errors, []);
    assert.equal(await h.swap(), true);
});

await test('a new press inside the container keeps holding a swap the last press ended', async () => {
    const h = harness();
    h.press();
    const swap = h.swap();
    await idle();
    h.release();
    h.press();
    await h.runTimers();
    assert.deepEqual(h.writes, []);

    h.release();
    h.click();
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.equal(await swap, true);
});

await test('text an input method composes holds a swap until it is confirmed', async () => {
    const h = harness();
    h.compose();
    const swap = h.swap();
    await idle();
    h.press(h.outside);
    h.release();
    await h.runTimers();
    assert.deepEqual(h.writes, []);
    h.confirm();
    await idle();
    assert.deepEqual(h.writes, [], 'the input the confirmation reports comes first');
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.equal(await swap, true);
});

await test('a composition that starts right after another one keeps holding', async () => {
    const h = harness();
    h.compose();
    h.swap();
    await idle();
    h.confirm();
    h.compose();
    await h.runTimers();
    assert.deepEqual(h.writes, []);
    h.confirm();
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
});

await test('a composition also ends when its field loses the focus', async () => {
    const h = harness();
    h.compose();
    h.swap();
    await idle();
    h.leave(h.outside);
    await h.runTimers();
    assert.deepEqual(h.writes, [], 'another field says nothing about this one');
    h.leave();
    await idle();
    assert.deepEqual(h.writes, [], 'the change the field reports comes first');
    await h.runTimers();
    assert.deepEqual(h.writes, ['fragment 1']);
});

await test('a composition whose field a script removed holds nothing any longer', async () => {
    const h = harness();
    h.compose();
    const swap = h.swap();
    await idle();
    h.inside.isConnected = false;
    h.press(h.outside);
    h.release();
    await h.runTimers();
    assert.equal(await swap, true);
    assert.equal(await h.swap(), true);
});

await test('a composition outside the container holds nothing', async () => {
    const h = harness();
    h.compose(h.outside);
    assert.equal(await h.swap(), true);
});

await test('a scroll made while the fragment loads is kept by the write', async () => {
    const h = harness();
    const swap = h.swap();
    h.scrollWindow(640);
    assert.equal(await swap, true);
    assert.deepEqual(h.writes, ['fragment 1']);
    assert.deepEqual(h.scrolls, [[0, 640]]);
});

await test('a swap held by a press keeps the scroll position found at its write', async () => {
    const h = harness();
    h.press();
    const swap = h.swap();
    await idle();
    h.scrollWindow(640);
    h.release();
    h.click();
    await h.runTimers();
    assert.equal(await swap, true);
    assert.deepEqual(h.scrolls, [[0, 640]]);
});

await test('a swapped container carries the live-sync mark of its answer', async () => {
    const marked = harness(200, { 'X-Live-Sync-Mark': '0123456789abcdef.7' });
    await marked.swap();
    assert.deepEqual(marked.attributes, { 'data-live-sync-mark': '0123456789abcdef.7' });

    const unmarked = harness();
    await unmarked.swap();
    assert.deepEqual(unmarked.attributes, {});
});

await test('the loading bar shows while the fragment loads and hides with the write', async () => {
    const h = harness();
    const swap = h.swap();
    assert.equal(h.indicator.hidden, false);
    assert.equal(await swap, true);
    assert.equal(h.indicator.hidden, true);
    assert.deepEqual(h.indicator.style, {}, 'the attribute alone shows and hides it');
});

await test('the loading bar hides after a refused fragment too', async () => {
    const h = harness(500);
    const swap = h.swap();
    assert.equal(h.indicator.hidden, false);
    assert.equal(await swap, false);
    assert.equal(h.indicator.hidden, true);
});

await test('only the current swap reports a refused fragment or transport failure', async () => {
    for (const h of [harness(403), harness(200, {}, new TypeError('offline'))]) {
        const failures = [];
        const first = h.swap({ onError: () => failures.push('first') });
        const last = h.swap({ onError: () => failures.push('last') });
        assert.deepEqual(await Promise.all([first, last]), [false, false]);
        assert.deepEqual(failures, ['last']);
        assert.equal(h.indicator.hidden, true);
    }
});

await test('an abort or handoff to a session gate reports no swap failure', async () => {
    const gate = harness(403, { 'X-Terms-Acceptance-Required': '/terms' });
    const aborted = harness(200, {}, new DOMException('cancelled', 'AbortError'));
    const errors = [];
    for (const h of [gate, aborted]) {
        assert.equal(await h.swap({ onError: () => errors.push('failed') }), false);
        assert.deepEqual(errors, []);
    }
    assert.deepEqual(gate.navigations, ['/terms']);
});

await test('a superseded swap leaves the loading bar to the newer one', async () => {
    const h = harness();
    const older = h.swap();
    const newer = h.swap();
    assert.equal(await older, false);
    assert.equal(await newer, true);
    assert.equal(h.indicator.hidden, true);
});

if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
