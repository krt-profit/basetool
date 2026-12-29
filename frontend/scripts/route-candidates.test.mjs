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

/** Tests of the list of further stops (REQ-TRADE-053 to REQ-TRADE-055, REQ-TRADE-061). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { CHOICES, load, SHIPS, stop, trade } from './route-harness.mjs';

const { RouteChoices, candidateList, rankValue } = load(
    ['route-choices', 'route-candidates'],
    ['RouteChoices', 'candidateList', 'rankValue'],
);

const candidate = (id, extra = {}) => ({
    stop: stop(id, [trade('SALE', { scu: 7 })]),
    rank: 1,
    figures: { profit: 1000, seconds: 3600, profitPerHour: 1000 },
    movedSales: [],
    addedPurchases: [],
    changedLines: 0,
    ...extra,
});

const onward = {
    terminalName: 'Far',
    cargo: [{ commodityName: 'Gold', scu: 9 }],
    profit: 500,
    seconds: 1800,
};

/** Renders a list of further stops. */
function list(candidates, extra = {}) {
    return String(
        candidateList(candidates, {
            key: 'upToHere',
            choices: new RouteChoices(CHOICES, SHIPS),
            request: { objective: 'PROFIT_PER_HOUR' },
            taken: new Set(),
            verb: 'candidate.append',
            holding: false,
            target: null,
            ...extra,
        }),
    );
}

const found = (extra) => ({
    now: { profit: 800, seconds: 3000, profitPerHour: 960 },
    upToHere: [candidate('a')],
    withOnwardFlight: [candidate('b', { onward })],
    forced: [],
    ...extra,
});

test('the rank value follows the objective and adds the onward flight', () => {
    const line = candidate('a', { onward });

    assert.equal(rankValue(line, 'upToHere', 'PROFIT_PER_HOUR').value, 1000);
    assert.equal(rankValue(line, 'withOnwardFlight', 'PROFIT_PER_HOUR').value, 1000);
    assert.equal(rankValue(line, 'withOnwardFlight', 'MAX_PROFIT').value, 1500);
    assert.equal(rankValue(line, 'upToHere', 'FASTEST').unit, 'perHour');
    const unknown = { ...onward, seconds: null };
    assert.equal(
        rankValue({ ...line, onward: unknown }, 'withOnwardFlight', 'PROFIT_PER_HOUR').value,
        null,
    );
});

