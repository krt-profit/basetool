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

/** Tests of the flight of a mission route: who flies it, who watches and what the tab shows (REQ-TRADE-162). */

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { combined, flight, later, load, ratedFlight, ratingsRead } from './flight-harness.mjs';
import { elapse, stopClock } from './flight-page.mjs';
import { ONE, PLAN, ROUTES, summary, tab, unit } from './mission-page.mjs';
import { job, load as loadModules } from './route-harness.mjs';
import { READ_RATINGS, READS, settle } from './route-page.mjs';

const { FLEET_TEXTS } = loadModules(['flight-text'], ['FLEET_TEXTS']);
const RESOURCES = new URL('../src/main/resources/', import.meta.url);

/** The texts that speak of a member's own flight and that a mission's flight never shows. */
const OWN_ONLY = ['flight.on.build', 'flight.on.done'];

/** What such a text says. */
const OF_ONE_MEMBER =
    /dein(e|em|en|er|es)? (Flug|Flüge|Hangar|Gerät)|anderen? Gerät|weiterbauen|hast du|du (abhakst|wirklich)/i;

const FLIGHT = `${ONE}/flight`;
const START = `POST ${FLIGHT}`;
const OWN = '/api/proxy/trade-routes/flight';
const REST = 500;

/** How long a page waits for an answer, in milliseconds. */
const LONGEST_ANSWER = 10_000;

/** How long a page waits before it asks for a job again, in milliseconds. */
const ASK_AFTER = 2_000;

/** Builds the flight of the mission route with a part of the member in it. */
const shared = (part = {}, extra = {}) =>
    flight(['a', 'b'], {
        sourceKind: 'MISSION',
        ships: [{ shipTypeId: 'cutlass' }, { shipTypeId: 'cutlass' }],
        shipStates: [{ aboard: [] }, { aboard: [] }],
        loadingJobs: [
            load('buy', 0, 'PURCHASE', { actualScu: 10, actualPrice: 5, version: 1 }),
            load('buy2', 0, 'PURCHASE', { ship: 1 }),
            load('sell2', 1, 'SALE', { ship: 1 }),
        ],
        mission: {
            missionId: 'm',
            missionRouteId: 'm1',
            unitIds: ['alpha', 'beta'],
            flies: true,
            manages: false,
            ...part,
        },
        ...extra,
    });

/** Opens the tab, whose first route is flown or not, with its plan opened. */
async function opened({ flown = null, flies = true, state = {}, answers = {}, open = true } = {}) {
    const held = { flown, ended: [] };
    const routes = () => [{ ...summary(3), flies, flown: held.flown !== null }];
    const page = await tab({
        state: {
            units: [unit('alpha'), unit('beta', { aboard: true })],
            manageable: false,
            routes: routes(),
            ...state,
        },
        answers: {
            [`GET ${FLIGHT}`]: () => (held.flown ? { body: held.flown } : { status: 204 }),
            [START]: () => {
                held.flown ??= shared();
                return { body: held.flown };
            },
            [`GET ${FLIGHT}s`]: () => ({ body: held.ended }),
            ...answers,
        },
    });
    const { document, did } = page.page;
    const view = () => document.getElementById('flight-layer-content');
    /** Signals like the server, which announces the list of the routes for a start and an end alone. */
    const refresh = async (told) => {
        const [before, now] = [page.mission.routes, routes()];
        const isNews = before[0]?.flown !== now[0].flown;
        const sections = told ?? (isNews ? ['routes', 'flight'] : ['flight']);
        page.mission.routes = now;
        document.dispatchEvent({ type: 'krt:mission-changed', detail: { sections } });
        await settle();
    };
    const rest = () => elapse({ did }, REST);
    const act = async (name) => {
        await page.page.press(`[data-panel-actions] [data-mission-flight="${name}"]`);
        page.mission.routes = routes();
        await rest();
    };
    const actions = () =>
        document
            .querySelectorAll('[data-panel-actions] [data-mission-flight]')
            .map(({ dataset }) => dataset.missionFlight);
    const card = () =>
        document.querySelector('[data-panel-flight]').textContent.replace(/\s+/g, ' ');
    const notice = (place = '[data-panel-flight]') =>
        document.querySelector(place).querySelector('[role="alert"]')?.textContent ?? '';
    const comeBack = async () => {
        document.visibilityState = 'visible';
        document.dispatchEvent({ type: 'visibilitychange' });
        await settle();
    };
    const close = async () => {
        document.getElementById('flight-layer').fire('close');
        await settle();
    };
    const tick = async () => {
        const box = view().querySelector('[data-flight-tick="buy2"]');
        box.checked = true;
        box.fire('change');
        await settle();
    };
    if (open) await page.page.press('[data-mission-open]');
    return {
        ...page,
        did,
        document,
        held,
        view,
        refresh,
        rest,
        act,
        actions,
        card,
        notice,
        comeBack,
        close,
        tick,
    };
}

test('each viewer sees the action that matches their part', async () => {
    const running = shared();
    for (const [setting, wanted] of [
        [{ flies: true }, ['start']],
        [{ flies: true, flown: running }, ['join']],
        [{ flies: false }, ['copy']],
        [{ flies: false, flown: running }, ['watch', 'copy']],
        [{ flies: true, state: { frozen: true } }, ['copy']],
        [{ flies: false, flown: running, state: { frozen: true } }, ['watch', 'copy']],
    ]) {
        const { actions } = await opened(setting);
        assert.deepEqual(actions(), wanted, JSON.stringify(setting).slice(0, 60));
    }
});

test('the crew card carries the same action and shows the share of its unit first', async () => {
    const page = await opened({
        open: false,
        state: {
            units: [unit('alpha', { aboard: true }), unit('beta', { aboard: true })],
            chains: ['alpha', 'beta'].map((unitId, ship) => ({
                unitId,
                links: [{ routeId: 'm1', ship }],
                transfers: [],
                seconds: 1,
            })),
        },
    });
    const button = '[data-mission-crew="beta"] [data-mission-flight="start"]';
    assert.match(page.document.querySelector(button).getAttribute('aria-label'), /Gold run$/);
    await page.page.press(button);
    assert.equal(page.page.asked(START).length, 1);
    assert.equal(page.did.opened.at(-1), 'flight-layer');
    assert.equal(page.view().querySelector('[data-flight-ship]').value, '1');
});

test('"Losfliegen (mein Teil)" starts the flight of the whole fleet and opens the own share', async () => {
    const page = await opened();
    await page.act('start');
    const [{ payload }, ...more] = page.page.asked(START);
    assert.deepEqual([Object.keys(payload), more], [['startId'], []]);
    assert.equal(
        page.document.getElementById('flight-layer-title').textContent,
        'mission.flight.heading<Frachtlauf|{1}>',
    );
    const ship = page.view().querySelector('[data-flight-ship]');
    assert.equal(ship.value, '1');
    assert.match(ship.textContent, /alpha · .*beta · /);
    assert.ok(page.view().querySelector('[data-flight-act="on"]') !== null);
    assert.ok(page.view().querySelector('[data-flight-act="abandon"]') === null);
});

