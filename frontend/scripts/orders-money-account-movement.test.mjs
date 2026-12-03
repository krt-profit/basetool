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
 * Regression tests for movements from an order's Bank account position (REQ-ORDERS-069): a
 * handover to a person becomes a reported Bank withdrawal without a custodian, a handover to a
 * designated account stays a transfer, and neither is offered without Bank handling.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/joborder/orders-money-holders.js': [
        'function orderMoneyProjection() { return __order.projection; }',
        'function bankRecipients() { return __order.bankRecipients; }',
        'function orderRecipients() { return __order.recipients; }',
        'function fundedHolders() { return __order.fundedHolders; }',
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
        this.value = '';
    }
}

/** A purpose option with the two labels the module chooses between. */
class FakeOption extends FakeElement {}

/** A select that, like the browser's, keeps a value only when one of its options carries it. */
class FakeSelect extends FakeElement {
    constructor(options = [''], value = '') {
        super();
        this.options = options;
        this.current = options.includes(value) ? value : '';
        this.purposeOptions = {};
    }

    get value() {
        return this.current;
    }

    set value(value) {
        this.current = this.options?.includes(value) ? value : '';
    }

    get selectedOptions() {
        return { item: () => ({ label: this.current }) };
    }

    /** @param {string[]} ids the options after the placeholder */
    setOptions(ids) {
        const kept = this.current;
        this.options = ['', ...ids];
        this.current = this.options.includes(kept) ? kept : '';
    }

    /** @param {string} selector an `option[value="…"]` query */
    querySelector(selector) {
        return this.purposeOptions[/value="([^"]+)"/.exec(selector)?.[1] ?? ''] ?? null;
    }
}

/**
 * A row of the money projection.
 *
 * @param {Record<string, string>} attributes its data attributes
 */
function row(attributes) {
    return { getAttribute: (name) => attributes[name] ?? null };
}

const PURPOSES = [
    'COLLECTION',
    'HANDOVER',
    'PURPOSE_HANDOVER',
    'REQUESTER_RETURN',
    'RELEASE',
    'SHORTAGE',
];

/**
 * Binds the module to a fake movement form.
 *
 * @param {string} purpose the selected movement purpose
 * @param {object} order the positions, designations and holders the order offers
 * @param {boolean} [usesBank] whether the movement uses Bank handling
 * @returns {object} the binding and the controls it writes
 */
function load(purpose, order, usesBank = true) {
    const kind = new FakeSelect(PURPOSES, purpose);
    kind.purposeOptions = {
        HANDOVER: new FakeOption({ holderLabel: 'Hand over', accountLabel: 'Pay out' }),
        PURPOSE_HANDOVER: new FakeOption({ holderLabel: 'Same account', accountLabel: 'Transfer' }),
    };
    const controls = {
        accountHoldingId: new FakeSelect(),
        recipientId: new FakeSelect(),
        sourceType: new FakeSelect(['player', 'account'], 'player'),
        bankJustification: new FakeElement(),
    };
    const hint = new FakeElement();
    const form = {
        elements: { namedItem: (name) => controls[name] },
        querySelector: (selector) => (selector === '[data-money-account-payout-hint]' ? hint : null),
    };
    const rows = {
        '[data-money-account-holding]': order.holdings.map((holding) =>
            row({
                'data-money-account-holding': holding.id,
                'data-holding-label': holding.label,
                'data-version': String(holding.version),
                'data-available': holding.available,
            }),
        ),
        '[data-money-account-return]': [],
    };
    const context = vm.createContext({
        __order: {
            projection: {
                dataset: { targetVersion: '3' },
                querySelectorAll: (selector) => rows[selector] ?? [],
            },
            bankRecipients: order.bankRecipients ?? [],
            recipients: order.recipients ?? [],
            fundedHolders: order.fundedHolders ?? [],
        },
        HTMLElement: FakeElement,
        HTMLSelectElement: FakeSelect,
        HTMLInputElement: FakeElement,
        HTMLOptionElement: FakeOption,
        Error,
    });
    vm.runInContext(flattenModule('joborder/orders-money-account-movement.js', STUBS), context);
    const binding = context.bindAccountMovement(
        form,
        kind,
        () => usesBank,
        () => false,
    );
    binding.refreshPurpose(true);
    binding.sync(true);
    return { binding, controls, hint, kind };
}

/** @param {unknown} value a result built inside the module's context */
function plain(value) {
    return JSON.parse(JSON.stringify(value));
}

