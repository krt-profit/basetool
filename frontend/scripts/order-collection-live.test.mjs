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
 * Tests that a transfer on an order's collection pages tells the open Lager pages and maps
 * (REQ-MAP-014).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { FakeElement, fakePage } from './fake-page.mjs';
import { flattenModule } from './flatten-module.mjs';

for (const page of ['material-collection', 'item-collection']) {
    const { document, globals } = fakePage({ path: '/orders/1' });
    const row = new FakeElement();
    row.setAttribute('data-amount', '5');
    row.setAttribute('data-version', '1');
    document.querySelector = (selector) => (selector.startsWith('tr[') ? row : null);
    document.getElementById = () => null;
    const published = [];
    let works = true;
    globals.window.stubs = {
        write: async ({ onSuccess }) => {
            if (works) onSuccess({});
            return { ok: works };
        },
        publish: (topic, sections) => published.push(`${topic}:${sections}`),
    };
    const source = flattenModule(`joborder/${page}.js`, {
        '/js/kernel/toast.js': 'const showFrontendSuccessToast = () => {};',
        '/js/kernel/krt-fetch.js': 'const krtFetch = window.stubs;',
        '/js/kernel/krt-page-sections.js': 'const krtPageSections = window.stubs;',
    });
    vm.runInNewContext(`(() => { ${source} })()`, {
        ...globals,
        HTMLElement: FakeElement,
        MSG_OWNER_UPDATED: '',
        MSG_LOCATION_UPDATED: '',
        MSG_ERROR_GENERIC: '',
    });
    const target = new FakeElement();
    target.setAttribute('data-inventory-id', 'entry');
    target.matches = (selector) => selector === '.location-select';
    const move = async () => {
        document.fire('change', { target });
        await new Promise((resolve) => setImmediate(resolve));
    };
    await move();
    assert.deepEqual(published, ['inventory:stock'], page);
    works = false;
    await move();
    assert.equal(published.length, 1, `${page}: a refused transfer tells nobody`);
}
