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

/** Tests of the pages "Routen" and "Stoppbewertungen" (REQ-TRADE-107, REQ-TRADE-129). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { CHOICES } from './route-harness.mjs';
import { openPage, settle } from './route-page.mjs';

const RATINGS = '/api/proxy/trade-routes/ratings';
const TERMINALS = CHOICES.terminals.map((terminal) => ({
    ...terminal,
    placeId: 'lorville',
    placeName: 'Lorville',
    starSystemId: 'stanton',
    starSystemName: 'Stanton',
}));

const good = (side) => ({ scale: 'AVAILABILITY', terminalId: 'a', commodityId: 'gold', side });

/** Opens the page of a place whose first terminal buys and sells gold. */
function place(answers = {}, slow = {}) {
    return openPage({
        templates: ['rating-place', 'fragments/rating-dialog'],
        around: '<h2 id="rating-report-modal-title"></h2>',
        entry: 'trade-rating-place',
        root: 'rating-page',
        data: { place: 'lorville', liveSyncTopic: 'own', admin: 'false' },
        slow,
        answers: {
            'GET /api/proxy/trade-routes/choices': () => ({
                body: { ...CHOICES, terminals: TERMINALS },
            }),
            [`GET ${RATINGS}?terminalId=a&terminalId=b&terminalId=c`]: () => ({
                body: { reportable: [good('PURCHASE'), good('SALE')] },
            }),
            ...answers,
        },
    });
}

test('a place lists every commodity side a terminal trades, each with its report', async () => {
    const { document } = await place();
    const [first, second] = document.querySelectorAll('[data-testid="rated-terminal"]');

    const lines = first.querySelectorAll('.rating-goods li');
    assert.equal(lines.length, 2);
    for (const line of lines) {
        assert.match(line.textContent, /Gold/);
        assert.ok(line.querySelector('[data-rating-report]') !== null);
    }
    assert.match(second.textContent, /rating\.noGoods/);
});

/** The answers of the map, which shows one of the places. */
const SHOWN = {
    'GET /starmap/shown?id=lorville': () => ({ body: ['lorville'] }),
    'GET /starmap/shown?id=everus&id=lorville': () => ({ body: ['lorville'] }),
};

test('the name of a place has its map symbol, which a redraw keeps', async () => {
    const page = await place(SHOWN);
    const symbol = page.document.querySelector('.page-title [data-testid="place-map"]');
    assert.equal(symbol.getAttribute('href'), '/starmap?object=lorville&tab=trade');
    symbol.focus();
    page.did.topics['traderoutes-data'].onChanged();
    await settle();

    assert.ok(page.document.activeElement === symbol);
    assert.equal(page.document.querySelectorAll('[data-testid="place-map"]').length, 1);
});

/** Opens the page with the list of places and the member's own reports. */
function ratings(answers = {}) {
    const [a, b, c] = TERMINALS;
    const everus = { placeId: 'everus', placeName: 'Everus Harbor' };
    const reports = [
        { id: 'r1', object: { scale: 'DANGER', placeId: 'lorville' }, objectName: 'Lorville' },
        { id: 'r2', object: { scale: 'BUGS', terminalId: 'a' }, objectName: 'Terminal a' },
    ];
    return openPage({
        templates: ['ratings'],
        entry: 'trade-ratings',
        root: 'rating-page',
        data: { liveSyncTopic: 'own' },
        answers: {
            'GET /api/proxy/trade-routes/choices': () => ({
                body: {
                    ...CHOICES,
                    terminals: [
                        { ...a, locationKind: 'CITY' },
                        { ...b, ...everus, locationKind: 'SPACE_STATION' },
                        { ...c, placeId: null, placeName: null, locationKind: 'OUTPOST' },
                    ],
                },
            }),
            [`GET ${RATINGS}`]: () => ({ body: {} }),
            [`GET ${RATINGS}/mine`]: () => ({ body: reports }),
            ...SHOWN,
            ...answers,
        },
    });
}

/** Lists where the symbols of a table lead. */
const symbolsOf = ({ document }, table) =>
    document.querySelectorAll(`#${table} [data-testid="place-map"]`);

