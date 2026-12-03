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
 * Regression tests for the custodian choice of the Bank confirmation modal (REQ-BANK-061): a
 * linked deposit or withdrawal submitted without a custodian asks the confirming employee for one,
 * a linked request with a fixed custodian shows it read-only, an ordinary request keeps its picker.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/bank/bank-controls.js':
        'function toggleRequiredPicker(row, enabled) { if (row) row.required = enabled; }',
};

/** An element that answers the selectors the modal reads with fixed children. */
class FakeElement {
    /** @param {Record<string, FakeElement>} [children] the elements by selector */
    constructor(children = {}) {
        this.children = children;
        this.hidden = false;
        this.disabled = false;
        this.required = false;
        this.value = '';
        this.textContent = '';
        this.attributes = {};
    }

    /** @param {string} selector the selector the modal asks for */
    querySelector(selector) {
        return this.children[selector] ?? null;
    }

    /** @param {string} name the attribute name */
    getAttribute(name) {
        return this.attributes[name] ?? null;
    }
}

/**
 * Builds the confirmation form and opens it for one queue row.
 *
 * @param {{type: string, linked: boolean, holderId?: string}} request the row's state
 * @returns {Record<string, FakeElement>} the form controls the modal writes
 */
function open({ type, linked, holderId = '' }) {
    const fixedNames = [
        'data-fixed-holder-id',
        'data-fixed-holder',
        'data-fixed-destination-id',
        'data-fixed-destination',
        'data-fixed-holder-row',
        'data-fixed-destination-row',
        'data-fixed-amount',
        'data-fixed-fee',
        'data-fixed-authorisation-hint',
    ];
    const fixedChildren = Object.fromEntries(
        fixedNames.map((name) => [`[${name}]`, new FakeElement()]),
    );
    const controls = {
        source: new FakeElement(),
        account: new FakeElement(),
        destination: new FakeElement(),
        hint: new FakeElement(),
        fixed: new FakeElement(fixedChildren),
        holderRow: fixedChildren['[data-fixed-holder-row]'],
    };
    const form = new FakeElement({
        'button[type="submit"]': new FakeElement(),
        '[data-confirm-source-holder]': controls.source,
        '[data-confirm-account-holder]': controls.account,
        '[data-confirm-destination-holder]': controls.destination,
        '[data-confirm-picker-hint]': controls.hint,
        '[data-confirm-fixed-parties]': controls.fixed,
    });
    const row = new FakeElement({
        '[data-request-amount]': Object.assign(new FakeElement(), { textContent: '40.000' }),
    });
    row.dataset = {
        linkedRequest: linked ? 'true' : 'false',
        linkedHolderId: holderId,
        linkedHolder: holderId ? 'Bankhalter' : '',
        linkedDestinationId: '',
        linkedDestination: '',
    };
    const trigger = new FakeElement();
    trigger.attributes = { 'data-field-reqtype': type };
    trigger.closest = () => row;
    const modal = new FakeElement({ 'form.bank-ajax-form': form });

    const context = vm.createContext({ document: { documentElement: { lang: 'de' } } });
    vm.runInContext(flattenModule('bank/bank-confirm-modal.js', STUBS), context);
    context.applyConfirmModalState(trigger, modal);
    return controls;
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

test('a linked withdrawal without a custodian asks the confirmer for one', () => {
    const controls = open({ type: 'WITHDRAWAL', linked: true });

    assert.equal(controls.account.required, true);
    assert.equal(controls.source.required, false);
    assert.equal(controls.hint.hidden, false);
    assert.equal(controls.holderRow.hidden, true);
});

test('a linked deposit without a custodian asks the confirmer for one', () => {
    const controls = open({ type: 'DEPOSIT', linked: true });

    assert.equal(controls.account.required, true);
    assert.equal(controls.hint.hidden, false);
});

test('a linked withdrawal with a fixed custodian shows it read-only', () => {
    const controls = open({ type: 'WITHDRAWAL', linked: true, holderId: 'h-1' });

    assert.equal(controls.account.required, false);
    assert.equal(controls.hint.hidden, true);
    assert.equal(controls.holderRow.hidden, false);
});

test('a linked account transfer asks for no custodian', () => {
    const controls = open({ type: 'TRANSFER', linked: true });

    assert.equal(controls.account.required, false);
    assert.equal(controls.destination.required, false);
    assert.equal(controls.hint.hidden, true);
});

test('an ordinary withdrawal keeps the source custodian picker', () => {
    const controls = open({ type: 'WITHDRAWAL', linked: false });

    assert.equal(controls.source.required, true);
    assert.equal(controls.account.required, false);
    assert.equal(controls.hint.hidden, false);
});

if (failures) {
    process.exitCode = 1;
} else {
    console.log('bank-confirm-modal tests passed');
}
