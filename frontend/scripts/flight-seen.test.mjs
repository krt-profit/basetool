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
 * Tests that every control and dialog of a flight writes what the member saw: the drawn step, loading job,
 * terminal, flight and route counter (REQ-TRADE-158).
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight, later } from './flight-harness.mjs';
import { FLIGHT, openFlight } from './flight-page.mjs';
import { job, route, stop, trade } from './route-harness.mjs';

const JOBS = '/api/proxy/trade-routes/jobs';
const REPLAN = `POST ${JOBS}/replan`;
const MARKS = `PUT ${FLIGHT}/flight-1/marks`;
const MOVE = `POST ${FLIGHT}/flight-1/position`;
const TICK = `PUT ${FLIGHT}/flight-1/loading-jobs/buy`;

/** The flight after another device changed its route to some terminals. */
const rerouted = (state, ids, extra = {}) =>
    later(state, {
        route: route(
            ids.map((id) => stop(id, id === ids.at(-1) ? [trade('SALE')] : [])),
            {},
        ),
        routeCounter: state.routeCounter + 1,
        ...extra,
    });

/** Names the terminals of an edit in their order. */
const order = ({ edit }) => edit.stops.map(({ terminalId }) => terminalId).join('');

/** Answers the first edit as outrun by a change to some terminals, and applies every later one. */
function outrun(held, state, ids) {
    let first = true;
    return () => {
        if (!first) return { status: 202, body: job([], { result: { routes: [state.route] } }) };
        first = false;
        held.state = rerouted(state, ids);
        return {
            status: 202,
            body: job([], { result: { refusal: 'TRADE_ROUTE_FLIGHT_CHANGED', routes: [] } }),
        };
    };
}

/** Opens the timeline of a flight whose first edit another device outruns. */
async function outrunPage(state, ids, answers = {}) {
    const late = {};
    const page = await openFlight(state, { [REPLAN]: () => late.answer(), ...answers });
    late.answer = outrun(page.held, state, ids);
    await page.press('[data-flight-act="adjust"]');
    const again = async () => {
        await page.press('[data-flight-act="again"]');
        return page.asked(REPLAN).at(-1).payload;
    };
    return { ...page, again };
}

test('running an edit again keeps the stop another device inserted', async () => {
    const state = flight(['a', 'b', 'c', 'd'], { routeCounter: 4 });
    for (const [action, wanted] of [
        ['down', 'abxdc'],
        ['remove', 'abxd'],
        ['pin', 'abxcd'],
    ]) {
        const page = await outrunPage(state, ['a', 'b', 'x', 'c', 'd']);
        await page.press(`[data-route-edit="${action}"][data-stop="2"]`);
        assert.equal(page.asked(REPLAN).at(-1).payload.edit.base.routeCounter, 4);
        const repeated = await page.again();
        assert.equal(order(repeated), wanted, action);
        assert.equal(repeated.edit.base.routeCounter, 5);
        const pinned = repeated.edit.stops.find(({ terminalId }) => terminalId === 'c')?.pinned;
        assert.equal(pinned ?? null, action === 'remove' ? null : action === 'pin', action);
    }
});

test('running an edit again whose stop is gone says so and asks for nothing', async () => {
    const state = flight(['a', 'b', 'c', 'd']);
    const page = await outrunPage(state, ['a', 'b', 'd']);
    await page.press('[data-route-edit="down"][data-stop="2"]');
    await page.press('[data-flight-act="again"]');
    assert.equal(page.asked(REPLAN).length, 1);
    assert.match(page.did.errors.at(-1), /^flight\.conflict\.gone<step\.moved/);
    assert.ok(page.view().querySelector('[data-flight-conflict]') === null);
});

