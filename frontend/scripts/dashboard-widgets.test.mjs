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

/** Tests live dashboard updates through the shared transport and relay (REQ-FE-013, REQ-FE-015, REQ-FE-038). */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';
import { miniDocument } from './mini-dom.mjs';

const MARK = '0123456789abcdef.7';
const SOURCE = flattenModule('dashboard/dashboard-widgets.js', {
    ...UI_STUBS,
    '/js/kernel/safe-url.js': 'function safeSameOriginUrl(url) { return url; }',
    '/js/kernel/event-delegation.js': 'const krtEvents = { on() {} };',
});

/** Opens a dashboard with a stock widget and the catalogue button that adds another one. */
function dashboard(...answers) {
    const document = miniDocument(`
        <button data-widget-type="LOW_STOCK"></button>
        <section data-dashboard-item data-widget-type="LOW_STOCK" data-widget-slug="low-stock"
                 data-available="true" data-id="1" data-rows="5">
            <div data-widget-body><button>initial</button></div>
        </section>`);
    const item = document.querySelector('[data-dashboard-item]');
    const body = item.querySelector('[data-widget-body]');
    const joined = [];
    const swapped = [];
    const timers = [];
    const socket = {};
    const urls = [];
    document.addEventListener('krt:swapped', (event) => swapped.push(event.detail.container));
    const context = {
        document,
        HTMLElement: item.constructor,
        Node: item.constructor,
        AbortController,
        AbortSignal,
        URL,
        URLSearchParams,
        CustomEvent,
        location: { origin: 'https://example.test', protocol: 'https:', host: 'example.test' },
        scrollTo() {},
        addEventListener: document.addEventListener,
        setTimeout(callback, delay) {
            if (delay >= 1500 && delay < 3000) return timers.push(callback);
            return setTimeout(callback, delay);
        },
        clearTimeout,
        async fetch(url) {
            urls.push(new URL(url, context.location.origin));
            return answers.shift();
        },
        WebSocket: class {
            static OPEN = 1;
            readyState = 1;
            addEventListener(type, receive) {
                socket[type] = receive;
            }
            send(frame) {
                joined.push(JSON.parse(frame));
            }
        },
    };
    context.window = context;
    vm.runInNewContext(SOURCE, context);
    const change = () => {
        const send = (frame) =>
            socket.message({ data: JSON.stringify({ topic: 'inventory', ...frame }) });
        send({ type: 'subscribed', missed: false, mark: MARK });
        send({ type: 'changed', sections: ['stock', 'stock-levels'], mark: '0123456789abcdef.9' });
        timers.shift()();
    };
    return { body, document, joined, swapped, urls, change, load: () => context.loadWidget(item) };
}

/** A marked stock fragment. */
function stock() {
    return new Response('stock', { headers: { 'X-Live-Sync-Mark': MARK } });
}

test('a widget added later joins its room with the mark of its own answer', async () => {
    const page = dashboard(stock());
    await page.load();

    assert.equal(page.urls[0].pathname, '/dashboard/widgets/low-stock');
    assert.equal(page.urls[0].searchParams.get('rows'), '5');
    assert.equal(page.body.textContent, 'stock');
    assert.deepEqual(page.joined, [
        { type: 'subscribe', topic: 'inventory', first: true, since: MARK },
    ]);
});

test('a late body cannot replace a newer widget or its mark', async () => {
    const pending = Promise.withResolvers();
    const started = Promise.withResolvers();
    const slow = new Response(null, { headers: { 'X-Live-Sync-Mark': '0123456789abcdef.3' } });
    slow.text = () => {
        started.resolve();
        return pending.promise;
    };
    const page = dashboard(slow, stock());
    const first = page.load();
    await started.promise;
    await page.load();
    pending.resolve('old stock');
    await first;

    assert.equal(page.body.textContent, 'stock');
    assert.equal(page.body.dataset.liveSyncMark, MARK);
    assert.deepEqual(page.swapped, [page.body]);
});

test('a press inside the widget holds the swap until the click', async () => {
    const page = dashboard(stock());
    const button = page.body.querySelector('button');
    page.document.dispatchEvent({
        type: 'pointerdown',
        isPrimary: true,
        button: 0,
        target: button,
    });
    const load = page.load();
    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(button.isConnected, true);
    page.document.dispatchEvent({ type: 'pointerup', isPrimary: true });
    page.document.dispatchEvent({ type: 'click' });
    await load;
    assert.equal(page.body.textContent, 'stock');
});

test('one inventory change reads each widget once and respects focus acquired during the read', async () => {
    const page = dashboard(new Response('<button>stock</button>'), stock(), stock());
    await page.load();
    const button = page.body.querySelector('button');
    page.change();
    button.focus();
    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(page.urls.length, 2);
    assert.equal(button.isConnected, true);
    assert.ok(page.document.getElementById('krt-livesync-pill'));
});

test('a failed widget offers a retry without joining the room', async () => {
    const page = dashboard(new Response(null, { status: 503 }));
    await page.load();
    assert.ok(page.body.querySelector('[data-trigger="dashboard-widget-retry"]'));
    assert.deepEqual(page.joined, []);
});
