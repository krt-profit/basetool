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

/** Tests of the stop of a flight: ticks, traded values, the plan that follows and giving up. */

import assert from 'node:assert/strict';
import test from 'node:test';
import { FLIGHT, openFlight } from './flight-page.mjs';
import { flight, later, load as job } from './flight-harness.mjs';

const TICK = `PUT ${FLIGHT}/flight-1/loading-jobs/buy`;

/** Replaces what is known of the job "buy". */
const bought = (state, extra) => ({
    loadingJobs: state.loadingJobs.map((one) => (one.id === 'buy' ? { ...one, ...extra } : one)),
});

/** Answers a tick with the flight that holds it. */
const ticking =
    (state, extra = {}) =>
    ({ ticked, scu, price }) => ({
        body: later(state, {
            ...bought(state, {
                actualScu: ticked ? scu : null,
                actualPrice: ticked ? price : null,
                version: 1,
            }),
            ...extra,
        }),
    });

/** A new plan that sells less. */
const CHANGE = {
    keptPlan: false,
    before: { profit: 1000, seconds: 900, profitPerHour: 4000, profitPerShip: [1000] },
    lines: [
        {
            status: 'CHANGED',
            commodityId: 'gold',
            commodityName: 'Gold',
            buyTerminalName: 'Terminal a',
            sellTerminalName: 'Terminal b',
            scuBefore: 10,
            scuAfter: 6,
        },
    ],
};

/** Types into a field of the form. */
function type(view, name, value) {
    const field = view().querySelector(`[data-flight-value="${name}"]`);
    field.value = value;
    field.fire('input');
}

/** Taps a checkbox as a browser does. */
async function tap({ view, settle }, id) {
    const box = view().querySelector(`[data-flight-tick="${id}"]`);
    box.checked = !box.checked;
    box.fire('change');
    await settle();
}

test('one tap ticks a loading job with the planned quantity and price', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, { [TICK]: ticking(state) });
    await tap(page, 'buy');
    assert.deepEqual(page.asked(TICK).at(-1).payload, {
        ticked: true,
        scu: 10,
        price: 5,
        version: 0,
    });
    assert.match(page.text(), /flight\.job\.actual<10\|5>/);
    assert.ok(page.view().querySelector('.flight-job__instead') === null);
    assert.equal(page.view().querySelector('[data-flight-tick="buy"]').checked, true);
    assert.match(page.text(), /flight\.done</);
    assert.ok(page.view().querySelector('[data-flight-card]') === null);
});

test('a tap on a ticked job takes the tick back', async () => {
    const plan = flight(['a', 'b']);
    const state = { ...plan, ...bought(plan, { actualScu: 10, actualPrice: 5, version: 3 }) };
    const page = await openFlight(state, { [TICK]: ticking(state) });
    await tap(page, 'buy');
    assert.deepEqual(page.asked(TICK).at(-1).payload, { ticked: false, version: 3 });
    assert.equal(page.view().querySelector('[data-flight-tick="buy"]').checked, false);
});

test('a refused tick says why and shows the box as the job is', async () => {
    const page = await openFlight(flight(['a', 'b']), {
        [TICK]: () => ({ status: 400, body: { detail: 'Passt nicht in den Frachtraum.' } }),
    });
    await tap(page, 'buy');
    assert.equal(page.did.errors.at(-1), 'Passt nicht in den Frachtraum.');
    assert.equal(page.view().querySelector('[data-flight-tick="buy"]').checked, false);
});

test('without a connection a tick is refused and nothing is sent, then or later', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, { [TICK]: ticking(state) });
    globalThis.window.navigator.onLine = false;
    await tap(page, 'buy');
    globalThis.window.navigator.onLine = true;
    await page.signal();
    assert.match(page.did.errors.at(-1), /^flight\.not\.offline/);
    assert.deepEqual(page.asked(TICK), []);
    assert.equal(page.view().querySelector('[data-flight-tick="buy"]').checked, false);
});