const POSITION = { id: 'p-1', label: 'KRT Kasse', version: 2, available: '600000' };
const ANNA = { id: 'r-anna', label: 'Anna', active: true };
const RETIRED = { id: 'r-old', label: 'Old', active: false };
const DESIGNATED_ACCOUNT = { id: 'b-1', label: 'Requester account', active: true };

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

test('a funded position and an active person offer the payout from the account', () => {
    const { binding, controls, hint, kind } = load('HANDOVER', {
        holdings: [POSITION],
        recipients: [ANNA, RETIRED],
        bankRecipients: [DESIGNATED_ACCOUNT],
    });

    assert.equal(binding.canPayOut(), true);
    assert.equal(controls.sourceType.value, 'account');
    assert.equal(controls.accountHoldingId.value, 'p-1');
    assert.deepEqual(controls.recipientId.options, ['', 'r-anna']);
    assert.equal(controls.recipientId.value, 'r-anna');
    assert.equal(hint.hidden, false);
    assert.equal(kind.purposeOptions.HANDOVER.textContent, 'Pay out');
});

test('the payout asks the Bank for a reported withdrawal without a custodian', () => {
    const { binding, controls } = load('HANDOVER', { holdings: [POSITION], recipients: [ANNA] });
    controls.bankJustification.value = ' Pay out collected funds ';

    assert.deepEqual(plain(binding.selection('400000')), {
        command: 'movements',
        terms: {
            amount: '400000',
            recipientId: 'r-anna',
            targetVersion: 3,
            bankHandling: true,
            bank: {
                type: 'WITHDRAWAL',
                accountOnly: true,
                paymentReported: true,
                justification: 'Pay out collected funds',
            },
            sourceAccountHoldingId: 'p-1',
            sourceVersion: 2,
            kind: 'HANDOVER',
        },
    });
});

test('a handover to a designated account stays an unreported transfer', () => {
    const { binding, controls, hint } = load('PURPOSE_HANDOVER', {
        holdings: [POSITION],
        recipients: [ANNA],
        bankRecipients: [DESIGNATED_ACCOUNT],
    });

    assert.deepEqual(controls.recipientId.options, ['', 'b-1']);
    assert.equal(hint.hidden, true);
    const draft = plain(binding.selection('400000'));
    assert.equal(draft.terms.kind, 'PURPOSE_HANDOVER');
    assert.equal(draft.terms.bank.type, 'TRANSFER');
    assert.equal(draft.terms.bank.paymentReported, false);
});

test('without an active person the handover stays with the order holders', () => {
    const { binding, controls, hint, kind } = load('HANDOVER', {
        holdings: [POSITION],
        recipients: [RETIRED],
        fundedHolders: [{ id: 'h-1' }],
    });

    assert.equal(binding.canPayOut(), false);
    assert.equal(controls.sourceType.value, 'player');
    assert.equal(controls.sourceType.shown, false);
    assert.equal(controls.accountHoldingId.shown, false);
    assert.equal(hint.hidden, true);
    assert.equal(kind.purposeOptions.HANDOVER.textContent, 'Hand over');
});

test('a payout is not offered without Bank handling', () => {
    const { binding, controls, hint, kind } = load(
        'HANDOVER',
        { holdings: [POSITION], recipients: [ANNA], fundedHolders: [{ id: 'h-1' }] },
        false,
    );

    assert.equal(binding.active(), false);
    assert.equal(controls.sourceType.shown, false);
    assert.equal(controls.accountHoldingId.shown, false);
    assert.equal(hint.hidden, true);
    assert.equal(kind.purposeOptions.HANDOVER.textContent, 'Hand over');
});

test('a refused payout reopens on its position and payee', () => {
    const { binding, controls } = load('HANDOVER', {
        holdings: [POSITION, { ...POSITION, id: 'p-2' }],
        recipients: [ANNA, { ...ANNA, id: 'r-ben', label: 'Ben' }],
    });

    const restored = binding.restore({
        command: 'movements',
        terms: {
            kind: 'HANDOVER',
            amount: '400000',
            sourceAccountHoldingId: 'p-2',
            recipientId: 'r-ben',
            bank: { type: 'WITHDRAWAL', justification: 'Retry' },
        },
    });

    assert.equal(restored, true);
    assert.equal(controls.sourceType.value, 'account');
    assert.equal(controls.accountHoldingId.value, 'p-2');
    assert.equal(controls.recipientId.value, 'r-ben');
    assert.equal(controls.bankJustification.value, 'Retry');
});

if (failures) {
    process.exitCode = 1;
} else {
    console.log('orders-money-account-movement tests passed');
}
