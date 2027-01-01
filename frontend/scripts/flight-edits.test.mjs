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

/** Tests of the edits of a flight: marks, new prices, ships and an edit the flight outran. */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight, later, load as loading } from './flight-harness.mjs';
import { FLIGHT, openFlight } from './flight-page.mjs';
import { job } from './route-harness.mjs';

const JOBS = '/api/proxy/trade-routes/jobs';
const MARKS = `PUT ${FLIGHT}/flight-1/marks`;
const REPLAN = `POST ${JOBS}/replan`;

/** How long the page waits before it asks for a job again, in milliseconds. */
const ASK_AFTER = 2_000;

const SOLD_OUT = { terminalId: 'a', commodityId: 'gold', side: 'PURCHASE', remainingScu: 3 };
const CHANGE = { keptPlan: false, before: { profit: 1000 }, lines: [] };

/** Answers the marks with the flight that holds them. */
const marking =
    (state) =>
    ({ marks, routeCounter }) => ({
        body: later(state, { route: { ...state.route, marks }, routeCounter: routeCounter + 1 }),
    });

/** Answers a job that ended at once. */
const ended = (result) => ({ status: 202, body: job([], { result }) });

/** Finds the banner of an edit that was not applied. */
const banner = ({ view }) => view().querySelector('[data-flight-conflict]');

test('"Ausverkauft" and "Keine Nachfrage" stand at each open job of their side', async () => {
    const state = flight(['a', 'b'], {
        loadingJobs: [
            loading('buy', 0, 'PURCHASE'),
            loading('sell', 0, 'SALE', { commodityId: 'spice' }),
            loading('done', 0, 'PURCHASE', { commodityId: 'spice', actualScu: 10, actualPrice: 5 }),
        ],
    });
    const { view } = await openFlight(state);
    assert.deepEqual(
        view()
            .querySelectorAll('[data-route-edit="mark"]')
            .map(({ dataset }) => [dataset.side, dataset.commodity]),
        [
            ['SALE', 'spice'],
            ['PURCHASE', 'gold'],
        ],
    );
});

test('a mark is written to the flight and offers another way for the trade', async () => {
    const state = flight(['a', 'b'], { routeCounter: 2 });
    const page = await openFlight(state, {
        [MARKS]: marking(state),
        [`POST ${JOBS}/alternatives`]: () => ended({ alternatives: [] }),
    });
    await page.press('[data-route-edit="mark"]');
    const { document, did } = page;
    document.getElementById('route-mark-left').value = '3';
    document.getElementById('route-mark-form').onsubmit({ preventDefault() {} });
    await page.settle();
    assert.deepEqual(page.asked(MARKS).at(-1).payload, { marks: [SOLD_OUT], routeCounter: 2 });
    assert.equal(did.opened.at(-1), 'route-other-way-modal');
    assert.deepEqual(page.asked(`POST ${JOBS}/alternatives`).at(-1).payload, {
        edit: { base: { flightId: 'flight-1', routeCounter: 3 }, request: undefined },
        stop: 0,
    });
    assert.match(page.text(), /marked\.PURCHASE<3\|/);
    assert.ok(page.view().querySelector('[data-route-edit="mark"]') === null);
});

test('a mark another device set shows here, and can be taken back', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, { [MARKS]: marking(state) });
    page.held.state = later(state, {
        route: { ...state.route, marks: [SOLD_OUT] },
        routeCounter: 1,
    });
    await page.signal();
    assert.match(page.text(), /marked\.PURCHASE<3\|/);
    await page.press('[data-route-edit="unmark"]');
    assert.deepEqual(page.asked(MARKS).at(-1).payload, { marks: [], routeCounter: 1 });
});

test('goods aboard have no other buyer to choose, only a new plan or a further stop', async () => {
    const state = flight(['a', 'b'], { step: 2 });
    state.route.lots = [{ commodityId: 'gold', buyStop: 0, sellStop: 1 }];
    state.route.marks = [{ ...SOLD_OUT, terminalId: 'b', side: 'SALE' }];
    const page = await openFlight(state);
    await page.press('[data-route-edit="alternatives"]');
    const list = page.document.getElementById('route-other-way-list');
    assert.match(list.textContent, /way\.aboard/);
    assert.deepEqual(page.asked(`POST ${JOBS}/alternatives`), []);
});

