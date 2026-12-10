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
 * Regression tests for the movement preview's blocked-save notice (REQ-ORDERS-067): a source short
 * of the order's money says why saving is blocked, points at the top-up when one is offered and,
 * for an Order account position, names the personal holders whose money that account cannot pay.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** The notice element with the localized texts the template renders onto it. */
function notice() {
    return {
        hidden: true,
        textContent: 'stale',
        dataset: {
            source: 'Source too short.',
            topUp: 'Source too short, tick above.',
            personal: 'Held personally: {0}.',
        },
    };
}

const context = vm.createContext({});
vm.runInContext(flattenModule('joborder/orders-money-shortfall.js', {}), context);
const { showShortfallNotice } = context;

let failures = 0;

/** Runs one named case, recording rather than throwing so every case reports. */
function test(name, fn) {
    try {
        fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

test('a funded draft hides the notice and clears its text', () => {
    const element = notice();
    element.hidden = false;

    showShortfallNotice(element, { blocked: false, offered: false, personal: ['greluc'] });

    assert.equal(element.hidden, true);
    assert.equal(element.textContent, '');
});

test('a short source without a top-up explains the block', () => {
    const element = notice();

    showShortfallNotice(element, { blocked: true, offered: false, personal: [] });

    assert.equal(element.hidden, false);
    assert.equal(element.textContent, 'Source too short.');
});

test('an offered top-up points at the tick', () => {
    const element = notice();

    showShortfallNotice(element, { blocked: true, offered: true, personal: [] });

    assert.equal(element.textContent, 'Source too short, tick above.');
});

test('an account payout names every personal holder of the order', () => {
    const element = notice();

    showShortfallNotice(element, {
        blocked: true,
        offered: false,
        personal: ['greluc', 'Anna (ohne Konto)'],
    });

    assert.equal(
        element.textContent,
        'Source too short. Held personally: greluc, Anna (ohne Konto).',
    );
});

test('a holder label with a replacement pattern is inserted literally', () => {
    const element = notice();

    showShortfallNotice(element, { blocked: true, offered: false, personal: ['$& $1'] });

    assert.equal(element.textContent, 'Source too short. Held personally: $& $1.');
});

if (failures) {
    process.exitCode = 1;
} else {
    console.log('orders-money-shortfall tests passed');
}
