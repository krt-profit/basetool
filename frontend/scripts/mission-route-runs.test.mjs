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
 * Runs of the tile of a mission route in which searches are refused, plans open late and storing
 * overlaps both: what the tile stores is always one route with the fleet and the version it was
 * computed for (REQ-TRADE-112).
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { route, stop, trade } from './route-harness.mjs';
import { openPage, settle } from './route-page.mjs';
import { randomFrom, routeAt, SlowBackend } from './slow-backend.mjs';

const ROUTES = '/api/proxy/missions/m/trade-routes';
const ONE = `${ROUTES}/m1`;
const STORE = `PUT ${ONE}/content`;
const BUSY = { status: 429, body: { detail: 'busy' } };

const TODAY = '[data-mission-tab="today"]';
const PLAN = '[data-mission-tab="plan"]';
const OPTIMISE = '[data-mission-action="optimise"]';
const ADOPT = '.mission-route__plan [data-route-action="adopt"]';
const AGAIN = '.mission-route__plan [data-route-action="again"]';
const RETRY = '.mission-route__plan [data-route-retry]';
const FLEET = '[data-panel-fleet]';
const SEARCH = '#mission-routes-search';
const ADD_FOUND = '#mission-routes-result [data-route-action="adopt"]';

const unit = (id) => ({ id, name: id, shipTypeId: 'hull', shipTypeName: 'Hull' });

/** Opens the tab of a mission with one route, whose backend answers late. */
async function tile() {
    const mission = {
        routesVersion: 1,
        limit: 10,
        manageable: true,
        units: [unit('alpha'), unit('beta')],
        chains: [],
        routes: [],
    };
    const store = (contentVersion, fleet) => {
        const ships = fleet.map((id) => ({
            unitId: id,
            unitName: id,
            reservedScu: 0,
            changes: [],
        }));
        mission.routes = [{ id: 'm1', name: 'Gold', contentVersion, fleetSelected: true, ships }];
    };
    store(1, ['alpha']);
    /** What each job was computed for, by the title of its route: the units, and the plan it knew. */
    const origins = {};
    const computed = (kind, fleet) => {
        const title = `${kind} ${Object.keys(origins).length + 1}`;
        origins[title] = { fleet, version: mission.routes[0].contentVersion };
        return backend.found(routeAt(['a', 'b'], title));
    };
    const unitsOf = ({ fleet }) => fleet.map(({ unitId }) => unitId);
    const plan = routeAt(['a', 'b'], 'stored');
    const backend = new SlowBackend(
        {
            [`GET ${ROUTES}`]: () => ({ body: structuredClone(mission) }),
            [`GET ${ONE}`]: () => ({ body: { summary: mission.routes[0], plan } }),
        },
        [
            [/\/hull\/drives$/, () => ({ body: { drives: [] } })],
            [/^POST .*\/m1\/open$/, () => computed('today', null)],
            [/^POST .*\/m1\/plan$/, (payload) => computed('fleet', unitsOf(payload))],
            [/^POST .*\/search$/, (payload) => computed('search', unitsOf(payload))],
            [
                /^PUT .*\/content$/,
                ({ contentVersion, fleet }) => {
                    const [{ contentVersion: version, ships }] = mission.routes;
                    if (contentVersion !== version) return { status: 409, body: {} };
                    store(version + 1, fleet ?? ships.map(({ unitId }) => unitId));
                    return { body: { summary: mission.routes[0], plan } };
                },
            ],
        ],
    );
    const page = await openPage({
        templates: [
            'fragments/mission-routes',
            'fragments/route-dialogs',
            'fragments/rating-dialog',
        ],
        entry: 'mission-routes',
        root: 'mission-routes-tab',
        around: '<span id="mission-routes-count"></span>',
        data: { missionId: 'm', liveSyncTopic: 'own' },
        answers: backend.answers,
    });
    const { document } = page;
    return {
        page,
        backend,
        mission,
        origins,
        titleOf: ({ jobId, routeIndex }) => backend.titles[jobId][routeIndex],
        /** Lets the oldest open request of a kind arrive. */
        arrive: async (kind, answer) => {
            const at = backend.open.findIndex(({ call }) => call.endsWith(kind));
            const [{ find, arrive }] = backend.open.splice(at, 1);
            await arrive(answer ?? find());
        },
        /** Lets another unit fly the route, or no more. */
        toggle: (id) => {
            const box = document.querySelector(`[data-fleet-unit="${id}"] [data-fleet-flies]`);
            box.checked = !box.checked;
            box.fire('input');
        },
        applyFleet: async () => {
            const form = document.querySelector(FLEET);
            form.fire('submit', { submitter: form.querySelector('[type="submit"]') });
            await settle();
        },
        label: () => document.querySelector(TODAY).textContent,
        open: () => document.querySelector('[data-mission-tab][aria-selected="true"]').dataset,
    };
}

