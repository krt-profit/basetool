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
 * Regression tests for the loaner types a held loaner change set hides, as the confirmation page
 * lists them (REQ-XCH-021, REQ-XCH-060): one entry per type with the number of the member's
 * loaners of it, in the backend's name order.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const context = vm.createContext({ document: { documentElement: { lang: 'de' } } });
vm.runInContext(flattenModule('exchange/connected-apps-hidden-loaners.js'), context);
const hiddenLoanerTypes = vm.runInContext('hiddenLoanerTypes', context);

/**
 * Copies a value the module built inside the `vm` realm into plain values of this realm, so a deep
 * comparison sees its content and not its foreign prototype.
 *
 * @param {unknown} value the value from the module
 * @returns {unknown} the same content as plain values
 */
const plain = (value) => JSON.parse(JSON.stringify(value));

const polaris = { id: 'type-polaris', name: 'Polaris', nameDe: null };
const kraken = { id: 'type-kraken', name: 'Kraken', nameDe: 'Krake' };
const fury = { id: 'type-fury', name: 'Fury' };

assert.deepEqual(
    plain(hiddenLoanerTypes([fury, kraken, kraken, polaris, polaris, polaris])),
    [
        { name: 'Fury', count: 1 },
        { name: 'Kraken', count: 2 },
        { name: 'Polaris', count: 3 },
    ],
    'each hidden type appears once, with the number of loaners of it, in the given name order',
);
assert.deepEqual(
    plain(
        hiddenLoanerTypes([
            { id: 'type-a', name: 'Cutlass' },
            { id: 'type-b', name: 'Cutlass' },
        ]),
    ),
    [
        { name: 'Cutlass', count: 1 },
        { name: 'Cutlass', count: 1 },
    ],
    'two types of the same name stay apart, since the type is told by its id',
);
assert.deepEqual(plain(hiddenLoanerTypes([])), [], 'a change set that hides nothing lists no type');
assert.deepEqual(
    plain(hiddenLoanerTypes(undefined)),
    [],
    'a change set of another resource lists no type',
);
assert.deepEqual(plain(hiddenLoanerTypes(null)), [], 'a result that carries no list lists no type');
