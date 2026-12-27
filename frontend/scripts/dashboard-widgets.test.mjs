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

/** Tests the marks a dashboard joins its live rooms with (REQ-FE-015). */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';

const MARK = '0123456789abcdef.7';

const STUBS = {
    '/js/kernel/safe-url.js': 'export function safeSameOriginUrl(url) { return url; }',
    '/js/kernel/krt-fetch.js':
        'export const krtFetch = { get: __page.get, setTrustedHtml(body, html) { body.html = html; } };',
    '/js/kernel/event-delegation.js': 'export const krtEvents = { on() {} };',
    '/js/kernel/krt-live-sync.js':
        'export const krtLiveSync = { createReceiver: __page.createReceiver };',
    '/js/kernel/krt-modal.js': 'export const krtModal = {};',
};

test('a widget added later joins its room with the mark of its own answer', async () => {
    const attributes = {};
    const joined = [];
    const body = { querySelector: () => null };
    const item = {
        dataset: { id: '1', available: 'true', widgetType: 'LOW_STOCK' },
        querySelector: () => body,
        setAttribute: (name, value) => (attributes[name] = value),
    };
    const page = {
        get: async () => new Response('stock', { headers: { 'X-Live-Sync-Mark': MARK } }),
        createReceiver: ({ topic }) => joined.push({ topic, ...attributes }),
    };
    const { loadWidget } = vm.runInNewContext(
        bundleModule('dashboard/dashboard-widgets.js', STUBS),
        {
            __page: page,
            HTMLElement: class {},
            CustomEvent: class {},
            URLSearchParams,
            document: { dispatchEvent() {}, addEventListener() {} },
        },
    );

    await loadWidget(item);

    assert.equal(body.html, 'stock');
    assert.deepEqual(joined, [{ topic: 'inventory', 'data-live-sync-mark': MARK }]);
});