test('new prices change nothing until the member checks the route', async () => {
    const state = flight(['a', 'b'], { pricesChanged: true, routeCounter: 4 });
    const page = await openFlight(state, {
        [REPLAN]: () => {
            page.held.state = later(state, { pricesChanged: false, routeCounter: 5 });
            return ended({ routes: [{ ...state.route, change: CHANGE }] });
        },
    });
    assert.deepEqual(page.asked(REPLAN), []);
    await page.press('[data-route-edit="check"]');
    const { edit, mode } = page.asked(REPLAN).at(-1).payload;
    assert.deepEqual(edit.base, { flightId: 'flight-1', routeCounter: 4 });
    assert.equal(edit.stops, undefined);
    assert.equal(mode, 'REPLAN');
    assert.match(page.view().querySelector('[data-flight-card]').textContent, /step\.checked/);
    assert.ok(page.view().querySelector('[data-flight-hint="prices"]') === null);
    assert.deepEqual(page.did.successes, []);
});

test('a replan warns before purchase about only the outstanding sale quantity', async () => {
    const state = flight(['a', 'b'], { pricesChanged: true });
    const updated = flight(['a', 'b'], { routeCounter: 1 });
    updated.route.stops[1].trades[0].offeredScu = null;
    const page = await openFlight(state, {
        [REPLAN]: () => {
            page.held.state = later(state, updated);
            return ended({ routes: [{ ...updated.route, change: CHANGE }] });
        },
    });
    const risk = () => page.view().querySelector('[data-flight-hint="demand"]');
    assert.equal(risk(), null);
    await page.press('[data-route-edit="check"]');
    assert.match(risk().textContent, /10 SCU Gold \(Terminal b\)/);
    const heading = () => page.view().querySelector('#flight-step');
    const said = () => page.view().querySelector('[data-flight-said]').textContent;
    assert.equal(heading().getAttribute('aria-describedby'), 'flight-hint-demand');
    assert.equal(risk().id, 'flight-hint-demand');
    assert.ok(said().includes(risk().textContent));
    page.held.state = later(page.held.state, { step: 1 });
    await page.signal();
    assert.equal(heading().getAttribute('aria-describedby'), 'flight-hint-demand');
    page.held.state = later(
        page.held.state,
        {
            step: 2,
            loadingJobs: [
                loading('sell', 1, 'SALE', { plannedScu: 7 }),
                loading('sold', 1, 'SALE', {
                    ship: 1,
                    plannedScu: 3,
                    actualScu: 3,
                    actualPrice: 5,
                }),
            ],
        },
        2,
    );
    await page.signal();
    assert.match(risk().textContent, /7 SCU Gold \(Terminal b\)/);
    assert.ok(said().includes(risk().textContent));
    page.held.state = later(
        page.held.state,
        {
            loadingJobs: [loading('sell', 1, 'SALE', { actualScu: 0, actualPrice: 5 })],
        },
        3,
    );
    await page.signal();
    assert.equal(risk(), null);
    assert.ok(!heading().hasAttribute('aria-describedby'));
    assert.doesNotMatch(said(), /SCU Gold/);
});

test('an edit whose job meets the switched-off route tool says so until the tool answers', async () => {
    const state = flight(['a', 'b'], { pricesChanged: true });
    let answer = { status: 404, body: { code: 'TRADE_ROUTES_DISABLED', detail: 'off' } };
    const page = await openFlight(state, {
        [REPLAN]: () => ({ status: 202, body: job([], { status: 'RUNNING' }) }),
        [`GET ${JOBS}/job`]: () => answer,
    });
    const line = () => page.view().querySelector('#flight-editing');
    await page.press('[data-route-edit="check"]');
    assert.match(line().textContent, /^edit\.running/);

    await page.elapse(ASK_AFTER);
    assert.match(line().textContent, /^status\.off/);
    assert.match(line().className, /alert-warning/);

    answer = { body: job([], { status: 'RUNNING' }) };
    await page.elapse(ASK_AFTER * 2);
    assert.match(line().textContent, /^edit\.running/);

    page.held.state = later(state, { pricesChanged: false, routeCounter: 1 });
    answer = { body: job([{ ...state.route, change: CHANGE }]) };
    await page.elapse(ASK_AFTER);
    assert.ok(line() === null);
    assert.match(page.view().querySelector('[data-flight-card]').textContent, /step\.checked/);
    assert.deepEqual(page.did.errors, []);
});

