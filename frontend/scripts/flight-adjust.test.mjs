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

/** Tests of "Route anpassen": what of a flight can change, and the undo the server holds (REQ-TRADE-159). */

import assert from 'node:assert/strict';
import test from 'node:test';
import {
    combined,
    flight,
    later,
    load as loading,
    ratedFlight,
    ratingsRead,
} from './flight-harness.mjs';
import { FLIGHT, openFlight } from './flight-page.mjs';
import { job } from './route-harness.mjs';
import { READ_RATINGS } from './route-page.mjs';

const JOBS = '/api/proxy/trade-routes/jobs';
const REPLAN = `POST ${JOBS}/replan`;
const UNDO = `POST ${FLIGHT}/flight-1/undo`;
const REDO = `POST ${FLIGHT}/flight-1/redo`;
const FIVE = ['a', 'b', 'c', 'd', 'e'];

/** Opens the timeline of a flight whose edits all count. */
async function adjust(state, answers = {}) {
    const page = await openFlight(state, {
        [REPLAN]: () => ({ status: 202, body: job([], { result: { routes: [state.route] } }) }),
        ...answers,
    });
    await page.press('[data-flight-act="adjust"]');
    const edits = (action) =>
        page
            .view()
            .querySelectorAll(`[data-route-edit="${action}"]`)
            .filter((button) => !button.disabled)
            .map(({ dataset }) => Number(dataset.stop));
    const tile = (index) => page.view().querySelector(`[data-route-stop-tile="${index}"]`);
    const edit = async (action, stop) => {
        await page.press(`[data-route-edit="${action}"][data-stop="${stop}"]`);
        return page.asked(REPLAN).at(-1).payload;
    };
    return { ...page, edits, tile, edit };
}

/** Names the terminals of an edit in their order. */
const order = ({ edit }) => edit.stops.map(({ terminalId }) => terminalId).join('');

test('only what follows the current stop can change', async () => {
    const { edits, tile } = await adjust(flight(FIVE, { step: 4 }));
    assert.match(tile(0).textContent, /flight\.stop\.done/);
    assert.match(tile(1).textContent, /flight\.stop\.done/);
    assert.match(tile(2).textContent, /flight\.stop\.current/);
    assert.doesNotMatch(tile(3).textContent, /flight\.stop\./);
    assert.deepEqual(edits('remove'), [3, 4]);
    assert.deepEqual(edits('pin'), [3, 4]);
    assert.deepEqual(edits('up'), [4]);
    assert.deepEqual(edits('down'), [3]);
    assert.deepEqual(edits('insert'), [3, 4, 5]);
});

test('the timeline drops a combined rating too few members stand for by now', async () => {
    const state = flight(['a', 'b']);
    let today = combined(4.25);
    const { tile, held, signal } = await adjust(ratedFlight(state, today), {
        [READ_RATINGS]: () => ratingsRead(state, today),
    });
    assert.match(tile(0).textContent, /rating\.availability<4\|/);
    today = null;
    held.state = ratedFlight(state, null);
    await signal();
    assert.doesNotMatch(tile(0).textContent, /rating\.availability|rating\.members/);
    assert.match(tile(0).textContent, /rating\.none/);
});

test('on a leg the stop it leads to is fixed as well', async () => {
    const { edits, tile } = await adjust(flight(FIVE, { step: 3 }));
    assert.match(tile(1).textContent, /flight\.stop\.done/);
    assert.match(tile(2).textContent, /flight\.stop\.current/);
    assert.deepEqual(edits('remove'), [3, 4]);
});

test('a done stop and a ticked loading job take no mark', async () => {
    const state = flight(['a', 'b', 'c'], {
        step: 2,
        loadingJobs: [
            loading('old', 0, 'PURCHASE'),
            loading('done', 1, 'PURCHASE', { actualScu: 10, actualPrice: 5 }),
            loading('sell', 2, 'SALE'),
        ],
    });
    state.route.stops[1].trades = structuredClone(state.route.stops[0].trades);
    const { edits } = await adjust(state);
    assert.deepEqual(edits('mark'), [2]);
});

test('a mark shows at a done stop no more, and can be taken back at an open one', async () => {
    const mark = (terminalId) => ({
        terminalId,
        commodityId: 'gold',
        side: 'PURCHASE',
        remainingScu: 3,
    });
    const state = flight(['a', 'b', 'c'], { step: 2 });
    state.route.marks = [mark('a'), mark('b')];
    const { edits } = await adjust(state);
    assert.deepEqual(edits('unmark'), [1]);
});

