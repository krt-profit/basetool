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

/** Tests of the planner page as a member uses it (REQ-TRADE-048, REQ-TRADE-050, REQ-TRADE-072). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { job, route, stop } from './route-harness.mjs';
import { openPage, READS, settle } from './route-page.mjs';

const JOBS = '/api/proxy/trade-routes/jobs';
const SHOWN = route([stop('a', []), stop('b', [])]);
const REQUEST = { ships: [{ shipTypeId: 'cutlass', count: 1, reservedScu: 0 }], maxStops: 3 };
const SAVED = { id: 'r1', name: 'Saved gold', note: null, contentVersion: 1 };
const EXPIRED = { status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED', detail: 'expired' } };

/** A search with a result the backend still holds unless told otherwise. */
const found = (id, extra = {}) => job([SHOWN], { id, request: REQUEST, ...extra });

/** The working state a tab keeps with a found route. */
const kept = (extra = {}) => ({ draft: REQUEST, asked: REQUEST, job: found('old'), ...extra });

/** Opens the planner. */
const planner = ({ answers = {}, ...page } = {}) =>
    openPage({
        templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
        entry: 'trade-routes-planner',
        root: 'route-planner',
        answers: { ...READS, ...answers },
        ...page,
    });

test('a found route is shown again after a reload and can be saved', async () => {
    const page = await planner({
        work: kept(),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: found('old') }) },
    });

    assert.equal(page.document.querySelectorAll('#route-result .route-stop').length, 2);
    await page.press('[data-route-action="save"]');
    assert.deepEqual(page.did.opened, ['route-save-modal']);
    assert.equal(page.asked(`POST ${JOBS}/replan`).length, 0);
});

for (const [action, modal] of [
    ['save', 'route-save-modal'],
    ['share', 'route-share-modal'],
]) {
    test(`an expired route is planned anew before the member can ${action} it`, async () => {
        const page = await planner({
            work: kept({ draft: { ...REQUEST, maxStops: 5 } }),
            answers: {
                [`GET ${JOBS}/old`]: () => EXPIRED,
                [`POST ${JOBS}/replan`]: ({ edit }) =>
                    edit.base ? EXPIRED : { status: 202, body: found('new', { kind: 'REPLAN' }) },
                'POST /api/proxy/trade-routes/saved': () => ({ body: SAVED }),
                'POST /api/proxy/trade-routes/shared': () => ({ body: { id: 's', code: 'ABC' } }),
            },
        });
        await page.press(`[data-route-action="${action}"]`);

        const { edit } = page.asked(`POST ${JOBS}/replan`).at(-1).payload;
        assert.equal(edit.base, undefined);
        assert.equal(edit.request.maxStops, 3);
        assert.deepEqual(
            edit.stops.map(({ terminalId }) => terminalId),
            ['a', 'b'],
        );
        assert.deepEqual(page.did.opened, [modal]);
        page.document.getElementById(`route-${action}-form`).fire('submit', { submitter: null });
        await settle();
        const stored = page.did.asked.find(({ call }) =>
            call.startsWith('POST /api/proxy/trade-routes/s'),
        );
        assert.deepEqual(stored.payload.source, { jobId: 'new', routeIndex: 0 });
    });
}

test('other ways for a trade of an expired route wait until it is planned anew', async () => {
    const mark = { terminalId: 'a', commodityId: 'gold', side: 'PURCHASE', remainingScu: 3 };
    const marked = route([stop('a', []), stop('b', [])], { marks: [mark] });
    const page = await planner({
        work: kept({ job: found('old', { result: { routes: [marked] } }) }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old', { result: { routes: [marked] } }) }),
            [`POST ${JOBS}/alternatives`]: () => EXPIRED,
            [`POST ${JOBS}/replan`]: ({ edit }) =>
                edit.base ? EXPIRED : { status: 202, body: found('new', { kind: 'REPLAN' }) },
        },
    });
    await page.press('[data-route-edit="alternatives"]');

    assert.equal(page.asked(`POST ${JOBS}/replan`)[0].payload.edit.base, undefined);
    assert.deepEqual(page.did.closed, ['route-other-way-modal']);
});

test('a renewed route says what became of its cargo and its figures', async () => {
    const trade = (scu, price) => ({
        side: 'PURCHASE',
        commodityId: 'gold',
        commodityName: 'Gold',
        scu,
        price,
    });
    const before = route([stop('a', [trade(10, 5)]), stop('b', [])], { profit: 1000 });
    const after = route([stop('a', [trade(4, 6)]), stop('b', [])], { profit: 400 });
    const page = await planner({
        work: kept({ job: found('old', { result: { routes: [before] } }) }),
        answers: {
            [`GET ${JOBS}/old`]: () => EXPIRED,
            [`POST ${JOBS}/replan`]: ({ edit }) =>
                edit.base
                    ? EXPIRED
                    : { status: 202, body: found('new', { result: { routes: [after] } }) },
        },
    });
    await page.press('[data-route-action="save"]');

    const shown = page.document.getElementById('route-result').textContent;
    assert.match(shown, /before<1\.000 aUEC/);
    assert.match(shown, /before<10 SCU/);
});