test('a further edit and storing the route start from the flight, never from the job before', async () => {
    const SAVE = 'POST /api/proxy/trade-routes/saved';
    const state = flight(['a', 'b'], { routeCounter: 4 });
    const page = await openFlight(state, {
        [REPLAN]: ({ edit }) => {
            page.held.state = later(state, { routeCounter: edit.base.routeCounter + 1 });
            return ended({ routes: [{ ...state.route, change: CHANGE }] });
        },
        [SAVE]: () => ({ status: 201, body: { id: 's1' } }),
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="replan"]');
    await page.press('[data-route-edit="replan"]');
    assert.deepEqual(
        page.asked(REPLAN).map(({ payload }) => payload.edit.base),
        [4, 5].map((routeCounter) => ({ flightId: 'flight-1', routeCounter })),
    );

    await page.press('[data-flight-store="save"]');
    page.document.getElementById('route-save-form').onsubmit({ preventDefault() {} });
    await page.settle();
    assert.deepEqual(page.asked(SAVE).at(-1).payload.source, {
        flightId: 'flight-1',
        routeCounter: 6,
    });
});

test('every write to the flight and every edit of it names the kind of device', async () => {
    const state = flight(['a', 'b'], { pricesChanged: true });
    const page = await openFlight(state, {
        [MARKS]: marking(state),
        [REPLAN]: () => ended({ routes: [{ ...state.route, change: CHANGE }] }),
    });
    const device = (call) => page.asked(call).at(-1).headers['X-Flight-Device'];
    await page.press('[data-route-edit="check"]');
    assert.equal(device(REPLAN), 'DESKTOP');

    page.resize(false);
    await page.press('[data-route-edit="mark"]');
    page.document.getElementById('route-mark-left').value = '3';
    page.document.getElementById('route-mark-form').onsubmit({ preventDefault() {} });
    await page.settle();
    assert.equal(device(MARKS), 'PHONE');
    assert.deepEqual(page.asked(`GET ${FLIGHT}`).at(-1).headers, {});
});

test('while an edit runs the view says so and starts no other one', async () => {
    const page = await openFlight(flight(['a', 'b'], { pricesChanged: true }), {
        [REPLAN]: () => ({ status: 202, body: job([], { status: 'RUNNING', result: null }) }),
    });
    await page.press('[data-route-edit="check"]');
    assert.match(page.text(), /edit\.running/);
    assert.equal(page.view().querySelector('[data-route-edit="check"]').disabled, true);
    assert.equal(page.view().querySelector('[data-route-edit="mark"]').disabled, true);
    page.view().querySelector('[data-route-edit="check"]').fire('click');
    await page.settle();
    assert.equal(page.asked(REPLAN).length, 1);
});

test('an edit the flight outran shows what changed and where, and leaves the flight', async () => {
    const state = flight(['a', 'b'], { pricesChanged: true });
    const answers = [{ refusal: 'TRADE_ROUTE_FLIGHT_CHANGED', routes: [] }, { routes: [] }];
    const page = await openFlight(state, {
        [REPLAN]: () => {
            const [result] = answers.splice(0, 1);
            page.held.state = later(state, {
                routeCounter: 1,
                lastDevice: 'PHONE',
                loadingJobs: [
                    { ...state.loadingJobs[0], actualScu: 6, actualPrice: 5, version: 1 },
                    state.loadingJobs[1],
                ],
            });
            return ended(result);
        },
    });
    await page.press('[data-route-edit="check"]');
    const text = banner(page).textContent;
    assert.match(text, /flight\.conflict\.by<flight\.device\.PHONE</);
    assert.match(text, /flight\.conflict\.ticked<side\.PURCHASE<\{0\}\|\{1\}> Gold · Terminal a\|/);
    assert.match(text, /flight\.conflict\.route/);
    assert.match(text, /flight\.conflict\.edit<step\.checked/);
    assert.match(page.text(), /flight\.job\.actual<6\|/);
    assert.ok(page.view().querySelector('[data-flight-card]') === null);
    await page.press('[data-flight-act="again"]');
    assert.equal(page.asked(REPLAN).at(-1).payload.edit.base.routeCounter, 1);
    assert.ok(banner(page) === null);
});

test('an edit on an older state of the flight shows the same banner, which can be dropped', async () => {
    const state = flight(['a', 'b'], { pricesChanged: true });
    const page = await openFlight(state, {
        [REPLAN]: () => {
            page.held.state = later(state, { step: 1, lastClient: 'VerseKit' });
            return { status: 409, body: { code: 'CONFLICT', detail: 'stale' } };
        },
    });
    await page.press('[data-route-edit="check"]');
    assert.match(banner(page).textContent, /flight\.conflict\.by<VerseKit\|/);
    assert.match(banner(page).textContent, /flight\.position\.leg<2\|2>/);
    await page.press('[data-flight-act="drop"]');
    assert.ok(banner(page) === null);
    assert.equal(page.asked(REPLAN).length, 1);
});

test('an edit whose flight another write held is refused without a banner', async () => {
    const page = await openFlight(flight(['a', 'b'], { pricesChanged: true }), {
        [REPLAN]: () => ({
            status: 409,
            body: { code: 'PESSIMISTIC_LOCK', detail: 'held by another write' },
        }),
    });
    await page.press('[data-route-edit="check"]');
    assert.equal(page.notice(), 'held by another write');
    assert.ok(banner(page) === null);
});

test('a refused edit brings its banner into view once and leaves the focus on its button', async () => {
    const state = flight(['a', 'b', 'c']);
    const page = await openFlight(state, {
        [REPLAN]: () => ended({ refusal: 'TRADE_ROUTE_FLIGHT_CHANGED', routes: [] }),
    });
    await page.press('[data-flight-act="adjust"]');
    const body = page.view().querySelector('[data-flight-body]');
    const pin = async () => {
        body.scrollTop = 300;
        const button = page.view().querySelector('[data-route-edit="pin"][data-stop="2"]');
        button.focus();
        button.click();
        await page.settle();
        const { routeEdit, stop } = page.document.activeElement.dataset;
        assert.deepEqual([body.scrollTop, routeEdit, stop], [0, 'pin', '2']);
        assert.ok(banner(page) !== null);
    };
    await pin();

    body.scrollTop = 300;
    page.held.state = later(state, { pricesChanged: true });
    await page.signal();
    assert.ok(banner(page) !== null);
    assert.equal(body.scrollTop, 300, 'a redraw leaves the place the member scrolled to');

    await pin();
});

test('a mark that is refused again takes the banner away while it is written', async () => {
    const state = flight(['a', 'b']);
    const written = Promise.withResolvers();
    const refusal = { status: 409, body: { code: 'OPTIMISTIC_LOCK' } };
    const answers = [refusal, { ...refusal, after: written.promise }];
    const page = await openFlight(state, { [MARKS]: () => answers.shift() });
    const markAsSoldOut = async () => {
        await page.press('[data-route-edit="mark"]');
        page.document.getElementById('route-mark-left').value = '3';
        page.document.getElementById('route-mark-form').onsubmit({ preventDefault() {} });
        await page.settle();
    };
    await markAsSoldOut();
    assert.ok(banner(page) !== null);
    page.window.navigator.onLine = false;
    await markAsSoldOut();
    assert.equal(page.asked(MARKS).length, 1);
    assert.ok(banner(page) !== null, 'without a connection the refused edit stays');

    page.window.navigator.onLine = true;
    await markAsSoldOut();
    assert.equal(page.asked(MARKS).length, 2);
    assert.ok(banner(page) === null);

    written.resolve();
    await page.settle();
    assert.ok(banner(page) !== null);
});

test('a banner that can name no change shows no empty list', async () => {
    const page = await openFlight(flight(['a', 'b'], { pricesChanged: true }), {
        [REPLAN]: () => ended({ refusal: 'TRADE_ROUTE_FLIGHT_CHANGED', routes: [] }),
    });
    await page.press('[data-route-edit="check"]');
    assert.match(banner(page).textContent, /flight\.conflict\.by/);
    assert.ok(banner(page).querySelector('ul') === null);
});

test('an edit that found no route says why without a banner', async () => {
    const page = await openFlight(flight(['a', 'b'], { pricesChanged: true }), {
        [REPLAN]: () => ended({ refusal: 'TRADE_ROUTE_SYSTEM_UNREACHABLE', routes: [] }),
    });
    await page.press('[data-route-edit="check"]');
    assert.match(page.notice(), /^refused\.TRADE_ROUTE_SYSTEM_UNREACHABLE/);
    assert.ok(banner(page) === null);
    assert.equal(page.view().querySelector('[data-route-edit="check"]').disabled, false);
});

test('new ship values are only offered, and taking them over shows the new plan', async () => {
    const state = flight(['a', 'b'], {
        routeCounter: 1,
        ships: [{ hangarShipId: 'mine', shipTypeId: 'hull', plannedScu: 46 }],
        shipStates: [{ aboard: [], gone: false, valuesChanged: true }],
    });
    const SHIPS = `POST ${FLIGHT}/flight-1/ships`;
    const page = await openFlight(state, {
        [SHIPS]: () => ({
            body: later(state, { routeCounter: 2, change: CHANGE, shipStates: [{ aboard: [] }] }),
        }),
    });
    assert.match(page.text(), /flight\.ships\.changed<Rosi \(Hull C\)\|/);
    assert.deepEqual(page.asked(SHIPS), []);
    await page.press('[data-route-edit="ships"]');
    assert.deepEqual(page.asked(SHIPS).at(-1).payload, { routeCounter: 1 });
    assert.match(page.view().querySelector('[data-flight-card]').textContent, /ships\.taken/);
});

test('new ship values the cargo aboard does not fit are refused with the reason, and stay offered', async () => {
    const state = flight(['a', 'b'], {
        shipStates: [{ aboard: [], gone: false, valuesChanged: true }],
    });
    const page = await openFlight(state, {
        [`POST ${FLIGHT}/flight-1/ships`]: () => ({
            status: 409,
            body: { code: 'TRADE_ROUTE_FLIGHT_CARGO_ABOARD', detail: 'does not fit' },
        }),
    });
    await page.press('[data-route-edit="ships"]');
    assert.equal(page.notice(), 'does not fit');
    assert.ok(page.view().querySelector('[data-route-edit="ships"]'));
});

test('a ship that is gone shows as its type, marked, and offers nothing', async () => {
    const state = flight(['a', 'b'], {
        ships: [{ shipTypeId: 'cutlass' }, { hangarShipId: 'sold', shipTypeId: 'cutlass' }],
        shipStates: [{ aboard: [] }, { aboard: [], gone: true, valuesChanged: false }],
    });
    const page = await openFlight(state);
    const names = page
        .view()
        .querySelectorAll('[data-flight-ship] option')
        .map((option) => option.textContent);
    assert.match(names[2], /^2 · flight\.ship\.gone<Cutlass\|/);
    assert.doesNotMatch(names[1], /gone/);
    const hint = page.view().querySelector('[data-flight-hint="gone"]');
    assert.match(hint.textContent, /flight\.ships\.gone<2 · Cutlass\|/);
    assert.equal(hint.querySelectorAll('button').length, 0);
});

test('a purchase below the plan offers to mark it as sold out', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, {
        [`PUT ${FLIGHT}/flight-1/loading-jobs/buy`]: ({ scu, price }) => ({
            body: later(state, {
                routeCounter: 1,
                change: CHANGE,
                loadingJobs: [
                    { ...state.loadingJobs[0], actualScu: scu, actualPrice: price, version: 1 },
                    state.loadingJobs[1],
                ],
            }),
        }),
    });
    await page.press('[data-flight-act="values"]');
    const field = page.view().querySelector('[data-flight-value="scu"]');
    field.value = '6';
    field.fire('input');
    page.view().querySelector('[data-flight-values]').fire('submit');
    await page.settle();
    await page.press('[data-flight-card] [data-route-edit="mark"]');
    assert.equal(page.did.opened.at(-1), 'route-mark-modal');
    assert.match(page.document.getElementById('route-mark-what').textContent, /Gold\|Terminal a>/);
});

test('the dialogs of a page edit the route they were opened for last', async () => {
    const page = await openFlight(null);
    const { editDialogs } = page.module;
    const marked = [];
    const editor = (name) => ({
        choices: { commodity: () => ({ name: 'Gold' }), limits: { routeStops: 10 } },
        route: () => ({ stops: [{ terminalName: name }] }),
        nameOf: () => name,
        held: () => () => true,
        mark: async () => {
            marked.push(name);
            return false;
        },
    });
    const trade = { stop: 0, commodityId: 'gold', side: 'PURCHASE' };
    editDialogs.markTrade(editor('planner'), trade);
    editDialogs.markTrade(editor('flight'), trade);
    assert.match(page.document.getElementById('route-mark-what').textContent, /Gold\|flight>/);
    page.document.getElementById('route-mark-form').onsubmit({ preventDefault() {} });
    await page.settle();
    assert.deepEqual(marked, ['flight']);
});

test('the button that marks a loading job names its commodity and its terminal', async () => {
    const page = await openFlight(flight(['a', 'b']));
    const name = page.view().querySelector('[data-route-edit="mark"]').getAttribute('aria-label');
    assert.match(name, /^mark\.set\.PURCHASE.*: Gold, Terminal a$/);
});
