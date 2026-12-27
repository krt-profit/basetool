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
import { flight, later, load } from './flight-harness.mjs';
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
    assert.match(page.notice(), /^flight\.conflict\.gone<step\.moved/);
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
        [MOVE]: ({ toStep, stepCounter }) => ({
            body: later(state, { step: toStep, stepCounter: stepCounter + 1 }, toStep),
        }),
    });
    const tap = async () => {
        page.view().querySelector('[data-flight-act="on"]').click();
        await page.settle();
    };
    await tap();
    await tap();
    assert.deepEqual(
        page.asked(MOVE).map(({ payload }) => payload),
        [{ fromStep: 0, toStep: 1, stepCounter: 0 }],
    );
    await page.elapse(500);
    await tap();
    assert.deepEqual(page.asked(MOVE).at(-1).payload, { fromStep: 1, toStep: 2, stepCounter: 1 });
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
    assert.deepEqual(page.asked(MOVE).at(-1).payload, { fromStep: 0, toStep: 1, stepCounter: 0 });
    assert.equal(page.notice(), '', 'the convoy is where the member wanted it');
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
    assert.equal(page.notice(), '');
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
        assert.equal(page.notice(), '');
        assert.match(page.did.errors.at(-1), /^flight\.not\.ended/);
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
        assert.equal(page.notice(), '', String(status));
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
    assert.equal(page.notice(), 'not here');
    assert.match(page.view().querySelector('#flight-step').textContent, /flight\.leg\.to/);
});

/** Opens the timeline of a flight and leaves it with a double tap on "Zurück zum Flug". */
async function doubleTapBack(state, answers) {
    const page = await openFlight(state, answers);
    await page.press('[data-flight-act="adjust"]');
    await page.elapse(500);
    page.view().querySelector('[data-flight-act="adjusted"]').click();
    page.view().querySelector('[data-flight-foot]').children.at(-1).click();
    await page.settle();
    return page;
}

test('a double tap on "Zurück zum Flug" neither moves the convoy nor ends the flight', async () => {
    const moving = await doubleTapBack(flight(['a', 'b', 'c']), {});
    assert.deepEqual(moving.asked(MOVE), []);
    await moving.press('[data-flight-act="on"]');
    assert.equal(moving.asked(MOVE).length, 1);

    const done = (id, at, side) => load(id, at, side, { actualScu: 10, actualPrice: 5 });
    const last = await doubleTapBack(
        flight(['a', 'b'], {
            step: 2,
            loadingJobs: [done('buy', 0, 'PURCHASE'), done('sell', 1, 'SALE')],
        }),
        {},
    );
    assert.deepEqual(last.asked(`POST ${FLIGHT}/flight-1/finish`), []);
    assert.equal(
        last.view().querySelector('[data-flight-act="finish"]').getAttribute('aria-disabled'),
        'true',
    );
});

test('a tap that opens the flight does not press the button that appears under it', async () => {
    const page = await openFlight(flight(['a', 'b']), {}, { rested: false });
    page.view().querySelector('[data-flight-act="on"]').click();
    await page.settle();
    assert.deepEqual(page.asked(MOVE), []);
});

test('an edit to run again waits for the write that is under way', async () => {
    const state = flight(['a', 'b', 'c', 'd'], { routeCounter: 4, undoSteps: 1 });
    const undone = Promise.withResolvers();
    const page = await outrunPage(state, ['a', 'b', 'x', 'c', 'd'], {
        [`POST ${FLIGHT}/flight-1/undo`]: () => ({
            body: { ...page.held.state, undoSteps: 0, routeCounter: 6 },
            after: undone.promise,
        }),
    });
    await page.press('[data-route-edit="down"][data-stop="2"]');
    page.held.state = { ...page.held.state, undoSteps: 1 };
    await page.signal();
    await page.press('[data-route-edit="undo"]');
    const act = (name) => page.view().querySelector(`[data-flight-act="${name}"]`);
    for (const name of ['again', 'drop']) {
        assert.equal(act(name).getAttribute('aria-disabled'), 'true', name);
        await page.press(`[data-flight-act="${name}"]`);
    }
    assert.equal(page.asked(REPLAN).length, 1);

    undone.resolve();
    await page.settle();
    assert.equal(act('again').getAttribute('aria-disabled'), null);
    assert.equal((await page.again()).edit.base.routeCounter, 6);
});

