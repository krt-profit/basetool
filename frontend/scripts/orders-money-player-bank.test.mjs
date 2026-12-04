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
 * Regression tests for the Bank custodians of an order movement (REQ-ORDERS-071): a custodian fixed
 * by the chosen order participant is set without a choice, a missing one is named instead of an
 * empty list, only a custodian the Bank account determines stays a choice, and money paid into the
 * Bank from a holder or a requester's person goes to the account position without any custodian.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/joborder/orders-money-bank.js': [
        'function bindBankAccounts() {',
        '    return {',
        '        load() {},',
        '        refreshSelection() {},',
        '        sync() {},',
        '        loading: () => false,',
        '        custodians: () => __bank.custodians,',
        '        personalReturnAccount: (id) => __bank.returnAccounts?.[id],',
        '        selection: () => __bank.account,',
        '    };',
        '}',
    ].join('\n'),
    '/js/joborder/orders-money-holders.js': [
        'function bankRecipients() { return __bank.bankRecipients; }',
        'function orderHolders() { return __bank.holders; }',
        'function setMoneyOptions(select, rows) { select.setOptions(rows.map(({ id }) => id)); }',
    ].join('\n'),
    '/js/joborder/orders-money-movement-parties.js':
        'function showMovementField(input, enabled) { input.disabled = !enabled; input.shown = enabled; }',
};

/** An element carrying the state the module writes: visibility, text and data attributes. */
class FakeElement {
    constructor(dataset = {}) {
        this.dataset = dataset;
        this.hidden = true;
        this.textContent = '';
        this.disabled = false;
        this.shown = false;
    }
}

/** A select that, like the browser's, keeps a value only when one of its options carries it. */
class FakeSelect extends FakeElement {
    constructor(value = '') {
        super();
        this.options = [''];
        this.current = '';
        this.value = value;
        this.fixedValue = value;
    }

    get value() {
        return this.fixedValue ?? this.current;
    }