/** Opens the plan of the route, with today's route on the second tab. */
async function openedTile() {
    const it = await tile();
    await it.page.press('[data-mission-open]');
    await it.arrive('/drives');
    await it.arrive('/open');
    await it.page.press(TODAY);
    return it;
}

const swapUnits = ({ toggle }) => ['alpha', 'beta'].forEach(toggle);

for (const [name, answer] of [
    ['without an answer', null],
    ['that is refused', BUSY],
]) {
    test(`beside a search ${name} the route of today is stored for the stored fleet`, async () => {
        const it = await openedTile();
        swapUnits(it);
        await it.page.press(OPTIMISE);
        if (answer) await it.arrive('/search', answer);
        assert.match(it.label(), /mission\.tab\.today/);
        await it.page.press(ADOPT);
        while (it.backend.open.some(({ call }) => call.startsWith('GET'))) await it.arrive('');

        const sent = it.page.asked(STORE).map(({ payload }) => payload.fleet);
        assert.deepEqual(sent, [null]);
    });
}

test('a search asked for while the plan is read is not replaced by the route of today', async () => {
    const it = await tile();
    await it.page.press('[data-mission-open]');
    swapUnits(it);
    await it.page.press(OPTIMISE);
    await it.arrive('/drives');
    await it.arrive('/search');

    assert.equal(it.page.asked(`POST ${ONE}/open`).length, 0);
    assert.match(it.label(), /mission\.tab\.search/);
});

for (const [name, arrivals] of [
    ['before', [['/search', BUSY], ['/drives']]],
    ['after', [['/drives'], ['/search', BUSY]]],
]) {
    test(`a search refused ${name} the plan is read leaves the route of today to be computed`, async () => {
        const it = await tile();
        await it.page.press('[data-mission-open]');
        await it.page.press(OPTIMISE);
        for (const arrival of arrivals) await it.arrive(...arrival);
        await it.arrive('/open');

        assert.match(it.label(), /mission\.tab\.today/);
        assert.equal(it.page.document.querySelector('.route-card__title').textContent, 'today 1');
        assert.equal(it.page.did.errors.length, 1);
        assert.match(it.page.did.errors[0], /busy/);
    });
}

test('of several searches asked for while the plan is read a later one that finds a route shows', async () => {
    const it = await tile();
    await it.page.press('[data-mission-open]');
    await it.page.press(OPTIMISE);
    await it.arrive('/drives');
    await it.page.press(OPTIMISE);
    await it.arrive('/search', BUSY);
    await it.arrive('/search');

    assert.match(it.label(), /mission\.tab\.search/);
    assert.equal(it.backend.open.length, 0);
});