test('a flight whose start is answered after another press runs without opening', async () => {
    const { promise, resolve } = Promise.withResolvers();
    const page = await opened({
        answers: {
            [`POST ${ONE}/copy`]: () => ({ body: job([PLAN]) }),
            [START]: () => {
                page.held.flown = shared();
                return { body: page.held.flown, after: promise };
            },
        },
    });
    await page.act('start');
    await page.page.press('[data-mission-action="save"]');
    assert.deepEqual(page.did.opened, ['route-save-modal']);
    resolve();
    await page.refresh();
    assert.deepEqual(page.did.opened, ['route-save-modal']);
    assert.deepEqual(page.actions(), ['join']);
});

test('a search for the fleet that is still under way is no part of a start', async () => {
    const page = await opened({
        state: { manageable: true },
        answers: {
            [`POST ${ROUTES}/search`]: () => ({ after: new Promise(() => {}) }),
        },
    });
    await page.page.press('[data-mission-action="optimise"]');
    assert.equal(page.page.asked(`POST ${ROUTES}/search`).length, 1);
    await page.act('start');
    assert.deepEqual(Object.keys(page.page.asked(START)[0].payload), ['startId']);
});

test('a write goes to the flight itself, whoever started it', async () => {
    const running = shared({ manages: true });
    const page = await opened({
        flown: running,
        answers: {
            [`POST ${OWN}/flight-1/position`]: () => ({ body: later(running, { step: 1 }) }),
        },
    });
    await page.act('join');
    assert.equal(page.page.asked(START).length, 0);
    assert.ok(page.view().querySelector('[data-flight-act="abandon"]') !== null);
    await page.page.press('[data-flight-act="on"]');
    assert.deepEqual(page.page.asked(`POST ${OWN}/flight-1/position`)[0].payload, {
        fromStep: 0,
        toStep: 1,
        stepCounter: 0,
    });
});

test('a reader watches without a single control, live', async () => {
    const running = shared({ flies: false });
    const page = await opened({ flown: running, flies: false });
    await page.act('watch');
    assert.match(page.view().textContent, /flight\.readOnly/);
    assert.ok(
        page
            .view()
            .querySelectorAll('input')
            .every(({ disabled }) => disabled),
    );
    assert.ok(page.view().querySelector('[data-flight-foot]').hidden);

    page.held.flown = later(running, { step: 1 });
    await page.refresh();
    assert.match(page.view().textContent, /flight\.leg\.to/);
    assert.match(page.did.successes.at(-1), /^mission\.flight\.foreign/);
});

test('a mission flight drops a combined rating too few members stand for by now', async () => {
    const running = shared();
    let today = combined(4.25);
    const page = await opened({
        flown: ratedFlight(running, today),
        answers: { [READ_RATINGS]: () => ratingsRead(running, today) },
    });
    await page.act('join');
    const said = () => page.view().querySelector('#flight-stop .route-ratings').textContent;
    assert.match(said(), /4,3/);
    today = null;
    page.did.topics.own.onChanged(['reports']);
    await settle();
    assert.match(said(), /rating\.none/);
    today = combined(3.5);
    page.held.flown = ratedFlight(running, today);
    await page.refresh();
    page.did.topics.own.onResync();
    await settle();
    assert.match(said(), /3,5/);
    today = null;
    page.held.flown = ratedFlight(running, null);
    await page.refresh();
    assert.match(said(), /rating\.none/);
    assert.doesNotMatch(said(), /3,5|4,3|rating\.members/);
});

test('a new version of the data makes the open mission flight read its ratings', async () => {
    const running = shared();
    let today = combined(4.25);
    const page = await opened({
        flown: ratedFlight(running, today),
        answers: { [READ_RATINGS]: () => ratingsRead(running, today) },
    });
    await page.act('join');
    today = combined(2);
    page.did.topics['traderoutes-data'].onChanged([]);
    await settle();
    const said = page.view().querySelector('#flight-stop .route-ratings').textContent;
    assert.match(said, /rating\.bugs[^:]*: 2/);
});

test('the rights of a watcher follow the flight', async () => {
    const running = shared({ flies: false });
    const page = await opened({ flown: running, flies: false });
    await page.act('watch');
    page.held.flown = later(running, { mission: { ...running.mission, flies: true } });
    await page.refresh();
    await page.rest();
    assert.ok(page.view().querySelector('[data-flight-act="on"]') !== null);
});

test('a flight that ended meanwhile is not opened', async () => {
    const page = await opened({ flown: shared() });
    page.held.flown = null;
    await page.act('join');
    assert.match(page.notice(), /^mission\.flight\.over/);
    assert.deepEqual(page.did.opened, []);
});

test('a start nobody confirmed stays unclear beside its button until the flight tells', async () => {
    const page = await opened({
        answers: { [START]: () => ({ status: 503 }) },
        state: {
            chains: [
                { unitId: 'beta', links: [{ routeId: 'm1', ship: 1 }], transfers: [], seconds: 1 },
            ],
        },
    });
    const card = '[data-mission-crew="beta"]';
    await page.page.press(`${card} [data-mission-flight="start"]`);
    assert.match(page.notice(card), /^flight\.start\.unknown/);
    assert.equal(page.notice(), '');
    await page.act('start');
    assert.match(page.notice(), /^flight\.start\.unknown/);
    assert.equal(page.notice(card), '');
    assert.deepEqual(page.did.errors, []);

    const [first, second] = page.page.asked(START).map(({ payload }) => payload.startId);
    assert.equal(second, first);
    page.held.flown = shared({}, { startId: first });
    await page.refresh([]);
    assert.match(page.notice(), /^flight\.start\.unknown/);
    await page.refresh();
    assert.equal(page.notice(), '');
    assert.match(page.did.successes.at(-1), /^flight\.late/);
});

test('a flight somebody else started meanwhile is not taken for the own start', async () => {
    const page = await opened({ answers: { [START]: () => ({ status: 503 }) } });
    await page.act('start');
    page.held.flown = shared({}, { startId: 'elsewhere' });
    await page.refresh();
    assert.equal(page.notice(), '');
    assert.deepEqual(page.did.successes, ['flight.vague.flight<{0}|{1}>']);
});

test('a start the server refuses names its reason', async () => {
    const page = await opened({
        answers: { [START]: () => ({ status: 400, body: { detail: 'mission over' } }) },
    });
    await page.act('start');
    assert.equal(page.notice(), 'mission over');
    assert.deepEqual(page.did.opened, []);
});

