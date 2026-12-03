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
 * Regression tests for the Order-account route of a requester handover (REQ-ORDERS-069): with the
 * Kartellbank, a handover to the requester draws on the Order's account position without a holder
 * or custodian and books the fee-free account-only transfer.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/joborder/orders-money-holders.js': [
        'function bankRecipients() { return __state.bankRecipients; }',
        'function fundedHolders() { return __state.funded; }',
        'function orderMoneyProjection() { return __state.projection; }',
        'function setMoneyOptions(select, rows) { select.setOptions(rows.map(({ id }) => id)); }',
    ].join('\n'),
    '/js/joborder/orders-money-movement-parties.js':
        'function showMovementField(input, enabled) { input.disabled = !enabled; input.shown = enabled; }',
};

/** An element carrying the state the module writes: visibility and value. */
class FakeElement {
    constructor() {
        this.disabled = false;
        this.shown = false;
        this.value = '';
    }
}

/** A select that, like the browser's, keeps a value only when one of its options carries it. */
class FakeSelect {
    /** @param {string[]} options the values after the placeholder */
    constructor(options = [], value = '') {
        this.disabled = false;
        this.shown = false;
        this.options = ['', ...options];
        this.current = this.options.includes(value) ? value : '';
    }

    get value() {
        return this.current;
    }

    set value(value) {
        this.current = this.options.includes(value) ? value : '';
    }

    /** @param {string[]} ids the options after the placeholder */
    setOptions(ids) {
        const kept = this.current;
        this.options = ['', ...ids];
        this.current = this.options.includes(kept) ? kept : '';
    }
}

/**
 * A projection row read through `getAttribute`.
 *
 * @param {Record<string, string>} attributes the row's data attributes
 */
function row(attributes) {
    return { getAttribute: (name) => attributes[name] ?? null };
}

const PURPOSES = ['COLLECTION', 'HANDOVER', 'PURPOSE_HANDOVER', 'REQUESTER_RETURN', 'RELEASE'];

/**
 * Binds the module to a fake movement form.
 *
 * @param {string} purpose the selected purpose
 * @param {boolean} bank whether the Kartellbank is used
 * @param {{funded?: object[]}} [options] the Order's funded personal holders
 * @returns {object} the binding and the controls it writes
 */
function load(purpose, bank, { funded = [{ id: 'h-wolpi' }] } = {}) {
    const holdings = [
        row({
            'data-money-account-holding': 'p-collection',
            'data-holding-label': 'KRT Sammelkonto',
            'data-version': '3',
            'data-available': '5000000',
        }),
    ];
    const projection = {
        dataset: { canRecordSettlement: 'true', canMaintainHolders: 'true', targetVersion: '7' },
        querySelectorAll: (selector) =>
            selector === '[data-money-account-holding]' ? holdings : [],
    };
    const controls = {
        accountHoldingId: new FakeSelect(),
        recipientId: new FakeSelect(),
        sourceType: new FakeSelect(['account', 'player'], 'player'),
        bankJustification: new FakeElement(),
    };
    const kind = new FakeSelect(PURPOSES, purpose);
    const context = vm.createContext({
        __state: {
            projection,
            funded,
            bankRecipients: [{ id: 'r-account', label: 'Auftraggeber-Konto', active: true }],
        },
        HTMLSelectElement: FakeSelect,
        HTMLInputElement: FakeElement,
        Error,
    });
    vm.runInContext(flattenModule('joborder/orders-money-account-movement.js', STUBS), context);
    const binding = context.bindAccountMovement(
        { elements: { namedItem: (name) => controls[name] } },
        kind,
        () => bank,
        () => false,
    );
    binding.refreshPurpose(true);
    binding.sync(true);
    return { binding, ...controls };
}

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

test('a requester handover with the Kartellbank draws on the Order account', () => {
    const { binding, sourceType, accountHoldingId, recipientId } = load('HANDOVER', true);

    assert.equal(binding.active(), true);
    assert.equal(sourceType.value, 'account');
    assert.equal(sourceType.shown, true);
    assert.equal(accountHoldingId.value, 'p-collection');
    assert.equal(recipientId.value, 'r-account');
});

test('the Order-account handover books the fee-free account-only transfer', () => {
    const { binding } = load('HANDOVER', true);
    const draft = binding.selection('1000000');

    assert.equal(draft.command, 'movements');
    assert.equal(draft.terms.kind, 'PURPOSE_HANDOVER');
    assert.equal(draft.terms.sourceAccountHoldingId, 'p-collection');
    assert.equal(draft.terms.sourceVersion, 3);
    assert.equal(draft.terms.recipientId, 'r-account');
    assert.equal(draft.terms.targetVersion, 7);
    assert.equal(draft.terms.bank.type, 'TRANSFER');
    assert.equal(draft.terms.bank.accountOnly, true);
    assert.equal(draft.terms.bank.custodianId, undefined);
    assert.equal(draft.terms.sourceHolderId, undefined);
});

test('without a funded holder the Order account is used without a source choice', () => {
    const { binding, sourceType } = load('HANDOVER', true, { funded: [] });

    assert.equal(binding.active(), true);
    assert.equal(sourceType.shown, false);
});

test('a requester handover without the Kartellbank stays with the holders', () => {
    const { binding, sourceType, accountHoldingId } = load('HANDOVER', false);

    assert.equal(binding.active(), false);
    assert.equal(sourceType.shown, false);
    assert.equal(accountHoldingId.shown, false);
});

test('the same-purpose handover no longer offers the Order account', () => {
    const { binding, sourceType, accountHoldingId } = load('PURPOSE_HANDOVER', true);

    assert.equal(binding.active(), false);
    assert.equal(sourceType.shown, false);
    assert.equal(accountHoldingId.shown, false);
});

if (failures) {
    process.exitCode = 1;
} else {
    console.log('orders-money-account-movement tests passed');
}
