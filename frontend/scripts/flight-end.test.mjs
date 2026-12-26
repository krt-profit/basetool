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

/** Tests of the last stop, the end screen and building on from there (REQ-TRADE-071, REQ-TRADE-160). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight, load as loading } from './flight-harness.mjs';
import { FLIGHT, openFlight } from './flight-page.mjs';
import { job, route, stop } from './route-harness.mjs';

const JOBS = '/api/proxy/trade-routes/jobs';
const CANDIDATES = `POST ${JOBS}/candidates`;
const REPLAN = `POST ${JOBS}/replan`;
const FINISH = `POST ${FLIGHT}/flight-1/finish`;
const ABANDON = `POST ${FLIGHT}/flight-1/abandon`;
const ENTRY = '/api/proxy/trade-routes/flight-history/e1';
const TITLE = 'Lorville - Area18';

/** Builds a flight at its last stop, with every job ticked. */
const atEnd = (ids, extra = {}) =>
    flight(ids, {
        step: (ids.length - 1) * 2,
        routeCounter: 7,
        loadingJobs: [
            loading('buy', 0, 'PURCHASE', { actualScu: 10, actualPrice: 5 }),
            loading('sell', ids.length - 1, 'SALE', { actualScu: 10, actualPrice: 9 }),
        ],
        ...extra,
    });

/** Builds what the history keeps of the flight. */
const ended = (outcome, extra = {}) => ({
    line: { title: TITLE, outcome, stopReached: 2, earned: 900, planned: 1000 },
    request: {
        ships: [{ shipTypeId: 'cutlass', count: 2, budget: 5000 }],
        startTerminalId: 'a',
        endTerminalId: 'b',
        forcedTerminalIds: ['a'],
        excludedTerminalIds: ['c'],
        objective: 'MAX_PROFIT',
        maxStops: 4,
    },
    ships: [{}],
    route: { stops: [stop('a', []), stop('b', [])] },
    trades: [],
    ...extra,
});

/** Opens a flight that ends with an entry of the history. */
const openEnding = (state, outcome = 'FINISHED', answers = {}, page = {}) =>
    openFlight(
        state,
        {
            [FINISH]: () => ({ body: { historyEntryId: 'e1' } }),
            [ABANDON]: () => ({ body: { historyEntryId: 'e1' } }),
            [`GET ${ENTRY}`]: () => ({ body: ended(outcome) }),
            [CANDIDATES]: () => ({ status: 202, body: job([]) }),
            ...answers,
        },
        page,
    );

const button = ({ view }, act) => view().querySelector(`[data-flight-act="${act}"]`);

test('the last planned stop offers a further stop beside the end of the route', async () => {
    const page = await openEnding(atEnd(['a', 'b']), 'FINISHED', {
        [REPLAN]: () => ({ status: 202, body: job([]) }),
    });
    assert.match(page.view().querySelector('[data-flight-last]').textContent, /^flight\.last/);
    assert.ok(button(page, 'on') === null);
    assert.ok(button(page, 'finish') !== null);

    await page.press('[data-flight-act="append"]');
    assert.equal(page.did.opened.at(-1), 'route-stop-modal');
    const asked = page.asked(CANDIDATES).at(-1).payload;
    assert.equal(asked.position, 2);
    assert.deepEqual(asked.edit.base, { flightId: 'flight-1', routeCounter: 7 });

    const search = page.document.getElementById('route-stop-search');
    search.value = 'Terminal c';
    search.fire('input');
    await page.press('[data-route-take="c"]');
    const { edit } = page.asked(REPLAN).at(-1).payload;
    assert.deepEqual(
        edit.stops.map(({ terminalId }) => terminalId),
        ['a', 'b', 'c'],
    );
});

test('a stop before the last one offers neither', async () => {
    const page = await openEnding(flight(['a', 'b', 'c'], { step: 2 }));
    assert.ok(page.view().querySelector('[data-flight-last]') === null);
    assert.ok(button(page, 'append') === null);
    assert.ok(button(page, 'finish') === null);
});

