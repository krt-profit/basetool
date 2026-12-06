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
 * Regression tests for the Bank forms of a movement from personal holdings (REQ-ORDERS-071,
 * ADR-0438): money enters the Bank only as an account-only deposit, a designated account returns a
 * personal receipt by a transfer into the picked account position, no form names a custodian, a
 * handover to a person explains why it has no Bank form, and a live refresh of the accounts keeps
 * the picked position as the basis (REQ-ORDERS-067).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/joborder/orders-money-bank.js': [
        'function bindBankAccounts(url, select, purpose, onChange, excluded) {',
        '    __bank.purpose = purpose;',
        '    __bank.excluded = excluded;',
        '    return {',
        '        load() {},',
        '        refreshSelection() {},',
        '        sync() {},',
        '        loading: () => __bank.loading === true,',
        '        personalReturnAccount: (id) => __bank.returnAccounts?.[id],',
        '        selection: () => __bank.account,',
        '    };',
        '}',
    ].join('\n'),
    '/js/joborder/orders-money-holders.js':
        'function bankRecipients() { return __bank.bankRecipients; }',
    '/js/joborder/orders-money-movement-parties.js':
        'function showMovementField(input, enabled) { input.disabled = !enabled; input.shown = enabled; }',
};

/** An element carrying the state the module writes: visibility and value. */
class FakeElement {
    constructor() {
        this.hidden = true;
        this.disabled = false;
        this.shown = false;
        this.value = '';
    }
}

/** A select whose value the test sets directly. */
class FakeSelect extends FakeElement {}

/**
 * Binds the module to a fake movement form.
 *
 * @param {{kind: string, recipient?: string}} purpose the selected purpose fields
 * @param {object} bank the Bank designations, return accounts and selected account the order offers
 * @returns {object} the binding and the controls it writes
 */
function load(purpose, bank) {
    const kind = Object.assign(new FakeSelect(), { value: purpose.kind });
    const controls = {
        recipientId: Object.assign(new FakeSelect(), { value: purpose.recipient || '' }),
        bankAccountId: new FakeSelect(),
        bankJustification: new FakeElement(),
    };
    const hints = {
        deposit: new FakeElement(),
        handover: new FakeElement(),
        returning: new FakeElement(),
        unavailable: new FakeElement(),
    };
    const marked = {
        '[data-money-account-deposit-hint]': hints.deposit,
        '[data-money-account-handover-hint]': hints.handover,
        '[data-money-account-return-hint]': hints.returning,
        '[data-money-holder-bank-unavailable]': hints.unavailable,
    };
    const form = {
        elements: { namedItem: (name) => controls[name] },
        querySelector: (selector) => marked[selector] || null,
    };
    const context = vm.createContext({
        __bank: bank,
        HTMLElement: FakeElement,
        HTMLSelectElement: FakeSelect,
        HTMLInputElement: FakeElement,
        Error,
    });
    vm.runInContext(flattenModule('joborder/orders-money-player-bank.js', STUBS), context);
    const binding = context.bindPlayerBankMovement(form, kind, '/orders/o-1/money', () => {});
    return {
        binding,
        hints,
        account: controls.bankAccountId,
        justification: controls.bankJustification,
    };
}

const DESIGNATED = { id: 'r-account', label: 'KRT', active: true };
const BANK = {
    bankRecipients: [DESIGNATED],
    returnAccounts: { 'r-account': 'designated-account' },
    account: { id: 'position-account', name: 'Kollektenkonto', version: 3 },
};
const ACCOUNT_DEPOSIT = {
    type: 'DEPOSIT',
    accountOnly: true,
    accountId: 'position-account',
    paymentReported: true,
};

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

test('a handover to a designated account deposits into it without a custodian', () => {
    const { binding, hints, account, justification } = load(
        { kind: 'HANDOVER', recipient: 'r-account' },
        BANK,
    );
    binding.sync(true);

    assert.deepEqual(
        { ...binding.selection() },
        { type: 'DEPOSIT', accountOnly: true, paymentReported: true },
    );
    assert.equal(binding.entersAccountPosition(), false);
    assert.equal(account.shown, false);
    assert.equal(justification.shown, false);
    assert.equal(hints.handover.hidden, false);
    assert.equal(hints.unavailable.hidden, true);
});

