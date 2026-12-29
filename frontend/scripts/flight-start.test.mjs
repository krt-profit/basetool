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
import { laterEach } from './route-page.mjs';

const START = `POST ${FLIGHT}`;

/** How long the page waits for an answer, in milliseconds. */
const ANSWER_WITHIN = 10_000;

const HELD = 'GET /api/proxy/trade-routes/jobs/job';
const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;
const SAVED = {
    kind: 'saved',
    id: 'r1',
    name: 'Gold',
    note: null,
    code: null,
    contentVersion: 3,
    stored: 'job:0',
};

const RUNNING = { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNNING' } };
const USED = { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_START_USED' } };

/** Builds the flight the server starts for a request. */
const startedBy = ({ startId, jobId, routeIndex }, id = 'new') =>
    flight(['a', 'b'], { id, startId, startedFrom: { jobId, routeIndex } });

/** Opens the planner on a computed route, with the flight that runs or none. */
async function openPlanner(state, { source = null, answers = {}, ...more } = {}) {
    const shown = job([route([stop('a', []), stop('b', [])])]);
    const page = await openFlight(
        state,
        {
            [HELD]: () => ({ body: shown }),
            [START]: (request) => {
                if ((page.held.state?.id ?? null) !== request.replacesFlightId) return RUNNING;
                page.held.state = startedBy(request);
                return { status: 201, body: page.held.state };
            },
            ...answers,
        },
        { hash: '', work: { draft: {}, job: shown, asked: {}, source }, ...more },
    );
    const bar = page.document.getElementById('flight-bar');
    return {
        ...page,
        bar,
        fly: () => page.press('[data-route-action="fly"]'),
        status: () => page.document.getElementById('route-status').textContent,
        layer: () => page.did.opened.length > 0,
        starts: () => page.asked(START).map(({ payload }) => payload),
        /** Lets the first start arrive. */
        land: () => {
            page.held.state = startedBy(page.asked(START)[0].payload);
        },
    };
}

test('"Losfliegen" names the shown job result and opens the flight', async () => {
    const page = await openPlanner(null);
    assert.equal(page.bar.hidden, true);
    await page.fly();
    const { startId, ...request } = page.starts().at(-1);
    assert.match(startId, UUID);
    assert.deepEqual(request, {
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

test('a flight names the source of the route it was pressed on, whatever opens meanwhile', async () => {
    const [held, opened] = [Promise.withResolvers(), Promise.withResolvers()];
    const next = job([route([stop('c', []), stop('d', [])])], { id: 'next' });
    const page = await openPlanner(null, {
        source: SAVED,
        data: { liveSyncTopic: 'traderoutes:member', savedRoute: 'r2' },
        slow: { [HELD.slice('GET '.length)]: held.promise },
        answers: {
            'POST /api/proxy/trade-routes/saved/r2/open': () => ({
                body: { job: next, route: { ...SAVED, id: 'r2', name: 'Silver' } },
                after: opened.promise,
            }),
        },
    });
    await page.fly();
    opened.resolve();
    await page.settle();
    held.resolve({});
    await page.settle();
    const { jobId, savedRouteId } = page.starts().at(-1);
    assert.deepEqual([jobId, savedRouteId], ['job', 'r1']);
});

test('"Losfliegen" starts nothing once the page took another press while it read', async () => {
    const reads = laterEach();
    const page = await openPlanner(null);
    page.answers[`GET ${FLIGHT}`] = reads.next;
    await page.fly();
    await page.fly();
    assert.equal(reads.count(), 1);
    await page.press('[data-route-action="save"]');
    await reads.arrive(0, { status: 204 });
    assert.deepEqual(page.starts(), []);
    assert.deepEqual(page.did.opened, ['route-save-modal']);
});

test('"Losfliegen" starts nothing while nobody can tell whether a flight runs', async () => {
    const page = await openPlanner(null);
    page.answers[`GET ${FLIGHT}`] = () => ({ status: 502 });
    await page.fly();
    assert.deepEqual(page.starts(), []);
    assert.match(page.status(), /^flight\.lost/);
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

test('a second press on "Losfliegen" asks nothing about the flight the first one starts', async () => {
    const [landed, read] = [Promise.withResolvers(), Promise.withResolvers()];
    const page = await openPlanner(null);
    page.answers[START] = (request) => {
        page.held.state = startedBy(request);
        return { status: 201, body: page.held.state, after: landed.promise };
    };
    await page.fly();
    await page.fly();
    const answer = page.answers[`GET ${FLIGHT}`];
    page.answers[`GET ${FLIGHT}`] = () => ({ body: page.held.state, after: read.promise });
    landed.resolve();
    await page.settle();
    await page.fly();
    page.answers[`GET ${FLIGHT}`] = answer;
    read.resolve();
    await page.settle();
    assert.equal(page.starts().length, 1);
    assert.deepEqual(page.did.questions, []);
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

    page.land();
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

/** Answers the first start with an error and every later one like the server, whose used ids it holds. */
function firstLost(page) {
    const used = new Set();
    let isFirst = true;
    return (request) => {
        if (isFirst) {
            isFirst = false;
            return { status: 504 };
        }
        const { state } = page().held;
        if (state?.startId === request.startId) return { status: 201, body: state };
        if (used.has(request.startId)) return USED;
        used.add(request.startId);
        page().held.state = startedBy(request, `flight-${used.size}`);
        return { status: 201, body: page().held.state };
    };
}

test('a repeated start is the same attempt until a flight comes of it', async (context) => {
    const timeIsUp = stopClock(context);
    const page = await openPlanner(null, { answers: { [START]: firstLost(() => page) } });
    await page.fly();
    await timeIsUp(page);
    await page.fly();
    assert.equal(page.layer(), true);
    page.held.state = null;
    await page.signal();
    await page.fly();
    const [first, repeat, next] = page.starts().map(({ startId }) => startId);
    assert.equal(
        repeat,
        first,
        'the server can tell that the first one asks for a flight of its own',
    );
    assert.notEqual(next, first);
});

test('a second start on another route says that the flight of the first one runs', async () => {
    const page = await openPlanner(null, {
        answers: {
            [START]: ({ startId }) => {
                if (page.starts().length === 1) return { status: 504 };
                page.held.state = startedBy({ startId, jobId: 'job', routeIndex: 1 });
                return { status: 201, body: page.held.state };
            },
        },
    });
    await page.fly();
    await page.fly();
    assert.match(page.status(), /^flight\.start\.earlier/);
    assert.equal(page.layer(), false);
    assert.equal(page.bar.hidden, false);
});

test('a start whose attempt had its flight already says so, and the next one is new', async () => {
    const answers = [() => ({ status: 504 }), () => USED];
    const page = await openPlanner(null, {
        answers: {
            [START]: (request) => {
                const answer = answers.shift();
                if (answer) return answer();
                page.held.state = startedBy(request);
                return { status: 201, body: page.held.state };
            },
        },
    });
    await page.fly();
    await page.fly();
    assert.match(page.status(), /^flight\.start\.used/);
    assert.equal(page.layer(), false);
    await page.fly();
    const ids = page.starts().map(({ startId }) => startId);
    assert.equal(ids[1], ids[0]);
    assert.notEqual(ids[2], ids[1]);
    assert.equal(page.layer(), true);
});

test('a flight of another device is not taken for the start that is open', async (context) => {
    const timeIsUp = stopClock(context);
    const page = await openPlanner(null, { answers: { [START]: () => ({ status: 504 }) } });
    await page.fly();
    page.held.state = flight(['c', 'd'], { id: 'other', startId: 'elsewhere' });
    await page.signal();
    assert.match(page.status(), /^flight\.start\.other/);
    assert.match(page.did.successes.at(-1), /^flight\.foreign/);
    assert.equal(page.did.successes.length, 1);
    assert.equal(page.document.querySelector('[data-flight-bar="unsure"]').hidden, true);

    await page.fly();
    assert.match(page.status(), /^flight\.start\.unknown/);
    page.held.state = null;
    await page.signal();
    await timeIsUp(page);
    assert.match(page.status(), /^flight\.start\.missed/);
    page.land();
    await page.signal();
    assert.match(page.did.successes.at(-1), /^flight\.late/);
    assert.doesNotMatch(page.status(), /flight\.start/);
});

test('a start that arrives after a later one failed takes its reason away', async () => {
    const page = await openPlanner(null, { answers: { [START]: () => ({ status: 504 }) } });
    await page.fly();
    page.window.navigator.onLine = false;
    await page.fly();
    assert.match(page.status(), /^flight\.start\.offline/);
    page.land();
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
                return { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNNING' } };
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
                return { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNNING' } };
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
    page.window.krtFetch.write = async ({ method, url, payload }) => {
        page.did.asked.push({ call: `${method} ${url}` });
        page.held.state = startedBy(payload);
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

test('the planner shows a flight that began elsewhere while the page did not hear it', async () => {
    const page = await openPlanner(null);
    assert.equal(page.bar.hidden, true);
    page.held.state = flight(['a', 'b']);
    page.did.topics['traderoutes:member'].onResync();
    await page.settle();
    assert.equal(page.bar.hidden, false);
});

test('"Fortsetzen" on the planner opens the flight without a new page', async () => {
    const page = await openPlanner(flight(['a', 'b']));
    page.window.location.hash = '#flight';
    page.did.heard.hashchange.forEach((run) => run());
    await page.settle();
    assert.equal(page.layer(), true);
});

test('"Fortsetzen" works again once another press took the opening back', async () => {
    const page = await openPlanner(flight(['a', 'b']));
    const reads = laterEach();
    page.answers[`GET ${FLIGHT}`] = reads.next;
    const goOn = async () => {
        page.window.location.hash = '#flight';
        page.did.heard.hashchange.forEach((run) => run());
        await page.settle();
    };
    await goOn();
    await page.press('#route-search');
    assert.deepEqual(page.did.addresses, ['/trade-routes'], 'also while the read is under way');
    await reads.arrive(0, { body: page.held.state });
    assert.equal(page.layer(), false);
    assert.deepEqual(page.did.addresses, ['/trade-routes']);

    await goOn();
    page.window.location.hash = '#other';
    await page.press('#route-search');
    await reads.arrive(1, { body: page.held.state });
    assert.deepEqual(page.did.addresses, ['/trade-routes']);
});

test('an opening that is under way keeps the flight in the address', async () => {
    const page = await openPlanner(flight(['a', 'b']));
    const reads = laterEach();
    page.answers[`GET ${FLIGHT}`] = reads.next;
    const turnTo = async (hash) => {
        page.window.location.hash = hash;
        page.did.heard.hashchange.forEach((run) => run());
        await page.settle();
    };
    await turnTo('#flight');
    await turnTo('#flight');
    await turnTo('');
    await turnTo('#flight');
    await reads.arrive(0, { body: page.held.state });
    await reads.arrive(1, { body: page.held.state });
    assert.equal(page.layer(), true);
    assert.deepEqual(page.did.addresses, []);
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

    page.land();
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

        page.land();
        await page.signal();
        assert.doesNotMatch(page.status(), /flight\.start/);
    });
}