test('a new search takes the name of an opened route away, and the route opens again', async () => {
    const opening = {
        [`GET ${JOBS}/search`]: () => ({ body: found('search') }),
        [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('search') }),
        'POST /api/proxy/trade-routes/saved/r1/open': () => ({
            status: 202,
            body: {
                job: found('open', { result: { routes: [SHOWN], deviations: {} } }),
                route: SAVED,
            },
        }),
    };
    const page = await planner({ data: { savedRoute: 'r1' }, answers: opening });
    assert.match(page.document.getElementById('route-source').textContent, /Saved gold/);
    assert.deepEqual(page.did.addresses, ['/trade-routes']);

    await page.press('#route-search');
    assert.equal(page.kept().source, null);
    assert.equal(page.document.getElementById('route-source').hidden, true);
    await page.press('[data-route-action="share"]');
    assert.equal(page.document.getElementById('route-share-name').value, SHOWN.title);

    const again = await planner({
        data: { savedRoute: 'r1' },
        answers: opening,
        work: page.kept(),
    });
    assert.equal(again.asked('POST /api/proxy/trade-routes/saved/r1/open').length, 1);
});

test('after a reload the member can start an aborted search again', async () => {
    const page = await planner({
        work: kept({ job: found('old', { status: 'ABORTED', result: null }) }),
        answers: { [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('new') }) },
    });
    await page.press('[data-route-retry]');

    assert.equal(page.asked(`POST ${JOBS}/search`)[0].payload.maxStops, 3);
    assert.equal(page.kept().job.id, 'new');
});

test('a refused search leaves the running one on the page', async () => {
    const running = found('old', { status: 'RUNNING', result: null });
    const page = await planner({
        work: kept({ job: running }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: running }),
            [`POST ${JOBS}/search`]: () => ({
                status: 429,
                body: { code: 'TRADE_ROUTE_BUDGET_EXCEEDED', detail: 'too many' },
                headers: { 'Retry-After': '9' },
            }),
        },
    });
    const reads = page.asked(`GET ${JOBS}/old`).length;
    await page.press('#route-search');

    assert.ok(page.asked(`GET ${JOBS}/old`).length > reads);
    assert.match(page.document.getElementById('route-status').textContent, /phase\./);
    assert.match(page.did.errors.join(), /too many/);
});

test('an opened route leaves the values the member keeps for the form alone', async () => {
    const own = { ...REQUEST, maxStops: 5 };
    const page = await planner({
        form: own,
        data: { savedRoute: 'r1' },
        answers: {
            'POST /api/proxy/trade-routes/saved/r1/open': () => ({
                status: 202,
                body: { job: found('open'), route: SAVED },
            }),
        },
    });
    const flag = page.document.querySelector('[data-route-flag="places.refuellingOnly"]');
    flag.checked = true;
    flag.fire('change');

    assert.equal(page.form().maxStops, 5);
    assert.equal(page.kept().draft.maxStops, 3);
});

test('the save dialog opens although the number of saved routes cannot be read', async () => {
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'GET /api/proxy/trade-routes/saved': () => ({ status: 502 }),
        },
    });
    await page.press('[data-route-action="save"]');

    assert.deepEqual(page.did.opened, ['route-save-modal']);
    assert.equal(page.document.getElementById('route-save-count').textContent, '');
});

test('a route of an older data version says so after a reload', async () => {
    const page = await planner({
        work: kept({
            job: found('old', {
                result: { routes: [SHOWN], dataVersion: 'v0', dataAt: '2026-01-01T10:00:00Z' },
            }),
        }),
    });
    const same = await planner({
        work: kept({ job: found('old', { result: { routes: [SHOWN], dataVersion: 'v1' } }) }),
    });

    assert.equal(page.document.getElementById('route-news').hidden, false);
    assert.equal(same.document.getElementById('route-news').hidden, true);
});

test('a result whose prices nobody dates says so instead of a time', async () => {
    const undated = found('old', { result: { routes: [SHOWN], dataVersion: 'v0' } });
    const page = await planner({ work: kept({ job: undated }) });

    assert.match(page.document.getElementById('route-status').textContent, /data\.unknown/);
    assert.match(page.document.getElementById('route-news').textContent, /news\.undated/);
});

test('counting on and a drawn route leave the focus and an opened part alone', async () => {
    const running = found('old', {
        status: 'RUNNING',
        startedAt: new Date().toISOString(),
        ships: [{ shipTypeId: 'cutlass' }, { shipTypeId: 'cutlass' }],
    });
    const page = await planner({
        work: kept({ job: running }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: running }) },
    });
    const stopButton = page.document.querySelector('[data-route-stop]');
    const ships = page.document.querySelector('.route-per-ship');
    ships.open = true;
    stopButton.focus();
    for (const timer of page.did.timers.filter(Boolean)) timer.run();
    await settle();

    assert.ok(page.document.activeElement === stopButton);
    assert.ok(page.document.querySelector('.route-per-ship') === ships);
    assert.equal(ships.open, true);
});

test('the counted seconds are not read out', async () => {
    const running = found('old', { status: 'RUNNING', startedAt: new Date().toISOString() });
    const page = await planner({
        work: kept({ job: running }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: running }) },
    });
    const counter = page.document
        .getElementById('route-status')
        .querySelectorAll('span')
        .find(({ textContent }) => / s \/ /.test(textContent));

    assert.equal(counter.getAttribute('aria-hidden'), 'true');
});