test('somebody outside the fleet flies the stored plan as a flight of their own', async () => {
    const page = await opened({
        flies: false,
        answers: {
            [`POST ${ONE}/copy`]: () => ({ body: job([PLAN]) }),
            [`GET ${OWN}`]: () => ({ status: 204 }),
            [`POST ${OWN}`]: () => ({ status: 201, body: flight(['a', 'b']) }),
        },
    });
    await page.act('copy');
    const { startId, ...request } = page.page.asked(`POST ${OWN}`).at(-1).payload;
    assert.ok(startId);
    assert.deepEqual(request, {
        jobId: 'job',
        routeIndex: 0,
        sourceKind: 'COMPUTED',
        replacesFlightId: null,
    });
    assert.equal(page.did.addresses.at(-1), '/trade-routes#flight');
    assert.equal(page.page.asked(START).length, 0);
});

test('the opened plan shows where the convoy is and how far each ship is', async () => {
    const page = await opened({ flown: shared(), state: { manageable: true } });
    assert.match(
        page.document.querySelector('[data-mission-route]').textContent,
        /mission\.flight\.running/,
    );
    assert.match(page.card(), /mission\.flight\.running.* · .*flight\.bar\.stop<1\|2/);
    assert.match(
        page.card(),
        /alpha.*mission\.flight\.jobs<1\|1.*beta.*mission\.flight\.jobs<0\|2/,
    );
    assert.match(page.card(), /mission\.flight\.note/);

    const reader = await opened({ flown: shared() });
    assert.doesNotMatch(reader.card(), /mission\.flight\.note/);
});

test('the running flight leads to the starmap from its card and its view', async () => {
    const page = await opened({ flown: shared() });
    const address = '/starmap?mission=m&missionFlight=m1';
    assert.ok(page.document.querySelector(`[data-panel-flight] a[href="${address}"]`));
    await page.act('join');
    assert.equal(page.view().querySelector('.flight-map .btn').getAttribute('href'), address);
});

test('an ended flight leaves its line with the details', async () => {
    const line = {
        id: 'e1',
        title: 'a → b',
        outcome: 'FINISHED',
        stopReached: 2,
        endedAt: '2026-01-01T12:00:00Z',
        earned: 900,
        planned: 1000,
    };
    const page = await opened({
        flown: shared(),
        answers: {
            [`GET ${FLIGHT}s/e1`]: () => ({
                body: { line, route: PLAN, ships: [{}], trades: [] },
            }),
        },
    });
    page.held.flown = null;
    page.held.ended = [line, { ...line, id: 'e0' }];
    await page.refresh();
    assert.match(page.card(), /mission\.flight\.last<entry\.outcome\.FINISHED/);
    await page.page.press('[data-mission-flight="details"]');
    assert.equal(page.did.opened.at(-1), 'flight-entry-modal');
    assert.equal(page.document.getElementById('flight-entry-route').textContent, 'a → b');
    assert.equal(page.document.getElementById('flight-entry-acts').hidden, true);
});

test('the end of a mission flight shows its money and stays with the mission route', async () => {
    const page = await opened({
        flown: shared({}, { step: 2, loadingJobs: [] }),
        answers: {
            [`POST ${OWN}/flight-1/finish`]: () => {
                page.held.flown = null;
                return { body: { historyEntryId: 'e1' } };
            },
            [`GET ${FLIGHT}s/e1`]: () => ({
                body: { line: { title: 'a → b', outcome: 'FINISHED', earned: 900 }, route: PLAN },
            }),
        },
    });
    await page.act('join');
    await page.page.press('[data-flight-act="finish"]');
    const text = page.view().textContent;
    assert.match(text, /entry\.outcome\.FINISHED/);
    assert.match(text, /mission\.flight\.kept/);
    for (const own of [
        '[data-flight-again]',
        '[data-flight-end="save"]',
        '[data-flight-end="on"]',
    ]) {
        assert.ok(page.view().querySelector(own) === null, own);
    }
    await page.page.press('[data-flight-end="close"]');
    assert.deepEqual(page.did.closed, ['flight-layer']);
});

test('the end of a flight says nothing about the next one', async () => {
    const page = await opened({
        flown: shared({}, { step: 2, loadingJobs: [] }),
        answers: {
            [`POST ${OWN}/flight-1/finish`]: () => {
                page.held.flown = null;
                return { body: { historyEntryId: 'e1' } };
            },
            [`GET ${FLIGHT}s/e1`]: () => ({
                body: { line: { title: 'a → b', outcome: 'FINISHED' }, route: PLAN },
            }),
        },
    });
    await page.act('join');
    await page.page.press('[data-flight-act="finish"]');
    const next = shared({}, { id: 'flight-2' });
    for (const flown of [next, later(next, { step: 1 })]) {
        page.held.flown = flown;
        await page.refresh();
    }
    assert.match(page.view().textContent, /entry\.outcome\.FINISHED/);
    assert.match(page.card(), /mission\.flight\.running/);
    assert.deepEqual([page.did.successes, page.did.errors], [[], []]);
});

test('only a manager writes the flight back into the mission route', async () => {
    for (const manages of [true, false]) {
        const PUT = `PUT ${ONE}/content`;
        const page = await opened({
            flown: shared({ manages }, { routeCounter: 6 }),
            answers: {
                [PUT]: () => ({ body: { summary: summary(4), plan: PLAN } }),
            },
        });
        await page.act('join');
        await page.page.press('[data-flight-act="adjust"]');
        const ways = page
            .view()
            .querySelectorAll('[data-flight-store]')
            .map(({ dataset }) => dataset.flightStore);
        assert.deepEqual(ways, manages ? ['update', 'save'] : ['save']);
        if (!manages) continue;
        await page.page.press('[data-flight-store="update"]');
        assert.deepEqual(page.page.asked(PUT)[0].payload, {
            source: { flightId: 'flight-1', routeCounter: 6 },
            contentVersion: 3,
        });
    }
});

test('a ticked loading job names who ticked it', async () => {
    const running = shared();
    running.loadingJobs[0].tickedBy = { id: 'u', effectiveName: 'Kiru' };
    const page = await opened({ flown: running, flies: false });
    await page.act('watch');
    const ship = page.view().querySelector('[data-flight-ship]');
    ship.value = '0';
    ship.fire('change');
    assert.match(page.view().textContent, /flight\.job\.tickedBy<Kiru/);
});

test('a fleet that changed since the start keeps the stored plan and says so', async () => {
    const page = await opened({
        flown: shared({ manages: true }),
        answers: {
            [`PUT ${ONE}/content`]: () => ({
                status: 409,
                body: { code: 'TRADE_ROUTE_FLEET_CHANGED', detail: 'choose a new fleet' },
            }),
        },
    });
    await page.act('join');
    await page.page.press('[data-flight-act="adjust"]');
    await page.page.press('[data-flight-store="update"]');
    assert.equal(page.did.errors.at(-1), 'choose a new fleet');
});

