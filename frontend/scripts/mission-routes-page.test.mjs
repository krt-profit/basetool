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
import { JOB, ONE, PLAN, ROUTES, summary, tab, unit } from './mission-page.mjs';
import { job, route, stop, trade } from './route-harness.mjs';
import { lostAnswers } from './lost-answers.mjs';
import { later, laterEach, READ_RATINGS, READS, settle, wideStrip } from './route-page.mjs';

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
        assert.match(shown(), /≈\u00a015 min/);
        assert.match(shown(), /≈\u00a05 min/);
        assert.doesNotMatch(shown(), /mark\.|estimate\./);
    };
    await page.press('[data-mission-open]');
    neutral();

    await page.press('[data-mission-tab="today"]');
    assert.equal(page.asked(`POST ${ONE}/open`).length, 1);
    neutral();
});

test('an opened plan reads its ratings again after a gap and after an own report elsewhere', async () => {
    const reads = laterEach();
    const { page } = await tab({
        answers: { [READ_RATINGS]: reads.next },
    });
    const { own } = page.did.topics;
    own.onResync();
    assert.equal(reads.count(), 0);

    await page.press('[data-mission-open]');
    const shown = ['the plan', 'the route of today'];
    for (const read of shown.keys()) await reads.arrive(read, { status: 500, body: {} });
    assert.equal(reads.count(), shown.length);
    own.onResync();
    assert.equal(reads.count(), 2 * shown.length);
    own.onChanged(['jobs']);
    assert.equal(reads.count(), 2 * shown.length);
    own.onChanged(['reports']);
    assert.equal(reads.count(), 3 * shown.length);
});

test('a route found for the fleet reads its ratings again after a gap', async () => {
    const { page } = await tab({
        answers: { [`POST ${ROUTES}/search`]: () => ({ body: job([PLAN]) }) },
    });
    await page.press('#mission-routes-search');
    assert.equal(page.asked(READ_RATINGS).length, 1);
    page.did.topics.own.onResync();
    assert.equal(page.asked(READ_RATINGS).length, 2);
});

test('the plan and the route of today drop a rating the last answer no longer holds', async () => {
    const object = { scale: 'BUGS', terminalId: 'a' };
    const bugs = (value) => ({ object, value, members: 3, ageDays: 1, distribution: null });
    const rated = (rating) =>
        route([
            stop('a', [trade('PURCHASE')], {
                bugs: rating,
                violations: rating ? ['BUGS', 'EXCLUDED'] : ['EXCLUDED'],
            }),
            stop('b', [trade('SALE')]),
        ]);
    let today = bugs(4.2);
    const { page, signal } = await tab({
        answers: {
            [READ_RATINGS]: () => ({ body: { ratings: today ? [today] : [] } }),
            [`GET ${ONE}`]: () => ({ body: { summary: summary(3), plan: rated(today) } }),
            [`POST ${ONE}/open`]: () => ({ body: job([rated(bugs(4.2))]) }),
        },
    });
    await page.press('[data-mission-open]');
    const says = async (shown) => {
        await page.press(`[data-mission-tab="${shown}"]`);
        return page.document.querySelector('[data-panel-shown]').textContent;
    };
    assert.match(await says('plan'), /violation\.BUGS.*rating\.bugs[^:]*: 4,2/s);
    assert.match(await says('today'), /rating\.bugs[^:]*: 4,2/);

    today = null;
    page.did.topics.own.onChanged(['reports']);
    await settle();
    for (const shown of ['plan', 'today']) {
        const text = await says(shown);
        assert.match(text, /rating\.bugs[^:]*: rating\.none/, shown);
        assert.doesNotMatch(text, /4,2|violation\.BUGS/, shown);
        assert.match(text, /violation\.EXCLUDED/, shown);
    }

    page.answers[READ_RATINGS] = () => ({ status: 500, body: {} });
    for (const shown of ['plan', 'today']) assert.doesNotMatch(await says(shown), /4,2/, shown);

    today = bugs(3.5);
    await signal({});
    assert.match(await says('plan'), /rating\.bugs[^:]*: 3,5/);
});

test('a chosen tab of the tile comes into view, and a redraw leaves the strip where it was moved', async () => {
    const { page, signal } = await tab();
    await page.press('[data-mission-open]');
    const strip = wideStrip(page.document.querySelector('[data-panel-tabs]'));

    await page.press('[data-mission-tab="today"]');
    assert.equal(strip.scrollLeft, 250);

    strip.scrollLeft = 0;
    await signal({ routes: [summary(3, 'm1', 2)] });
    assert.ok(page.document.querySelector('[data-panel-tabs]') === strip);
    assert.equal(strip.scrollLeft, 0);
});