test('the list of places has the symbols behind the names, and a redraw keeps them', async () => {
    const page = await ratings();
    const [symbol, ...others] = symbolsOf(page, 'rating-places');
    assert.equal(symbol.getAttribute('href'), '/starmap?object=lorville&tab=trade');
    assert.equal(others.length, 0, 'neither a hidden place nor one without an object has one');
    assert.equal(symbol.closest('.place-name').textContent, 'Lorville');

    symbol.focus();
    page.did.topics['traderoutes-data'].onChanged();
    await settle();
    assert.ok(page.document.activeElement === symbol);

    await page.press('[data-rating-kind="CITY"]');
    assert.equal(page.document.querySelectorAll('[data-testid="rated-place"]').length, 1);
    assert.ok(symbolsOf(page, 'rating-places')[0] === symbol);
    await page.press('[data-rating-kind="CITY"]');
    assert.equal(page.document.querySelectorAll('[data-testid="rated-place"]').length, 3);
    assert.ok(symbolsOf(page, 'rating-places')[0] === symbol);
});

test("a report on a place has its symbol among the member's own", async () => {
    const page = await ratings();
    const [symbol, ...others] = symbolsOf(page, 'rating-reports');
    assert.equal(symbol.getAttribute('href'), '/starmap?object=lorville&tab=trade');
    assert.equal(others.length, 0, 'a report on a terminal names no place');
});

test('a drawn place keeps the button in use', async () => {
    const page = await place();
    page.document.querySelector('[data-testid="rating-fold"]').setAttribute('open', '');
    const button = page.document.querySelector('.rating-goods [data-rating-report]');
    button.focus();
    page.did.topics['traderoutes-data'].onChanged();
    await settle();

    assert.ok(page.document.activeElement === button);
    assert.ok(page.document.body.contains(button));
});

/** Stands in for the answer of the ratings, which a test changes. */
const RATED = `GET ${RATINGS}?terminalId=a&terminalId=b&terminalId=c`;
const keyOf = (side) => `AVAILABILITY::a:gold:${side}`;
const own = (side) => ({ object: good(side), value: 1, reportedAt: '2026-05-10T07:00:00Z' });

/** Opens the page of a place with an opened fold and a body that a test changes. */
async function foldedPlace() {
    const body = { reportable: [good('PURCHASE'), good('SALE')], own: [], ratings: [] };
    const page = await place({ [RATED]: () => ({ body: { ...body } }) });
    const fold = page.document.querySelector('[data-testid="rating-fold"]');
    fold.setAttribute('open', '');
    const button = (side) => page.document.querySelector(`[data-rating-report="${keyOf(side)}"]`);
    const change = async (next) => {
        Object.assign(body, next);
        page.did.topics['traderoutes-data'].onChanged();
        await settle();
    };
    return { ...page, fold, button, change };
}

test('a terminal without a report says so, and its fold counts every line', async () => {
    const { document, fold } = await foldedPlace();
    const [card] = document.querySelectorAll('[data-testid="rated-terminal"]');

    assert.match(card.textContent, /rating\.noReports/);
    assert.match(fold.textContent, /rating\.allGoods<2\|/);
    assert.equal(fold.querySelectorAll('li').length, 2);
});

test('a line moves out of the open fold with its report, and the focus goes with it', async () => {
    const { document, fold, button, change } = await foldedPlace();
    button('SALE').focus();
    await change({ own: [own('SALE')] });

    assert.ok(document.activeElement === button('SALE'));
    assert.ok(!fold.contains(button('SALE')));
    assert.ok(document.body.contains(fold) && fold.hasAttribute('open'));
    assert.equal(fold.querySelectorAll('li').length, 1);
});

test('the focus stays at its line in the fold when another line leaves it', async () => {
    const { document, fold, button, change } = await foldedPlace();
    button('SALE').focus();
    await change({ own: [own('PURCHASE')] });

    assert.ok(document.activeElement === button('SALE'));
    assert.ok(fold.contains(button('SALE')) && fold.hasAttribute('open'));
});

test('a line that goes back into a closed fold leaves the focus at the fold', async () => {
    const { document, fold, button, change } = await foldedPlace();
    await change({ own: [own('PURCHASE')] });
    fold.removeAttribute('open');
    button('PURCHASE').focus();
    await change({ own: [] });

    assert.ok(document.activeElement === fold.querySelector('summary'));
});

test('an older answer does not replace a newer one', async () => {
    const answers = [];
    const slow = {};
    Object.defineProperty(slow, `${RATINGS}?terminalId=a&terminalId=b&terminalId=c`, {
        get: () => new Promise((resolve) => answers.push(resolve)),
    });
    const page = await place({}, slow);
    page.did.topics['traderoutes-data'].onChanged();
    await settle();
    answers.at(-1)({ reportable: [good('PURCHASE'), good('SALE')] });
    await settle();
    answers.at(0)({ reportable: [] });
    await settle();

    assert.equal(page.document.querySelectorAll('.rating-goods li').length, 2);
});