test('a flight somebody else ended closes the layer and says so', async () => {
    const page = await opened({ flown: shared() });
    await page.act('join');
    page.held.flown = null;
    await page.refresh();
    assert.match(page.did.successes.at(-1), /^mission\.flight\.over/);
    assert.deepEqual(page.did.closed, ['flight-layer']);
});

test('a flight that cannot be read is not opened', async () => {
    const page = await opened({
        flown: shared(),
        answers: { [`GET ${FLIGHT}`]: () => ({ status: 503 }) },
    });
    await page.act('join');
    assert.match(page.notice(), /^mission\.flight\.lost/);
    assert.deepEqual(page.did.opened, []);
});

test('a second press on "Losfliegen" starts nothing twice', async () => {
    const running = Promise.withResolvers();
    const page = await opened({
        answers: { [START]: () => ({ body: shared(), after: running.promise }) },
    });
    await page.page.press('[data-panel-actions] [data-mission-flight="start"]');
    await page.page.press('[data-panel-actions] [data-mission-flight="start"]');
    running.resolve();
    await settle();
    assert.equal(page.page.asked(START).length, 1);
});

const CARD = '[data-mission-crew="beta"]';

/** Opens the tab beside whose plan the crew card stands, with a flight whose answers wait on demand. */
async function waiting({ flown = shared(), state = {}, answers = {}, ...options } = {}) {
    const held = { gate: null };
    const wait = () => ({ after: held.gate?.promise });
    let page = null;
    page = await opened({
        flown,
        state: {
            chains: [
                { unitId: 'beta', links: [{ routeId: 'm1', ship: 1 }], transfers: [], seconds: 1 },
            ],
            ...state,
        },
        answers: {
            [`GET ${FLIGHT}`]: () => ({ ...wait(), body: page ? page.held.flown : flown }),
            [START]: () => {
                page.held.flown = shared();
                return { ...wait(), body: page.held.flown };
            },
            [`POST ${ONE}/copy`]: () => ({ ...wait(), body: job([PLAN]) }),
            ...answers,
        },
        ...options,
    });
    const plan = () => page.page.press('[data-mission-open]');
    return {
        ...page,
        plan,
        /** Presses a button whose answer waits. */
        ask: async (button) => {
            held.gate = Promise.withResolvers();
            const { gate } = held;
            await page.page.press(button);
            return async () => {
                gate.resolve();
                await settle();
            };
        },
        /** Lets the next answers come at once. */
        flow: () => {
            held.gate = null;
        },
        /** Shows the tab, or leaves it. */
        show: (on) => {
            page.document.getElementById('pane-routes').classList.toggle('on', on);
            page.did.observed.forEach((changed) => changed());
        },
    };
}

test('closing the plan while its flight opens leaves the view closed', async () => {
    for (const [flown, action] of [
        [shared(), 'join'],
        [null, 'start'],
    ]) {
        const page = await waiting({ flown });
        const answer = await page.ask(`[data-panel-actions] [data-mission-flight="${action}"]`);
        page.flow();
        await page.plan();
        await answer();
        assert.deepEqual(page.did.opened, [], action);
        assert.deepEqual(page.did.errors, []);
        assert.equal(page.page.asked(START).length, action === 'start' ? 1 : 0);
    }
});

test('a cancelled opening says nothing about a flight that is over', async () => {
    const page = await waiting();
    page.held.flown = null;
    const answer = await page.ask('[data-panel-actions] [data-mission-flight="join"]');
    page.show(false);
    await answer();
    assert.deepEqual([page.did.opened, page.did.errors, page.notice()], [[], [], '']);
});

test('a press after a cancelled opening opens one view, whatever becomes of the first', async () => {
    const page = await waiting();
    const join = '[data-panel-actions] [data-mission-flight="join"]';
    const answer = await page.ask(join);
    page.flow();
    await page.plan();
    await page.plan();
    await page.page.press(join);
    await answer();
    assert.deepEqual(page.did.opened, ['flight-layer']);
});

test('the plan does not cancel what the crew card opens, leaving the tab does', async () => {
    const button = `${CARD} [data-mission-flight="join"]`;
    const page = await waiting();
    let answer = await page.ask(button);
    page.flow();
    await page.plan();
    page.show(true);
    await answer();
    assert.deepEqual(page.did.opened, ['flight-layer']);

    const left = await waiting({ open: false });
    answer = await left.ask(button);
    left.show(false);
    await answer();
    assert.deepEqual(left.did.opened, []);
});

test('leaving the tab while a plan opens leaves the plan opening', async () => {
    const choices = Promise.withResolvers();
    const page = await waiting({
        open: false,
        answers: {
            'GET /api/proxy/trade-routes/choices': () => ({
                ...READS['GET /api/proxy/trade-routes/choices'](),
                after: choices.promise,
            }),
        },
    });
    await page.plan();
    page.show(false);
    choices.resolve();
    await settle();
    assert.ok(page.document.querySelector('[data-panel-actions]'));
});

test('choices nobody answers with are given up, and read again at the next press', async () => {
    const never = new Promise(() => {});
    let after = never;
    const page = await waiting({
        open: false,
        answers: {
            [`GET ${FLIGHT}`]: () => ({ body: shared() }),
            'GET /api/proxy/trade-routes/choices': () => ({
                ...READS['GET /api/proxy/trade-routes/choices'](),
                after,
            }),
        },
    });
    const button = `${CARD} [data-mission-flight="join"]`;
    const giveUp = async () => {
        page.did.timers.filter((timer) => timer?.delay === 10_000).forEach(({ run }) => run());
        await settle();
    };
    await page.page.press(button);
    page.show(false);
    await giveUp();
    assert.deepEqual([page.did.opened, page.did.errors], [[], []]);
    page.show(true);
    await page.page.press(button);
    await giveUp();
    assert.deepEqual([page.did.opened, page.did.errors.length], [[], 1]);
    after = undefined;
    await page.page.press(button);
    assert.deepEqual(page.did.opened, ['flight-layer']);
});

test('a press on the crew card takes over what the plan waits for', async () => {
    const page = await waiting();
    const answer = await page.ask('[data-panel-actions] [data-mission-flight="join"]');
    await page.page.press(`${CARD} [data-mission-flight="join"]`);
    page.flow();
    await page.plan();
    await answer();
    assert.deepEqual(page.did.opened, ['flight-layer']);
});

