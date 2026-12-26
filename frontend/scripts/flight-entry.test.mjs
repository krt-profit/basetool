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

/** Tests of the ended flights on the page "Routen" and of planning one anew (REQ-TRADE-151, REQ-TRADE-163). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { combined, ratedFlight } from './flight-harness.mjs';
import { elapse } from './flight-page.mjs';
import { lostAnswers } from './lost-answers.mjs';
import { job, route, stop } from './route-harness.mjs';
import { laterEach, openPage, READS, settle } from './route-page.mjs';

const ENTRIES = '/api/proxy/trade-routes/flight-history';
const ENTRY = `${ENTRIES}/e1`;
const TITLE = 'Lorville - Area18';

/** Builds a trade of an ended flight. */
const trade = (at, side, extra = {}) => ({
    stop: at,
    ship: 0,
    commodityId: 'gold',
    commodityName: 'Gold',
    side,
    plannedScu: 10,
    plannedPrice: 5,
    actualScu: 10,
    actualPrice: 5,
    ...extra,
});

/** Builds an ended flight. */
const ended = (extra = {}) => ({
    line: { title: TITLE, outcome: 'ABANDONED', stopReached: 2, earned: 900, planned: 1000 },
    ships: [{}],
    route: { stops: [stop('a', []), stop('b', []), stop('a', [])] },
    trades: [
        trade(0, 'PURCHASE', { actualScu: 8 }),
        trade(1, 'SALE', { actualScu: null, actualPrice: null }),
    ],
    ...extra,
});

/** Opens the tab "Meine Flüge" with one entry. */
async function openList(answers = {}) {
    const page = await openPage({
        templates: ['routes', 'fragments/route-dialogs', 'fragments/flight-entry'],
        entry: 'trade-routes-list',
        root: 'route-lists',
        data: { savedLimit: '50' },
        answers: { ...READS, [`GET ${ENTRY}`]: () => ({ body: ended() }), ...answers },
    });
    for (const action of ['save-flight', 'delete-flight']) {
        const { dataset } = page.document.querySelector(`[data-route-row="${action}"]`);
        Object.assign(dataset, { id: 'e1', name: TITLE });
    }
    page.document.querySelector('[data-testid="row-link"]').dataset.flightEntry = 'e1';
    return { ...page, part: (name) => page.document.getElementById(`flight-entry-${name}`) };
}

/** Fills in the save dialog and sends it. */
async function save(page) {
    page.document.getElementById('route-save-name').value = 'Gold';
    page.document.getElementById('route-save-form').onsubmit({ preventDefault() {} });
    await settle();
}

test('deleting an entry asks first and draws the list again', async () => {
    const page = await openList({ [`DELETE ${ENTRY}`]: () => ({ status: 204 }) });
    page.say(false);
    await page.press('[data-route-row="delete-flight"]');
    assert.match(page.did.questions[0], new RegExp(TITLE));
    assert.deepEqual(page.asked(`DELETE ${ENTRY}`), []);

    page.say(true);
    await page.press('[data-route-row="delete-flight"]');
    assert.equal(page.asked(`DELETE ${ENTRY}`).length, 1);
    assert.deepEqual(page.did.swapped, ['#route-lists']);
});

test('an entry that could not be deleted stays', async () => {
    const page = await openList({ [`DELETE ${ENTRY}`]: () => ({ status: 403 }) });
    await page.press('[data-route-row="delete-flight"]');
    assert.deepEqual(page.did.swapped, []);
    assert.equal(page.did.errors.length, 1);
});

lostAnswers('the deletion of an ended flight', {
    open: openList,
    send: (page) => page.press('[data-route-row="delete-flight"]'),
    call: `DELETE ${ENTRY}`,
    read: `GET ${ENTRIES}`,
    before: [{ id: 'e1' }, { id: 'e2' }],
    after: [{ id: 'e2' }],
    done: 'entry.delete.done<{0}|{1}>',
});

test('an entry another device deleted already leaves the list without an error', async () => {
    const page = await openList({ [`DELETE ${ENTRY}`]: () => ({ status: 404 }) });
    await page.press('[data-route-row="delete-flight"]');
    assert.deepEqual(page.did.swapped, ['#route-lists']);
    assert.deepEqual(page.did.errors, []);
});

test('a deletion while the route tool is switched off says that nothing was deleted', async () => {
    const off = { status: 404, body: { code: 'TRADE_ROUTES_DISABLED', detail: 'off' } };
    const page = await openList({ [`DELETE ${ENTRY}`]: () => off });
    await page.press('[data-route-row="delete-flight"]');
    assert.deepEqual([page.did.swapped, page.did.errors], [[], ['off']]);
});