test('a refresh that fails says so and leaves what was read', async () => {
    let down = false;
    const page = await place({
        [`GET ${RATINGS}?terminalId=a&terminalId=b&terminalId=c`]: () =>
            down ? { status: 503 } : { body: { reportable: [good('SALE')] } },
    });
    down = true;
    page.did.topics['traderoutes-data'].onChanged();
    await settle();

    assert.equal(page.document.getElementById('rating-lost').hidden, false);
    assert.equal(page.document.querySelectorAll('.rating-goods li').length, 1);
});

test('a report whose refresh failed does not pull the focus later', async () => {
    let down = false;
    const page = await place({
        [RATED]: () => (down ? { status: 503 } : { body: { reportable: [good('SALE')] } }),
        [`POST ${RATINGS}`]: () => ({ status: 204 }),
    });
    await page.press(`[data-rating-report="${keyOf('SALE')}"]`);
    await page.press('[data-rating-ask]');
    down = true;
    const form = page.document.getElementById('rating-report-modal-form');
    form.fire('submit', { submitter: form.querySelector('[type="submit"]') });
    await settle();
    assert.equal(page.asked(`POST ${RATINGS}`).length, 1);
    const elsewhere = page.document.getElementById('rating-lost-retry');
    elsewhere.focus();
    down = false;
    page.did.topics['traderoutes-data'].onChanged();
    await settle();

    assert.ok(page.document.activeElement === elsewhere);
});

/** Opens the page with the stored routes of a member of two units. */
const lists = () =>
    openPage({
        templates: ['routes', 'fragments/route-dialogs'],
        entry: 'trade-routes-list',
        root: 'route-lists',
        data: { liveSyncTopic: 'own', unitTopics: 'traderoutes-unit:u traderoutes-unit:v' },
        answers: {},
    });

test('a changed mission draws the routes of an operation around the link in use', async () => {
    const missions = [
        { missionId: 'm', missionName: 'Convoy', routes: [{ id: 'r', name: 'Gold', ships: 1 }] },
    ];
    const page = await openPage({
        templates: [],
        around: '<div id="operation-routes" data-operation-id="o"><p id="operation-routes-lost"></p><div id="operation-routes-list"></div></div>',
        entry: 'operation-routes',
        root: 'operation-routes',
        answers: { 'GET /api/proxy/operations/o/trade-routes': () => ({ body: missions }) },
    });
    const link = page.document.querySelector('#operation-routes-list a');
    link.focus();
    missions[0].routes[0].ships = 2;
    page.document.dispatchEvent({
        type: 'krt:swapped',
        detail: { container: { id: 'op-missions-results' } },
    });
    await settle();

    assert.ok(page.document.activeElement === link);
    assert.match(page.document.getElementById('operation-routes-list').textContent, /Gold.*2/s);
});

test('a route stored in another tab or by another member draws the open list anew', async () => {
    const { did } = await lists();
    did.receivers.own.refresh(['saved']);
    assert.deepEqual(did.swapped, ['#route-lists']);

    did.topics['traderoutes-unit:u'].onChanged();
    assert.deepEqual(did.swapped, ['#route-lists', '#route-lists']);
});

test('a flight that ended or was deleted on another device draws the open list anew', async () => {
    const { did } = await lists();
    did.receivers.own.refresh(['flight-history']);
    assert.deepEqual(did.swapped, ['#route-lists']);
});

test('a deletion and a revoked share name what stays before they are sent', async () => {
    const page = await lists();
    for (const action of ['delete', 'revoke']) {
        await page.press(`[data-route-row="${action}"]`);
    }

    const [deletion, revoking] = page.did.questions;
    assert.match(deletion, /^delete\.text\.saved</);
    assert.match(revoking, /^revoke\.text</);
    assert.equal(page.did.asked.filter(({ call }) => call.startsWith('DELETE ')).length, 2);
});

test('the lists tell when they do not follow every unit and show how old a route is', async () => {
    const page = await lists();
    const hint = page.document.getElementById('route-lists-not-live');
    assert.equal(hint.hidden, true);
    page.did.topics['traderoutes-unit:v'].onDenied();
    assert.equal(hint.hidden, false);

    const stored = page.document.querySelector('[data-route-age]');
    stored.dateTime = '2020-01-01T10:00:00Z';
    for (const changed of page.did.observed) changed();
    assert.match(stored.title, /2020/);
    assert.doesNotMatch(stored.textContent, /2020/);
    assert.notEqual(stored.textContent, '');
});