test('a tick that arrives after its error is the own one, whoever tells of it', async () => {
    const state = flight(['a', 'b']);
    const page = await openFlight(state, {
        [TICK]: () => ({ status: 504, body: { detail: 'late' } }),
    });
    const box = () => page.view().querySelector('[data-flight-tick="buy"]');
    box().checked = true;
    box().fire('change');
    await page.settle();
    assert.match(page.notice(), /^flight\.not\.unknown/);
    assert.equal(box().checked, false);

    const [buy, sell] = state.loadingJobs;
    page.held.state = later(state, {
        loadingJobs: [{ ...buy, actualScu: 10, actualPrice: 5, version: 1 }, sell],
    });
    await page.signal();
    assert.equal(box().checked, true);
    assert.equal(page.did.successes.length, 1);
    assert.match(page.did.successes[0], /^flight\.late/);
});

test('an end that arrives late shows the end of the flight', async () => {
    const line = (id, endedAt) => ({ id, endedAt, title: `Flug ${id}`, outcome: 'ABANDONED' });
    for (const [act, step] of [
        ['abandon', 0],
        ['finish', 2],
    ]) {
        const state = flight(['a', 'b'], { step, loadingJobs: [] });
        const entries = '/api/proxy/trade-routes/flight-history';
        const own = line('own', '2026-01-01T12:00:00Z');
        const page = await openFlight(state, {
            [`POST ${FLIGHT}/flight-1/${act}`]: () => ({ status: 504 }),
            [`GET ${entries}`]: () => ({
                body: [
                    line('newer', '2026-01-01T13:00:00Z'),
                    own,
                    line('older', state.lastWriteAt),
                ],
            }),
            [`GET ${entries}/own`]: () => ({ body: { line: own } }),
        });
        await page.press(`[data-flight-act="${act}"]`);
        assert.match(page.notice(), /^flight\.not\.unknown/);
        assert.deepEqual(page.did.closed, []);

        page.held.state = null;
        await page.signal();
        assert.match(page.text(), /Flug own/, act);
        assert.deepEqual(page.did.closed, []);
        assert.equal(page.did.successes.length, 1);
        assert.match(page.did.successes[0], /^flight\.over/);
    }
});

test('an end that arrives late is told once although its entry cannot be read', async () => {
    const state = flight(['a', 'b'], { loadingJobs: [] });
    const page = await openFlight(state, {
        [`POST ${FLIGHT}/flight-1/abandon`]: () => ({ status: 504 }),
        'GET /api/proxy/trade-routes/flight-history': () => ({ status: 503 }),
    });
    await page.press('[data-flight-act="abandon"]');
    page.held.state = null;
    await page.signal();
    assert.deepEqual(page.did.closed, ['flight-layer']);
    assert.equal(page.did.successes.length, 1);
    assert.match(page.did.successes[0], /^flight\.over/);
});

test('a step that waits behind a hung write says so on its button', async () => {
    const answer = Promise.withResolvers();
    const state = flight(['a', 'b', 'c']);
    const page = await openFlight(state, {
        [TICK]: () => ({ status: 200, after: answer.promise }),
    });
    const box = page.view().querySelector('[data-flight-tick="buy"]');
    box.checked = true;
    box.fire('change');
    await page.press('[data-flight-act="on"]');
    assert.match(
        page.view().querySelector('[data-flight-act="on"]').textContent,
        /^flight\.job\.saving/,
    );
    assert.match(page.view().querySelector('[role="status"]').textContent, /flight\.job\.saving/);
    assert.deepEqual(page.asked(MOVE), []);
});