test('the crew card pressed last shows the share of its unit', async () => {
    const page = await waiting({
        open: false,
        state: {
            units: [unit('alpha', { aboard: true }), unit('beta', { aboard: true })],
            chains: ['alpha', 'beta'].map((unitId, ship) => ({
                unitId,
                links: [{ routeId: 'm1', ship }],
                transfers: [],
                seconds: 1,
            })),
        },
    });
    const join = (id) => `[data-mission-crew="${id}"] [data-mission-flight="join"]`;
    const answer = await page.ask(join('alpha'));
    await page.page.press(join('beta'));
    await answer();
    assert.equal(page.view().querySelector('[data-flight-ship]').value, '1');
});

/** The write that starts an own flight. */
const OWN_START = `POST ${OWN}`;

/** The button that flies the plan as an own flight. */
const COPY = '[data-panel-actions] [data-mission-flight="copy"]';

/** Answers of a member who flies nothing of their own. */
const ownFlight = {
    [`GET ${OWN}`]: () => ({ status: 204 }),
    [OWN_START]: () => ({ body: flight(['a', 'b']) }),
};

test('a copy asked for again after the plan was closed starts the flight', async () => {
    const page = await waiting({ flies: false, answers: ownFlight });
    const answer = await page.ask(COPY);
    page.flow();
    await page.plan();
    await page.plan();
    await page.page.press(COPY);
    await answer();
    assert.equal(page.page.asked(OWN_START).length, 1);
    assert.deepEqual(page.did.addresses, ['/trade-routes#flight']);
});

test('closing the plan does not cancel the copy the crew card asks for', async () => {
    const page = await waiting({ flies: false, flown: null, answers: ownFlight });
    const answer = await page.ask(`${CARD} [data-mission-flight="copy"]`);
    page.flow();
    await page.plan();
    await answer();
    assert.equal(page.page.asked(OWN_START).length, 1);
});

test('a second press on the copy while the flight starts sends nothing', async () => {
    const running = Promise.withResolvers();
    const page = await waiting({
        flies: false,
        answers: {
            ...ownFlight,
            [OWN_START]: () => ({ body: flight(['a', 'b']), after: running.promise }),
        },
    });
    await page.page.press(COPY);
    await page.page.press(COPY);
    running.resolve();
    await settle();
    assert.equal(page.page.asked(OWN_START).length, 1);
});

test('the button pressed last says why nothing happened', async () => {
    const page = await waiting({
        flies: false,
        flown: null,
        answers: { [`GET ${OWN}`]: () => ({ status: 204 }), [OWN_START]: () => ({ status: 409 }) },
    });
    const answer = await page.ask(COPY);
    page.flow();
    await page.page.press(`${CARD} [data-mission-flight="copy"]`);
    await answer();
    assert.deepEqual([page.notice(), page.notice(CARD) !== ''], ['', true]);

    const lost = await waiting({ answers: { [`GET ${FLIGHT}`]: () => reading.promise } });
    const reading = Promise.withResolvers();
    await lost.page.press('[data-panel-actions] [data-mission-flight="join"]');
    await lost.page.press(`${CARD} [data-mission-flight="join"]`);
    reading.resolve({ status: 500 });
    await settle();
    assert.equal(lost.notice(), '');
    assert.match(lost.notice(CARD), /^mission\.flight\.lost/);
});

test('a job whose state nobody tells any more is given up', async () => {
    const page = await opened({
        answers: {
            [`POST ${ONE}/copy`]: () => ({ body: job([], { id: 'copy', status: 'RUNNING' }) }),
            'GET /api/proxy/trade-routes/jobs/copy': () => new Promise(() => {}),
        },
    });
    await page.page.press('[data-mission-action="share"]');
    for (let read = 0; read < 6; read += 1) {
        await elapse(page, ASK_AFTER);
        await elapse(page, LONGEST_ANSWER);
    }
    assert.match(page.did.errors.join(), /^mission\.lost/);
});

test('an action of the plan nobody answers says so and can be pressed again', async () => {
    const never = new Promise(() => {});
    const TARGETS = 'GET /api/proxy/trade-routes/unit/targets';
    for (const [action, url, reason] of [
        ['edit', `POST ${ONE}/open`, /^mission\.lost/],
        ['share', `POST ${ONE}/copy`, /^mission\.lost/],
        ['save', `POST ${ONE}/copy`, /^mission\.lost/],
        ['unit', TARGETS, /^unit\.failed/],
    ]) {
        const page = await opened({
            state: { manageable: true },
            answers: {
                [`POST ${ONE}/copy`]: () => ({ body: job([PLAN]) }),
                [url]: () => never,
            },
        });
        const button = `[data-mission-action="${action}"]`;
        const asked = () => page.page.asked(url).length;
        const before = asked();
        await page.page.press(button);
        await elapse(page, LONGEST_ANSWER);
        assert.match(page.did.errors.join(), reason, action);
        await page.page.press(button);
        assert.equal(asked() - before, 2, action);
    }
});

test('a flight is only read where it shows', async () => {
    const page = await opened({ flown: shared(), open: false });
    await page.refresh();
    assert.equal(page.page.asked(`GET ${FLIGHT}`).length, 0);
});

/** The entry of a flight that ended last. */
const ENDED = {
    id: 'e1',
    title: 'a → b',
    outcome: 'ABANDONED',
    stopReached: 1,
    endedAt: '2026-01-01T12:00:00Z',
    earned: 900,
    planned: 1000,
};

/** How long the page waits before it reads again what nobody answered, in milliseconds. */
const READ_AGAIN = 5_000;

/** The write that ticks the open purchase of the member's ship. */
const TICK = `PUT ${OWN}/flight-1/loading-jobs/buy2`;

/** The card of the unit the member is aboard of. */
const CREW = '[data-mission-crew="beta"]';

/** A mission whose crew card of that unit names the route. */
const CREWED = {
    chains: [{ unitId: 'beta', links: [{ routeId: 'm1', ship: 1 }], transfers: [], seconds: 1 }],
};

test('a start nobody confirmed does not open the flight that ended before it', async () => {
    for (const isRead of [true, false]) {
        const net = { out: false, flown: shared() };
        const page = await opened({
            flown: shared(),
            answers: {
                [START]: () => ({ status: 503 }),
                [`GET ${FLIGHT}`]: () => {
                    if (net.out) return { status: 503 };
                    return net.flown ? { body: net.flown } : { status: 204 };
                },
            },
        });
        assert.match(page.card(), /mission\.flight\.running/);
        Object.assign(net, { flown: null, out: !isRead });
        page.held.flown = null;
        await page.refresh();
        assert.deepEqual(page.actions(), ['start']);
        net.out = true;
        await page.act('start');
        assert.deepEqual(page.did.opened, []);
        assert.match(page.notice(), /^flight\.start\.unknown/);
    }
});

