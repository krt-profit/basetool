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
import test from 'node:test';
import { flight, later, load } from './flight-harness.mjs';
import { ONE, PLAN, summary, tab, unit } from './mission-page.mjs';
import { job } from './route-harness.mjs';
import { READS, settle } from './route-page.mjs';

const FLIGHT = `${ONE}/flight`;
const START = `POST ${FLIGHT}`;
const OWN = '/api/proxy/trade-routes/flight';
const REST = 500;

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
    const refresh = async (sections = ['flight']) => {
        page.mission.routes = routes();
        document.dispatchEvent({ type: 'krt:mission-changed', detail: { sections } });
        await settle();
    };
    const rest = async () => {
        did.timers.forEach((timer, index) => {
            if (timer?.delay !== REST) return;
            delete did.timers[index];
            timer.run();
        });
        await settle();
    };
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
    if (open) await page.page.press('[data-mission-open]');
    return { ...page, did, document, held, view, refresh, rest, act, actions, card, notice };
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
async function waiting({ flown = shared(), ...options } = {}) {
    const held = { gate: null };
    const wait = () => ({ after: held.gate?.promise });
    let page = null;
    page = await opened({
        flown,
        state: {
            chains: [
                { unitId: 'beta', links: [{ routeId: 'm1', ship: 1 }], transfers: [], seconds: 1 },
            ],
        },
        answers: {
            [`GET ${FLIGHT}`]: () => ({ ...wait(), body: page ? page.held.flown : flown }),
            [START]: () => {
                page.held.flown = shared();
                return { ...wait(), body: page.held.flown };
            },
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
    assert.deepEqual([page.did.opened, page.notice()], [[], '']);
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

test('a flight is only read where it shows', async () => {
    const page = await opened({ flown: shared(), open: false });
    await page.refresh();
    assert.equal(page.page.asked(`GET ${FLIGHT}`).length, 0);
});
