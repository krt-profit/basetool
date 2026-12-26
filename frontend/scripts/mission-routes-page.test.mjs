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

/** Tests of a mission's route tab as its managers and crews use it (REQ-TRADE-185, REQ-TRADE-086). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { job, route, stop, trade } from './route-harness.mjs';
import { openPage, READS, settle } from './route-page.mjs';

const ROUTES = '/api/proxy/missions/m/trade-routes';
const ONE = `${ROUTES}/m1`;
const JOB = '/api/proxy/trade-routes/jobs/job';
const PLAN = route([stop('a', [trade('PURCHASE')]), stop('b', [trade('SALE')])]);

const unit = (id, extra = {}) => ({
    id,
    name: id,
    shipTypeId: 'hull',
    shipTypeName: 'Hull',
    ...extra,
});

const summary = (contentVersion, id = 'm1', reservedScu = 0) => ({
    id,
    name: 'Gold run',
    title: 'a → b',
    contentVersion,
    fleetSelected: true,
    ships: [{ unitId: 'alpha', unitName: 'alpha', reservedScu, aboard: false, changes: [] }],
});

/** Opens the tab on a mission whose stored state the test may change. */
async function tab({ answers: own = {}, state = {}, slow = {} } = {}) {
    const mission = {
        routesVersion: 1,
        limit: 10,
        manageable: true,
        units: [unit('alpha'), unit('beta')],
        chains: [],
        routes: [summary(3)],
        ...state,
    };
    const answers = {
        ...READS,
        [`GET ${ROUTES}`]: () => ({ body: mission }),
        [`GET ${ONE}`]: () => ({ body: { summary: mission.routes[0], plan: PLAN } }),
        [`POST ${ONE}/open`]: () => ({ body: job([PLAN]) }),
        [`POST ${ONE}/plan`]: () => ({ body: job([PLAN]) }),
        [`GET ${JOB}`]: () => ({ body: job([PLAN]) }),
        [`PUT ${ONE}/content`]: ({ contentVersion }) => {
            mission.routes = [summary(contentVersion + 1), ...mission.routes.slice(1)];
            return { body: { summary: mission.routes[0], plan: PLAN } };
        },
        [`PUT ${ROUTES}/order`]: ({ routesVersion, routeIds }) => {
            if (routesVersion !== mission.routesVersion) return { status: 409 };
            mission.routesVersion += 1;
            mission.routes = routeIds.map((id) =>
                mission.routes.find((stored) => stored.id === id),
            );
            return { body: mission };
        },
        ...own,
    };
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
        answers,
        slow,
    });
    const signal = async (next) => {
        Object.assign(mission, next);
        page.did.topics['traderoutes-data'].onChanged();
        await settle();
    };
    /** Changes the mission's state and tells the page as the mission's room does. */
    const told = async (next) => {
        Object.assign(mission, next);
        page.document.dispatchEvent({
            type: 'krt:mission-changed',
            detail: { sections: ['routes'] },
        });
        await settle();
    };
    const submitFleet = async () => {
        const form = page.document.querySelector('[data-panel-fleet]');
        form.fire('submit', { submitter: form.querySelector('[type="submit"]') });
        await settle();
    };
    const field = (name) => page.document.querySelector(`[data-fleet-field="${name}"]`);
    const type = (name, value) => {
        field(name).focus();
        field(name).value = value;
        field(name).fire('input');
    };
    const hinted = () => !page.document.querySelector('[data-fleet-outdated]').hidden;
    return { page, answers, mission, signal, told, submitFleet, field, type, hinted };
}

const orderOf = (page) =>
    page.document
        .querySelectorAll('[data-mission-route]')
        .map((tile) => tile.getAttribute('data-mission-route'));

test('a route computed on an older plan is computed anew instead of stored', async () => {
    const { page, signal } = await tab();
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    await signal({ routes: [summary(4)] });

    assert.ok(page.document.querySelector('[data-route-action="adopt"]') === null);
    await page.press('[data-route-action="again"]');
    assert.equal(page.asked(`PUT ${ONE}/content`).length, 0);
    assert.equal(page.asked(`POST ${ONE}/open`).length, 2);

    await page.press('[data-route-action="adopt"]');
    assert.equal(page.asked(`PUT ${ONE}/content`)[0].payload.contentVersion, 4);
});

