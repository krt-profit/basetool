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
 * Regression tests for the confirmation page of a held change set (REQ-XCH-021, REQ-XCH-045): the
 * page script runs in a vm context over fake elements, with the transport's writes recorded, so
 * what the member reads after each refusal is proven at the script's own seam.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-fetch.js': 'const krtFetch = { write(opts) { __ui.writes.push(opts); } };',
    '/js/kernel/toast.js':
        'function showFrontendErrorToast(message) { __ui.toasts.push(message); }',
};

const STATES = ['cac-loading', 'cac-preview', 'cac-missing', 'cac-failed', 'cac-outcome'];

const PARTS = ['cac-confirm', 'cac-summary', 'cac-hint'];

const HINTS = {
    blueprints: 'hintBlueprints',
    stock: 'hintStock',
    ships: 'hintShips',
    'org-stock': 'hintOrgStock',
    'refinery-orders': 'hintRefineryOrders',
    loaners: 'hintLoaners',
    loadouts: 'hintLoadouts',
    'loadout-notes': 'hintLoadoutNotes',
};

class FakeElement {
    constructor(dataset = {}) {
        this.dataset = dataset;
        this.hidden = true;
        this.textContent = '';
        this.listeners = {};
    }

    addEventListener(type, fn) {
        (this.listeners[type] ||= []).push(fn);
    }

    click() {
        this.listeners.click.forEach((fn) => fn({}));
    }
}

/**
 * Loads the page script for a held change set and confirms it.
 *
 * @returns {object} the elements by id, the recorded confirmation request, all requests and toasts
 */
function confirm() {
    const el = Object.fromEntries([...STATES, ...PARTS].map((id) => [id, new FakeElement()]));
    el['cac-box'] = new FakeElement({ handoffId: 'hid-1' });
    el['cac-i18n'] = new FakeElement({
        refused: 'The application may no longer make this change.',
        keyReused: 'Nothing was changed: another change ran under the same key.',
        done: 'Applied: {0} entries.',
        summary: '{0} changes {2} in {1}; {3} so, {4} not.',
        summaryRemoves: '{0} removes {2} from {1}; {3} so, {4} not.',
        summaryMixed: '{0} changes {2} in {1} and removes {5}; {3} so, {4} not.',
        resourceShips: 'your ships',
        ...Object.fromEntries(Object.values(HINTS).map((key) => [key, `text of ${key}`])),
    });
    const ui = { writes: [], toasts: [] };
    const context = vm.createContext({
        __ui: ui,
        URL,
        document: {
            documentElement: { lang: 'en' },
            getElementById: (id) => el[id] || null,
        },
        window: {
            krtI18nText: (value, key) => value || key,
            location: { href: 'https://localhost/connected-apps/confirm' },
        },
    });
    vm.runInContext(flattenModule('exchange/connected-apps-confirm.js', STUBS), context);
    el['cac-confirm'].click();
    const apply = ui.writes.find((write) => write.url === '/connected-apps/confirm/apply');
    return { el, apply, writes: ui.writes, toasts: ui.toasts };
}

/**
 * Opens the page and answers its preview request.
 *
 * @param {object} result what differs from a preview of two changed ships
 * @returns {object} the elements by id
 */
function preview(result) {
    const { el, writes } = confirm();
    writes[0].onSuccess({
        clientName: 'VerseKit',
        resource: 'ships',
        dryRun: true,
        applied: 2,
        unchanged: 1,
        notApplied: 0,
        removed: 0,
        ...result,
    });
    return el;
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

for (const [resource, key] of Object.entries(HINTS)) {
    test(`a held change of ${resource} says what of it can be taken back`, () => {
        const el = preview({ resource });

        assert.equal(el['cac-hint'].textContent, `text of ${key}`);
        assert.equal(el['cac-preview'].hidden, false);
    });
}

test('a resource without a text of its own promises nothing', () => {
    assert.equal(preview({ resource: 'something-new' })['cac-hint'].textContent, '');
});

test('removals are named as such', () => {
    const summary = (result) => preview(result)['cac-summary'].textContent;

    assert.equal(summary({}), 'VerseKit changes 2 in your ships; 1 so, 0 not.');
    assert.equal(summary({ removed: 2 }), 'VerseKit removes 2 from your ships; 1 so, 0 not.');
    assert.equal(
        summary({ removed: 1 }),
        'VerseKit changes 2 in your ships and removes 1; 1 so, 0 not.',
    );
});

test('a key that stands for another change set says so and offers no retry', () => {
    const { el, apply } = confirm();

    const handled = apply.onError(422, { code: 'IDEMPOTENCY_KEY_REUSED' });

    assert.equal(handled, true, 'the page answers it itself');
    assert.equal(el['cac-outcome'].hidden, false);
    assert.equal(
        el['cac-outcome'].textContent,
        'Nothing was changed: another change ran under the same key.',
    );
    assert.equal(el['cac-preview'].hidden, true, 'the set is gone from the session');
});

test('another 422 keeps the general handling', () => {
    const { apply } = confirm();

    assert.equal(apply.onError(422, { code: 'SOMETHING_ELSE' }), false);
    assert.equal(apply.onError(422, null), false);
});

test('a withdrawn right and an expired set keep their own texts', () => {
    const refused = confirm();
    assert.equal(refused.apply.onError(403, null), true);
    assert.equal(
        refused.el['cac-outcome'].textContent,
        'The application may no longer make this change.',
    );

    const missing = confirm();
    assert.equal(missing.apply.onError(404, null), true);
    assert.equal(missing.el['cac-missing'].hidden, false);
});

test('a batch that met a newer state says so and is previewed again', () => {
    const { el, apply, writes, toasts } = confirm();
    const before = writes.length;

    const handled = apply.onError(409, { code: 'OPTIMISTIC_LOCK', detail: 'Changed meanwhile.' });

    assert.equal(handled, true, 'a reload would lose the id that is gone from the address');
    assert.deepEqual(toasts, ['Changed meanwhile.']);
    assert.equal(writes.length, before + 1);
    assert.equal(writes.at(-1).url, '/connected-apps/confirm/load');
    assert.equal(writes.at(-1).payload.handoffId, 'hid-1');
    assert.equal(el['cac-loading'].hidden, false);
});

test('a batch that met a running write keeps its preview and the general message', () => {
    const { apply, writes } = confirm();
    const before = writes.length;

    assert.equal(apply.onError(409, { code: 'PESSIMISTIC_LOCK', detail: 'Busy.' }), false);
    assert.equal(apply.onError(409, { code: 'HANGAR_LOANERS_BUSY', detail: 'Busy.' }), false);
    assert.equal(writes.length, before);
});

if (failures > 0) {
    process.exit(1);
}