test('a handover to a person has no Bank form and says why', () => {
    const { binding, hints } = load({ kind: 'HANDOVER', recipient: 'r-person' }, BANK);
    binding.sync(true);

    assert.equal(binding.selection(), null);
    assert.equal(hints.unavailable.hidden, false);
    assert.equal(hints.handover.hidden, true);
});

test('a handover before choosing its recipient explains nothing yet', () => {
    const { binding, hints } = load({ kind: 'HANDOVER' }, BANK);
    binding.sync(true);

    assert.equal(binding.selection(), null);
    assert.equal(hints.unavailable.hidden, true);
});

test('a collection deposits into the picked account position', () => {
    const { binding, hints, account } = load({ kind: 'COLLECTION' }, BANK);
    binding.sync(true);

    assert.equal(binding.entersAccountPosition(), true);
    assert.equal(BANK.purpose(), 'collection');
    assert.equal(account.shown, true);
    assert.equal(hints.deposit.hidden, false);
    assert.deepEqual({ ...binding.selection() }, ACCOUNT_DEPOSIT);
    assert.equal(binding.positionVersion(), 3);
    assert.equal(binding.accountName(), 'Kollektenkonto');
});

test('a live refresh of the accounts keeps the picked position as the basis', () => {
    const { binding } = load({ kind: 'COLLECTION' }, { ...BANK, loading: true });
    binding.sync(true);

    assert.deepEqual({ ...binding.selection() }, ACCOUNT_DEPOSIT);
    assert.equal(binding.positionVersion(), 3);
});

test("a return of a requester's personal receipt deposits into the picked position", () => {
    const { binding, hints } = load({ kind: 'REQUESTER_RETURN', recipient: 'r-person' }, BANK);
    binding.sync(true);

    assert.equal(binding.entersAccountPosition(), true);
    assert.equal(BANK.purpose(), 'settlementDeposit');
    assert.equal(BANK.excluded(), undefined);
    assert.equal(hints.deposit.hidden, false);
    assert.equal(hints.returning.hidden, true);
    assert.deepEqual({ ...binding.selection() }, ACCOUNT_DEPOSIT);
});

test('a designated account returns a personal receipt by a transfer into the picked position', () => {
    const { binding, hints, justification } = load(
        { kind: 'REQUESTER_RETURN', recipient: 'r-account' },
        BANK,
    );
    binding.sync(true);

    assert.equal(binding.entersAccountPosition(), true);
    assert.equal(BANK.purpose(), 'settlementDeposit');
    assert.equal(BANK.excluded(), 'designated-account');
    assert.equal(hints.returning.hidden, false);
    assert.equal(hints.deposit.hidden, true);
    assert.equal(justification.shown, true);
    assert.deepEqual(
        { ...binding.selection() },
        {
            type: 'TRANSFER',
            accountOnly: true,
            accountId: 'designated-account',
            targetAccountId: 'position-account',
        },
    );
    justification.value = ' Rückgabe ';
    assert.equal(binding.selection().justification, 'Rückgabe');
});

test('a designated account without a returnable receipt offers no transfer', () => {
    const { binding } = load(
        { kind: 'REQUESTER_RETURN', recipient: 'r-account' },
        { ...BANK, returnAccounts: {} },
    );
    binding.sync(true);

    assert.equal(binding.selection(), null);
});

test('a disabled Bank choice hides every explanation and control', () => {
    for (const purpose of [
        { kind: 'COLLECTION' },
        { kind: 'HANDOVER', recipient: 'r-account' },
        { kind: 'HANDOVER', recipient: 'r-person' },
        { kind: 'REQUESTER_RETURN', recipient: 'r-account' },
    ]) {
        const { binding, hints, account, justification } = load(purpose, BANK);
        binding.sync(false);

        assert.equal(account.shown, false);
        assert.equal(justification.shown, false);
        for (const hint of Object.values(hints)) assert.equal(hint.hidden, true);
    }
});

if (failures) {
    process.exitCode = 1;
} else {
    console.log('orders-money-player-bank tests passed');
}
