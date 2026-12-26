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

/** Tests of "Losfliegen" and of the bar every page shows while the member flies. */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight, later } from './flight-harness.mjs';
import { FLIGHT, openFlight, stopClock } from './flight-page.mjs';
import { job, route, stop } from './route-harness.mjs';

const START = `POST ${FLIGHT}`;

/** How long the page waits for an answer, in milliseconds. */
const ANSWER_WITHIN = 10_000;

const HELD = 'GET /api/proxy/trade-routes/jobs/job';
const SAVED = {
    kind: 'saved',
    id: 'r1',
    name: 'Gold',
    note: null,
    code: null,
    contentVersion: 3,
    stored: 'job:0',
};

/** Opens the planner on a computed route, with the flight that runs or none. */
async function openPlanner(state, { source = null, answers = {} } = {}) {
    const shown = job([route([stop('a', []), stop('b', [])])]);
    const page = await openFlight(
        state,
        {
            [HELD]: () => ({ body: shown }),
            [START]: ({ replacesFlightId }) => {
                if ((page.held.state?.id ?? null) !== replacesFlightId) {
                    return { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNS' } };
                }
                page.held.state = flight(['a', 'b'], { id: 'new' });
                return { status: 201, body: page.held.state };
            },
            ...answers,
        },
        { hash: '', work: { draft: {}, job: shown, asked: {}, source } },
    );
    const bar = page.document.getElementById('flight-bar');
    return {
        ...page,
        bar,
        fly: () => page.press('[data-route-action="fly"]'),
        status: () => page.document.getElementById('route-status').textContent,
        layer: () => page.did.opened.length > 0,
    };
}

test('"Losfliegen" names the shown job result and opens the flight', async () => {
    const page = await openPlanner(null);
    assert.equal(page.bar.hidden, true);
    await page.fly();
    assert.deepEqual(page.asked(START).at(-1).payload, {
        jobId: 'job',
        routeIndex: 0,
        sourceKind: 'COMPUTED',
        replacesFlightId: null,
    });
    assert.deepEqual(page.did.questions, []);
    assert.equal(page.layer(), true);
    assert.equal(page.bar.hidden, false);
});

test('a flight of a stored route names it', async () => {
    const saved = await openPlanner(null, { source: SAVED });
    await saved.fly();
    const { sourceKind, savedRouteId } = saved.asked(START).at(-1).payload;
    assert.deepEqual([sourceKind, savedRouteId], ['SAVED', 'r1']);

    const { startedFrom } = saved.module;
    assert.deepEqual(startedFrom({ kind: 'unit', id: 'u1' }), {
        sourceKind: 'UNIT',
        unitRouteId: 'u1',
    });
    assert.deepEqual(startedFrom({ kind: 'shared', id: null }), { sourceKind: 'SHARED' });
});

test('a running flight is only replaced once the member agrees', async () => {
    const page = await openPlanner(flight(['a', 'b'], { id: 'old' }));
    page.say(false);
    await page.fly();
    assert.match(page.did.questions[0], /^flight\.replace\.text/);
    assert.deepEqual(page.asked(START), []);
    assert.equal(page.layer(), false);

    page.say(true);
    await page.fly();
    assert.equal(page.asked(START).at(-1).payload.replacesFlightId, 'old');
    assert.equal(page.layer(), true);
});

test('a start that worked takes the reason of the earlier one away', async () => {
    const page = await openPlanner(null);
    page.window.navigator.onLine = false;
    await page.fly();
    assert.match(page.status(), /^flight\.start\.offline/);
    page.window.navigator.onLine = true;
    await page.fly();
    assert.equal(page.layer(), true);
    assert.doesNotMatch(page.status(), /flight\.start/);
});

test('a start that never arrived is said to be none', async (context) => {
    const timeIsUp = stopClock(context);
    const page = await openPlanner(null, { answers: { [START]: () => ({ status: 504 }) } });
    await page.fly();
    assert.match(page.status(), /^flight\.start\.unknown/);
    await timeIsUp(page);
    assert.match(page.status(), /^flight\.start\.missed/);

    page.window.navigator.onLine = false;
    await page.fly();
    await page.signal();
    assert.match(page.status(), /^flight\.start\.offline/, 'the word of the later start stays');

    page.held.state = flight(['a', 'b'], { id: 'new' });
    await page.signal();
    assert.doesNotMatch(page.status(), /flight\.start/);
    assert.match(page.did.successes.at(-1), /^flight\.late/);
});

test('a start refused late is said to be none, unless a later one has its own word', async (context) => {
    const timeIsUp = stopClock(context);
    for (const isLast of [true, false]) {
        const answer = Promise.withResolvers();
        const page = await openPlanner(null, {
            answers: { [START]: () => ({ status: 400, after: answer.promise }) },
        });
        await page.fly();
        await page.elapse(ANSWER_WITHIN);
        assert.match(page.status(), /^flight\.start\.unknown/);
        if (!isLast) {
            await timeIsUp(page);
            page.window.navigator.onLine = false;
            await page.fly();
        }
        answer.resolve();
        await page.settle();
        assert.match(page.status(), isLast ? /^flight\.start\.refused/ : /^flight\.start\.offline/);
    }
});
test('a second start that meets the first says that the first one runs', async (context) => {
    const timeIsUp = stopClock(context);
    const answers = [
        () => ({ status: 504 }),
        () => {
            page.held.state = flight(['a', 'b'], { id: 'first' });
            return { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNNING' } };
        },
    ];
    const page = await openPlanner(null, { answers: { [START]: () => answers.shift()() } });
    await page.fly();
    await timeIsUp(page);
    await page.fly();
    assert.equal(page.asked(START).length, 2);
    assert.match(page.status(), /^flight\.start\.earlier/);
    assert.equal(page.bar.hidden, false);
    assert.deepEqual(page.did.errors, []);
});

test('a start that arrives after a later one failed takes its reason away', async () => {
    const page = await openPlanner(null, { answers: { [START]: () => ({ status: 504 }) } });
    await page.fly();
    page.window.navigator.onLine = false;
    await page.fly();
    assert.match(page.status(), /^flight\.start\.offline/);
    page.held.state = flight(['a', 'b'], { id: 'new' });
    page.did.heard.online.forEach((run) => run());
    await page.settle();
    assert.doesNotMatch(page.status(), /flight\.start/);
    assert.equal(page.bar.hidden, false);
});

test('a flight another device started meanwhile is neither replaced nor opened', async () => {
    const page = await openPlanner(null, {
        answers: {
            [START]: () => {
                page.held.state = flight(['a', 'b'], { id: 'other' });
                return { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNS' } };
            },
        },
    });
    await page.fly();
    assert.match(page.status(), /^flight\.start\.changed/);
    assert.equal(page.layer(), false);
    assert.equal(page.asked(START).length, 1);
});

test('a start says so when the flight it replaces ended meanwhile', async () => {
    const page = await openPlanner(flight(['a', 'b'], { id: 'old' }), {
        answers: {
            [START]: () => {
                page.held.state = null;
                return { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNS' } };
            },
        },
    });
    page.say(true);
    await page.fly();
    assert.match(page.status(), /^flight\.start\.changed/);
});

test('a start whose answer got lost counts when the new flight runs', async () => {
    const page = await openPlanner(null, {
        answers: {
            [START]: () => {
                page.held.state = flight(['a', 'b'], { id: 'new' });
                return { status: 0 };
            },
        },
    });
    page.window.krtFetch.write = async ({ method, url }) => {
        page.did.asked.push({ call: `${method} ${url}` });
        page.held.state = flight(['a', 'b'], { id: 'new' });
        return { ok: false, status: 0, body: null };
    };
    await page.fly();
    assert.equal(page.layer(), true);
    assert.doesNotMatch(page.status(), /flight\.start/);
});

test('the bar names the route and the place, and follows the other devices', async () => {
    const state = flight(['a', 'b']);
    const page = await openPlanner(state);
    const text = () => page.bar.textContent.replace(/\s+/g, ' ');
    assert.match(text(), /Terminal a → Terminal b flight\.bar\.stop<1\|2>/);
    page.held.state = later(state, { step: 1 });
    await page.signal();
    assert.match(text(), /flight\.bar\.leg<Terminal b/);
    assert.match(page.did.successes.at(-1), /^flight\.foreign/);
    page.window.krtRouteI18n = undefined;
    page.window.krtFlightBarI18n = { 'flight.bar.stop': '{0}/{1} {2}' };
    assert.equal(page.module.whereabouts(state), '1/2 Terminal a');
    page.window.krtFlightBarI18n = undefined;
    page.window.krtFlightI18n = { 'flight.bar.stop': '{0} of {1}' };
    assert.equal(page.module.whereabouts(state), '1 of 2');
});

test('ending the flight on another device removes the bar in place', async () => {
    const page = await openPlanner(flight(['a', 'b']));
    assert.equal(page.bar.hidden, false);
    page.held.state = null;
    await page.signal();
    assert.equal(page.bar.hidden, true);
    assert.match(page.did.successes.at(-1), /^flight\.over/);
});

test('a page of a member who flies nothing hears no flight, but reads on returning to it', async () => {
    const page = await openFlight(null, {}, { hash: '', entry: 'flight-bar' });
    const bar = page.document.getElementById('flight-bar');
    assert.deepEqual(Object.keys(page.did.topics), []);
    page.held.state = flight(['a', 'b']);
    page.did.heard.online.forEach((run) => run());
    await page.settle();
    assert.equal(bar.hidden, false);
    assert.equal(Object.keys(page.did.topics).length, 2);
    page.held.state = null;
    await page.signal();
    assert.deepEqual(Object.keys(page.did.topics), []);
});

test('"Fortsetzen" on the planner opens the flight without a new page', async () => {
    const page = await openPlanner(flight(['a', 'b']));
    page.window.location.hash = '#flight';
    page.did.heard.hashchange.forEach((run) => run());
    await page.settle();
    assert.equal(page.layer(), true);
});

test('a flight started on the phone shows on the open planner', async () => {
    const page = await openPlanner(null);
    page.held.state = flight(['a', 'b']);
    await page.signal();
    assert.equal(page.bar.hidden, false);
});

/** Opens the planner on a flight whose tick got no answer. */
async function openWithLostTick(answers) {
    const page = await openPlanner(flight(['a', 'b'], { id: 'old' }), {
        answers: { [`PUT ${FLIGHT}/old/loading-jobs/buy`]: () => ({ status: 502 }), ...answers },
    });
    page.window.location.hash = '#flight';
    page.did.heard.hashchange.forEach((run) => run());
    await page.settle();
    const box = page.view().querySelector('[data-flight-tick="buy"]');
    box.checked = true;
    box.fire('change');
    await page.settle();
    assert.match(page.notice(), /^flight\.not\.unknown/);
    page.document.getElementById('flight-layer').fire('close');
    page.say(true);
    return page;
}

test('a start that arrives late counts whatever becomes of a write to the flight before', async () => {
    const page = await openWithLostTick({ [START]: () => ({ status: 502 }) });
    await page.fly();
    assert.match(page.status(), /^flight\.start\.unknown/);

    page.held.state = flight(['a', 'b'], { id: 'new' });
    page.did.heard.online.forEach((run) => run());
    await page.settle();
    assert.doesNotMatch(page.status(), /flight\.start/);
    assert.match(page.did.successes.at(-1), /^flight\.late/);
    assert.deepEqual(page.did.errors, []);
});

test('a new flight opens without a word about the one it replaced', async () => {
    const page = await openWithLostTick({});
    await page.fly();
    assert.equal(page.layer(), true);
    assert.equal(page.notice(), '');
    assert.equal(page.document.querySelector('[data-flight-bar="unsure"]').hidden, true);
    assert.deepEqual(page.did.errors, []);
});

/** How the member gives the old flight up while nobody knows whether the start arrived. */
const GIVEN_UP = {
    'the server confirms it': () => ({ body: { historyEntryId: 'entry' } }),
    'its answer gets lost': () => ({ status: 502 }),
};

for (const [name, answer] of Object.entries(GIVEN_UP)) {
    test(`a start without an answer may still arrive once its flight is given up here: ${name}`, async (context) => {
        const timeIsUp = stopClock(context);
        const page = await openPlanner(flight(['a', 'b'], { id: 'old' }), {
            answers: {
                [START]: () => ({ status: 502 }),
                [`POST ${FLIGHT}/old/abandon`]: () => {
                    page.held.state = null;
                    return answer();
                },
            },
        });
        page.say(true);
        await page.fly();
        assert.match(page.status(), /^flight\.start\.unknown/);

        page.window.location.hash = '#flight';
        page.did.heard.hashchange.forEach((run) => run());
        await page.settle();
        await page.press('[data-flight-act="abandon"]');
        await page.settle();
        assert.match(page.status(), /^flight\.start\.unknown/);
        await timeIsUp(page);
        assert.match(page.status(), /^flight\.start\.missed/);

        page.held.state = flight(['a', 'b'], { id: 'new' });
        await page.signal();
        assert.doesNotMatch(page.status(), /flight\.start/);
    });
}