test('"Menge/Preis" opens prefilled and ticks with what was entered', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, { [TICK]: ticking(state) });
    const { view, press } = page;
    await press('[data-flight-act="values"]');
    const values = () =>
        view()
            .querySelectorAll('[data-flight-value]')
            .map((field) => field.value);
    assert.deepEqual(values(), ['10', '5']);
    type(view, 'scu', '6');
    type(view, 'price', '5.25');
    await page.signal();
    assert.deepEqual(values(), ['6', '5.25']);
    view().querySelector('[data-flight-values]').fire('submit');
    await page.settle();
    assert.deepEqual(page.asked(TICK).at(-1).payload, {
        ticked: true,
        scu: 6,
        price: 5.25,
        version: 0,
    });
    assert.ok(view().querySelector('[data-flight-values]') === null);
    assert.match(view().querySelector('.flight-job__instead').textContent, /instead<10\|5>/);
});

test('an empty value sends nothing', async () => {
    const page = await openFlight(flight(['a', 'b']));
    await page.press('[data-flight-act="values"]');
    type(page.view, 'scu', '');
    page.view().querySelector('[data-flight-values]').fire('submit');
    await page.settle();
    assert.deepEqual(page.asked(TICK), []);
});

test('a form echoes the job it was opened on, and after a refusal the current one', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, { [TICK]: () => ({ status: 409, body: {} }) });
    await page.press('[data-flight-act="values"]');
    type(page.view, 'scu', '6');
    page.held.state = later(state, bought(state, { plannedScu: 8, version: 4 }));
    await page.signal();
    const submit = async () => {
        page.view().querySelector('[data-flight-values]').fire('submit');
        await page.settle();
        return page.asked(TICK).at(-1).payload;
    };
    assert.equal((await submit()).version, 0);
    assert.match(page.did.errors.at(-1), /^flight\.not\.changed/);
    const again = await submit();
    assert.equal(again.version, 4);
    assert.equal(again.scu, 6);
});

test('a tick that plans the rest anew explains it until the convoy or the route moves on', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, {
        [TICK]: ticking(state, {
            routeCounter: 1,
            change: CHANGE,
            shipStates: [{ aboard: [{ commodityId: 'gold', scu: 12, value: 60 }] }],
        }),
    });
    const card = () => page.view().querySelector('[data-flight-card]');
    await page.press('[data-flight-act="values"]');
    type(page.view, 'scu', '12');
    page.view().querySelector('[data-flight-values]').fire('submit');
    await page.settle();
    const text = card().textContent;
    assert.match(text, /side\.PURCHASE<\{0\}\|\{1\}> Gold: flight\.job\.actual<12\|5>/);
    assert.match(text, /flight\.job\.instead<10\|5>/);
    assert.match(text, /Gold · Terminal a → Terminal b: 10 → 6 SCU/);
    assert.match(text, /flight\.card\.unsold<2\|Gold>/);
    assert.match(text, /flight\.card\.untick/);
    page.held.state = later(state, { routeCounter: 2 }, 5);
    await page.signal();
    assert.ok(card() === null);
});

test('a purchase the convoy left behind counts for nothing that is left without a buyer', async () => {
    const state = flight(['a', 'b', 'c'], {
        step: 2,
        loadingJobs: [
            job('left', 0, 'PURCHASE'),
            job('buy', 1, 'PURCHASE', { commodityId: 'spice', commodityName: 'Spice' }),
            job('sell', 2, 'SALE', { commodityId: 'spice', plannedScu: 6 }),
        ],
    });
    const page = await openFlight(state, {
        [TICK]: ticking(state, {
            routeCounter: 1,
            change: CHANGE,
            shipStates: [{ aboard: [{ commodityId: 'spice', scu: 10, value: 50 }] }],
        }),
    });
    await tap(page, 'buy');
    const card = page.view().querySelector('[data-flight-card]').textContent;
    assert.deepEqual(card.match(/flight\.card\.unsold<[^>]*>/g), ['flight.card.unsold<4|Spice>']);
});