test('the shown route of today is in view again when its tab opens again', async () => {
    const { page } = await tab({
        answers: { [`POST ${ONE}/open`]: () => ({ body: job([PLAN, PLAN]) }) },
    });
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    const strip = wideStrip(page.document.querySelector('.route-tabs'));
    await page.press('[data-route-tab="1"]');
    assert.equal(strip.scrollLeft, 250);

    await page.press('[data-mission-tab="plan"]');
    strip.scrollLeft = 0;
    await page.press('[data-mission-tab="today"]');
    assert.ok(page.document.querySelector('.route-tabs') === strip);
    assert.equal(strip.scrollLeft, 250);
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

test('a refused job of a stored plan says once when to try again', async () => {
    const busy = (code, status) => () => ({
        status,
        body: { code, detail: 'busy, try later' },
        headers: { 'Retry-After': '17' },
    });
    for (const [code, status, reason] of [
        ['TRADE_ROUTE_FAST_LANE_BUSY', 503, 'fastLaneBusy'],
        ['RATE_LIMIT_EXCEEDED', 429, 'tooMany'],
    ]) {
        const { page, submitFleet } = await tab({
            answers: {
                [`POST ${ONE}/plan`]: busy(code, status),
                [`POST ${ONE}/copy`]: busy(code, status),
            },
        });
        const told = new RegExp(`^status\\.${reason}\\S* status\\.again<17`);
        await page.press('[data-mission-open]');
        await submitFleet();
        assert.match(page.did.errors.at(-1), told);
        page.did.errors.length = 0;
        await page.press('[data-mission-action="share"]');
        assert.match(page.did.errors.at(-1), told);
    }
});

test('a job of a stored plan whose start gets no answer is called lost', async () => {
    for (const status of [0, 504]) {
        const { page, submitFleet } = await tab({
            answers: { [`POST ${ONE}/plan`]: () => ({ status }) },
        });
        await page.press('[data-mission-open]');
        await submitFleet();
        const told = [...page.did.errors, ...page.did.muted];
        assert.deepEqual(told, ['mission.lost<{0}|{1}>'], `status ${status}`);
    }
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

test('the routes and the cards of the crew are busy until their newest read ends', async () => {
    const reads = laterEach();
    const { page, answers } = await tab();
    const busy = () =>
        ['list', 'crew'].map((name) =>
            page.document.getElementById(`mission-routes-${name}`).getAttribute('aria-busy'),
        );
    assert.deepEqual(busy(), ['false', 'false']);

    answers[`GET ${ROUTES}`] = reads.next;
    const again = () => page.document.getElementById('mission-routes-retry').click();
    again();
    again();
    assert.deepEqual(busy(), ['true', 'true']);
    await reads.arrive(0, { status: 500 });
    assert.deepEqual(busy(), ['true', 'true']);
    await reads.arrive(1, { status: 500 });
    assert.deepEqual(busy(), ['false', 'false']);
});

test('the cards of the crew stay busy until the plans they name are read', async () => {
    const plan = later();
    const { page } = await tab({
        state: {
            units: [unit('alpha', { aboard: true })],
            chains: [{ unitId: 'alpha', links: [{ routeId: 'm1' }] }],
        },
        answers: { [`GET ${ONE}`]: () => plan.answer },
    });
    const busy = (name) =>
        page.document.getElementById(`mission-routes-${name}`).getAttribute('aria-busy');
    assert.deepEqual([busy('list'), busy('crew')], ['false', 'true']);

    await plan.arrive({ body: { summary: summary(3), plan: PLAN } });
    assert.equal(busy('crew'), 'false');
});

test('an opened plan is busy while it is read', async () => {
    const reads = laterEach();
    const { page } = await tab({ answers: { [`GET ${ONE}`]: reads.next } });
    await page.press('[data-mission-open]');
    const plan = page.document.querySelector('[data-mission-plan] .route-result');
    assert.equal(plan.getAttribute('aria-busy'), 'true');
    await reads.arrive(0, { body: { summary: summary(3), plan: PLAN } });
    assert.equal(plan.getAttribute('aria-busy'), 'false');
    assert.match(plan.textContent, /Terminal a/);
});

test('a crew card that reads its plan again stays busy while the routes are read', async () => {
    const reads = laterEach();
    let lost = true;
    const { page, answers, mission, told } = await tab({
        state: {
            units: [unit('alpha', { aboard: true })],
            chains: [{ unitId: 'alpha', links: [{ routeId: 'm1' }] }],
        },
        answers: {
            [`GET ${ONE}`]: () =>
                lost ? { status: 500 } : { body: { summary: summary(3), plan: PLAN } },
        },
    });
    const crew = page.document.getElementById('mission-routes-crew');
    answers[`GET ${ROUTES}`] = reads.next;
    await told({});
    lost = false;
    await page.press('[data-mission-crew-retry]');
    assert.equal(crew.getAttribute('aria-busy'), 'true');

    await reads.arrive(0, { body: mission });
    assert.equal(crew.getAttribute('aria-busy'), 'true');
    await reads.arrive(1, { body: mission });
    assert.equal(crew.getAttribute('aria-busy'), 'false');
    assert.match(crew.textContent, /Terminal a/);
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

/** A mission with two routes whose choices, plans and searches answer when the test says so. */
async function waitingTab(answers) {
    const TWO = `${ROUTES}/m2`;
    const { page } = await tab({
        state: { routes: [summary(3), summary(1, 'm2')] },
        answers: {
            [`GET ${TWO}`]: () => ({ body: { summary: summary(1, 'm2'), plan: PLAN } }),
            [`POST ${TWO}/open`]: () => ({ body: job([PLAN]) }),
            [`POST ${ROUTES}/search`]: () => ({ body: job([PLAN]) }),
            ...answers,
        },
    });
    const started = () =>
        page.did.asked
            .map(({ call }) => call)
            .filter((call) => call.startsWith('POST '))
            .map((call) => call.replace(`POST ${ROUTES}/`, ''));
    const open = (id) => page.press(`[data-mission-route="${id}"] [data-mission-open]`);
    const search = () => page.press('#mission-routes-search');
    const plans = () => page.document.querySelectorAll('.mission-route__plan').length;
    return { page, started, open, search, plans };
}

const CHOICES_READ = 'GET /api/proxy/trade-routes/choices';

/** The presses before the choices are read, and the jobs that may start for them. */
const EARLY_PRESSES = {
    'the same plan twice': [['m1', 'm1'], ['m1/open'], 1],
    'two plans': [['m1', 'm2'], ['m2/open'], 1],
    'two plans and the first one again': [['m1', 'm2', 'm1'], ['m1/open'], 1],
    'the search twice': [['search', 'search'], ['search'], 0],
    'the search and a plan': [['search', 'm1'], ['m1/open'], 1],
    'a plan and the search': [['m1', 'search'], ['search'], 0],
};

for (const [name, [presses, jobs, shown]] of Object.entries(EARLY_PRESSES)) {
    test(`${name} before the choices are read: only the last wish starts, once`, async () => {
        const choices = later();
        const { page, started, open, search, plans } = await waitingTab({
            [CHOICES_READ]: () => choices.answer,
        });
        for (const press of presses) await (press === 'search' ? search() : open(press));
        assert.deepEqual(started(), []);
        await choices.arrive(READS[CHOICES_READ]());

        assert.deepEqual([started(), plans()], [jobs, shown]);
        assert.equal(page.document.getElementById('mission-routes-found').hidden, shown === 1);
    });
}

test('a route that left the mission before the choices are read is not opened', async () => {
    const choices = later();
    const { page, signal } = await tab({
        answers: { [CHOICES_READ]: () => choices.answer },
    });
    await page.press('[data-mission-open]');
    await signal({ routes: [] });
    await choices.arrive(READS[CHOICES_READ]());
    assert.deepEqual([page.asked(`GET ${ONE}`).length, page.did.errors], [0, []]);
});

test('choices that could not be read are read again with the next press', async () => {
    let reads = 0;
    const { started, open } = await waitingTab({
        [CHOICES_READ]: () => {
            reads += 1;
            return reads === 1 ? { status: 500 } : READS[CHOICES_READ]();
        },
    });
    await open('m1');
    assert.deepEqual(started(), []);
    await open('m1');
    assert.deepEqual(started(), ['m1/open']);
});

test('a plan that was closed before it was read starts no job', async () => {
    const plan = later();
    const { started, open, plans } = await waitingTab({ [`GET ${ONE}`]: () => plan.answer });
    await open('m1');
    await open('m1');
    await plan.arrive({ body: { summary: summary(3), plan: PLAN } });
    assert.deepEqual([started(), plans()], [[], 0]);
});

const copying = (copy) => ({ [`POST ${ONE}/copy`]: () => copy.answer });

test('of several copies of a plan only the last one opens its dialog', async () => {
    const copy = later();
    const { page, started, open } = await waitingTab(copying(copy));
    await open('m1');
    for (const action of ['save', 'save', 'share', 'share']) {
        await page.press(`[data-mission-action="${action}"]`);
    }
    await copy.arrive({ body: job([PLAN]) });
    assert.deepEqual(started(), ['m1/open', 'm1/copy', 'm1/copy']);
    assert.deepEqual(page.did.opened, ['route-share-modal']);
});

test('a copy that arrives after its plan was closed opens no dialog', async () => {
    const copy = later();
    const { page, open } = await waitingTab(copying(copy));
    await open('m1');
    await page.press('[data-mission-action="save"]');
    await open('m1');
    await copy.arrive({ body: job([PLAN]) });
    assert.deepEqual(page.did.opened, []);
});

const TARGETS = 'GET /api/proxy/trade-routes/unit/targets';
const UNITS = { body: [{ unit: { id: 'alpha', name: 'Alpha' }, routes: 1, limit: 100 }] };
const COPIED = { body: job([PLAN]) };
const JOB_GONE = { status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED' } };
const does = (page, action) => page.press(`[data-mission-action="${action}"]`);

/** Presses on one plan while the units or the copy are read, and what shows in the end. */
const PRESSES_ON_A_PLAN = {
    'the unit twice': [['unit', 'unit'], ['route-unit-modal']],
    'the unit and saving': [['unit', 'save'], ['route-save-modal']],
    'saving and renaming': [['save', 'rename'], ['route-rename-modal']],
    'saving and removing': [['save', 'remove'], []],
    'editing and renaming': [['edit', 'rename'], ['route-rename-modal']],
    'saving and searching for the fleet': [['save', 'optimise'], []],
};

for (const [name, [presses, shown]] of Object.entries(PRESSES_ON_A_PLAN)) {
    test(`${name}: only the last press opens something`, async () => {
        const [targets, copy, draft] = [later(), later(), later()];
        const { page, open } = await waitingTab({
            [TARGETS]: () => targets.answer,
            [`POST ${ONE}/copy`]: () => copy.answer,
        });
        await open('m1');
        page.answers[`POST ${ONE}/open`] = () => draft.answer;
        for (const press of presses) await does(page, press);
        await targets.arrive(UNITS);
        await copy.arrive(COPIED);
        await draft.arrive(COPIED);
        assert.deepEqual([page.did.opened, page.did.addresses], [shown, []]);
    });
}

test('the units that arrive after another action opened its dialog open no second one', async () => {
    const targets = later();
    const { page, open } = await waitingTab({
        [TARGETS]: () => targets.answer,
        [`POST ${ONE}/copy`]: () => COPIED,
    });
    await open('m1');
    await does(page, 'unit');
    await does(page, 'save');
    await targets.arrive(UNITS);
    assert.deepEqual(page.did.opened, ['route-save-modal']);
});

test('the units that arrive after their plan was closed open no dialog', async () => {
    const targets = later();
    const { page, open } = await waitingTab({
        [TARGETS]: () => targets.answer,
        [`POST ${ONE}/copy`]: () => COPIED,
    });
    await open('m1');
    await does(page, 'unit');
    await does(page, 'unit');
    await open('m1');
    await targets.arrive(UNITS);
    assert.deepEqual(page.did.opened, []);
});

for (const [name, held] of [
    ['held', { body: {} }],
    ['expired', JOB_GONE],
]) {
    test(`a search that was closed adds no route, its job ${name}`, async () => {
        const read = later();
        const { page, started, open, search } = await waitingTab({
            [`GET ${JOB}`]: () => read.answer,
        });
        await search();
        await page.press('[data-route-action="adopt"]');
        await open('m1');
        await read.arrive(held);
        assert.deepEqual([page.did.opened, started()], [[], ['search', 'm1/open']]);
    });

    test(`a plan that was closed stores nothing and starts no job, its job ${name}`, async () => {
        const read = later();
        const { page, started, open } = await waitingTab({ [`GET ${JOB}`]: () => read.answer });
        await open('m1');
        await page.press('[data-mission-tab="today"]');
        await page.press('[data-route-action="adopt"]');
        await open('m1');
        await read.arrive(held);
        assert.deepEqual([started(), page.asked(`PUT ${ONE}/content`)], [['m1/open'], []]);
    });
}

test('removing a route asks at once, even while its plan is stored', async () => {
    const send = later();
    const { page, open } = await waitingTab({ [`GET ${JOB}`]: () => ({ body: {} }) });
    page.answers[`PUT ${ONE}/content`] = () => send.answer;
    await open('m1');
    await page.press('[data-mission-tab="today"]');
    await page.press('[data-route-action="adopt"]');
    await does(page, 'remove');
    assert.equal(page.asked(`PUT ${ONE}/content`).length, 1);
    assert.equal(page.did.questions.length, 1);
});

test('choices that two presses wait for fail with one message', async () => {
    const choices = later();
    const { page, open } = await waitingTab({ [CHOICES_READ]: () => choices.answer });
    await open('m1');
    await open('m2');
    await choices.arrive({ status: 500 });
    assert.deepEqual(page.did.errors, ['mission.failed<{0}|{1}>']);
});

test('a replaced copy and the read of a closed plan fail without a message', async () => {
    const copies = laterEach();
    const plans = laterEach();
    const { page, open } = await waitingTab({ [`POST ${ONE}/copy`]: copies.next });
    await open('m1');
    await does(page, 'save');
    await does(page, 'share');
    await copies.arrive(1, COPIED);
    await copies.arrive(0, { status: 409, body: {} });
    page.answers[`GET ${ONE}`] = plans.next;
    await open('m1');
    await open('m1');
    await open('m1');
    await plans.arrive(0, { status: 500 });
    assert.deepEqual([page.did.opened, page.did.errors], [['route-share-modal'], []]);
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

    await choose(page, 'unit');
    assert.equal(list.querySelectorAll('option').length, 0);
});

test('the stored plan and the route of today carry the map symbols, and a redraw keeps them', async () => {
    const mapped = route([
        stop('a', [trade('PURCHASE')], { placeId: 'here' }),
        stop('b', [trade('SALE')], { placeId: 'hidden' }),
    ]);
    const { page, signal } = await tab({
        answers: {
            [`GET ${ONE}`]: () => ({ body: { summary: summary(3), plan: mapped } }),
            [`POST ${ONE}/open`]: () => ({ body: job([mapped]) }),
            [`GET ${JOB}`]: () => ({ body: job([mapped]) }),
            'GET /starmap/shown?id=here&id=hidden': () => ({ body: ['here'] }),
        },
    });
    const symbols = () => page.document.querySelectorAll('[data-testid="place-map"]');
    await page.press('[data-mission-open]');
    const [symbol, ...others] = symbols();
    assert.equal(symbol.getAttribute('href'), '/starmap?object=here&tab=trade');
    assert.equal(others.length, 0, 'the map does not show the other one');

    symbol.focus();
    await signal({ routes: [summary(4)] });
    assert.ok(symbols()[0] === symbol);
    assert.ok(page.document.activeElement === symbol, 'nor does the focus leave it');

    await page.press('[data-mission-tab="today"]');
    assert.equal(symbols().length, 1);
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

/** Builds the plan with how the members rate the bugs of its first stop. */
const ratedPlan = (value) =>
    route([
        stop('a', [trade('PURCHASE')], {
            bugs: { value, members: 3, ageDays: 0, shares: [] },
        }),
        stop('b', [trade('SALE')]),
    ]);

test('the stored plan shows the ratings of today and lets the member rate its stops', async () => {
    let plan = ratedPlan(2);
    const today = () => [{ object: { scale: 'BUGS', terminalId: 'a' }, ...plan.stops[0].bugs }];
    const { page, signal } = await tab({
        answers: {
            [`GET ${ONE}`]: () => ({ body: { summary: summary(3), plan } }),
            [READ_RATINGS]: () => ({ body: { ratings: today() } }),
        },
    });
    const shown = () => page.document.querySelector('[data-route-stop-tile="0"] .route-ratings');
    await page.press('[data-mission-open]');

    assert.match(shown().textContent, /rating\.danger/);
    assert.match(shown().textContent, /rating\.bugs[^:]*: 2 /);
    assert.ok(page.document.querySelector('[data-route-rate="0"]') !== null);
    assert.deepEqual(
        page.document
            .querySelectorAll('[data-panel-shown] a')
            .map((link) => link.getAttribute('href'))
            .filter((address) => address.includes('/ratings/')),
        [],
    );
    plan = ratedPlan(4);
    await signal({});
    assert.match(shown().textContent, /rating\.bugs[^:]*: 4 /);
});

test('a plan read after an empty read of the ratings counts, though it holds the same value', async () => {
    const { page, signal } = await tab({
        answers: {
            [`GET ${ONE}`]: () => ({ body: { summary: summary(3), plan: ratedPlan(2) } }),
            [READ_RATINGS]: () => ({ body: { ratings: [] } }),
        },
    });
    const shown = () => page.document.querySelector('[data-route-stop-tile="0"] .route-ratings');
    await page.press('[data-mission-open]');
    assert.match(shown().textContent, /rating\.bugs[^:]*: rating\.none/);

    await signal({});
    assert.match(shown().textContent, /rating\.bugs[^:]*: 2 /);
});

test('an own report shows at the plan although a search over other terminals was read last', async () => {
    const object = {
        scale: 'AVAILABILITY',
        terminalId: 'a',
        commodityId: 'gold',
        side: 'PURCHASE',
    };
    const own = [{ object, value: 50, reportedAt: new Date().toISOString() }];
    const found = route([stop('b', [trade('PURCHASE')]), stop('c', [trade('SALE')])]);
    const OTHER = 'GET /api/proxy/trade-routes/ratings?terminalId=b&terminalId=c';
    const reads = laterEach();
    const { page } = await tab({
        answers: {
            [READ_RATINGS]: reads.next,
            [OTHER]: () => ({ body: {} }),
            [`POST ${ROUTES}/search`]: () => ({ body: job([found]) }),
        },
    });
    await page.press('#mission-routes-search');
    await page.press('[data-mission-open]');
    const opened = reads.count();
    for (let read = 0; read < opened; read += 1) await reads.arrive(read, { body: {} });
    page.did.topics.own.onResync();
    await settle();
    assert.equal(page.asked(OTHER).length, 2);
    for (let read = opened; read < reads.count(); read += 1) {
        await reads.arrive(read, { body: { own } });
    }
    const plan = page.document.querySelector('[data-panel-shown]').textContent;
    assert.match(plan, /marker\.own[^]*scale\.AVAILABILITY\.50/);
});

test('an answer taken back while it is sent takes no unsent answer out of the dialog', async () => {
    const held = laterEach();
    const { page } = await tab({
        answers: { 'POST /api/proxy/trade-routes/ratings': () => held.next() },
    });
    await page.press('[data-mission-open]');
    await page.press('[data-route-rate="0"]');
    const steps = () => page.document.querySelectorAll('#rating-report-modal-asks button');
    const step = (ask, value) =>
        steps().find(
            ({ dataset }) =>
                dataset.ratingAsk === String(ask) && dataset.ratingValue === String(value),
        );
    const last = Number(steps().at(-1).dataset.ratingAsk);
    step(0, 2).click();
    step(last, 0).click();
    const form = page.document.getElementById('rating-report-modal-form');
    form.fire('submit', { submitter: null });
    step(0, 2).click();
    await held.arrive(0, { status: 201 });
    await held.arrive(1, { status: 409, body: { detail: 'refused' } });

    const chosen = steps().filter((button) => button.getAttribute('aria-pressed') === 'true');
    assert.deepEqual(
        chosen.map(({ dataset }) => dataset.ratingAsk),
        [String(last)],
    );
});

test('an answer that comes late leaves the newer ratings of the plan', async () => {
    const { page, answers, signal } = await tab({
        answers: { [READ_RATINGS]: () => ({ status: 500, body: {} }) },
    });
    const shown = () => page.document.querySelector('[data-route-stop-tile="0"] .route-ratings');
    const rated = (bugs) => ({ body: { summary: summary(3), plan: ratedPlan(bugs) } });
    await page.press('[data-mission-open]');
    const slow = later();
    answers[`GET ${ONE}`] = () => slow.answer;
    await signal({});
    answers[`GET ${ONE}`] = () => rated(4);
    await signal({});
    await slow.arrive(rated(2));

    assert.match(shown().textContent, /rating\.bugs[^:]*: 4 /);
});

test('an added route closes its own dialog only', async () => {
    const send = later();
    const { page } = await tab({ answers: { [`POST ${ROUTES}`]: () => send.answer } });
    await page.press('#mission-routes-add');
    page.document.getElementById('mission-route-add-form').fire('submit', { submitter: null });
    await settle();
    page.dismiss('mission-route-add-modal');
    await page.press('#mission-routes-add');
    await send.arrive({ body: { routesVersion: 2, routes: [summary(3)] } });

    assert.deepEqual(page.did.closed, ['mission-route-add-modal']);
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

/** Picks where the added route comes from. */
async function choose(page, kind) {
    for (const choice of page.document.querySelectorAll('[name="mission-route-kind"]')) {
        choice.checked = choice.value === kind;
    }
    page.document.querySelector(`[value="${kind}"]`).fire('change');
    await settle();
}

/** What a list tells of the route the member picks. */
const FIGURES = { title: 'a → b', stops: 2, profit: 1000, seconds: 900 };

/** A mission page whose backend refuses a route on an older order. */
async function addingTab() {
    const opened = await tab({
        answers: {
            'GET /api/proxy/trade-routes/saved': () => ({
                body: [{ id: 's1', name: 'Gold', ships: 1, ...FIGURES }],
            }),
        },
    });
    const { page, answers, mission } = opened;
    const add = ({ routesVersion, name }, content = FIGURES) => {
        if (routesVersion !== mission.routesVersion)
            return { status: 409, body: { code: 'OPTIMISTIC_LOCK', detail: 'changed' } };
        mission.routes = [...mission.routes, { ...summary(0, `r-${name}`), name, ...content }];
        mission.routesVersion += 1;
        return { body: mission };
    };
    answers[`POST ${ROUTES}`] = add;
    const part = (name) => page.document.getElementById(`mission-route-add-${name}`);
    const send = async () => {
        part('form').fire('submit', { submitter: null });
        await settle();
    };
    const sent = () =>
        page.asked(`POST ${ROUTES}`).map(({ payload }) => [payload.routesVersion, payload.name]);
    const notice = () => page.dialogNotice('mission-route-add-modal');
    return { ...opened, add, part, send, sent, notice };
}

test('an added route names the order the dialog opened with, and a refusal keeps the texts', async () => {
    const { page, signal, mission, add, part, send, sent, notice } = await addingTab();
    await page.press('#mission-routes-add');
    part('name').value = 'Convoy';
    part('note').value = 'Fly together';
    add({ routesVersion: 1, name: 'Of a peer' });
    await signal({});
    await send();

    assert.deepEqual(sent(), [[1, 'Convoy']]);
    assert.equal(notice(), 'list.added<Of a peer|{1}>');
    assert.deepEqual([page.did.errors, page.did.reloads, page.did.closed], [[], 0, []]);
    assert.deepEqual([part('name').value, part('note').value], ['Convoy', 'Fly together']);

    await send();
    assert.deepEqual(sent()[1], [2, 'Convoy']);
    assert.equal(mission.routes.length, 3);
    assert.deepEqual(page.did.closed, ['mission-route-add-modal']);

    await page.press('#mission-routes-add');
    assert.equal(notice(), null);
});

test('a late list of a closed dialog leaves the name of an adopted search alone', async () => {
    const search = `POST ${ROUTES}/search`;
    for (const late of [{ body: [{ id: 's1', name: 'Gold', ships: 1 }] }, { status: 502 }]) {
        const list = later();
        const { page, answers, part } = await addingTab();
        answers['GET /api/proxy/trade-routes/saved'] = () => list.answer;
        answers[search] = () => ({ body: job([PLAN]) });
        await page.press('#mission-routes-search');
        await page.press('#mission-routes-add');
        page.dismiss('mission-route-add-modal');
        await page.press('#mission-routes-result [data-route-action="adopt"]');
        const suggested = part('name').value;
        await list.arrive(late);

        assert.equal(suggested, PLAN.title);
        assert.equal(part('name').value, suggested);
        assert.deepEqual([page.did.errors, page.did.muted], [[], []]);
    }
});

/** What becomes of storing a plan, with the answer of the backend. */
const LATE_STORES = {
    stored: { body: { summary: summary(4), plan: PLAN } },
    'not found': { status: 404, body: { code: 'NOT_FOUND', detail: 'no such route' } },
    lost: { status: 504 },
};

for (const [name, answer] of Object.entries(LATE_STORES)) {
    test(`a plan that ends as ${name} after its route was removed says nothing`, async () => {
        const send = later();
        const { page, open } = await waitingTab({ [`GET ${JOB}`]: () => ({ body: {} }) });
        page.answers[`PUT ${ONE}/content`] = () => send.answer;
        page.answers[`DELETE ${ONE}?routesVersion=1`] = () => ({
            body: { routesVersion: 2, limit: 10, manageable: true, routes: [summary(1, 'm2')] },
        });
        await open('m1');
        await page.press('[data-mission-tab="today"]');
        await page.press('[data-route-action="adopt"]');
        await does(page, 'remove');
        page.answers[`GET ${ONE}`] = () => ({ status: 404, body: { code: 'NOT_FOUND' } });
        await send.arrive(answer);

        assert.deepEqual([page.did.errors, page.did.muted, page.notice()], [[], [], null]);
        assert.deepEqual(page.did.successes, ['mission.remove.done<{0}|{1}>']);
        assert.deepEqual(orderOf(page), ['m2']);
    });
}

test('a refused plan is told while its route could not be removed', async () => {
    const send = later();
    const { page, open } = await waitingTab({ [`GET ${JOB}`]: () => ({ body: {} }) });
    page.answers[`PUT ${ONE}/content`] = () => send.answer;
    page.answers[`DELETE ${ONE}?routesVersion=1`] = () => ({
        status: 403,
        body: { detail: 'not yours' },
    });
    await open('m1');
    await page.press('[data-mission-tab="today"]');
    await page.press('[data-route-action="adopt"]');
    await does(page, 'remove');
    await send.arrive({ status: 422, body: { detail: 'too many ships' } });

    assert.deepEqual(page.did.errors, ['not yours', 'too many ships']);
});

for (const [name, answer] of Object.entries({
    fails: { status: 404, body: { detail: 'no such route' } },
    ends: { body: job([PLAN]) },
})) {
    test(`a fleet plan that ${name} after its route was removed says nothing`, async () => {
        const plan = later();
        const { page, open } = await waitingTab({ [`GET ${JOB}`]: () => ({ body: {} }) });
        page.answers[`POST ${ONE}/plan`] = () => plan.answer;
        page.answers[`DELETE ${ONE}?routesVersion=1`] = () => ({
            body: { routesVersion: 2, limit: 10, manageable: true, routes: [summary(1, 'm2')] },
        });
        await open('m1');
        const form = page.document.querySelector('[data-panel-fleet]');
        form.fire('submit', { submitter: form.querySelector('[type="submit"]') });
        await does(page, 'remove');
        await plan.arrive(answer);

        assert.deepEqual([page.did.errors, page.did.successes.length], [[], 1]);
        assert.equal(page.asked(`PUT ${ONE}/content`).length, 0);
    });
}

test('an added route whose answer is lost counts as added once the mission shows it', async () => {
    for (const shownAtOnce of [true, false]) {
        const { page, answers, signal, mission, add, part, send, sent, notice } = await addingTab();
        await page.press('#mission-routes-add');
        part('name').value = 'Convoy';
        let arrive = () => {};
        answers[`POST ${ROUTES}`] = (payload) => {
            arrive = () => add(payload);
            if (shownAtOnce) arrive();
            return { status: 504, body: { detail: 'try again' } };
        };
        await send();
        if (!shownAtOnce) {
            assert.equal(notice(), 'store.unknown<{0}|{1}>');
            arrive();
            answers[`POST ${ROUTES}`] = add;
            await signal({});
            await send();
        }

        assert.equal(mission.routes.length, 2);
        assert.equal(sent().length, shownAtOnce ? 1 : 2);
        assert.deepEqual([page.did.errors, page.did.muted], [[], []]);
        assert.deepEqual(page.did.successes, ['mission.added<{0}|{1}>']);
        assert.deepEqual(page.did.closed, ['mission-route-add-modal']);
        assert.deepEqual(orderOf(page), ['m1', 'r-Convoy']);
    }
});

test('a route of the picked name that holds something else, or came by a code, is only named', async () => {
    for (const byCode of [false, true]) {
        const { page, answers, add, part, send, notice } = await addingTab();
        answers[`POST ${ROUTES}`] = (payload) => {
            add(payload, byCode ? FIGURES : { ...FIGURES, profit: 1 });
            return { status: 504 };
        };
        await page.press('#mission-routes-add');
        if (byCode) await choose(page, 'code');
        part('name').value = 'Convoy';
        await send();

        assert.equal(notice(), 'list.added<Convoy|{1}>');
        assert.equal(part('name').value, 'Convoy');
        assert.deepEqual([page.did.closed, page.did.successes], [[], []]);
    }
});

test('a list that cannot be read after a refusal leaves the lost request open', async () => {
    const { page, answers, add, part, send, notice } = await addingTab();
    await page.press('#mission-routes-add');
    part('name').value = 'Convoy';
    answers[`POST ${ROUTES}`] = () => {
        add({ routesVersion: 1, name: 'Of a peer' });
        return { status: 504 };
    };
    await send();
    assert.equal(notice(), 'list.added<Of a peer|{1}>');

    answers[`POST ${ROUTES}`] = () => ({ status: 409, body: { code: 'OPTIMISTIC_LOCK' } });
    answers[`GET ${ROUTES}`] = () => ({ status: 500 });
    await send();
    assert.equal(notice(), 'store.unknown<{0}|{1}>');
    assert.equal(part('name').value, 'Convoy');
});

test('a route of a unit is offered and added by its id', async () => {
    const { page, answers, send } = await addingTab();
    answers['GET /api/proxy/trade-routes/unit'] = () => ({
        body: [{ id: 'u7', name: 'Of the unit', ships: 1, ...FIGURES }],
    });
    await page.press('#mission-routes-add');
    await choose(page, 'unit');
    await send();

    const [{ payload }] = page.asked(`POST ${ROUTES}`);
    assert.deepEqual([payload.unitRouteId, payload.name], ['u7', 'Of the unit']);
});

test('a refusal after the dialog closed says that the route was not added', async () => {
    const { page, answers, send } = await addingTab();
    const answer = later();
    answers[`POST ${ROUTES}`] = () => answer.answer;
    await page.press('#mission-routes-add');
    await send();
    page.dismiss('mission-route-add-modal');
    await answer.arrive({ status: 409, body: { code: 'OPTIMISTIC_LOCK' } });

    assert.equal(page.notice(), 'mission.changed.closed<{0}|{1}>');
    assert.deepEqual(page.did.errors, []);
    assert.equal(page.did.reloads, 0);
});

test('a found route added late closes its own search only', async () => {
    for (const again of [false, true]) {
        const { page, answers, send } = await addingTab();
        const answer = later();
        answers[`POST ${ROUTES}`] = () => answer.answer;
        answers[`POST ${ROUTES}/search`] = () => ({ body: job([PLAN]) });
        await page.press('#mission-routes-search');
        await page.press('[data-route-action="adopt"]');
        await send();
        page.dismiss('mission-route-add-modal');
        const next = later();
        answers[`POST ${ROUTES}/search`] = () => next.answer;
        if (again) await page.press('#mission-routes-search');
        await answer.arrive({ body: { routesVersion: 2, routes: [summary(3)] } });
        await next.arrive({ body: job([PLAN], { id: 'next' }) });

        assert.equal(page.document.getElementById('mission-routes-found').hidden, !again);
        assert.equal(
            page.document.querySelectorAll('#mission-routes-result .trade-stop').length > 0,
            again,
        );
    }
});

test('a plan stored late leaves a search that began meanwhile on the page', async () => {
    const { page, answers } = await tab({
        answers: { [`POST ${ROUTES}/search`]: () => ({ body: job([PLAN], { id: 'next' }) }) },
    });
    const store = answers[`PUT ${ONE}/content`];
    const send = later();
    answers[`PUT ${ONE}/content`] = () => send.answer;
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    await page.press('[data-route-action="adopt"]');
    await page.press('[data-mission-action="optimise"]');
    await send.arrive(store({ contentVersion: 3 }));

    const today = page.document.querySelector('[data-mission-tab="today"]');
    assert.equal(today.getAttribute('aria-selected'), 'true');
});

test('a redrawn crew card keeps the button in use and takes the new values', async () => {
    const chain = (seconds) => [
        { unitId: 'alpha', links: [{ routeId: 'm1', ship: 0 }], transfers: [], seconds },
    ];
    const { page, signal } = await tab({
        state: { units: [unit('alpha', { aboard: true })], chains: chain(60) },
        answers: { [`GET ${ONE}`]: () => ({ status: 500 }) },
    });
    const card = page.document.querySelector('[data-mission-crew="alpha"]');
    const retry = page.document.querySelector('[data-mission-crew-retry]');
    const before = card.textContent;
    retry.focus();
    await signal({ chains: chain(7200) });

    assert.ok(page.document.querySelector('[data-mission-crew="alpha"]') === card);
    assert.ok(page.document.activeElement === retry);
    assert.notEqual(card.textContent, before);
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

test('a route says that its fleet changed until the mission ends, and then no more', async () => {
    const changed = summary(3);
    changed.fleetChanged = true;
    changed.ships[0].changes = ['SHIP_SWAPPED'];
    for (const manageable of [true, false]) {
        const { page, told } = await tab({ state: { manageable, routes: [changed] } });
        await page.press('[data-mission-open]');
        const said = () => {
            const hint = page.document.querySelector('[data-panel-fleet] p');
            const text = page.document.getElementById('mission-routes-tab').textContent;
            return [/mission\.fleetChanged(?!\.hint)/.test(text), !hint.hidden];
        };
        assert.deepEqual(said(), [true, true]);

        await told({ frozen: true, routes: [summary(3)] });
        assert.deepEqual(said(), [false, false]);
        assert.doesNotMatch(
            page.document.querySelector('[data-panel-fleet]').textContent,
            /mission\.change\./,
        );
    }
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

test('a route shows no rating of its stops while the mission is over', async () => {
    const terminalId = 'a';
    const rating = (object, value) => ({ object, value, members: 3, ageDays: 1 });
    const danger = rating({ scale: 'DANGER', placeId: 'place-a' }, 4);
    const bugs = rating({ scale: 'BUGS', terminalId }, 4.2);
    const gold = { scale: 'AVAILABILITY', terminalId, commodityId: 'gold', side: 'PURCHASE' };
    const availability = rating(gold, 85);
    const rated = route([
        stop('a', [trade('PURCHASE', { availability })], {
            danger,
            bugs,
            violations: ['BUGS', 'EXCLUDED'],
        }),
        stop('b', [trade('SALE')]),
    ]);
    const planned = route([
        stop('a', [trade('PURCHASE')], { violations: ['EXCLUDED'] }),
        stop('b', [trade('SALE')]),
    ]);
    let frozen = false;
    const answers = {
        [`GET ${ONE}`]: () => ({
            body: { summary: summary(3), plan: frozen ? planned : rated, frozen },
        }),
        [READ_RATINGS]: () => ({
            body: {
                ratings: [danger, bugs, availability],
                own: [{ object: bugs.object, value: 4, reportedAt: new Date().toISOString() }],
            },
        }),
    };
    const { page, told } = await tab({ answers });
    const end = (over) => {
        frozen = over;
        return told({ frozen: over });
    };
    const says = () => page.document.querySelector('[data-panel-shown]').textContent;
    const shows = () => {
        assert.match(says(), /violation\.BUGS.*rating\.bugs[^:]*: 4,2.*rating\.availability/s);
        assert.ok(page.document.querySelector('[data-route-rate="0"]') !== null);
    };
    const hides = () => {
        assert.match(says(), /Terminal a.*violation\.EXCLUDED/s);
        assert.doesNotMatch(says(), /rating\.|violation\.BUGS|warn\.danger|marker\.own/);
        for (const part of ['.route-ratings', '[data-route-rate]', '[data-warning="danger"]']) {
            assert.ok(page.document.querySelector(`[data-panel-shown] ${part}`) === null, part);
        }
    };
    await page.press('[data-mission-open]');
    shows();

    await end(true);
    hides();
    page.did.topics.own.onChanged(['reports']);
    await settle();
    hides();

    await end(false);
    shows();

    frozen = true;
    const later = await tab({ state: { frozen: true }, answers });
    await later.page.press('[data-mission-open]');
    assert.doesNotMatch(
        later.page.document.querySelector('[data-panel-shown]').textContent,
        /rating\./,
    );
    assert.equal(later.page.asked(READ_RATINGS).length, 0);
});

test('the tab of today comes into view again after the mission was over', async () => {
    const { page, told } = await tab();
    await page.press('[data-mission-open]');
    const strip = wideStrip(page.document.querySelector('[data-panel-tabs]'));
    await page.press('[data-mission-tab="today"]');
    assert.equal(strip.scrollLeft, 250);

    await told({ frozen: true });
    await told({ frozen: false });
    strip.scrollLeft = 0;
    assert.ok(page.document.querySelector('[data-panel-tabs]') === strip);
    await page.press('[data-mission-tab="today"]');
    assert.equal(strip.scrollLeft, 250);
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

test('an opening that is answered after the mission ended shows and follows nothing', async () => {
    const opening = later();
    const { page, told } = await tab({
        answers: { [`POST ${ONE}/open`]: () => opening.answer, [`GET ${JOB}`]: RUNNING },
    });
    await page.press('[data-mission-open]');
    await told({ frozen: true });
    await opening.arrive(RUNNING());
    await runTimers(page);

    assert.equal(page.asked(`GET ${JOB}`).length, 0);
    assert.ok(page.document.querySelector('[data-mission-tab]') === null);
    assert.ok(page.document.querySelector('[data-route-action="adopt"]') === null);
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

test('a stored value stays in the field that has the focus and is stored again as it is', async () => {
    const stored = { reservedScu: 0, stopTimes: undefined };
    const opened = await tab({
        answers: {
            [`POST ${ONE}/plan`]: ({ fleet, stopTimes }) => {
                Object.assign(stored, { reservedScu: fleet[0].reservedScu, stopTimes });
                return { body: job([PLAN]) };
            },
            [`PUT ${ONE}/content`]: ({ contentVersion }) => {
                const next = summary(contentVersion + 1, 'm1', stored.reservedScu);
                opened.mission.routes = [{ ...next, stopTimes: stored.stopTimes }];
                return { body: { summary: opened.mission.routes[0], plan: PLAN } };
            },
        },
    });
    const { page, submitFleet, field, type, hinted } = opened;
    await page.press('[data-mission-open]');
    const planned = () => page.asked(`POST ${ONE}/plan`).map(({ payload }) => payload);

    type('reservedScu', '20');
    const form = page.document.querySelector('[data-panel-fleet]');
    const reset = form.reset.bind(form);
    const shown = [];
    form.reset = () => {
        reset();
        shown.push(field('reservedScu').value);
    };
    await submitFleet();
    assert.deepEqual(new Set(shown), new Set(['20']), 'no drawing shows the old value');
    assert.equal(field('reservedScu').value, '20');
    await submitFleet();
    assert.deepEqual(
        planned().map(({ fleet }) => fleet[0].reservedScu),
        [20, 20],
    );

    type('stopOverheads.city', '7');
    await submitFleet();
    assert.equal(field('stopOverheads.city').value, '7');
    await submitFleet();
    assert.deepEqual(
        planned()
            .slice(2)
            .map(({ fleet, stopTimes }) => [fleet[0].reservedScu, stopTimes.stopOverheads.city]),
        [
            [20, 7],
            [20, 7],
        ],
    );
    assert.equal(hinted(), false);
});

/** The routes of a mission as the read after a lost answer tells them. */
const listOf = (routes, routesVersion = 1) => ({
    routesVersion,
    limit: 10,
    manageable: true,
    units: [unit('alpha')],
    chains: [],
    routes,
});

/** Opens the tab with the first plan open. */
const openedPlan = async (answers) => {
    const { page } = await tab({ answers });
    await page.press('[data-mission-open]');
    return page;
};

lostAnswers('the removal of a mission route', {
    open: openedPlan,
    send: (page) => page.press('[data-mission-action="remove"]'),
    call: `DELETE ${ONE}?routesVersion=1`,
    read: `GET ${ROUTES}`,
    before: listOf([summary(3), summary(1, 'm2')]),
    after: listOf([summary(1, 'm2')], 2),
    done: 'mission.remove.done<{0}|{1}>',
});

lostAnswers('the new name of a mission route', {
    open: openedPlan,
    send: async (page) => {
        await page.press('[data-mission-action="rename"]');
        page.document.getElementById('route-rename-name').value = 'Silver run';
        page.document.getElementById('route-rename-form').fire('submit', { submitter: null });
        await settle();
    },
    call: `PUT ${ONE}/label`,
    read: `GET ${ROUTES}`,
    before: listOf([summary(3)]),
    after: listOf([{ ...summary(3), name: 'Silver run' }]),
    done: 'rename.done<{0}|{1}>',
    line: (page) => page.dialogNotice('route-rename-modal'),
});

lostAnswers('another order of the mission routes', {
    open: async (answers) => (await tab({ answers })).page,
    send: (page) => page.press('[data-mission-route="m1"] [data-mission-move="down"]'),
    call: `PUT ${ROUTES}/order`,
    read: `GET ${ROUTES}`,
    before: listOf([summary(3), summary(1, 'm2')]),
    after: listOf([summary(1, 'm2'), summary(3)], 2),
    done: null,
});

/** The minutes at each kind of place. */
const minutes = (city) => ({ spaceStation: 1, outpost: 2, city, other: 4 });
const TIMES = { stopOverheads: minutes(3), convoySurcharges: minutes(1) };

/** A ship as the list of the mission tells of it. */
const flown = (extra = {}) => ({
    ...summary(1).ships[0],
    shipTypeId: 'cutlass',
    startingCapital: 5000,
    quantumDriveId: null,
    drive: { itemId: 'bolon' },
    ...extra,
});

/** The stored route once it holds the plan the job found. */
const planned = (contentVersion, { ship = {}, stopTimes = TIMES } = {}) => ({
    ...summary(contentVersion),
    title: PLAN.title,
    stops: 2,
    profit: PLAN.profit,
    seconds: PLAN.seconds,
    stopTimes,
    ships: [flown(ship)],
});

/** The job that plans the route for one ship. */
const planJob = ({ stopTimes = TIMES, driveId = 'bolon', ...entry } = {}) =>
    job([PLAN], {
        request: {
            objective: 'PROFIT_PER_HOUR',
            maxStops: 3,
            ships: [{ shipTypeId: 'cutlass', startingCapital: 5000, reservedScu: 0, ...entry }],
            stopTimes,
        },
        ships: [{ shipTypeId: 'cutlass', plannedScu: 46, values: { drive: { itemId: driveId } } }],
    });

/** The answers around a plan that a job finds. */
const planning = (found) => ({
    [`POST ${ONE}/open`]: () => ({ body: found }),
    [`POST ${ONE}/plan`]: () => ({ body: found }),
    [`GET ${JOB}`]: () => ({ body: found }),
});

lostAnswers('a new plan of a mission route', {
    open: async (answers) => {
        const page = await openedPlan({ ...planning(planJob()), ...answers });
        await page.press('[data-mission-tab="today"]');
        return page;
    },
    send: (page) => page.press('[data-route-action="adopt"]'),
    call: `PUT ${ONE}/content`,
    read: `GET ${ROUTES}`,
    before: listOf([planned(3)]),
    after: listOf([planned(4)]),
    alike: listOf([planned(3)]),
    isAlikeDone: false,
    done: 'mission.stored<{0}|{1}>',
});

/** Applies a fleet to a plan that looks the same with it, and leaves the list as the test says. */
async function applying({ change, found, answer, stored }) {
    let today = listOf([planned(3)]);
    today.units = [unit('alpha'), unit('beta')];
    const opened = await tab({
        answers: {
            ...planning(found),
            [`GET ${ROUTES}`]: () => ({ body: today }),
            [`PUT ${ONE}/content`]: () => {
                today = { ...today, routes: [stored] };
                return answer;
            },
        },
    });
    await opened.page.press('[data-mission-open]');
    change(opened);
    await opened.submitFleet();
    assert.equal(opened.page.asked(`PUT ${ONE}/content`).length, 1);
    return opened;
}

/** Lets another unit fly in place of the first one. */
const swapUnits = ({ page }) => {
    for (const id of ['alpha', 'beta']) {
        const flies = page.document.querySelector(`[data-fleet-unit="${id}"] [data-fleet-flies]`);
        flies.checked = id === 'beta';
        flies.fire('change');
    }
};
const reserve = ({ type }) => type('reservedScu', '20');

test('a fleet that leaves the figures alone is not called stored because the plan looked so', async () => {
    for (const status of [500, 503, 504]) {
        for (const [change, found] of [
            [reserve, planJob({ reservedScu: 20 })],
            [swapUnits, planJob()],
        ]) {
            const { page } = await applying({
                change,
                found,
                answer: { status, body: { detail: 'try again' } },
                stored: planned(3),
            });

            assert.equal(page.notice(), 'lost<{0}|{1}>');
            assert.deepEqual([page.did.successes, page.did.errors], [[], []]);
        }
    }
});

test('a refused fleet is told as refused and stays typed, whatever the plan looks like', async () => {
    for (const [status, code] of [
        [409, 'OPTIMISTIC_LOCK'],
        [409, 'TRADE_ROUTE_FLEET_CHANGED'],
        [404, 'TRADE_ROUTE_JOB_EXPIRED'],
    ]) {
        const { page, field } = await applying({
            change: reserve,
            found: planJob({ reservedScu: 20 }),
            answer: { status, body: { code, detail: 'refused' } },
            stored: planned(3),
        });

        assert.deepEqual(page.did.successes, [], code);
        assert.equal(page.did.errors.length, 1, code);
        assert.equal(page.notice(), null, code);
        assert.equal(field('reservedScu').value, '20', code);
    }
});

test('only a fleet refused on an older state lets the page read the routes again', async () => {
    const reads = [];
    for (const code of ['OPTIMISTIC_LOCK', 'PESSIMISTIC_LOCK']) {
        const { page } = await applying({
            change: reserve,
            found: planJob({ reservedScu: 20 }),
            answer: { status: 409, body: { code, detail: 'refused' } },
            stored: planned(3),
        });
        const calls = page.did.asked.map(({ call }) => call);
        const later = calls.slice(calls.indexOf(`PUT ${ONE}/content`));
        reads.push(later.includes(`GET ${ROUTES}`));
        assert.deepEqual(page.did.errors, ['refused'], code);
    }
    assert.deepEqual(reads, [true, false]);
});

test('a fleet a peer stored meanwhile is never taken for the refused one', async () => {
    const { page, field, hinted } = await applying({
        change: reserve,
        found: planJob({ reservedScu: 20 }),
        answer: { status: 409, body: { code: 'OPTIMISTIC_LOCK', detail: 'refused' } },
        stored: planned(4, { ship: { reservedScu: 5 } }),
    });

    assert.deepEqual([page.did.successes, page.did.errors.length], [[], 1]);
    assert.equal(field('reservedScu').value, '20');
    assert.equal(hinted(), true);
});

test('a lost plan counts as stored only when everything it says holds', async () => {
    const sent = { reservedScu: 20 };
    for (const [what, stored, isStored] of [
        ['the same', planned(4, { ship: sent }), true],
        ['another unit', planned(4, { ship: { ...sent, unitId: 'beta' } }), false],
        ['another reserve', planned(4, { ship: { reservedScu: 5 } }), false],
        ['another capital', planned(4, { ship: { ...sent, startingCapital: 1 } }), false],
        ['no capital', planned(4, { ship: { ...sent, startingCapital: null } }), false],
        ['a chosen drive', planned(4, { ship: { ...sent, quantumDriveId: 'bolon' } }), false],
        ['another drive', planned(4, { ship: { ...sent, drive: { itemId: 'xl-1' } } }), false],
        ['another ship type', planned(4, { ship: { ...sent, shipTypeId: 'hull' } }), false],
        [
            'other stop times',
            planned(4, { ship: sent, stopTimes: { ...TIMES, stopOverheads: minutes(9) } }),
            false,
        ],
        ['no new version', planned(3, { ship: sent }), false],
    ]) {
        const { page } = await applying({
            change: reserve,
            found: planJob({ reservedScu: 20 }),
            answer: { status: 504 },
            stored,
        });

        assert.equal(page.notice(), isStored ? null : 'lost<{0}|{1}>', what);
        assert.equal(page.did.successes.length, isStored ? 1 : 0, what);
    }
});

test('a lost plan for the stored fleet is not compared with the fleet of a newer plan', async () => {
    let today = listOf([planned(3)]);
    let isRead = false;
    const newer = listOf([planned(4, { ship: { unitId: 'beta' } })]);
    const opened = await tab({
        answers: {
            ...planning(planJob()),
            [`GET ${ROUTES}`]: () => ({ body: today }),
            [`GET ${JOB}`]: () => {
                if (!isRead) {
                    isRead = true;
                    today = newer;
                    opened.page.did.topics['traderoutes-data'].onChanged();
                }
                return { body: planJob() };
            },
            [`PUT ${ONE}/content`]: () => ({ status: 504 }),
        },
    });
    const { page } = opened;
    await page.press('[data-mission-open]');
    await page.press('[data-mission-tab="today"]');
    await page.press('[data-route-action="adopt"]');

    assert.equal(page.asked(`PUT ${ONE}/content`)[0].payload.contentVersion, 3);
    assert.equal(page.notice(), 'lost<{0}|{1}>');
    assert.deepEqual(page.did.successes, []);
});

test('a plan without a fleet of its own is compared without a starting capital', async () => {
    const bare = (version) => ({
        ...planned(version, { ship: { unitId: null, unitName: null, startingCapital: null } }),
        fleetSelected: false,
    });
    let today = listOf([bare(3)]);
    const page = await openedPlan({
        ...planning(planJob()),
        [`GET ${ROUTES}`]: () => ({ body: today }),
        [`PUT ${ONE}/content`]: () => {
            today = listOf([bare(4)]);
            return { status: 504 };
        },
    });
    await page.press('[data-mission-tab="today"]');
    await page.press('[data-route-action="adopt"]');

    assert.deepEqual([page.notice(), page.did.successes.length], [null, 1]);
});
