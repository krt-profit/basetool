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

const summary = (contentVersion, id = 'm1') => ({
    id,
    name: 'Gold run',
    title: 'a → b',
    contentVersion,
    fleetSelected: true,
    ships: [{ unitId: 'alpha', unitName: 'alpha', reservedScu: 0, aboard: false, changes: [] }],
});

/** Opens the tab on a mission whose stored state the test may change. */
async function tab({ answers = {}, state = {} } = {}) {
    const mission = {
        routesVersion: 1,
        limit: 10,
        manageable: true,
        units: [unit('alpha'), unit('beta')],
        chains: [],
        routes: [summary(3)],
        ...state,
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
        answers: {
            ...READS,
            [`GET ${ROUTES}`]: () => ({ body: mission }),
            [`GET ${ONE}`]: () => ({ body: { summary: mission.routes[0], plan: PLAN } }),
            [`POST ${ONE}/open`]: () => ({ body: job([PLAN]) }),
            [`POST ${ONE}/plan`]: () => ({ body: job([PLAN]) }),
            [`GET ${JOB}`]: () => ({ body: job([PLAN]) }),
            [`PUT ${ONE}/content`]: () => ({ body: {} }),
            [`PUT ${ROUTES}/order`]: () => ({ body: {} }),
            ...answers,
        },
    });
    const signal = async (next) => {
        Object.assign(mission, next);
        page.did.topics['traderoutes-data'].onChanged();
        await settle();
    };
    const submitFleet = async () => {
        const form = page.document.querySelector('[data-panel-fleet]');
        form.fire('submit', { submitter: form.querySelector('[type="submit"]') });
        await settle();
    };
    return { page, mission, signal, submitFleet };
}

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

test('another order shows at once and leaves an opened plan open', async () => {
    const routes = [summary(3), summary(1, 'm2')];
    const { page, signal } = await tab({ state: { routes } });
    const order = () =>
        page.document
            .querySelectorAll('[data-mission-route]')
            .map((tile) => tile.getAttribute('data-mission-route'));
    assert.deepEqual(order(), ['m1', 'm2']);
    assert.equal(
        page.document.getElementById('mission-routes-places').textContent,
        'mission.places<2|10>',
    );
    await page.press('[data-mission-open]');
    await signal({ routes: routes.toReversed(), routesVersion: 2 });

    assert.deepEqual(order(), ['m2', 'm1']);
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

    await page.press('[data-mission-open]');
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
