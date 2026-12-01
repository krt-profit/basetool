/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const source = flattenModule('joborder/orders-money-recovery.js', {
    ...UI_STUBS,
    '/js/kernel/krt-fetch.js': 'const krtFetch = transport;',
    '/js/joborder/joborder-hooks.js':
        'const joborderHooks = { refreshOrderSection: async () => [true] };',
});
const draftUrl = '/orders/order/money/draft';

/** Models the three recovery controls and lets tests await the bound retry click. */
class Control {
    hidden = true;
    dataset = {};
    addEventListener(event, listener) {
        this[event] = listener;
    }
    setAttribute() {}
}

/** Binds the shipped recovery flow to a shared slot and an authoritative outcome lookup. */
function fixture(command = 'provisions') {
    const banner = new Control();
    const retry = new Control();
    const check = new Control();
    const root = {
        dataset: { orderId: 'order' },
        querySelector: (selector) =>
            ({
                '[data-money-recovery]': banner,
                '[data-money-retry]': retry,
                '[data-money-check]': check,
            })[selector],
    };
    const original = {
        reference: randomUUID(),
        operationId: randomUUID(),
        command,
        terms: { amount: '17', ...(command === 'bank-replacement' && { revision: 1 }) },
    };
    const state = { draft: original, outcome: null, commands: [], lookups: [] };
    const transport = {
        async getJson(url) {
            if (url === draftUrl) return state.draft;
            state.lookups.push(url);
            if (state.outcome) return state.outcome;
            throw Object.assign(new Error('Missing operation'), { status: 404 });
        },
        async write({ method, url, payload }) {
            if (method === 'DELETE') {
                assert.equal(url, `${draftUrl}/${state.draft.reference}`);
                state.draft = null;
                return { ok: true, status: 204 };
            }
            if (method === 'POST' && url === draftUrl) {
                state.draft = payload;
                return { ok: true, status: 201 };
            }
            state.commands.push({ url, payload });
            return {
                ok: true,
                status: 200,
                body: { operationId: state.draft.operationId, ...state.outcome },
            };
        },
    };
    const context = vm.createContext({
        HTMLElement: Control,
        HTMLButtonElement: Control,
        Error,
        crypto: { randomUUID },
        transport,
    });
    vm.runInContext(source, context);
    const recovery = context.bindMoneyRecovery(root, () => assert.fail('Unexpected refusal'));
    return { original, state, recovery, banner, retry };
}

test('retry sends the exact operation whose lookup returned 404', async () => {
    const { original, recovery, retry, state } = fixture();
    await recovery.recover();
    assert.equal(retry.hidden, false);
    state.outcome = { state: 'POSTED' };
    await retry.click();
    assert.equal(state.commands.length, 1);
    assert.equal(state.commands[0].payload.operationId, original.operationId);
    assert.equal(state.commands[0].payload.amount, original.terms.amount);
    assert.equal(state.draft, null);
});

test('retry after replacement checks the successor without submitting it', async () => {
    const { original, recovery, retry, state } = fixture();
    await recovery.recover();
    const successor = { ...original, operationId: randomUUID(), reference: randomUUID() };
    state.draft = successor;
    await retry.click();
    assert.equal(state.commands.length, 0);
    assert.equal(state.draft, successor);
    assert.equal(state.lookups.at(-1), `/orders/order/money/operations/${successor.operationId}`);
    assert.equal(retry.hidden, false);
});

test('retry after expiry clears recovery and a 204 allows the editor to open', async () => {
    const { recovery, retry, state, banner } = fixture();
    await recovery.recover();
    state.draft = null;
    await retry.click();
    assert.equal(state.commands.length, 0);
    assert.equal(banner.hidden, true);
    let opened = false;
    await recovery.openWhenRecovered(() => {
        opened = true;
    });
    assert.equal(opened, true);
});

for (const stateValue of [undefined, 'UNKNOWN', 'SUBMITTING']) {
    for (const command of ['provisions', 'bank-replacement']) {
        test(`lookup retains ${command} for an unresolved state (${stateValue})`, async () => {
            const { recovery, original, state, retry } = fixture(command);
            state.outcome = {
                operationId: original.operationId,
                state: stateValue,
                linkedRevision: 2,
                amount: '17',
            };
            assert.equal(await recovery.recover(), false);
            assert.equal(state.draft, original);
            assert.equal(state.commands.length, 0);
            assert.equal(retry.hidden, true);
        });
    }
}
test('a submitted command with an unrecognized response stays staged', async () => {
    const { recovery, original, state, banner } = fixture();
    state.draft = null;
    state.outcome = { state: 'UNKNOWN' };
    await recovery.submit({ command: original.command, terms: original.terms }, null);
    assert.ok(state.draft);
    assert.equal(banner.hidden, false);
    assert.equal(state.commands.length, 1);
});

for (const stateValue of [
    'WAITING',
    'AUTHORISED',
    'POSTED',
    'REJECTED',
    'CANCELLED',
    'REVERSED',
    'CLARIFICATION',
]) {
    test(`the authoritative ${stateValue} outcome resolves its own draft`, async () => {
        const { original, recovery, state } = fixture();
        state.outcome = { operationId: original.operationId, state: stateValue };
        assert.equal(await recovery.recover(), true);
        assert.equal(state.draft, null);
    });
}