test('the stored plan marks what it guesses about its ships', async () => {
    const guessed = summary(3);
    Object.assign(guessed.ships[0], {
        scuEstimated: true,
        drive: { estimates: ['EMPTY_LOADOUT_SLOT'] },
    });
    const planOf = async (shown) => {
        const { page } = await tab({ state: { routes: [shown] } });
        await page.press('[data-mission-open]');
        return page.document.getElementById('route-card').textContent;
    };
    const plan = await planOf(guessed);

    assert.match(plan, /mark\.driveEstimated/);
    assert.match(plan, /mark\.scuEstimated/);
    assert.match(plan, /warn\.estimated.*estimate\.EMPTY_LOADOUT_SLOT/);
    assert.doesNotMatch(await planOf(summary(3)), /mark\.|estimate\./);
});

test('a reader who sees no drive sees an estimated duration without a reason', async () => {
    const values = { scu: 46, containerSizes: [], scuEstimated: false, drive: null };
    const withheld = summary(3);
    Object.assign(withheld.ships[0], { scuEstimated: false, drive: null });
    const { page } = await tab({
        state: { manageable: false, routes: [withheld] },
        answers: {
            [`GET ${JOB}`]: () => ({
                body: job([PLAN], { ships: [{ shipTypeId: 'hull', plannedScu: 46, values }] }),
            }),
        },
    });
    const shown = () => page.document.getElementById('route-card').textContent;
    const neutral = () => {
        assert.match(shown(), /≈ 15 min/);
        assert.match(shown(), /≈ 5 min/);
        assert.doesNotMatch(shown(), /mark\.|estimate\./);
    };
    await page.press('[data-mission-open]');
    neutral();

    await page.press('[data-mission-tab="today"]');
    assert.equal(page.asked(`POST ${ONE}/open`).length, 1);
    neutral();
});

test('another order shows at once and leaves an opened plan open', async () => {
    const routes = [summary(3), summary(1, 'm2')];
    const { page, signal } = await tab({ state: { routes } });
    assert.deepEqual(orderOf(page), ['m1', 'm2']);
    assert.equal(
        page.document.getElementById('mission-routes-places').textContent,
        'mission.places<2|10>',
    );
    await page.press('[data-mission-open]');
    await signal({ routes: routes.toReversed(), routesVersion: 2 });

    assert.deepEqual(orderOf(page), ['m2', 'm1']);
    const opened = page.document.querySelector('[data-mission-route="m1"] [data-mission-open]');
    assert.equal(opened.getAttribute('aria-expanded'), 'true');
});

test('a route leaves the mission only after the member heard what stays', async () => {
    const removed = `DELETE ${ONE}?routesVersion=1`;
    const { page } = await tab({ answers: { [removed]: () => ({ status: 204 }) } });
    await page.press('[data-mission-open]');
    await page.press('[data-mission-action="remove"]');

    assert.deepEqual(page.did.questions, ['mission.remove.text<Gold run|{1}>']);
    assert.equal(page.asked(removed).length, 1);
});

test('a crew copies a route of its mission and writes nothing back', async () => {
    const actionsOf = async (manageable) => {
        const { page } = await tab({ state: { manageable } });
        await page.press('[data-mission-open]');
        return page.document
            .querySelectorAll('[data-mission-action]')
            .map((button) => button.dataset.missionAction);
    };

    assert.deepEqual(await actionsOf(false), ['save', 'unit', 'share']);
    assert.ok((await actionsOf(true)).includes('edit'));
});

test('storing names the version the job started on, whatever is read meanwhile', async () => {
    let signalled;
    const opened = await tab({
        answers: {
            [`GET ${JOB}`]: () => {
                if (!signalled) {
                    signalled = true;
                    opened.mission.routes = [summary(4)];
                    opened.page.did.topics['traderoutes-data'].onChanged();
                }
                return { body: job([PLAN]) };
            },
        },
    });
    const { page } = opened;
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    await page.press('[data-route-action="adopt"]');

    assert.equal(page.asked(`PUT ${ONE}/content`)[0].payload.contentVersion, 3);
});