test('each key shows its own list, the onward flight marked as an estimate', () => {
    const here = list(found());
    const further = list(found(), { key: 'withOnwardFlight' });

    assert.match(here, /Terminal a/);
    assert.doesNotMatch(here, /Terminal b|candidate\.onward/);
    assert.match(further, /Terminal b.*candidate\.onward&lt;≈\u00a0500 aUEC\|Far/s);
    assert.match(further, /candidate\.estimate.*≈\u00a030 min/s);
    assert.match(here, /<strong>≈\u00a01\.000 aUEC&#x2F;h<\/strong>/);
    assert.match(further, /<strong>≈\u00a01\.000 aUEC&#x2F;h<\/strong>/);
    const byProfit = { request: { objective: 'MAX_PROFIT' } };
    assert.match(
        list(found(), byProfit),
        /<strong>1\.000 aUEC<\/strong>.*≈\u00a01\.000 aUEC&#x2F;h/s,
    );
    const onwards = list(found(), { key: 'withOnwardFlight', ...byProfit });
    assert.match(onwards, /<strong>≈\u00a01\.500 aUEC<\/strong>/);
});

test('a line names what the route gains and what the stop sells', () => {
    const text = list(found());

    assert.match(text, /\+200 aUEC/);
    assert.match(text, /\+10 min/);
    assert.match(text, /candidate\.sells.*Gold.*7 SCU/s);
    assert.match(text, /data-route-take="a"/);
});

test('a terminal on the route cannot be chosen', () => {
    const text = list(found(), { taken: new Set(['a']) });

    assert.match(text, /disabled/);
    assert.match(text, /candidate\.taken/);
});

test('a missing forced terminal heads the list and keeps its rank below', () => {
    const text = list(found({ forced: [candidate('a', { rank: 4 })] }));

    assert.ok(text.indexOf('candidate.forced') < text.indexOf('candidate.ranked'));
    assert.equal(text.match(/data-route-take="a"/g).length, 2);
});

test('the marks of a line name what the member should know', () => {
    const text = list(
        found({
            upToHere: [
                candidate('a', {
                    overTimeLimit: true,
                    reachesMinimumProfit: true,
                    stop: stop('a', [trade('SALE', { age: 'STALE' })], {
                        violations: ['TERMINAL_EXCLUDED'],
                    }),
                }),
            ],
        }),
    );

    for (const mark of [
        'candidate.overTime',
        'candidate.reachesMinimum',
        'marker.staleDays',
        'violation.TERMINAL_EXCLUDED',
    ]) {
        assert.ok(text.includes(mark), mark);
    }
});

/** Builds a ranking of one terminal with these trades. */
const trading = (trades, extra = {}) =>
    found({ upToHere: [candidate('a', { stop: stop('a', trades), ...extra })] });

/** Names the instant some days and an hour ago. */
const daysAgo = (days) => new Date(Date.now() - (days * 24 + 1) * 3_600_000).toISOString();

test('an outdated price names the days of the oldest one', () => {
    const stale = (days) => trade('SALE', { age: 'STALE', reportedAt: daysAgo(days) });

    const text = list(trading([stale(9), stale(12), trade('PURCHASE')]));

    assert.match(text, /marker\.staleDays&lt;12\|/);
    assert.doesNotMatch(text, /marker\.staleDays&lt;9/);
    assert.doesNotMatch(list(trading([trade('SALE')])), /marker\.stale/);
});

test('a terminal whose prices all expired says so', () => {
    const forced = [candidate('a', { stop: stop('a', []), pricesExpired: true })];

    assert.match(list(found({ forced })), /marker\.expired/);
    assert.doesNotMatch(list(found()), /marker\.expired/);
});

test('a commodity below 75 percent availability is marked and its lines name the value', () => {
    const rated = (value) => ({ value, members: 4 });

    const low = list(trading([trade('SALE', { availability: rated(74.4) })]));
    const enough = list(trading([trade('SALE', { availability: rated(75) })]));

    assert.match(low, /marker\.availability&lt;74\|Gold/);
    assert.match(low, /candidate\.sells.*rating\.availability&lt;74.*rating\.members&lt;4/s);
    assert.doesNotMatch(enough, /marker\.availability/);
    assert.match(enough, /rating\.availability&lt;75/);
    assert.doesNotMatch(list(trading([trade('SALE', { availability: null })])), /availability/);
});

test('a candidate names the means of its terminal, and a question mark without one', () => {
    const line = list(
        found({
            upToHere: [
                candidate('a', { stop: { ...stop('a', []), danger: { value: 3.5 }, bugs: null } }),
            ],
        }),
    );

    assert.match(line, /rating\.danger&lt;[^&]*&gt; 3,5/);
    assert.match(
        line,
        /rating\.bugs&lt;[^&]*&gt; <span aria-hidden="true">\?<\/span><span class="visually-hidden">rating\.none/,
    );
});

test('with an end terminal the purchases name what they are for', () => {
    const buying = trading([trade('PURCHASE')]);

    assert.match(list(buying, { target: 'Terminal c' }), /candidate\.buysFor&lt;Terminal c\|/);
    assert.match(list(buying), /candidate\.buys&lt;/);
});

test('held cargo names what moves, cargo planned anew how many lines change', () => {
    const moved = { commodityName: 'Tin', scuAfter: 3, scuBefore: 7 };
    const line = candidate('a', {
        movedSales: [moved],
        addedPurchases: [moved],
        changedLines: 2,
    });

    const held = list(found({ upToHere: [line] }), { holding: true });
    assert.match(held, /candidate\.moved&lt;Tin 3 SCU/);
    assert.match(held, /candidate\.added&lt;Tin 3 SCU/);
    assert.match(list(found({ upToHere: [line] })), /candidate\.changes.*&lt;2/);
});

test('without a candidate the list says so', () => {
    assert.match(list(found({ upToHere: [] })), /candidate\.none/);
});

/** A candidate planned with a safety margin, which ranks by its cautious figures. */
const careful = (extra = {}) =>
    candidate('a', {
        figures: {
            profit: 1000,
            seconds: 3600,
            profitPerHour: 1000,
            cautious: { profit: 600, revenue: 900, profitPerHour: 600 },
        },
        onward: { ...onward, cautiousProfit: 300 },
        ...extra,
    });

test('a line ranks by the cautious value and names the expected one', () => {
    const ranked = (key, objective) => {
        const { value, expected } = rankValue(careful(), key, objective);
        return [value, expected];
    };

    assert.deepEqual(ranked('upToHere', 'PROFIT_PER_HOUR'), [600, 1000]);
    assert.deepEqual(ranked('upToHere', 'MAX_PROFIT'), [600, 1000]);
    assert.deepEqual(ranked('withOnwardFlight', 'MAX_PROFIT'), [900, 1500]);
    assert.deepEqual(ranked('withOnwardFlight', 'PROFIT_PER_HOUR'), [600, 1000]);
});

test('the cautious figure heads a line, the expected one follows', () => {
    const here = list(found({ upToHere: [careful()] }));
    const further = list(found({ withOnwardFlight: [careful()] }), { key: 'withOnwardFlight' });

    assert.match(here, /<strong>cautious&lt;≈\u00a0600 .*?<span>expected&lt;≈\u00a01\.000 aUEC/s);
    assert.match(
        further,
        /candidate\.onward&lt;cautious&lt;≈\u00a0300 aUEC.*expected&lt;≈\u00a0500 aUEC/s,
    );
    assert.doesNotMatch(list(found()), /cautious|expected/);
});