test('a start nobody confirmed is told on the crew card although no plan is open', async (context) => {
    for (const isLate of [false, true]) {
        const timeIsUp = stopClock(context);
        const page = await opened({
            open: false,
            state: CREWED,
            answers: { [START]: () => ({ status: 503 }) },
        });
        await page.page.press(`${CREW} [data-mission-flight="start"]`);
        if (isLate) {
            await timeIsUp({ elapse: (wanted) => elapse(page, wanted) });
            assert.match(page.notice(CREW), /^flight\.start\.missed/);
        }
        const [{ payload }] = page.page.asked(START);
        page.held.flown = shared({}, { startId: payload.startId });
        await page.refresh();
        assert.equal(page.notice(CREW), '');
        assert.match(page.did.successes.at(-1), /^flight\.late/);
        context.mock.restoreAll();
    }
});

test('a member who may no longer see the flight loses its view, whatever they wrote', async () => {
    for (const [status, code, wanted] of [
        [404, 'TRADE_ROUTE_NO_FLIGHT', /^flight\.not\.hidden/],
        [503, null, /^flight\.not\.hidden/],
        [403, 'ACCESS_DENIED', /^not yours/],
    ]) {
        const net = { hidden: false };
        const page = await opened({
            flown: shared(),
            answers: {
                [TICK]: () => {
                    net.hidden = true;
                    return { status, body: { code, detail: code && 'not yours' } };
                },
                [`GET ${FLIGHT}`]: () => (net.hidden ? { status: 403 } : { body: shared() }),
            },
        });
        await page.act('join');
        await page.tick();
        assert.deepEqual(page.did.closed, ['flight-layer'], String(status));
        assert.match(page.did.errors.at(-1), wanted);
        assert.equal(page.did.errors.length, 1);
    }
});

test('an end and an edit refused with a mission that is hidden say so once', async () => {
    for (const [write, press] of [
        [`POST ${OWN}/flight-1/abandon`, ['[data-flight-act="abandon"]']],
        [
            'POST /api/proxy/trade-routes/jobs/replan',
            ['[data-flight-act="adjust"]', '[data-route-edit="replan"]'],
        ],
    ]) {
        const net = { hidden: false };
        const running = shared({ manages: true });
        const page = await opened({
            flown: running,
            answers: {
                [write]: () => {
                    net.hidden = true;
                    return { status: 503 };
                },
                [`GET ${FLIGHT}`]: () => (net.hidden ? { status: 403 } : { body: running }),
            },
        });
        await page.act('join');
        for (const selector of press) await page.page.press(selector);
        assert.deepEqual(page.did.closed, ['flight-layer'], write);
        assert.equal(page.did.errors.length, 1, write);
        assert.match(page.did.errors[0], /^flight\.not\.hidden/);
        assert.deepEqual(page.did.successes, []);
    }
});

test('a hidden flight nobody looks at is told only while a write to it waits', async () => {
    for (const isOpen of [false, true]) {
        const net = { hidden: false };
        const page = await opened({
            flown: shared(),
            answers: {
                [TICK]: () => ({ status: isOpen ? 503 : 400 }),
                [`GET ${FLIGHT}`]: () => (net.hidden ? { status: 403 } : { body: shared() }),
            },
        });
        await page.act('join');
        await page.tick();
        await page.close();
        page.did.errors.length = 0;
        net.hidden = true;
        await page.refresh();
        assert.equal(page.did.errors.length, isOpen ? 1 : 0);
        assert.match(page.did.errors.join(), isOpen ? /^flight\.not\.hidden/ : /^$/);
    }
});

test('a flight that is hidden or whose mission is gone closes at the next signal, which says so', async () => {
    for (const [status, errors, successes] of [
        [403, /^flight\.not\.hidden/, /^$/],
        [404, /^$/, /^mission\.flight\.over/],
    ]) {
        const net = { isThere: true };
        const page = await opened({
            flown: shared(),
            answers: {
                [`GET ${FLIGHT}`]: () => (net.isThere ? { body: shared() } : { status }),
            },
        });
        await page.act('join');
        net.isThere = false;
        await page.refresh();
        assert.deepEqual(page.did.closed, ['flight-layer']);
        assert.match(page.did.errors.join(), errors);
        assert.match(page.did.successes.join(), successes);
        assert.doesNotMatch(page.card(), /mission\.flight\.running/);
    }
});

test('a press in the view of a flight whose mission is gone says that it is over', async () => {
    const net = { isThere: true };
    const page = await opened({
        flown: shared(),
        answers: {
            [TICK]: () => {
                net.isThere = false;
                return { status: 404, body: { code: 'TRADE_ROUTE_NO_FLIGHT', detail: 'gone' } };
            },
            [`GET ${FLIGHT}`]: () => (net.isThere ? { body: shared() } : { status: 404 }),
        },
    });
    await page.act('join');
    await page.tick();
    assert.deepEqual(page.did.closed, ['flight-layer']);
    assert.match(page.did.errors.join(), /^flight\.not\.ended<[^,]*$/);
    assert.equal(page.notice(), '');
});

test('a flight that is over or hidden while nobody can read is told by one sentence that holds for both', async () => {
    const ABANDON = `POST ${OWN}/flight-1/abandon`;
    for (const isLost of [true, false]) {
        const net = { read: { status: 200, body: shared({ manages: true }) } };
        const over = () => {
            net.read = { status: 503 };
            return { status: 404, body: { code: 'TRADE_ROUTE_NO_FLIGHT', detail: 'over' } };
        };
        const page = await opened({
            flown: net.read.body,
            answers: {
                [ABANDON]: () => (isLost ? { status: 503 } : over()),
                [TICK]: over,
                [`GET ${FLIGHT}`]: () => net.read,
            },
        });
        await page.act('join');
        await page.page.press('[data-flight-act="abandon"]');
        if (isLost) await page.tick();
        assert.deepEqual(page.did.closed, ['flight-layer']);
        assert.deepEqual(page.did.successes, []);
        assert.equal(page.did.errors.length, 1);
        assert.match(page.did.errors[0], /^flight\.not\.hidden/);

        net.read = { status: 403 };
        const asked = page.page.asked(`GET ${FLIGHT}`).length;
        await elapse(page, READ_AGAIN);
        assert.equal(page.page.asked(`GET ${FLIGHT}`).length, asked + 1);
        assert.equal(page.did.errors.length + page.did.successes.length, 1);
    }
});