test('a fleet whose computation expired says so', async () => {
    const it = await openedTile();
    swapUnits(it);
    await it.applyFleet();
    const { body } = it.backend.open.at(-1).find();
    await it.arrive('/plan', { status: 202, body: { ...body, status: 'RUNNING', result: null } });
    it.page.did.timers.findLast((timer) => timer?.delay >= 2_000).run();
    await settle();
    await it.arrive(`/${body.id}`, { status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED' } });

    assert.match([it.page.notice(), ...it.page.did.errors].join(), /mission\.lost/);
    assert.deepEqual(it.page.asked(STORE), []);
});

/** A found route whose cargo names the ship that carries it. */
const withCargo = ({ backend }, title) => {
    const cargo = (side) => [trade(side, { scuPerShip: [1] })];
    return backend.found(
        route([stop('a', cargo('PURCHASE')), stop('b', cargo('SALE'))], { title }),
    );
};

/** The ships the open tab names. */
const shipNames = ({ page }) => page.document.querySelector('[data-panel-shown]').textContent;

test('the route of today keeps the ships it was computed for when another fleet is stored', async () => {
    const it = await tile();
    await it.page.press('[data-mission-open]');
    await it.arrive('/drives');
    await it.arrive('/open', withCargo(it, 'today'));
    swapUnits(it);
    await it.applyFleet();
    await it.arrive('/plan');
    await it.arrive('/content');
    await it.page.press(TODAY);

    assert.deepEqual(it.mission.routes[0].ships[0].unitId, 'beta');
    assert.match(it.label(), /mission\.tab\.today/);
    assert.match(shipNames(it), /alpha/);
    assert.doesNotMatch(shipNames(it), /beta/);
});

test('a search keeps its name and its ships when another fleet is stored', async () => {
    const it = await openedTile();
    swapUnits(it);
    await it.page.press(OPTIMISE);
    await it.arrive('/search', withCargo(it, 'search'));
    assert.match(shipNames(it), /beta/);
    swapUnits(it);
    await it.applyFleet();
    await it.arrive('/plan');
    await it.arrive('/content');
    await it.page.press(TODAY);

    assert.match(it.label(), /mission\.tab\.search/);
    assert.match(shipNames(it), /beta/);
    assert.doesNotMatch(shipNames(it), /alpha/);
});

test('the stored route of a search keeps its ships when another fleet is stored', async () => {
    const it = await openedTile();
    swapUnits(it);
    await it.page.press(OPTIMISE);
    await it.arrive('/search', withCargo(it, 'search'));
    await it.page.press(ADOPT);
    await it.arrive('');
    await it.arrive('/content');
    swapUnits(it);
    await it.applyFleet();
    await it.arrive('/plan');
    await it.arrive('/content');
    await it.page.press(TODAY);

    assert.match(it.label(), /mission\.tab\.today/);
    assert.equal(it.mission.routes[0].ships[0].unitId, 'alpha');
    assert.match(shipNames(it), /beta/);
    assert.doesNotMatch(shipNames(it), /alpha/);
});

test('a fleet is stored once a tool that was switched off for long answers again', async () => {
    const it = await openedTile();
    swapUnits(it);
    await it.applyFleet();
    const { body } = it.backend.open.at(-1).find();
    await it.arrive('/plan', { status: 202, body: { ...body, status: 'RUNNING', result: null } });
    for (let read = 0; read < 8; read += 1) {
        it.page.did.timers.findLast((timer) => timer?.delay >= 2_000).run();
        await settle();
        await it.arrive(`/${body.id}`, { status: 404, body: { code: 'TRADE_ROUTES_DISABLED' } });
        assert.match(it.page.notice(), /status\.off/);
    }
    it.page.did.timers.findLast((timer) => timer?.delay >= 2_000).run();
    await settle();
    await it.arrive(`/${body.id}`, { body: { ...body, status: 'RUNNING', result: null } });
    assert.equal(it.page.notice(), null);
    it.page.did.timers.findLast((timer) => timer?.delay >= 2_000).run();
    await settle();
    await it.arrive(`/${body.id}`, { body });
    await it.arrive('/content');

    assert.equal(it.page.notice(), null);
    assert.deepEqual(it.page.asked(STORE)[0].payload.fleet, ['beta']);
    assert.deepEqual(it.page.did.errors, []);
});

test('an expired route of today is planned anew itself, not the refused search', async () => {
    const it = await openedTile();
    await it.page.press(OPTIMISE);
    await it.arrive('/search', BUSY);
    it.backend.expire();
    await it.page.press(ADOPT);
    await it.arrive('');

    assert.equal(it.page.asked(`POST ${ONE}/open`).length, 2);
    assert.equal(it.page.asked(`POST ${ROUTES}/search`).length, 1);
});

test('a stored fleet leaves a search that was asked for while its cargo was planned', async () => {
    const it = await openedTile();
    swapUnits(it);
    await it.applyFleet();
    await it.page.press(OPTIMISE);
    await it.arrive('/plan');
    await it.arrive('/search');
    await it.arrive('/content');

    assert.equal(it.open().missionTab, 'today');
    assert.match(it.label(), /mission\.tab\.search/);
    await it.page.press(AGAIN);
    assert.equal(it.page.asked(`POST ${ROUTES}/search`).length, 2);
});

test('the route of a search counts as the one of today once it is stored', async () => {
    const it = await openedTile();
    swapUnits(it);
    await it.page.press(OPTIMISE);
    await it.arrive('/search');
    await it.page.press(ADOPT);
    await it.arrive('');
    await it.arrive('/content');

    assert.deepEqual(it.page.asked(STORE)[0].payload.fleet, ['beta']);
    assert.equal(it.open().missionTab, 'plan');
    assert.match(it.label(), /mission\.tab\.today/);
    await it.page.press(TODAY);
    await it.page.press(AGAIN);
    assert.equal(it.page.asked(`POST ${ONE}/open`).length, 2);
});

test('a found route is added for the fleet of its own search', async () => {
    const it = await tile();
    await it.page.press(SEARCH);
    await it.arrive('/search');
    it.mission.units = [unit('beta')];
    it.page.did.topics['traderoutes-data'].onChanged();
    await settle();
    await it.page.press(SEARCH);
    await it.arrive('/search', BUSY);
    await it.page.press(ADD_FOUND);
    await it.arrive('');
    it.page.document.getElementById('mission-route-add-form').fire('submit', { submitter: null });
    await settle();

    const [{ payload }] = it.page.asked(`POST ${ROUTES}`);
    assert.deepEqual(payload.fleet, ['alpha', 'beta']);
});

/** How many random runs there are, how many steps one has and every how many answers one fails. */
const RUNS = 60;
const STEPS = 30;
const FAILS_EVERY = 3;
const FAILURES = [BUSY, { status: 409, body: {} }, { status: 504 }, { status: 0 }];

/** What a member presses; the presses that compute a route come more often than the others. */
const PRESSES = [
    OPTIMISE,
    OPTIMISE,
    ADOPT,
    ADOPT,
    ADOPT,
    AGAIN,
    RETRY,
    RETRY,
    TODAY,
    PLAN,
    'alpha',
    'beta',
    FLEET,
];

/** Runs one random sequence on the tile and tells what happened when a rule is broken. */
async function run(seed, pressed) {
    const random = randomFrom(seed);
    const it = await tile();
    const { page, backend, origins } = it;
    const { did, document } = page;
    const log = [];
    const story = () => `run ${seed}\n${log.join('\n')}`;
    let seen = 0;
    /** The titles the presses that store may send. */
    const meant = new Set();

    const shownTitle = () => document.querySelector('.route-card__title')?.textContent;
    const check = () => {
        const title = it.open().missionTab === 'today' ? shownTitle() : undefined;
        if (title) {
            const isSearch = /mission\.tab\.search/.test(it.label());
            if (isSearch) assert.match(title, /^search/, `named a search\n${story()}`);
        }
        for (const { call, payload } of did.asked.slice(seen)) {
            if (call !== STORE) continue;
            const sent = it.titleOf(payload.source);
            log.push(`stores ${sent} for ${payload.fleet} on ${payload.contentVersion}`);
            const { fleet, version } = origins[sent];
            assert.deepEqual(payload.fleet, fleet, `another fleet\n${story()}`);
            assert.ok(payload.contentVersion <= version, `a plan nobody saw\n${story()}`);
            const isFleet = sent.startsWith('fleet');
            assert.ok(isFleet || meant.has(sent), `nobody pressed for it\n${story()}`);
        }
        seen = did.asked.length;
    };
    const press = async () => {
        const target = PRESSES[random(PRESSES.length)];
        if (target === 'alpha' || target === 'beta') {
            if (!document.querySelector('[data-fleet-flies]')) return;
            it.toggle(target);
        } else {
            const control = document.querySelector(target);
            if (!control || control.disabled || control.closest('[hidden]')) return;
            if (target === ADOPT) meant.add(shownTitle());
            log.push(`${target} on ${shownTitle()}`);
            if (target === FLEET) await it.applyFleet();
            else await page.press(target);
        }
        pressed.add(target);
        check();
    };
    const answerOne = async (mayFail) => {
        const [{ call, find, arrive }] = backend.open.splice(random(backend.open.length), 1);
        const isRead = call.startsWith('GET');
        const fails = mayFail && !isRead && random(FAILS_EVERY) === 0;
        const answer = fails ? FAILURES[random(FAILURES.length)] : find();
        log.push(`${call} -> ${answer.status ?? 200}`);
        await arrive(answer);
        check();
    };

    await page.press('[data-mission-open]');
    for (let step = 0; step < STEPS; step += 1) {
        if (backend.open.length > 0 && random(5) < 2) await answerOne(true);
        else await press();
    }
    while (backend.open.length > 0) await answerOne(false);
}

test('random presses: a route is stored for the fleet and on the plan it was computed for', async () => {
    const pressed = new Set();
    for (let seed = 1; seed <= RUNS; seed += 1) await run(seed, pressed);
    assert.deepEqual(
        PRESSES.filter((target) => !pressed.has(target)),
        [],
    );
});