test('a further stop goes behind the terminal it was chosen for, also when it is run again', async () => {
    const state = flight(['a', 'b']);
    const page = await outrunPage(state, ['a', 'x', 'b']);
    await page.press('[data-route-edit="insert"][data-stop="1"]');
    const search = page.document.getElementById('route-stop-search');
    search.value = 'Terminal c';
    search.fire('input');
    await page.press('[data-route-take="c"]');
    assert.equal(order(page.asked(REPLAN).at(-1).payload), 'acb');
    assert.equal(order(await page.again()), 'acxb');
});

test('the dialog of a further stop writes on the route it was opened on', async () => {
    const state = flight(['a', 'b'], { routeCounter: 2 });
    const page = await openFlight(state, {
        [REPLAN]: () => ({ status: 409, body: { code: 'OPTIMISTIC_LOCK' } }),
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="insert"][data-stop="1"]');
    page.held.state = rerouted(state, ['x', 'y', 'a', 'b']);
    await page.signal();
    const search = page.document.getElementById('route-stop-search');
    search.value = 'Terminal c';
    search.fire('input');
    await page.press('[data-route-take="c"]');
    const { edit } = page.asked(REPLAN).at(-1).payload;
    assert.equal(order({ edit }), 'acb');
    assert.equal(edit.base.routeCounter, 2);
    assert.ok(page.view().querySelector('[data-flight-conflict]') !== null);
    await page.press('[data-flight-act="again"]');
    assert.equal(order(page.asked(REPLAN).at(-1).payload), 'xyacb');
});

test('a mark is about the terminal its dialog names', async () => {
    const state = flight(['a', 'b', 'c', 'd'], { routeCounter: 1 });
    const answers = [
        () => ({ status: 409, body: { code: 'OPTIMISTIC_LOCK' } }),
        ({ marks }) => ({ body: later(state, { route: { ...state.route, marks } }, 5) }),
    ];
    const page = await openFlight(state, { [MARKS]: (payload) => answers.shift()(payload) });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="mark"][data-stop="3"]');
    page.held.state = rerouted(state, ['a', 'b', 'x', 'c', 'd']);
    await page.signal();
    page.document.getElementById('route-mark-left').value = '3';
    page.document.getElementById('route-mark-form').onsubmit({ preventDefault() {} });
    await page.settle();
    const sent = () => page.asked(MARKS).at(-1).payload;
    const mark = { terminalId: 'd', commodityId: 'gold', side: 'SALE', remainingScu: 3 };
    assert.deepEqual(sent(), { marks: [mark], routeCounter: 1 });
    assert.match(
        page.view().querySelector('[data-flight-conflict]').textContent,
        /flight\.conflict\.edit<step\.marked/,
    );
    await page.press('[data-flight-act="again"]');
    assert.deepEqual(sent(), { marks: [mark], routeCounter: 2 });
});

test('a double tap on "Stopp erledigt" does not skip the leg', async () => {
    const state = flight(['a', 'b', 'c']);
    const page = await openFlight(state, {
        [MOVE]: ({ toStep }) => ({ body: later(state, { step: toStep }, toStep) }),
    });
    const tap = async () => {
        page.view().querySelector('[data-flight-act="on"]').click();
        await page.settle();
    };
    await tap();
    await tap();
    assert.deepEqual(
        page.asked(MOVE).map(({ payload }) => payload),
        [{ fromStep: 0, toStep: 1 }],
    );
    await page.elapse(500);
    await tap();
    assert.deepEqual(page.asked(MOVE).at(-1).payload, { fromStep: 1, toStep: 2 });
});

test('the foot is locked while a move runs', async () => {
    const answer = Promise.withResolvers();
    const state = flight(['a', 'b', 'c'], { step: 1 });
    const page = await openFlight(state, {
        [MOVE]: ({ toStep }) => ({ body: later(state, { step: toStep }), after: answer.promise }),
    });
    const button = (act) => page.view().querySelector(`[data-flight-act="${act}"]`);
    button('on').click();
    await page.settle();
    assert.equal(button('on').getAttribute('aria-disabled'), 'true');
    button('back').click();
    answer.resolve();
    await page.settle();
    assert.equal(page.asked(MOVE).length, 1);
    await page.elapse(500);
    assert.equal(button('on').getAttribute('aria-disabled'), null);
});