test('two writes to a hidden flight say so once, and the card shows that none runs', async () => {
    const net = { read: { status: 200, body: shared({ manages: true }) } };
    const over = () => {
        net.read = { status: 503 };
        return { status: 404, body: { code: 'TRADE_ROUTE_NO_FLIGHT', detail: 'over' } };
    };
    const page = await opened({
        flown: net.read.body,
        answers: {
            [TICK]: over,
            [`POST ${OWN}/flight-1/abandon`]: over,
            [`GET ${FLIGHT}`]: () => net.read,
        },
    });
    await page.act('join');
    void page.tick();
    await page.page.press('[data-flight-act="abandon"]');
    await settle();
    assert.equal(page.page.asked(`POST ${OWN}/flight-1/abandon`).length, 1);
    assert.deepEqual(page.did.successes, []);
    assert.equal(page.did.errors.length, 1);
    assert.match(page.did.errors[0], /^flight\.not\.hidden/);

    page.held.flown = null;
    page.mission.routes = page.mission.routes.map((one) => ({ ...one, flown: false }));
    net.read = { status: 204 };
    await elapse(page, READ_AGAIN);
    await settle();
    assert.deepEqual(page.actions(), ['start']);
    assert.equal(page.did.errors.length + page.did.successes.length, 1);
});

test('a start nobody confirmed is no longer unclear once the mission is hidden', async () => {
    const net = { status: 503 };
    const page = await opened({
        answers: {
            [START]: () => ({ status: 503 }),
            [`GET ${FLIGHT}`]: () => ({ status: net.status }),
        },
    });
    await page.act('start');
    assert.match(page.notice(), /^flight\.start\.unknown/);
    net.status = 403;
    await page.refresh();
    assert.match(page.notice(), /^flight\.not\.hidden/);
});

test('a lost write to a flight somebody ended is told as one that did not make it', async () => {
    const page = await opened({
        flown: shared(),
        answers: { [TICK]: () => ({ status: 503 }) },
    });
    await page.act('join');
    await page.tick();
    page.held.flown = null;
    await page.refresh();
    assert.match(page.did.errors.at(-1), /^flight\.not\.ended/);
    assert.deepEqual(page.did.successes, []);
});

test('two writes to a flight that is over are told once', async () => {
    const answers = [{ status: 503 }, { status: 404, problem: { code: 'TRADE_ROUTE_NO_FLIGHT' } }];
    const page = await opened({
        flown: shared(),
        answers: { [TICK]: () => answers.shift() },
    });
    await page.act('join');
    await page.tick();
    page.held.flown = null;
    await page.tick();
    assert.equal(answers.length, 0);
    assert.equal(page.did.errors.length, 1);
    assert.match(page.did.errors[0], /^flight\.not\.ended/);
});

test('with its view closed a lost write stands on the card of the flight and of the crew', async (context) => {
    const timeIsUp = stopClock(context);
    const page = await opened({
        flown: shared(),
        state: CREWED,
        answers: { [TICK]: () => ({ status: 503 }) },
    });
    await page.act('join');
    await page.tick();
    await page.close();
    assert.match(page.notice(), /^flight\.not\.unknown/);
    assert.match(page.notice(CREW), /^flight\.not\.unknown/);
    await timeIsUp({ elapse: (wanted) => elapse(page, wanted) });
    assert.match(page.notice(), /^flight\.not\.missed/);

    page.held.flown = later(shared(), {
        loadingJobs: shared().loadingJobs.with(
            1,
            load('buy2', 0, 'PURCHASE', { ship: 1, actualScu: 10, actualPrice: 5, version: 1 }),
        ),
    });
    await page.refresh();
    assert.equal(page.notice(), '');
    assert.equal(page.notice(CREW), '');
});

test('a closed plan is read again while a write of its flight is open', async () => {
    const page = await opened({
        flown: shared(),
        answers: { [TICK]: () => ({ status: 503 }) },
    });
    await page.act('join');
    await page.tick();
    await page.close();
    await page.page.press('[data-mission-open]');
    page.held.flown = null;
    await page.refresh();
    assert.match(page.did.errors.at(-1), /^flight\.not\.ended/);
});

test('the plan shows the flight that ended in its view once that is closed', async () => {
    const page = await opened({
        flown: shared({ manages: true }),
        answers: {
            [`POST ${OWN}/flight-1/abandon`]: () => {
                page.held.flown = null;
                page.held.ended = [ENDED];
                return { body: { historyEntryId: 'e1' } };
            },
            [`GET ${FLIGHT}s/e1`]: () => ({ body: { line: ENDED, route: PLAN } }),
        },
    });
    await page.act('join');
    await page.page.press('[data-flight-act="abandon"]');
    await page.close();
    assert.match(page.card(), /mission\.flight\.last<entry\.outcome\.ABANDONED/);
});

test('closing the view reads the flight that ended once more', async () => {
    const net = { out: true };
    const page = await opened({
        flown: shared({ manages: true }),
        answers: {
            [`POST ${OWN}/flight-1/abandon`]: () => {
                page.held.flown = null;
                return { body: { historyEntryId: 'e1' } };
            },
            [`GET ${FLIGHT}s`]: () => (net.out ? { status: 503 } : { body: [ENDED] }),
            [`GET ${FLIGHT}s/e1`]: () => ({ body: { line: ENDED, route: PLAN } }),
        },
    });
    await page.act('join');
    await page.page.press('[data-flight-act="abandon"]');
    assert.doesNotMatch(page.card(), /mission\.flight\.last/);
    net.out = false;
    await page.close();
    assert.match(page.card(), /mission\.flight\.last</);
});

test('the opened plan follows a flight somebody else starts and ends at the first signal', async () => {
    const page = await opened();
    page.held.flown = shared();
    await page.refresh();
    assert.match(page.card(), /mission\.flight\.running/);

    const reads = () => page.page.asked(`GET ${FLIGHT}`).length;
    const before = reads();
    Object.assign(page.held, { flown: null, ended: [ENDED] });
    await page.refresh(['routes']);
    assert.match(page.card(), /mission\.flight\.last</);
    assert.equal(reads(), before + 1, 'the page learns that its flight is over');
    await page.refresh();
    assert.equal(reads(), before + 1, 'and knows of none any more');
});

test('the flight is followed although the list of the routes cannot be read', async () => {
    const page = await opened({ flown: shared() });
    await page.act('join');
    page.answers[`GET ${ROUTES}`] = () => ({ status: 503 });
    page.held.flown = later(shared(), { step: 1 });
    await page.refresh();
    assert.match(page.view().textContent, /flight\.leg\.to/);

    page.held.flown = null;
    await page.refresh(['routes']);
    assert.deepEqual(page.did.closed, ['flight-layer']);
});