test('a typed fleet outlives a change by somebody else, which says so', async () => {
    const { page, signal, submitFleet } = await tab();
    await page.press('[data-mission-open]');
    const field = page.document.querySelector('[data-fleet-field="reservedScu"]');
    field.value = '20';
    field.fire('input');
    await signal({ routes: [summary(4)] });

    assert.equal(page.document.querySelector('[data-fleet-field="reservedScu"]').value, '20');
    assert.equal(page.document.querySelector('[data-fleet-outdated]').hidden, false);
    await submitFleet();
    assert.equal(page.asked(`POST ${ONE}/plan`).length, 0);

    await page.press('[data-fleet-discard]');
    assert.equal(page.document.querySelector('[data-fleet-field="reservedScu"]').value, '0');
    await submitFleet();
    assert.equal(page.asked(`PUT ${ONE}/content`)[0].payload.contentVersion, 4);
});

test('a fleet search keeps the stops the manager fixed, which outlive a new reading', async () => {
    const { page, signal } = await tab({
        answers: { [`POST ${ROUTES}/search`]: () => ({ body: job([PLAN]) }) },
    });
    await page.press('[data-mission-open]');
    const pin = (id) => page.document.querySelector(`[data-mission-pin="${id}"]`);
    assert.equal(pin('a').getAttribute('aria-pressed'), 'false');
    await page.press('[data-mission-pin="a"]');
    await page.press('[data-mission-pin="b"]');
    await page.press('[data-mission-pin="b"]');
    await signal({ routes: [summary(3)] });

    assert.equal(pin('a').getAttribute('aria-pressed'), 'true');
    await page.press('[data-mission-action="optimise"]');
    const { payload } = page.asked(`POST ${ROUTES}/search`)[0];
    assert.deepEqual(payload.pinnedTerminalIds, ['a']);
    assert.equal(payload.routeId, 'm1');
});

