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

/** Tests of the marks of a route and the ways around them (REQ-TRADE-059, REQ-TRADE-060). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { load, NO_RATINGS, route, stop, trade } from './route-harness.mjs';

const { RouteHistory, boughtAt, crowdedOut, editMarkup, timeline, withMark, withoutMark } = load(
    ['route-history', 'route-marks', 'route-timeline', 'route-edit-controls'],
    ['RouteHistory', 'boughtAt', 'crowdedOut', 'editMarkup', 'timeline', 'withMark', 'withoutMark'],
);

const SOLD_OUT = { stop: 0, commodityId: 'gold', side: 'PURCHASE' };
const NO_DEMAND = { stop: 1, commodityId: 'gold', side: 'SALE' };
const mark = (terminalId, side, remainingScu) => ({
    terminalId,
    commodityId: 'gold',
    side,
    remainingScu,
});

const over = (ids, extra) =>
    route(
        ids.map((id) => stop(id, [])),
        extra,
    );

test('a new mark takes the place of an earlier one of the same trade', () => {
    const marks = [mark('a', 'PURCHASE', 5), mark('b', 'SALE', 2)];
    const shown = over(['a', 'b'], { marks });

    assert.deepEqual(withMark(shown, SOLD_OUT, 0), [
        mark('b', 'SALE', 2),
        mark('a', 'PURCHASE', 0),
    ]);
    assert.deepEqual(withoutMark(shown, NO_DEMAND), [mark('a', 'PURCHASE', 5)]);
});

test('the purchase of unwanted cargo is found in the newest plan that had it', () => {
    const lot = (buyStop, sellStop) => ({ commodityId: 'gold', buyStop, sellStop });
    const shown = over(['c', 'a', 'b']);
    const sale = { ...NO_DEMAND, stop: 2 };

    const plans = [
        over(['c', 'a', 'b']),
        over(['a', 'b'], { lots: [lot(0, 1)] }),
        over(['c', 'b'], { lots: [lot(0, 1)] }),
    ];
    assert.equal(boughtAt(shown, plans, sale), 1);
    assert.equal(boughtAt(shown, [plans[0]], sale), null);
    const gone = over(['x', 'b'], { lots: [lot(0, 1)] });
    assert.equal(boughtAt(shown, [gone], sale), null);
});

test('an alternative without room beside the chosen ones is closed', () => {
    const offer = (scu, buyStop, sellStop) => ({ scu, buyStop, sellStop });
    const offers = [offer(6, 0, 2), offer(5, 0, 1), offer(4, 1, 2), offer(3, 1, 2)];

    assert.deepEqual([...crowdedOut(offers, new Set(), [10, 10])], []);
    assert.deepEqual([...crowdedOut(offers, new Set([0]), [10, 10])], [1]);
    assert.deepEqual([...crowdedOut(offers, new Set([0, 2]), [10, 10])], [1, 3]);
});

test('each trade can be marked, and a mark shows what is left and its ways out', () => {
    const shown = route([stop('a', [trade('PURCHASE')]), stop('b', [])], {
        marks: [mark('b', 'SALE', 3)],
    });
    const editing = editMarkup(shown, {
        history: new RouteHistory(50),
        locked: false,
        searchStops: 6,
        routeStops: 10,
        endTerminalId: null,
        nameOf: (id) => `name of ${id}`,
    });
    const source = {
        route: shown,
        job: { request: {}, ships: [], result: {} },
        choices: { terminal: () => undefined, commodity: () => undefined, shipName: () => null },
        ratings: NO_RATINGS,
    };
    const text = String(timeline({ ...source, editing }));

    assert.match(
        text,
        /data-route-edit="mark" data-stop="0" data-commodity="gold" data-side="PURCHASE"/,
    );
    assert.match(text, /name of gold.*marked\.SALE&lt;3/s);
    assert.match(text, /data-route-edit="alternatives" data-stop="1"/);
    assert.match(text, /data-route-edit="unmark" data-stop="1"/);
    assert.doesNotMatch(String(timeline(source)), /data-route-edit/);
});