test('behind the end the route was asked for, a further stop is asked without it', async () => {
    const state = atEnd(['a', 'b']);
    state.request = { ...state.request, startTerminalId: 'a', endTerminalId: 'b' };
    const page = await openEnding(state);
    await page.press('[data-flight-act="append"]');
    assert.match(page.document.getElementById('route-stop-where').textContent, /^where\.after/);
    const { edit } = page.asked(CANDIDATES).at(-1).payload;
    assert.equal(edit.request.endTerminalId, null);
    assert.equal(edit.request.startTerminalId, 'a');
});

test('at the route limit no stop can follow and the note names the next step', async () => {
    const ids = [...'abcdefghij'];
    const page = await openEnding(atEnd(ids));
    assert.equal(button(page, 'append').disabled, true);
    assert.match(
        page.view().querySelector('[data-flight-last]').textContent,
        /^flight\.last\.full<10/,
    );
    assert.equal(button(page, 'finish').disabled, false);
});

test('no stop can follow the return of a round trip', async () => {
    const state = atEnd(['a', 'b', 'a']);
    state.route = route(state.route.stops, { roundTrip: true });
    const page = await openEnding(state);
    assert.equal(button(page, 'append').disabled, true);
    assert.match(
        page.view().querySelector('[data-flight-last]').textContent,
        /^flight\.last\.round/,
    );
});

test('"Route abschließen" shows what the flight earned beside the plan of its start', async () => {
    const page = await openEnding(atEnd(['a', 'b']));
    await page.press('[data-flight-act="finish"]');
    assert.deepEqual(page.did.questions, []);
    assert.deepEqual(page.asked(FINISH).at(-1).payload, { routeCounter: 7 });
    assert.equal(page.did.closed.length, 0);
    assert.match(page.text(), /entry\.outcome\.FINISHED/);
    assert.match(page.text(), new RegExp(TITLE));
    assert.match(page.text(), /flight\.end\.earned.*900.*flight\.end\.planned.*1.000/);
    assert.equal(
        page.view().querySelector('a[data-flight-again]').getAttribute('href'),
        '/trade-routes?flown=e1',
    );
    assert.equal(
        page.view().querySelector('a[data-flight-history]').getAttribute('href'),
        '/trade-routes/routes?tab=flights',
    );

    await page.press('[data-flight-end="save"]');
    assert.equal(page.did.opened.at(-1), 'route-save-modal');
    await page.press('[data-flight-end="close"]');
    assert.equal(page.did.closed.length, 1);
});

test('open loading jobs are named before the route ends', async () => {
    const state = atEnd(['a', 'b'], {
        loadingJobs: [
            loading('buy', 0, 'PURCHASE', { actualScu: 10, actualPrice: 5 }),
            loading('sell', 1, 'SALE'),
        ],
    });
    const page = await openEnding(state);
    page.say(false);
    await page.press('[data-flight-act="finish"]');
    assert.match(page.did.questions[0], /^flight\.finish\.text\.one<1/);
    assert.deepEqual(page.asked(FINISH), []);
    page.say(true);
    await page.press('[data-flight-act="finish"]');
    assert.equal(page.asked(FINISH).length, 1);
});

test('a flight given up shows its end without an offer to fly on', async () => {
    const page = await openEnding(flight(['a', 'b']), 'ABANDONED');
    await page.press('[data-flight-act="abandon"]');
    assert.match(page.text(), /entry\.outcome\.ABANDONED<2/);
    assert.ok(page.view().querySelector('[data-flight-end="on"]') === null);
    assert.equal(page.did.closed.length, 0);
});

