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
 * Tests of the money commitment dialog (REQ-ORDERS-059) on the form of its template: Enter in the
 * amount saves the amount, and only the button that says so ends the commitment.
 */

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { BrowserPage } from './browser-page.mjs';
import { flattenModule } from './flatten-module.mjs';

const TEMPLATE = readFileSync(
    new URL(
        '../src/main/resources/templates/joborder/fragments/order-money-commitments.html',
        import.meta.url,
    ),
    'utf8',
);

const FORM = /<form th:fragment="form"[\s\S]*?<\/form>/
    .exec(TEMPLATE)[0]
    .replace('th:data-order-id="${order.id}"', 'data-order-id="o-1"');

const MARKUP = `
    <template id="order-money-commitment-units">
        <option value="new">Neu</option>
        <option value="old" data-commitment-id="c-1" data-version="3">Alt</option>
    </template>
    <button type="button" data-trigger="od-money-commitment-open" data-unit-id="new">Neu</button>
    <button type="button" data-trigger="od-money-commitment-open" data-unit-id="old">Alt</button>
    <dialog class="krt-modal-overlay is-hidden" id="order-money-commitment-modal">
        <div class="krt-modal">${FORM}</div>
    </dialog>`;

const STUBS = {
    '/js/kernel/krt-number-input.js': 'const krtNumberInput = { enhance() {} };',
    '/js/kernel/krt-page-sections.js': 'const krtPageSections = { publish() {} };',
};

/** Opens the dialog of a unit and types an amount. */
async function typeAmount(unit) {
    const page = new BrowserPage({ url: 'http://localhost/', markup: MARKUP });
    page.run(`${flattenModule('joborder/orders-money-commitments.js', STUBS)}
        window.writes = [];
        joborderHooks.writeOrder = async ({ payload }) => { window.writes.push(payload); };
        initMoneyCommitments();`);
    const { document, window } = page;
    await page.click(document.querySelector(`[data-unit-id="${unit}"]`));
    const amount = document.getElementById('order-money-commitment-amount');
    await page.click(amount);
    for (const digit of '7000') await page.key(digit);
    assert.deepEqual(page.failures, []);
    return { page, document, amounts: () => Array.from(window.writes, (write) => write.amount) };
}

for (const [unit, which] of [
    ['new', 'a new commitment'],
    ['old', 'an open commitment'],
]) {
    test(`Enter in the amount saves ${which}`, async () => {
        const { page, amounts } = await typeAmount(unit);
        await page.enter();
        assert.deepEqual(amounts(), ['7000']);
    });
}

for (const [selector, amount, what] of [
    ['[data-commitment-end]', '0', 'ends the commitment'],
    ['[data-testid="order-money-commitment-save"]', '7000', 'saves the amount'],
]) {
    test(`a click on ${selector} ${what}`, async () => {
        const { page, document, amounts } = await typeAmount('old');
        await page.click(document.querySelector(selector));
        assert.deepEqual(amounts(), [amount]);
    });
}