    set value(value) {
        this.fixedValue = undefined;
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
 * Binds the module to a fake movement form.
 *
 * @param {{kind: string, recipient?: string}} purpose the selected purpose fields
 * @param {object} bank the custodians, holders, Bank designations and selected account the order offers
 * @returns {object} the binding and the controls it writes
 */
function load(purpose, bank) {
    const kind = new FakeSelect(purpose.kind);
    const controls = {
        recipientId: new FakeSelect(purpose.recipient || ''),
        bankAccountId: new FakeSelect('account'),
        bankCustodian: new FakeSelect(),
        bankTargetCustodian: new FakeSelect(),
        bankJustification: Object.assign(new FakeElement(), { value: '' }),
    };
    const missing = new FakeElement({
        named: '{0} ist kein registrierter Bankhalter.',
        unnamed: 'Der Geldhalter ist kein registrierter Bankhalter.',
    });
    const depositHint = new FakeElement();
    const marked = {
        '[data-money-custodian-missing]': missing,
        '[data-money-account-deposit-hint]': depositHint,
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
        missing,
        depositHint,
        custodian: controls.bankCustodian,
        target: controls.bankTargetCustodian,
        justification: controls.bankJustification,
    };
}

const HOLDERS = [
    { id: 'h-wolpi', userId: 'u-wolpi', label: 'Wolpi', version: 1 },
    { id: 'h-vagabound', userId: 'u-vagabound', label: 'Vagabound', version: 1 },
];
const CUSTODIANS = [
    { id: 'c-wolpi', name: 'Wolpi', userId: 'u-wolpi' },
    { id: 'c-staff', name: 'Staff', userId: 'u-staff' },
];
const BANK = {
    custodians: CUSTODIANS,
    holders: HOLDERS,
    bankRecipients: [],
    account: { id: 'account', name: 'Kollektenkonto', version: 3 },
};
const ACCOUNT_DEPOSIT = {
    type: 'DEPOSIT',
    accountOnly: true,
    accountId: 'account',
    paymentReported: true,
};

/**
 * A requester handover of the given source holder.
 *
 * @param {string} sourceHolderId the paying order holder
 * @param {string} recipientId the requester designation
 */
function handover(sourceHolderId, recipientId) {
    return { command: 'movements', terms: { kind: 'HANDOVER', sourceHolderId, recipientId } };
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

test('a paying holder who is a custodian is set without a choice', () => {
    const { binding, missing, custodian } = load({ kind: 'HANDOVER', recipient: 'r-person' }, BANK);
    binding.sync(handover('h-wolpi', 'r-person'), true);

    assert.equal(custodian.value, 'c-wolpi');
    assert.equal(custodian.shown, false);
    assert.equal(missing.hidden, true);
    assert.equal(binding.selection().custodianId, 'c-wolpi');
});

test('a paying holder who is no custodian is named instead of an empty choice', () => {
    const { binding, missing, custodian } = load({ kind: 'HANDOVER', recipient: 'r-person' }, BANK);
    binding.sync(handover('h-vagabound', 'r-person'), true);

    assert.equal(custodian.value, '');
    assert.equal(custodian.shown, false);
    assert.equal(missing.hidden, false);
    assert.equal(missing.textContent, 'Vagabound ist kein registrierter Bankhalter.');
    assert.equal(binding.selection(), null);
});

test('a credit to a designated account keeps the receiving custodian a choice', () => {
    const bank = { ...BANK, bankRecipients: [{ id: 'r-account', label: 'KRT', active: true }] };
    const { binding, missing, custodian, target } = load(
        { kind: 'HANDOVER', recipient: 'r-account' },
        bank,
    );
    binding.sync(handover('h-wolpi', 'r-account'), true);

    assert.equal(custodian.value, 'c-wolpi');
    assert.equal(target.shown, true);
    assert.deepEqual(target.options, ['', 'c-wolpi', 'c-staff']);
    assert.equal(target.value, '');
    assert.equal(missing.hidden, true);
});

test('a collection deposits into the account position and leaves the custodian to the Bank', () => {
    const { binding, missing, depositHint, custodian, target, justification } = load(
        { kind: 'COLLECTION' },
        BANK,
    );
    binding.sync(
        { command: 'movements', terms: { kind: 'COLLECTION', sourceHolderId: 'h-vagabound' } },
        true,
    );

    assert.equal(binding.depositsToAccount(), true);
    assert.equal(custodian.shown, false);
    assert.equal(target.shown, false);
    assert.equal(justification.shown, false);
    assert.equal(missing.hidden, true);
    assert.equal(depositHint.hidden, false);
    assert.deepEqual({ ...binding.selection() }, ACCOUNT_DEPOSIT);
    assert.equal(binding.positionVersion(), 3);
    assert.equal(binding.accountName(), 'Kollektenkonto');
});

test("a return of the requester's personal receipt deposits into the account position", () => {
    const { binding, missing, depositHint, custodian } = load(
        { kind: 'REQUESTER_RETURN', recipient: 'r-person' },
        BANK,
    );
    binding.sync(
        {
            command: 'movements/settlement',
            terms: { kind: 'REQUESTER_RETURN', recipientId: 'r-person' },
        },
        true,
    );

    assert.equal(binding.depositsToAccount(), true);
    assert.equal(custodian.shown, false);
    assert.equal(missing.hidden, true);
    assert.equal(depositHint.hidden, false);
    assert.deepEqual({ ...binding.selection() }, ACCOUNT_DEPOSIT);
});

test('a return from a designated account keeps the paying custodian a choice', () => {
    const bank = {
        ...BANK,
        bankRecipients: [{ id: 'r-account', label: 'KRT', active: true }],
        returnAccounts: { 'r-account': 'account' },
    };
    const { binding, depositHint, custodian } = load(
        { kind: 'REQUESTER_RETURN', recipient: 'r-account' },
        bank,
    );
    binding.sync(
        {
            command: 'movements/settlement',
            terms: {
                kind: 'REQUESTER_RETURN',
                recipientId: 'r-account',
                destinationHolderId: 'h-wolpi',
            },
        },
        true,
    );

    assert.equal(binding.depositsToAccount(), false);
    assert.equal(depositHint.hidden, true);
    assert.equal(custodian.shown, true);
    assert.deepEqual(custodian.options, ['', 'c-wolpi', 'c-staff']);
    assert.equal(binding.selection(), null);
    custodian.value = 'c-staff';
    assert.equal(binding.selection().type, 'WITHDRAWAL');
    assert.equal(binding.selection().custodianId, 'c-staff');
});

test('a disabled Bank choice hides the deposit hint', () => {
    const { binding, depositHint } = load({ kind: 'COLLECTION' }, BANK);
    binding.sync(
        { command: 'movements', terms: { kind: 'COLLECTION', sourceHolderId: 'h-wolpi' } },
        false,
    );

    assert.equal(depositHint.hidden, true);
});

test('a disabled Bank choice shows no custodian message', () => {
    const { binding, missing } = load({ kind: 'HANDOVER', recipient: 'r-person' }, BANK);
    binding.sync(handover('h-vagabound', 'r-person'), false);

    assert.equal(missing.hidden, true);
});

if (failures) {
    process.exitCode = 1;
} else {
    console.log('orders-money-player-bank tests passed');
}