test('an end whose entry nobody can show closes the layer and says so', async () => {
    const lost = await openEnding(atEnd(['a', 'b']), 'FINISHED', {
        [`GET ${ENTRY}`]: () => ({ status: 503 }),
    });
    await lost.press('[data-flight-act="finish"]');
    assert.equal(lost.did.closed.length, 1);
    assert.match(lost.did.successes.at(-1), /^flight\.over/);

    const page = await openEnding(atEnd(['a', 'b']), 'FINISHED', {
        [FINISH]: () => {
            page.held.state = null;
            return { status: 409 };
        },
    });
    await page.press('[data-flight-act="finish"]');
    assert.equal(page.did.closed.length, 1);
    assert.match(page.did.successes.at(-1), /^flight\.over/);
});

test('an end whose answer was lost shows the entry of the flight', async () => {
    const { line } = ended('FINISHED');
    const page = await openEnding(atEnd(['a', 'b']), 'FINISHED', {
        [FINISH]: () => {
            page.held.state = null;
            return { status: 502 };
        },
        'GET /api/proxy/trade-routes/flight-history': () => ({
            body: [{ ...line, id: 'e1', endedAt: '2026-01-01T12:00:00Z' }],
        }),
    });
    await page.press('[data-flight-act="finish"]');
    assert.match(page.text(), new RegExp(TITLE));
    assert.equal(page.did.closed.length, 0);
    assert.deepEqual(page.did.errors, []);
});

test('a refused end leaves the flight on the page', async () => {
    const page = await openEnding(atEnd(['a', 'b']), 'FINISHED', {
        [FINISH]: () => ({ status: 409 }),
    });
    await page.press('[data-flight-act="finish"]');
    assert.match(page.did.errors.at(-1), /^flight\.not\.changed/);
    assert.equal(page.did.closed.length, 0);
    assert.ok(button(page, 'finish') !== null);
});

test('"Ab hier weiterbauen" opens the start screen at the last terminal, with nothing aboard', async () => {
    const page = await openEnding(atEnd(['a', 'b']));
    const { document } = page;
    const start = document.createElement('input');
    start.className = 'krt-combobox__input';
    document.getElementById('route-start').parentElement.append(start);
    await page.press('[data-flight-act="finish"]');
    await page.press('[data-flight-end="on"]');
    assert.equal(page.did.closed.length, 1);
    assert.match(page.did.successes.at(-1), /^flight\.on\.done<Terminal b/);

    const begin = document.getElementById('route-begin');
    assert.equal(begin.hidden, false);
    assert.equal(begin.querySelector('[data-route-start="name"]').textContent, 'Terminal b');
    const { edit, position } = page.asked(CANDIDATES).at(-1).payload;
    assert.equal(position, 1);
    assert.deepEqual(edit.stops, [{ terminalId: 'b', pinned: true }]);
    assert.equal(edit.base, undefined);
    const { request } = edit;
    assert.deepEqual(
        [request.startTerminalId, request.endTerminalId, request.forcedTerminalIds],
        ['b', null, []],
    );
    assert.deepEqual(request.ships, [{ shipTypeId: 'cutlass', count: 2, budget: 5000 }]);
    assert.deepEqual([request.objective, request.maxStops], ['MAX_PROFIT', 4]);
    assert.deepEqual(request.excludedTerminalIds, ['c']);
});

test('building on asks before it discards the steps of the planner', async () => {
    const shown = job([route([stop('a', []), stop('c', [])])], { status: 'DONE' });
    const page = await openEnding(
        atEnd(['a', 'b']),
        'FINISHED',
        {},
        {
            work: {
                draft: { ships: [{ shipTypeId: 'cutlass' }] },
                job: shown,
                edits: { 0: { steps: [{ what: 'moved', job: shown, index: 0 }], at: 1 } },
            },
        },
    );
    await page.press('[data-flight-act="finish"]');
    page.say(false);
    await page.press('[data-flight-end="on"]');
    assert.equal(page.did.questions.length, 1);
    assert.equal(page.did.closed.length, 0);
    assert.equal(page.document.getElementById('route-begin').hidden, true);
});