test('a step another device took under the finger is not taken twice', async () => {
    const state = flight(['a', 'b', 'c']);
    const page = await openFlight(state, { [MOVE]: () => ({ status: 409, body: {} }) });
    const finger = page.hold('[data-flight-act="on"]');
    page.held.state = later(state, { step: 1 });
    await page.signal();
    await finger.release();
    assert.deepEqual(page.asked(MOVE).at(-1).payload, { fromStep: 0, toStep: 1 });
    assert.deepEqual(page.did.errors, [], 'the convoy is where the member wanted it');
});

test('a tap meant as a tick never takes the tick of another device back', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, { [TICK]: () => ({ status: 409, body: {} }) });
    const finger = page.hold('[data-flight-tick="buy"]');
    page.held.state = later(state, {
        loadingJobs: [
            { ...state.loadingJobs[0], actualScu: 10, actualPrice: 5, version: 1 },
            state.loadingJobs[1],
        ],
    });
    await page.signal();
    await finger.release(() => {
        const box = page.view().querySelector('[data-flight-tick="buy"]');
        box.checked = !box.checked;
        box.fire('change');
    });
    assert.deepEqual(
        page.asked(TICK).map(({ payload }) => payload),
        [{ ticked: true, scu: 10, price: 5, version: 0 }],
    );
    assert.equal(page.view().querySelector('[data-flight-tick="buy"]').checked, true);
    assert.deepEqual(page.did.errors, []);
});

test('only the flight the member was asked about ends', async () => {
    for (const [act, step] of [
        ['abandon', 0],
        ['finish', 2],
    ]) {
        const answer = Promise.withResolvers();
        const state = flight(['a', 'b'], { step, routeCounter: 3 });
        const page = await openFlight(state);
        page.say(answer.promise);
        await page.press(`[data-flight-act="${act}"]`);
        page.held.state = later(state, { id: 'flight-2', routeCounter: 0 });
        await page.signal();
        answer.resolve(true);
        await page.settle();
        assert.deepEqual(page.asked(`POST ${FLIGHT}/flight-2/${act}`), [], act);
        assert.deepEqual(
            page.asked(`POST ${FLIGHT}/flight-1/${act}`).map(({ payload }) => payload),
            [{ routeCounter: 3 }],
        );
        assert.match(page.did.errors.at(-1), /^flight\.not\.changed/);
        assert.deepEqual(page.did.closed, [], 'the flight that runs stays open');
    }
});

test('a tick the server stored counts although its answer was an error', async () => {
    const state = flight(['a', 'b']);
    for (const status of [500, 502, 503, 504]) {
        const page = await openFlight(state, {
            [TICK]: () => {
                page.held.state = later(state, {
                    loadingJobs: [
                        { ...state.loadingJobs[0], actualScu: 10, actualPrice: 5, version: 1 },
                        state.loadingJobs[1],
                    ],
                });
                return { status, body: { detail: 'late' } };
            },
        });
        const box = page.view().querySelector('[data-flight-tick="buy"]');
        box.checked = true;
        box.fire('change');
        await page.settle();
        assert.deepEqual(page.did.errors, [], String(status));
        assert.equal(page.view().querySelector('[data-flight-tick="buy"]').checked, true);
    }
});

test('a tick at a stop the convoy left meanwhile says why and shows where it is', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, {
        [TICK]: () => ({
            status: 400,
            body: { code: 'TRADE_ROUTE_POSITION_INVALID', detail: 'not here' },
        }),
    });
    page.held.state = later(state, { step: 1 });
    const box = page.view().querySelector('[data-flight-tick="buy"]');
    box.checked = true;
    box.fire('change');
    await page.settle();
    assert.equal(page.did.errors.at(-1), 'not here');
    assert.match(page.view().querySelector('#flight-step').textContent, /flight\.leg\.to/);
});