test('another device that ticked shows its new plan without the card', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state);
    page.held.state = later(state, {
        ...bought(state, { actualScu: 6, actualPrice: 5, version: 1 }),
        routeCounter: 1,
    });
    await page.signal();
    assert.match(page.text(), /flight\.job\.actual<6\|/);
    assert.ok(page.view().querySelector('[data-flight-card]') === null);
    assert.match(page.did.successes.at(-1), /^flight\.foreign/);
});

test('a second tap waits for the first and does not turn the box around', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, { [TICK]: ticking(state) });
    const box = page.view().querySelector('[data-flight-tick="buy"]');
    for (const checked of [true, false]) {
        box.checked = checked;
        box.fire('change');
    }
    assert.equal(box.checked, true);
    await page.settle();
    assert.equal(page.asked(TICK).length, 1);
    assert.equal(page.view().querySelector('[data-flight-tick="buy"]').checked, true);
});

test('a tick under way shows that it is being saved', async () => {
    const state = flight(['a', 'b']);
    const stored = Promise.withResolvers();
    const page = await openFlight(state, {
        [TICK]: (tick) => ({ ...ticking(state)(tick), after: stored.promise }),
    });
    const row = () => page.view().querySelector('[data-flight-job="buy"]');
    assert.equal(row().hasAttribute('aria-busy'), false);
    await tap(page, 'buy');
    assert.equal(row().getAttribute('aria-busy'), 'true');
    assert.match(row().textContent, /flight\.job\.saving/);

    stored.resolve();
    await page.settle();
    assert.equal(row().hasAttribute('aria-busy'), false);
    assert.doesNotMatch(row().textContent, /flight\.job\.saving/);
});

test('the buttons of a loading job name its goods', async () => {
    const state = flight(['a', 'b'], {
        loadingJobs: [
            job('one', 0, 'PURCHASE'),
            job('two', 0, 'PURCHASE', { commodityId: 'spice', commodityName: 'Spice' }),
        ],
    });
    const { view } = await openFlight(state);
    const names = view()
        .querySelectorAll('[data-flight-act="values"]')
        .map((button) => button.getAttribute('aria-label'));
    assert.equal(names.length, 2);
    assert.match(names[0], /flight\.values.*side\.PURCHASE.*Gold/);
    assert.match(names[1], /flight\.values.*side\.PURCHASE.*Spice/);
});

test('"Flug abbrechen" asks first and ends the flight', async () => {
    const state = flight(['a', 'b'], { routeCounter: 7 });
    const END = `POST ${FLIGHT}/flight-1/abandon`;
    const page = await openFlight(state, { [END]: () => ({ status: 200, body: null }) });
    page.say(false);
    await page.press('[data-flight-act="abandon"]');
    assert.deepEqual(page.asked(END), []);
    page.say(true);
    await page.press('[data-flight-act="abandon"]');
    assert.deepEqual(page.asked(END).at(-1).payload, { routeCounter: 7 });
});

test('on the way there is no way to give up', async () => {
    const page = await openFlight(flight(['a', 'b'], { step: 1 }));
    assert.ok(page.view().querySelector('[data-flight-act="abandon"]') === null);
});

test('the jobs of each ship tick on their own', async () => {
    const state = flight(['a', 'b'], {
        ships: [{ shipTypeId: 'cutlass' }, { hangarShipId: 'mine' }],
        loadingJobs: [job('buy', 0, 'PURCHASE'), job('buy-2', 0, 'PURCHASE', { ship: 1 })],
    });
    const page = await openFlight(state, { [TICK]: ticking(state) });
    await tap(page, 'buy');
    assert.match(page.text(), /flight\.done\.open<1\|/);
});