test('a tick reads no list of the routes, a start and an end read it at once', async () => {
    const page = await opened();
    const LIST = `GET ${ROUTES}`;
    const before = page.page.asked(LIST).length;
    const reads = () => page.page.asked(LIST).length - before;
    await page.refresh(['flight']);
    assert.equal(reads(), 0, 'the flight of another route of the mission');
    page.held.flown = shared();
    await page.refresh();
    assert.equal(reads(), 1);
    assert.match(page.card(), /mission\.flight\.running/);
    assert.deepEqual(page.actions(), ['join']);
    for (const step of [1, 2]) {
        page.held.flown = later(shared(), { step }, step);
        await page.refresh();
    }
    assert.equal(reads(), 1);
    Object.assign(page.held, { flown: null, ended: [ENDED] });
    await page.refresh();
    assert.equal(reads(), 2);
    assert.match(page.card(), /mission\.flight\.last</);
});

test('the return to the tab reads the flight that shows', async () => {
    const page = await opened({ flown: shared() });
    await page.act('join');
    page.held.flown = later(shared(), { step: 1 });
    await page.comeBack();
    assert.match(page.view().textContent, /flight\.leg\.to/);
});

test('a manager without a crew card reads on the tile what became of a write', async () => {
    const TILE = '[data-mission-route]';
    for (const state of [{ units: [unit('alpha')], manageable: true }, CREWED]) {
        const page = await opened({
            flown: shared({ manages: true }),
            state,
            answers: { [TICK]: () => ({ status: 503 }) },
        });
        const count = () =>
            page.document
                .querySelectorAll('[role="alert"]')
                .filter(({ textContent }) => textContent.startsWith('flight.not.unknown')).length;
        const hasCard = state === CREWED;
        await page.act('join');
        const box = page.view().querySelector('[data-flight-tick]:not(:checked)');
        const ship = page.view().querySelector('[data-flight-ship]');
        if (ship.value !== '1') {
            ship.value = '1';
            ship.fire('change');
        }
        assert.ok(box !== null);
        await page.tick();
        await page.close();
        assert.equal(count(), hasCard ? 2 : 1, 'in the plan and on the card');
        await page.page.press('[data-mission-open]');
        assert.equal(count(), 1, 'once with the plan closed');
        assert.equal(page.notice(TILE).startsWith('flight.not.unknown'), !hasCard);
    }
});

test('a start that ends as hidden says so beside its button alone', async () => {
    const page = await opened({
        answers: {
            [START]: () => ({ status: 503 }),
            [`GET ${FLIGHT}`]: () => ({ status: 403 }),
        },
    });
    await page.act('start');
    assert.match(page.notice(), /^flight\.not\.hidden/);
    assert.deepEqual([...page.did.errors, ...page.did.successes], []);
});

test('who loses the right to fly while adjusting the route sees the step again', async () => {
    const running = shared();
    const page = await opened({ flown: running });
    await page.act('join');
    await page.page.press('[data-flight-act="adjust"]');
    assert.ok(page.document.getElementById('flight-adjust') !== null);
    page.held.flown = later(running, { mission: { ...running.mission, flies: false } });
    await page.refresh();
    assert.ok(page.document.getElementById('flight-adjust') === null);
    assert.ok(page.document.getElementById('flight-step') !== null);
    assert.equal(page.view().querySelectorAll('[data-route-edit]').length, 0);
});

test('an edit that met a changed flight is only put away once the member may not fly it', async () => {
    const running = shared();
    const page = await opened({
        flown: running,
        answers: {
            'POST /api/proxy/trade-routes/jobs/replan': () => ({
                status: 409,
                body: { code: 'TRADE_ROUTE_FLIGHT_CHANGED' },
            }),
        },
    });
    const has = (name) => page.view().querySelector(`[data-flight-act="${name}"]`) !== null;
    await page.act('join');
    await page.page.press('[data-flight-act="adjust"]');
    await page.page.press('[data-route-edit="replan"]');
    assert.deepEqual([has('again'), has('drop')], [true, true]);
    page.held.flown = later(running, { mission: { ...running.mission, flies: false } });
    await page.refresh();
    assert.deepEqual([has('again'), has('drop')], [false, true]);
});

test('a flight of the whole fleet is not named as one of the member alone', async () => {
    const running = shared(
        { manages: true },
        {
            pricesChanged: true,
            shipStates: [{ aboard: [], gone: true }, { aboard: [] }],
            step: 2,
            route: { ...shared().route, roundTrip: true },
        },
    );
    const page = await opened({
        flown: running,
        answers: {
            'POST /api/proxy/trade-routes/jobs/replan': () => ({
                status: 409,
                body: { code: 'TRADE_ROUTE_FLIGHT_CHANGED' },
            }),
        },
    });
    const seen = [];
    const look = () => seen.push(page.view().textContent);
    await page.act('join');
    look();
    page.page.say(false);
    await page.page.press('[data-flight-act="finish"]');
    await page.page.press('[data-flight-act="abandon"]');
    await page.page.press('[data-flight-act="adjust"]');
    look();
    await page.page.press('[data-flight-store="update"]');
    await page.page.press('[data-route-edit="replan"]');
    look();
    const text = [...seen, ...page.did.questions].join(' ');
    for (const key of [
        'abandon.text',
        'adjust.note',
        'device',
        'finish.text',
        'last.round',
        'prices',
        'ships.gone',
        'store.hint',
        'store.text',
    ]) {
        assert.ok(text.includes(`mission.flight.${key}<`), key);
        assert.doesNotMatch(
            text,
            new RegExp(`(?<!mission\\.)flight\\.${key.replace('.', '\\.')}<`),
        );
    }
});

/** Reads the texts of the route tool in a language. */
function textsOf(language) {
    const lines = readFileSync(new URL(`messages_${language}.properties`, RESOURCES), 'utf8');
    return new Map(
        [...lines.matchAll(/^traderoute\.page\.(\S+?)=(.*)$/gm)].map(([, key, text]) => [
            key,
            text.replace(/\\u([0-9a-f]{4})/g, (_, code) => String.fromCharCode(`0x${code}`)),
        ]),
    );
}

test('every text of one member alone has one for the fleet in both languages', () => {
    const [german, english] = ['de', 'en'].map(textsOf);
    const page = readFileSync(
        new URL('templates/traderoute/fragments/flight-layer.html', RESOURCES),
        'utf8',
    );
    const isFleets = (key) => FLEET_TEXTS.includes(key.replace(/\.one$/, ''));
    for (const key of [...german.keys()].filter(isFleets)) {
        const fleets = `mission.${key}`;
        assert.ok(german.has(fleets) && english.has(fleets), fleets);
        assert.doesNotMatch(german.get(fleets), OF_ONE_MEMBER);
        assert.ok(page.includes(`'${fleets}':`), fleets);
    }
    const alone = [...german]
        .filter(([key, text]) => key.startsWith('flight.') && OF_ONE_MEMBER.test(text))
        .map(([key]) => key);
    assert.deepEqual(
        alone.filter((key) => !isFleets(key) && !OWN_ONLY.includes(key)),
        [],
    );
});