test('a stop that is taken off is demanded no longer', async () => {
    const state = flight(FIVE);
    state.request = { ...state.request, forcedTerminalIds: ['c', 'd'] };
    const { edit } = await adjust(state);
    const removed = await edit('remove', 3);
    assert.deepEqual(removed.edit.request.forcedTerminalIds, ['c']);
});

test('moving, taking off and fixing a stop are edits of the flight', async () => {
    const { edit } = await adjust(flight(FIVE, { step: 2, routeCounter: 6 }));
    const up = await edit('up', 3);
    assert.deepEqual(up.edit.base, { flightId: 'flight-1', routeCounter: 6 });
    assert.deepEqual([order(up), up.mode], ['abdce', 'KEEP']);

    const removed = await edit('remove', 3);
    assert.deepEqual([order(removed), removed.mode], ['abce', 'REPLAN']);

    const pinned = await edit('pin', 3);
    assert.equal(order(pinned), 'abcde');
    assert.deepEqual([pinned.edit.stops[3].pinned, pinned.mode], [true, 'KEEP']);
});

test('the undo count is the one of the server, on every device', async () => {
    const state = flight(FIVE, { undoSteps: 2, redoSteps: 0, routeCounter: 5 });
    const page = await adjust(state, {
        [UNDO]: () => ({ body: later(state, { undoSteps: 1, redoSteps: 1, routeCounter: 6 }) }),
        [REDO]: () => ({ body: later(state, { undoSteps: 2, routeCounter: 7 }, 2) }),
    });
    const button = (action) => page.view().querySelector(`[data-route-edit="${action}"]`);
    assert.match(button('undo').textContent, /flight\.adjust\.undo<2/);
    assert.equal(button('redo').disabled, true);

    await page.press('[data-route-edit="undo"]');
    assert.deepEqual(page.asked(UNDO).at(-1).payload, { routeCounter: 5 });
    assert.match(button('undo').textContent, /flight\.adjust\.undo<1/);
    await page.press('[data-route-edit="redo"]');
    assert.deepEqual(page.asked(REDO).at(-1).payload, { routeCounter: 6 });

    page.held.state = later(state, { undoSteps: 0, routeCounter: 8 }, 3);
    await page.signal();
    assert.match(button('undo').textContent, /flight\.adjust\.undo<0/);
    assert.equal(button('undo').disabled, true);
});

test('the stop index greys the done stops', async () => {
    const { view } = await adjust(flight([...FIVE, 'f'], { step: 4 }));
    const done = view()
        .querySelectorAll('[data-route-jump]')
        .map((chip) => chip.hasAttribute('data-done'));
    assert.deepEqual(done, [true, true, false, false, false, false]);
});

test('"Zurück zum Flug" shows the step again', async () => {
    const { view, press } = await adjust(flight(FIVE));
    assert.ok(view().querySelector('[data-flight-tick]') === null);
    await press('[data-flight-act="adjusted"]');
    assert.ok(view().querySelector('[data-flight-tick]') !== null);
    assert.ok(view().querySelector('[data-route-stop-tile]') === null);
});

test('a press with a finger or a mouse goes to the heading of what it opens, from the top', async () => {
    const page = await openFlight(flight(FIVE));
    const tap = async (act) => {
        const selector = `[data-flight-act="${act}"]`;
        const body = page.view().querySelector('[data-flight-body]');
        body.scrollTop = 300;
        page.view().querySelector(selector).focus();
        const finger = page.hold(selector);
        await finger.release();
        return [page.document.activeElement.id, body.scrollTop];
    };
    assert.deepEqual(await tap('adjust'), ['flight-adjust', 0]);
    await page.elapse(500);
    assert.deepEqual(await tap('adjusted'), ['flight-step', 0]);
});

test('a new edit takes the reason away why the last one did not start', async () => {
    let answer = { status: 429, body: { code: 'TRADE_ROUTE_BUDGET_EXCEEDED', detail: 'budget' } };
    const page = await adjust(flight(FIVE), { [REPLAN]: () => answer });
    await page.edit('pin', 3);
    assert.match(page.notice(), /^budget/);
    answer = new Promise(() => {});
    await page.edit('pin', 3);
    assert.equal(page.notice(), '');
});

test('an edit the busy planner refuses names the reason and the wait', async () => {
    const page = await adjust(flight(FIVE), {
        [REPLAN]: () => ({
            status: 503,
            body: { code: 'TRADE_ROUTE_FAST_LANE_BUSY', detail: 'busy' },
            headers: { 'Retry-After': '2' },
        }),
    });
    await page.edit('pin', 3);
    assert.match(page.notice(), /^status\.fastLaneBusy\S* status\.again<2/);
});