test('an ended flight shows no rating, whoever stands for one', async () => {
    const { route: flown } = ratedFlight(
        { route: route([stop('a', []), stop('b', [])]) },
        combined(4.25),
    );
    const page = await openList({ [`GET ${ENTRY}`]: () => ({ body: ended({ route: flown }) }) });
    await page.press('[data-testid="row-link"]');
    assert.match(page.part('stops').textContent, /Terminal a/);
    assert.doesNotMatch(page.part('stops').textContent, /rating\.|4,3/);
});

test('an entry nobody answers says so and can be pressed again', async () => {
    const page = await openList({ [`GET ${ENTRY}`]: () => new Promise(() => {}) });
    await page.press('[data-testid="row-link"]');
    await elapse(page, 10_000);
    assert.match(page.did.errors.join(), /^entry\.lost/);
    await page.press('[data-testid="row-link"]');
    assert.equal(page.asked(`GET ${ENTRY}`).length, 2);
});

test('a row opens what was traded at each stop', async () => {
    const page = await openList();
    await page.press('[data-testid="row-link"]');
    assert.deepEqual(page.did.opened, ['flight-entry-modal']);
    assert.equal(page.part('route').textContent, TITLE);
    assert.match(page.part('outcome').textContent, /^entry\.outcome\.ABANDONED<2/);
    const stops = page.part('stops').querySelectorAll('li.card');
    assert.equal(stops.length, 3);
    assert.match(stops[0].textContent, /flight\.job\.actual.*flight\.job\.instead/s);
    assert.match(stops[1].textContent, /flight\.job\.planned.*entry\.open/s);
    assert.match(stops[2].textContent, /entry\.nothing/);
    assert.equal(page.part('again').href, '/trade-routes?flown=e1');
});

test('only a finished flight has the colour of a success', async () => {
    const { line } = ended();
    let outcome = 'FINISHED';
    const page = await openList({
        [`GET ${ENTRY}`]: () => ({ body: ended({ line: { ...line, outcome } }) }),
    });
    const isGreen = async () => {
        await page.press('[data-testid="row-link"]');
        return page.part('outcome').matches('.chip--success');
    };
    assert.equal(await isGreen(), true);
    outcome = 'ABANDONED';
    assert.equal(await isGreen(), false);
});

test('an entry that cannot be read says so', async () => {
    const page = await openList({ [`GET ${ENTRY}`]: () => ({ status: 503 }) });
    await page.press('[data-testid="row-link"]');
    assert.deepEqual(page.did.opened, []);
    assert.match(page.did.errors[0], /^entry\.lost/);
});

test('only the entry pressed last opens, once', async () => {
    const reads = laterEach();
    const page = await openList({ [`GET ${ENTRY}`]: reads.next });
    await page.press('[data-testid="row-link"]');
    await page.press('[data-testid="row-link"]');
    assert.equal(reads.count(), 1);
    await page.press('[data-route-row="save-flight"]');
    await reads.arrive(0, { body: ended() });
    assert.deepEqual(page.did.opened, ['route-save-modal']);
});

test('the route of an entry is saved under a name of its own', async () => {
    const page = await openList({ [`POST ${ENTRY}/save`]: () => ({ status: 201, body: {} }) });
    await page.press('[data-route-row="save-flight"]');
    assert.equal(page.document.getElementById('route-save-name').value, TITLE);
    await save(page);
    assert.deepEqual(page.asked(`POST ${ENTRY}/save`).at(-1).payload, { name: 'Gold', note: null });
    assert.deepEqual(page.did.swapped, ['#route-lists']);

    await page.press('[data-testid="row-link"]');
    await page.part('save').onclick();
    await save(page);
    assert.equal(page.asked(`POST ${ENTRY}/save`).length, 2);
});

test('"Nochmal fliegen" plans the stops anew in the planner and starts no flight', async () => {
    const planned = job([route([stop('a', []), stop('b', [])])]);
    const page = await openPage({
        templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
        entry: 'trade-routes-planner',
        root: 'route-planner',
        data: { flownFlight: 'e1' },
        answers: {
            ...READS,
            [`POST ${ENTRY}/replan`]: () => ({ status: 202, body: planned }),
        },
    });
    assert.equal(page.asked(`POST ${ENTRY}/replan`).length, 1);
    const { job: kept, source } = page.kept();
    assert.equal(kept.id, planned.id);
    assert.equal(source, null);
    assert.ok(page.did.addresses.includes('/trade-routes'));
    assert.deepEqual(page.asked('POST /api/proxy/trade-routes/flight'), []);
    assert.ok(page.document.querySelector('[data-route-action="fly"]') !== null);
});
