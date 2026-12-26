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

/** Tests of storing the route of a flight, by the right on its source (REQ-TRADE-148). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight } from './flight-harness.mjs';
import { openFlight } from './flight-page.mjs';

const ROUTES = '/api/proxy/trade-routes';
const FLOWN = { flightId: 'flight-1', routeCounter: 6 };

/** Opens the timeline of a flight with the ways to store its route. */
async function adjust(extra, answers = {}) {
    const page = await openFlight(flight(['a', 'b'], { routeCounter: 6, ...extra }), {
        [`GET ${ROUTES}/saved`]: () => ({ body: [{ id: 's1', name: 'Gold', contentVersion: 4 }] }),
        ...answers,
    });
    await page.press('[data-flight-act="adjust"]');
    const ways = () =>
        page
            .view()
            .querySelectorAll('[data-flight-store]')
            .map(({ dataset }) => dataset.flightStore);
    const submit = async (name) => {
        page.document.getElementById('route-save-name').value = name;
        page.document.getElementById('route-save-form').onsubmit({ preventDefault() {} });
        await page.settle();
    };
    const state = page.document.getElementById('route-save-state');
    const store = (way) => page.press(`[data-flight-store="${way}"]`);
    return { ...page, ways, submit, state, store };
}

/** A flight of a unit route the member may or may not update. */
const ofUnit = (manageable, answers = {}) =>
    adjust(
        { sourceKind: 'UNIT', unitRouteId: 'u1' },
        {
            [`GET ${ROUTES}/unit`]: () => ({
                body: [
                    {
                        id: 'u1',
                        name: 'Agricium',
                        contentVersion: 9,
                        unit: { id: 'k' },
                        manageable,
                    },
                ],
            }),
            ...answers,
        },
    );

test('a computed and a shared route can only be saved as an own one', async () => {
    assert.deepEqual((await adjust({ sourceKind: 'COMPUTED' })).ways(), ['save']);
    assert.deepEqual((await adjust({ sourceKind: 'SHARED' })).ways(), ['save']);
});

test('a saved route takes the route of the flight once the member agrees', async () => {
    const PUT = `PUT ${ROUTES}/saved/s1/content`;
    const page = await adjust(
        { sourceKind: 'SAVED', savedRouteId: 's1' },
        { [PUT]: () => ({ body: { id: 's1', name: 'Gold', contentVersion: 5 } }) },
    );
    assert.deepEqual(page.ways(), ['update', 'save']);
    page.say(false);
    await page.store('update');
    assert.match(page.did.questions[0], /^flight\.store\.text<Gold/);
    assert.deepEqual(page.asked(PUT), []);

    page.say(true);
    await page.store('update');
    assert.deepEqual(page.asked(PUT).at(-1).payload, { source: FLOWN, contentVersion: 4 });
    assert.ok(page.view().querySelector('#flight-adjust') !== null);
});

test('the route of the flight is saved under a name of its own', async () => {
    const POST = `POST ${ROUTES}/saved`;
    const page = await adjust(
        { sourceKind: 'SAVED', savedRouteId: 's1' },
        { [POST]: () => ({ status: 201, body: { id: 's2' } }) },
    );
    await page.store('save');
    assert.equal(page.did.opened.at(-1), 'route-save-modal');
    await page.submit('Mein Flug');
    assert.deepEqual(page.asked(POST).at(-1).payload, {
        source: FLOWN,
        name: 'Mein Flug',
        note: null,
    });
});

test('a unit route is updated only by who may, everybody else keeps a copy', async () => {
    const PUT = `PUT ${ROUTES}/unit/u1/content`;
    const page = await ofUnit(true, { [PUT]: () => ({ body: { id: 'u1' } }) });
    assert.deepEqual(page.ways(), ['update', 'unit', 'save']);
    await page.store('update');
    assert.deepEqual(page.asked(PUT).at(-1).payload, { source: FLOWN, contentVersion: 9 });

    const reader = await ofUnit(false);
    assert.deepEqual(reader.ways(), ['unit', 'save']);
});

test('the ways to store the route say that they keep the plan only', async () => {
    const page = await adjust({ sourceKind: 'SAVED', savedRouteId: 's1' });
    const [group] = page.view().querySelectorAll('[aria-labelledby="flight-store"]');
    const hint = page.view().querySelector(`#${group.getAttribute('aria-describedby')}`);
    assert.match(hint?.textContent ?? '', /^flight\.store\.hint/);
});

test('a new unit route starts with the unit of the source', async () => {
    const page = await ofUnit(false, {
        [`GET ${ROUTES}/unit/targets`]: () => ({
            body: ['j', 'k'].map((id) => ({ unit: { id, name: id }, routes: 0, limit: 5 })),
        }),
    });
    await page.store('unit');
    assert.equal(page.did.opened.at(-1), 'route-unit-modal');
    assert.equal(page.document.getElementById('route-unit-unit').value, 'k');
});

test('a source that is gone is offered no more', async () => {
    const page = await adjust({ sourceKind: 'SAVED', savedRouteId: 'gone' });
    assert.deepEqual(page.ways(), ['save']);
});

test('a source another device changed meanwhile keeps its content', async () => {
    const page = await adjust(
        { sourceKind: 'SAVED', savedRouteId: 's1' },
        { [`PUT ${ROUTES}/saved/s1/content`]: () => ({ status: 409 }) },
    );
    await page.store('update');
    assert.match(page.did.errors.at(-1), /^flight\.store\.changed/);
});