test('a second press on a running write sends nothing', async () => {
    const { page } = await tab({ state: { routes: [summary(3), summary(3, 'm2')] } });
    const down = page.document.querySelector('[data-mission-move="down"]');
    down.click();
    down.click();
    await settle();
    assert.equal(page.asked(`PUT ${ROUTES}/order`).length, 1);

    await page.press('[data-mission-route="m1"] [data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    const adopt = page.document.querySelector('[data-route-action="adopt"]');
    adopt.click();
    adopt.click();
    await settle();
    assert.equal(page.asked(`PUT ${ONE}/content`).length, 1);
});

test('a change of the crew board on this page refreshes the routes', async () => {
    const { page } = await tab();
    const swapped = (id) =>
        page.document.dispatchEvent({ type: 'krt:swapped', detail: { container: { id } } });
    const before = page.asked(`GET ${ROUTES}`).length;
    swapped('something-else');
    await settle();
    assert.equal(page.asked(`GET ${ROUTES}`).length, before);
    swapped('crew-board-results');
    await settle();
    assert.equal(page.asked(`GET ${ROUTES}`).length, before + 1);
});

test('the job of a route that left the mission is followed no more', async () => {
    const { page, signal } = await tab({
        answers: {
            [`POST ${ONE}/open`]: () => ({ body: job([], { status: 'RUNNING', result: null }) }),
            [`GET ${JOB}`]: () => ({ body: job([], { status: 'RUNNING', result: null }) }),
        },
    });
    await page.press('[data-mission-open]');
    await signal({ routes: [] });
    const asked = page.asked(`GET ${JOB}`).length;
    for (const timer of page.did.timers.filter(Boolean)) timer.run();
    await settle();

    assert.equal(page.asked(`GET ${JOB}`).length, asked);
});

test('the crew card says when a plan cannot be read and reads it again', async () => {
    let lost = true;
    const { page } = await tab({
        state: {
            units: [unit('alpha', { aboard: true })],
            chains: [
                { unitId: 'alpha', links: [{ routeId: 'm1', ship: 0 }], transfers: [], seconds: 1 },
            ],
        },
        answers: {
            [`GET ${ONE}`]: () =>
                lost ? { status: 500 } : { body: { summary: summary(3), plan: PLAN } },
        },
    });
    const card = () => page.document.getElementById('mission-routes-crew').textContent;

    assert.match(card(), /mission\.crew\.failed/);
    assert.doesNotMatch(card(), /mission\.crew\.loading/);
    lost = false;
    await page.press('[data-mission-crew-retry]');
    assert.match(card(), /Terminal a/);
});

test('the add dialog names a route by its whole name and offers no list of another kind', async () => {
    const { page } = await tab({
        answers: {
            'GET /api/proxy/trade-routes/saved': () => ({
                body: [{ id: 's1', name: 'Gold · fast', title: 'a → b' }],
            }),
            'GET /api/proxy/trade-routes/unit': () => ({ status: 500 }),
        },
    });
    await page.press('#mission-routes-add');
    const list = page.document.getElementById('mission-route-add-route');
    assert.equal(page.document.getElementById('mission-route-add-name').value, 'Gold · fast');

    for (const kind of page.document.querySelectorAll('[name="mission-route-kind"]')) {
        kind.checked = kind.value === 'unit';
    }
    page.document.querySelector('[value="unit"]').fire('change');
    await settle();
    assert.equal(list.querySelectorAll('option').length, 0);
});

test('a refresh and another order leave the opened plan and the field in use on the page', async () => {
    const routes = [summary(3), summary(1, 'm2'), summary(1, 'm3')];
    const { page, signal, field } = await tab({
        state: { routes },
        answers: {
            [`GET ${ROUTES}/m2`]: () => ({ body: { summary: summary(1, 'm2'), plan: PLAN } }),
            [`POST ${ROUTES}/m2/open`]: () => ({ body: job([PLAN]) }),
        },
    });
    await page.press('[data-mission-route="m2"] [data-mission-open]');
    const opened = page.document.querySelector('[data-mission-route="m2"]');
    const used = field('reservedScu');
    used.focus();
    for (const next of [routes, routes.toReversed(), [routes[1], routes[0]]]) {
        await signal({ routes: next });

        assert.deepEqual(
            orderOf(page),
            next.map(({ id }) => id),
        );
        assert.ok(page.document.querySelector('[data-mission-route="m2"]') === opened);
        assert.ok(page.document.activeElement === used);
    }
});

test('a moved route keeps the focus on the button that moves it, or on the other one', async () => {
    const { page } = await tab({ state: { routes: [summary(3), summary(3, 'm2')] } });
    const down = page.document.querySelector('[data-mission-move="down"]');
    down.focus();
    down.click();
    await settle();

    const up = page.document.querySelector('[data-mission-route="m1"] [data-mission-move="up"]');
    assert.ok(page.document.activeElement === up);
});

test('a field nobody typed in shows the stored value, also while it has the focus', async () => {
    const { page, signal, field, hinted } = await tab();
    await page.press('[data-mission-open]');
    field('reservedScu').focus();
    await signal({ routes: [summary(4, 'm1', 5)] });

    assert.equal(field('reservedScu').value, '5');
    assert.equal(hinted(), false);
});

test('storing the route of today keeps a typed fleet, which can be stored next', async () => {
    const { page, submitFleet, field, type, hinted } = await tab();
    await page.press('[data-mission-open]');
    type('reservedScu', '20');
    await page.press('[data-mission-tab="today"]');
    await page.press('[data-route-action="adopt"]');

    assert.equal(page.asked(`PUT ${ONE}/content`).length, 1);
    assert.equal(field('reservedScu').value, '20');
    assert.equal(hinted(), false);
    await submitFleet();
    assert.equal(page.asked(`POST ${ONE}/plan`)[0].payload.fleet[0].reservedScu, 20);
    assert.equal(page.asked(`PUT ${ONE}/content`)[1].payload.contentVersion, 4);
});

test('what is typed while a fleet is computed outlives its storing', async () => {
    const { page, answers, submitFleet, field, type, hinted } = await tab();
    answers[`POST ${ONE}/plan`] = () => {
        type('reservedScu', '33');
        return { body: job([PLAN]) };
    };
    await page.press('[data-mission-open]');
    type('reservedScu', '20');
    await submitFleet();

    assert.equal(page.asked(`PUT ${ONE}/content`).length, 1);
    assert.equal(field('reservedScu').value, '33');
    assert.equal(hinted(), false);
});

test('a stored fleet is no unsaved change any more', async () => {
    const { page, signal, submitFleet, field, type, hinted } = await tab();
    await page.press('[data-mission-open]');
    type('reservedScu', '20');
    await submitFleet();
    await signal({ routes: [summary(9, 'm1', 7)] });

    assert.equal(field('reservedScu').value, '7');
    assert.equal(hinted(), false);
});

test('the chosen fixed stops outlive the storing of a fleet', async () => {
    const { page, submitFleet } = await tab();
    await page.press('[data-mission-open]');
    await page.press('[data-mission-pin="a"]');
    await submitFleet();

    const pin = page.document.querySelector('[data-mission-pin="a"]');
    assert.equal(pin.getAttribute('aria-pressed'), 'true');
});

test('typed stop times say that a search leaves them out, and outlive its route', async () => {
    const { page, signal, field, type, hinted } = await tab({
        answers: { [`POST ${ROUTES}/search`]: () => ({ body: job([PLAN]) }) },
    });
    await page.press('[data-mission-open]');
    const form = page.document.querySelector('[data-panel-fleet]');
    assert.match(form.textContent, /mission\.times\.hint/);
    const [time] = form.querySelectorAll('details [data-fleet-field]');
    const name = time.getAttribute('data-fleet-field');
    type('reservedScu', '20');
    type(name, '12');
    await page.press('[data-mission-action="optimise"]');
    await page.press('[data-route-action="adopt"]');
    assert.equal(page.asked(`PUT ${ONE}/content`).length, 1);
    await signal({ routes: [summary(4, 'm1', 7)] });

    assert.equal(field(name).value, '12');
    assert.equal(field('reservedScu').value, '7');
    assert.equal(hinted(), false);
});

test('a plan that could not be read is read again with the next refresh', async () => {
    const { page, answers, signal } = await tab();
    await page.press('[data-mission-open]');
    answers[`GET ${ONE}`] = () => ({ status: 500 });
    await signal({ routes: [summary(4)] });
    const newer = route([stop('c', [trade('PURCHASE')]), stop('b', [trade('SALE')])]);
    answers[`GET ${ONE}`] = () => ({ body: { summary: summary(4), plan: newer } });
    await signal({});

    assert.ok(page.document.querySelector('[data-mission-pin="c"]') !== null);
});

test('a second move names the order the first one answered with', async () => {
    const { page, answers } = await tab({
        state: { routes: [summary(3), summary(3, 'm2'), summary(3, 'm3')] },
    });
    answers[`GET ${ROUTES}`] = () => {
        throw Object.assign(new Error('superseded'), { name: 'AbortError' });
    };
    await page.press('[data-mission-route="m1"] [data-mission-move="down"]');
    await page.press('[data-mission-route="m1"] [data-mission-move="down"]');

    assert.deepEqual(
        page.asked(`PUT ${ROUTES}/order`).map(({ payload }) => payload.routesVersion),
        [1, 2],
    );
    assert.deepEqual(orderOf(page), ['m2', 'm3', 'm1']);
});

test('a name the member typed stays when another route is chosen', async () => {
    const { page } = await tab({
        answers: {
            'GET /api/proxy/trade-routes/saved': () => ({
                body: [{ id: 's1', name: 'Gold', title: 'a → b' }],
            }),
        },
    });
    page.document.getElementById('mission-routes-add').click();
    const name = page.document.getElementById('mission-route-add-name');
    name.value = 'Convoy';
    await settle();

    assert.equal(name.value, 'Convoy');
});

const actionsOf = (page) =>
    page.document
        .querySelectorAll('[data-mission-action]')
        .map((button) => button.dataset.missionAction);
const RUNNING = () => ({ body: job([], { status: 'RUNNING', result: null }) });

/** Lets every planned question of the page be asked. */
async function runTimers(page) {
    for (const timer of page.did.timers.filter(Boolean)) timer.run();
    await settle();
}

test('a mission that is over offers its stored plans and nothing that computes', async () => {
    const { page } = await tab({ state: { frozen: true } });
    const part = (name) => page.document.getElementById(`mission-routes-${name}`);
    assert.equal(part('frozen').hidden, false);
    assert.equal(part('add').hidden, true);
    assert.equal(part('search').hidden, true);
    assert.ok(page.document.querySelector('[data-mission-move]') !== null);

    await page.press('[data-mission-open]');
    assert.equal(page.asked(`POST ${ONE}/open`).length, 0);
    assert.match(page.document.getElementById('route-card').textContent, /Terminal a/);
    assert.deepEqual(actionsOf(page), ['save', 'unit', 'share', 'rename', 'remove']);
    assert.ok(page.document.querySelector('[data-mission-tab]') === null);
    assert.ok(page.document.querySelector('[data-panel-fleet] [type="submit"]') === null);
    assert.ok(page.document.querySelector('[data-mission-pin]') === null);
});

test('a reader of a mission that is over is not told that a manager decides', async () => {
    const { page } = await tab({ state: { frozen: true, manageable: false } });
    await page.press('[data-mission-open]');

    assert.deepEqual(actionsOf(page), ['save', 'unit', 'share']);
    const actions = page.document.querySelector('[data-panel-actions]');
    assert.doesNotMatch(actions.textContent, /mission\.managerDecides/);
});

test('a mission that ends while a route is open leaves its plan, and opens it again', async () => {
    const { page, told, field, type } = await tab();
    const status = () => page.document.querySelector('[data-mission-plan] .route-status');
    await page.press('[data-mission-open]');
    type('reservedScu', '20');
    await page.press('[data-mission-tab="today"]');
    assert.ok(page.document.querySelector('[data-route-action="adopt"]') !== null);

    await told({ frozen: true });
    assert.ok(page.document.querySelector('[data-route-action="adopt"]') === null);
    assert.ok(page.document.querySelector('[data-mission-tab]') === null);
    assert.ok(field('reservedScu') === null);
    assert.equal(status().hidden, true);
    assert.match(page.document.getElementById('route-card').textContent, /Terminal a/);
    assert.equal(page.asked(`POST ${ONE}/open`).length, 1);

    await told({ frozen: false });
    assert.equal(page.asked(`POST ${ONE}/open`).length, 2);
    assert.equal(field('reservedScu').value, '0');
    await page.press('[data-mission-tab="today"]');
    assert.ok(page.document.querySelector('[data-route-action="adopt"]') !== null);
    assert.equal(page.document.getElementById('mission-routes-add').hidden, false);
});

test('a computation that runs when the mission ends is followed no more', async () => {
    const { page, told } = await tab({
        answers: { [`POST ${ONE}/open`]: RUNNING, [`GET ${JOB}`]: RUNNING },
    });
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    await told({ frozen: true });
    const asked = page.asked(`GET ${JOB}`).length;
    await runTimers(page);

    assert.equal(page.asked(`GET ${JOB}`).length, asked);
    assert.match(page.document.getElementById('route-card').textContent, /Terminal a/);
});

test('a search that runs when the mission ends leaves the page', async () => {
    const { page, told } = await tab({
        answers: { [`POST ${ROUTES}/search`]: RUNNING, [`GET ${JOB}`]: RUNNING },
    });
    await page.press('#mission-routes-search');
    assert.equal(page.document.getElementById('mission-routes-found').hidden, false);
    await told({ frozen: true });
    const asked = page.asked(`GET ${JOB}`).length;
    await runTimers(page);

    assert.equal(page.document.getElementById('mission-routes-found').hidden, true);
    assert.equal(page.asked(`GET ${JOB}`).length, asked);
});

test('a fleet that is computed when the mission ends is not stored', async () => {
    const opened = await tab();
    const { page, answers, submitFleet } = opened;
    await page.press('[data-mission-open]');
    answers[`POST ${ONE}/plan`] = () => {
        opened.mission.frozen = true;
        page.document.dispatchEvent({
            type: 'krt:mission-changed',
            detail: { sections: ['routes'] },
        });
        return RUNNING();
    };
    await submitFleet();
    await runTimers(page);

    assert.equal(page.asked(`POST ${ONE}/plan`).length, 1);
    assert.equal(page.asked(`PUT ${ONE}/content`).length, 0);
});

test('a plan refused because the mission ended shows the frozen routes', async () => {
    const opened = await tab({
        answers: {
            [`PUT ${ONE}/content`]: () => {
                opened.mission.frozen = true;
                return { status: 409, body: { code: 'TRADE_ROUTE_MISSION_FINISHED' } };
            },
        },
    });
    const { page } = opened;
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    await page.press('[data-route-action="adopt"]');

    assert.equal(page.document.getElementById('mission-routes-frozen').hidden, false);
    assert.ok(page.document.querySelector('[data-route-action="adopt"]') === null);
});

const ADD_MODAL = 'mission-route-add-modal';
const tabsOf = (page) => page.document.querySelectorAll('[data-mission-tab]').length;
const planOf = (page) => page.document.getElementById('route-card')?.textContent ?? '';

test('a plan that changed as its mission ended shows without tabs before the new one is read', async () => {
    const slow = {};
    const { page, told } = await tab({ slow });
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    const reading = Promise.withResolvers();
    slow[ONE] = reading.promise;
    const changed = summary(4);
    changed.ships[0].unitName = 'bravo';
    await told({ frozen: true, routes: [changed] });

    assert.equal(tabsOf(page), 0);
    assert.match(planOf(page), /alpha/);
    assert.doesNotMatch(planOf(page), /bravo/);
    reading.reject(new Error('read'));
    await settle();
    assert.equal(tabsOf(page), 0);
    assert.match(planOf(page), /Terminal a/);
});

test('a tab pressed as the mission ends opens nothing beside the frozen plan', async () => {
    const { page, told } = await tab();
    await page.press('[data-mission-open]');
    const today = page.document.querySelector('[data-mission-tab="today"]');
    const tabs = page.document.querySelector('[data-panel-tabs]');
    await told({ frozen: true });
    page.document.querySelector('[data-panel-shown]').before(tabs);
    today.click();
    await settle();

    assert.match(planOf(page), /Terminal a/);
    assert.equal(tabsOf(page), 0);
});

test('a reopened mission shows its tabs at once and computes with the next signal at the latest', async () => {
    const { page, answers, told } = await tab({ state: { frozen: true } });
    await page.press('[data-mission-open]');
    const read = answers[`GET ${ONE}`];
    answers[`GET ${ONE}`] = () => ({ status: 503 });
    await told({ frozen: false });
    assert.equal(tabsOf(page), 2);
    assert.equal(page.asked(`POST ${ONE}/open`).length, 0);

    answers[`GET ${ONE}`] = read;
    await told({});
    assert.equal(page.asked(`POST ${ONE}/open`).length, 1);
    await told({});
    assert.equal(page.asked(`POST ${ONE}/open`).length, 1);
});

test('a search started before the reopened mission is read outlives the next signal', async () => {
    const { page, answers, told } = await tab({
        state: { frozen: true },
        answers: { [`POST ${ROUTES}/search`]: () => ({ body: job([PLAN]) }) },
    });
    await page.press('[data-mission-open]');
    const read = answers[`GET ${ONE}`];
    answers[`GET ${ONE}`] = () => ({ status: 503 });
    await told({ frozen: false });
    await page.press('[data-mission-action="optimise"]');
    assert.equal(page.asked(`POST ${ROUTES}/search`).length, 1);

    answers[`GET ${ONE}`] = read;
    await told({});
    assert.equal(page.asked(`POST ${ONE}/open`).length, 0);
    assert.match(
        page.document.querySelector('[data-mission-tab="today"]').textContent,
        /mission\.tab\.search/,
    );
});

test('a mission that ends and reopens during the first reading computes its route once', async () => {
    const slow = {};
    const { page, mission, told } = await tab({ slow });
    const reading = Promise.withResolvers();
    slow[ONE] = reading.promise;
    await page.press('[data-mission-open]');
    await told({ frozen: true });
    await told({ frozen: false });
    delete slow[ONE];
    reading.resolve({ summary: mission.routes[0], plan: PLAN });
    await settle();

    assert.equal(page.asked(`POST ${ONE}/open`).length, 1);
});

test('a search asked for as the mission ends does not start', async () => {
    const choices = Promise.withResolvers();
    const { page, told } = await tab({
        slow: { '/api/proxy/trade-routes/choices': choices.promise },
    });
    await page.press('#mission-routes-search');
    await told({ frozen: true });
    choices.resolve(READS['GET /api/proxy/trade-routes/choices']().body);
    await settle();

    assert.equal(page.document.getElementById('mission-routes-found').hidden, true);
    assert.equal(page.asked(`POST ${ROUTES}/search`).length, 0);
});

test('a found route opens no dialog once the mission ended', async () => {
    const slow = {};
    const { page, told } = await tab({
        slow,
        answers: { [`POST ${ROUTES}/search`]: () => ({ body: job([PLAN]) }) },
    });
    await page.press('#mission-routes-search');
    const held = Promise.withResolvers();
    slow[JOB] = held.promise;
    await page.press('[data-route-action="adopt"]');
    await told({ frozen: true });
    held.resolve(job([PLAN]));
    await settle();

    assert.ok(!page.did.opened.includes(ADD_MODAL));
});

test('the end of the mission closes the open dialog that adds a route', async () => {
    const { page, told } = await tab();
    await page.press('#mission-routes-add');
    assert.ok(page.did.opened.includes(ADD_MODAL));
    await told({ routesVersion: 2 });
    assert.deepEqual(page.did.closed, []);

    await told({ frozen: true });
    assert.deepEqual(page.did.closed, [ADD_MODAL]);
    assert.equal(page.document.getElementById('mission-routes-frozen').hidden, false);
});

test('an expired found route is not searched again once the mission ended', async () => {
    const slow = {};
    const { page, told } = await tab({
        slow,
        answers: { [`POST ${ROUTES}/search`]: () => ({ body: job([PLAN]) }) },
    });
    await page.press('#mission-routes-search');
    const held = Promise.withResolvers();
    slow[JOB] = held.promise;
    await page.press('[data-route-action="adopt"]');
    await told({ frozen: true });
    held.reject(Object.assign(new Error('read'), { status: 404 }));
    await settle();

    assert.equal(page.asked(`POST ${ROUTES}/search`).length, 1);
});

/** Adopts today's route while the page still asks whether its job is held, and ends the mission. */
async function adoptedAsItEnds() {
    const slow = {};
    const opened = await tab({ slow });
    const { page, told } = opened;
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    const held = Promise.withResolvers();
    slow[JOB] = held.promise;
    await page.press('[data-route-action="adopt"]');
    await told({ frozen: true });
    delete slow[JOB];
    return { page, held };
}

test('an expired route adopted as the mission ends is not computed again', async () => {
    const { page, held } = await adoptedAsItEnds();
    held.reject(Object.assign(new Error('read'), { status: 404 }));
    await settle();

    assert.equal(page.asked(`POST ${ONE}/open`).length, 1);
    assert.equal(page.document.querySelector('[data-mission-plan] .route-status').hidden, true);
});

test('a route adopted as the mission ends is not stored', async () => {
    const { page, held } = await adoptedAsItEnds();
    held.resolve(job([PLAN]));
    await settle();

    assert.equal(page.asked(`PUT ${ONE}/content`).length, 0);
});

test('a route opened in the planner as the mission ends stays in the mission', async () => {
    const { page, answers, told } = await tab();
    await page.press('[data-mission-open]');
    Object.assign(answers, { [`POST ${ONE}/open`]: RUNNING, [`GET ${JOB}`]: RUNNING });
    await page.press('[data-mission-action="edit"]');
    await told({ frozen: true });
    answers[`GET ${JOB}`] = () => ({ body: job([PLAN]) });
    await runTimers(page);

    assert.deepEqual(page.did.addresses, []);
});

test('an adoption the end of the mission cut off leaves the route removable', async () => {
    const removed = `DELETE ${ONE}?routesVersion=1`;
    const { page, answers, told } = await tab({ answers: { [removed]: () => ({ status: 204 }) } });
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    Object.assign(answers, { [`GET ${JOB}`]: undefined, [`POST ${ONE}/open`]: RUNNING });
    await page.press('[data-route-action="adopt"]');
    assert.equal(page.asked(`POST ${ONE}/open`).length, 2);
    await told({ frozen: true });

    await page.press('[data-mission-action="remove"]');
    assert.equal(page.asked(removed).length, 1);
});
