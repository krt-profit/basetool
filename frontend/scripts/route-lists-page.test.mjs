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

test('a drawn place keeps the button in use', async () => {
    const page = await place();
    const button = page.document.querySelector('.rating-goods [data-rating-report]');
    button.focus();
    page.did.topics['traderoutes-data'].onChanged();
    await settle();

    assert.ok(page.document.activeElement === button);
    assert.ok(page.document.body.contains(button));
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

test('the lists tell when they do not follow every unit and show how old a route is', async () => {
    const page = await openPage({
        templates: ['routes', 'fragments/route-dialogs'],
        entry: 'trade-routes-list',
        root: 'route-lists',
        data: { liveSyncTopic: 'own', unitTopics: 'traderoutes-unit:u traderoutes-unit:v' },
        answers: {},
    });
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