test('a source deleted meanwhile says so and is offered no more', async () => {
    const kept = [{ id: 's1', name: 'Gold', contentVersion: 4 }];
    const page = await adjust(
        { sourceKind: 'SAVED', savedRouteId: 's1' },
        {
            [`GET ${ROUTES}/saved`]: () => ({ body: kept }),
            [`PUT ${ROUTES}/saved/s1/content`]: () => {
                kept.pop();
                return { status: 404 };
            },
        },
    );
    await page.store('update');
    assert.match(page.did.errors.at(-1), /^conflict\.deleted/);
    assert.deepEqual(page.ways(), ['save']);
});

test('a route nobody can plan today stays unsaved, and the dialog says why', async () => {
    const answers = [
        { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_NOT_PLANNABLE', detail: 'no plan' } },
        { status: 201, body: { id: 's2' } },
    ];
    const page = await adjust({}, { [`POST ${ROUTES}/saved`]: () => answers.shift() });
    await page.store('save');
    await page.submit('Mein Flug');
    assert.equal(page.state.hidden, false);
    assert.equal(page.state.textContent, 'no plan');
    assert.deepEqual([page.did.closed.length, page.did.errors.length], [0, 0]);

    await page.submit('Mein Flug');
    assert.equal(page.state.hidden, true);
    assert.deepEqual(page.did.closed, ['route-save-modal']);
});

test('a used-up budget says when the route can be saved', async () => {
    const page = await adjust(
        {},
        {
            [`POST ${ROUTES}/saved`]: () => ({
                status: 429,
                body: { code: 'TRADE_ROUTE_BUDGET_EXCEEDED', detail: 'too many' },
                headers: { 'Retry-After': '17' },
            }),
        },
    );
    await page.store('save');
    await page.submit('Mein Flug');
    assert.match(page.state.textContent, /^too many status\.again<17/);
});

test('a flight that changed while the dialog was open is read again and then saved', async () => {
    const answers = [
        { status: 409, body: { code: 'OPTIMISTIC_LOCK', detail: 'stale' } },
        { status: 201, body: { id: 's2' } },
    ];
    const page = await adjust({}, { [`POST ${ROUTES}/saved`]: () => answers.shift() });
    await page.store('save');
    page.held.state = { ...page.held.state, routeCounter: 7 };
    await page.submit('Mein Flug');
    assert.match(page.state.textContent, /^flight\.store\.changed/);
    assert.equal(page.did.closed.length, 0);

    await page.submit('Mein Flug');
    assert.deepEqual(
        page.asked(`POST ${ROUTES}/saved`).map(({ payload }) => payload.source.routeCounter),
        [6, 7],
    );
});

test('saving shows that it runs until the answer is there', async () => {
    const { promise, resolve } = Promise.withResolvers();
    const page = await adjust(
        {},
        { [`POST ${ROUTES}/saved`]: () => ({ status: 201, body: {}, after: promise }) },
    );
    await page.store('save');
    const attributes = [];
    const submitter = {
        setAttribute: (name, value) => attributes.push([name, value]),
        removeAttribute: (name) => attributes.push([name]),
    };
    page.document.getElementById('route-save-form').onsubmit({ preventDefault() {}, submitter });
    await page.settle();
    assert.match(page.state.textContent, /store\.running/);
    assert.deepEqual(attributes, [['aria-busy', 'true']]);

    resolve();
    await page.settle();
    assert.equal(page.state.hidden, true);
    assert.deepEqual(attributes.at(-1), ['aria-busy']);
});

test('an update nobody can plan today says so and takes the source for unchanged', async () => {
    const page = await adjust(
        { sourceKind: 'SAVED', savedRouteId: 's1' },
        {
            [`PUT ${ROUTES}/saved/s1/content`]: () => ({
                status: 409,
                body: { code: 'TRADE_ROUTE_FLIGHT_NOT_PLANNABLE', detail: 'no plan' },
            }),
        },
    );
    await page.store('update');
    assert.deepEqual(page.did.errors, ['no plan']);
    assert.deepEqual(page.ways(), ['update', 'save']);
});

test('an update without an answer stays unclear until the next one', async () => {
    for (const status of [0, 502, 503]) {
        const answers = [{ status }, { body: { id: 's1', name: 'Gold', contentVersion: 5 } }];
        const page = await adjust(
            { sourceKind: 'SAVED', savedRouteId: 's1' },
            { [`PUT ${ROUTES}/saved/s1/content`]: () => answers.shift() },
        );
        await page.store('update');
        assert.match(page.notice(), /^store\.unknown/);
        assert.deepEqual(page.did.errors, []);

        await page.store('update');
        assert.equal(page.notice(), '');
    }
});

test('an update under way locks the ways to store the route', async () => {
    const { promise, resolve } = Promise.withResolvers();
    const page = await adjust(
        { sourceKind: 'SAVED', savedRouteId: 's1' },
        {
            [`PUT ${ROUTES}/saved/s1/content`]: () => ({
                body: { id: 's1', name: 'Gold', contentVersion: 5 },
                after: promise,
            }),
        },
    );
    const locked = () =>
        page
            .view()
            .querySelectorAll('[data-flight-store]')
            .map(({ disabled }) => disabled);
    await page.store('update');
    assert.deepEqual(locked(), [true, true]);
    assert.match(page.text(), /store\.running/);

    resolve();
    await page.settle();
    assert.deepEqual(locked(), [false, false]);
    assert.doesNotMatch(page.text(), /store\.running/);
});
