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

/** Tests of what an edit step shows of the plan before it (REQ-TRADE-051, REQ-TRADE-057). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { CHOICES, job, load, route, SHIPS, stop, trade } from './route-harness.mjs';

const {
    RouteChoices,
    RouteHistory,
    changeBlock,
    changeGroups,
    comparedFigures,
    editedStatus,
    renewalDeviations,
} = load(
    [
        'route-choices',
        'route-history',
        'route-changes',
        'route-deviations',
        'route-edit-controls',
        'route-renewal',
    ],
    [
        'RouteChoices',
        'RouteHistory',
        'changeBlock',
        'changeGroups',
        'comparedFigures',
        'editedStatus',
        'renewalDeviations',
    ],
);

const line = (status, scuBefore = 10, scuAfter = 10) => ({
    status,
    commodityName: 'Gold',
    buyTerminalName: 'A',
    sellTerminalName: 'B',
    scuBefore,
    scuAfter,
});

/** Renders the change of a route. */
function shown(change, extra = {}) {
    const edited = route([stop('a', []), stop('b', [])], { change, ...extra });
    const choices = new RouteChoices(CHOICES, SHIPS);
    return String(changeBlock({ route: edited, job: job([edited]), choices }));
}

test('each kind of change lands in its group', () => {
    const { groups, same } = changeGroups(
        [
            'NEW',
            'CHANGED',
            'REDUCED',
            'DROPPED',
            'NOT_SELLABLE_AS_PLANNED',
            'UNCHANGED',
            'KEPT',
        ].map((status) => line(status)),
    );

    assert.deepEqual(
        groups.map(([name, held]) => [name, held.length]),
        [
            ['unsellable', 1],
            ['dropped', 1],
            ['changed', 2],
            ['new', 1],
        ],
    );
    assert.equal(same, 2);
});

test('the figures stand beside the ones before, with the change in percent', () => {
    const text = shown({
        before: { profit: 800, seconds: 600, profitPerHour: 0 },
        lines: [],
    });

    assert.match(text, /before&lt;800 aUEC.*?\+200 aUEC \(\+25 %\)/);
    assert.match(text, /kpi-delta--neg">\+5 min \(\+50 %\)/);
    assert.match(text, /\+4\.000 aUEC&#x2F;h</);
    assert.match(text, /change\.none/);
});

test('a figure that is unknown now or was before tells no change', () => {
    const edited = shown(
        { before: { profit: 1000, seconds: null, profitPerHour: 2000 }, lines: [] },
        { profitPerHour: null },
    );
    const none = { before: null, now: null, difference: null, percent: null };
    const opened = String(
        comparedFigures({
            profit: { before: 1000, now: 1000, difference: 0, percent: 0 },
            seconds: none,
            profitPerHour: { ...none, before: 2000 },
        }),
    );
    for (const text of [edited, opened]) {
        assert.equal(text.split('class="kpi-delta').length - 1, 1);
        assert.match(text, /class="kpi-delta ">±0 aUEC \(±0 %\)/);
    }
});

test('every duration and rate beside its earlier value is marked as an estimate', () => {
    const text = shown({ before: { profit: 800, seconds: 600, profitPerHour: 2000 }, lines: [] });

    assert.match(text, /kpi-value">≈\u00a015 min<.*?before&lt;≈\u00a010 min/s);
    assert.match(text, /kpi-value">≈\u00a04\.000 aUEC&#x2F;h<.*?before&lt;≈\u00a02\.000 aUEC/s);
    assert.match(text, /kpi-value">1\.000 aUEC<.*?before&lt;800 aUEC/s);
    assert.match(text, /kpi-delta--neg">\+5 min/);
});

test('an edited route names the time of the last price sync, not that of its job', () => {
    const history = new RouteHistory(50);
    const status = (result) => {
        const edited = job([], { createdAt: '2026-01-01T09:41:00Z', result });
        history.add({ job: edited, what: 'pin', about: 'a', how: 'client' });
        return String(editedStatus(history, { job: edited }).markup);
    };

    assert.match(status({ routes: [] }), /status\.data&lt;data\.unknown/);
    const synced = status({ routes: [], dataAt: '2026-01-01T08:17:00Z' });
    assert.match(synced, /status\.data&lt;[^·]*17/);
    assert.doesNotMatch(synced, /41/);
});

test('a changed line shows both amounts, a gone and a new one theirs', () => {
    const text = shown({
        before: {},
        lines: [line('CHANGED', 10, 4), line('DROPPED', 7, 0), line('NEW', 0, 3)],
    });

    assert.match(text, /10 → 4 SCU/);
    assert.match(text, /: 7 SCU/);
    assert.match(text, /: 3 SCU/);
});

test('a kept plan says what it lost and offers to plan the cargo anew', () => {
    const lines = [line('NOT_SELLABLE_AS_PLANNED', 5, 0), line('REDUCED', 9, 2), line('KEPT')];
    const text = shown({ keptPlan: true, before: {}, lines });

    assert.match(text, /kept\.text&lt;1\|1&gt;/);
    assert.match(text, /data-route-edit="replan"/);
    assert.doesNotMatch(shown({ before: {}, lines }), /data-route-edit="replan"/);
});

test('a convoy names what each ship earns before and now', () => {
    const text = shown(
        { before: { profitPerShip: [100, 50] }, lines: [] },
        { ships: [{ profit: 150 }, { profit: 50 }] },
    );

    assert.match(text, /100 aUEC → 150 aUEC \(\+50 aUEC\)/);
    assert.match(text, /50 aUEC → 50 aUEC \(±0 aUEC\)/);
});

test('a convoy compares both profits per ship and flags a cautious loss', () => {
    const text = shown(
        {
            before: {
                profit: 150,
                cautious: { profit: 110 },
                profitPerShip: [100, 50],
                cautiousProfitPerShip: [60, 50],
            },
            lines: [],
        },
        {
            profit: 200,
            cautious: { profit: 45 },
            ships: [
                { profit: 150, cautious: { profit: -5 } },
                { profit: 50, cautious: { profit: 50 } },
            ],
        },
    );

    assert.match(text, /100 aUEC → 150 aUEC \(\+50 aUEC\)/);
    assert.match(text, /class="text-warning">cautious&lt;60 aUEC → -5 aUEC/);
    assert.doesNotMatch(text, /cautious&lt;50 aUEC/);
    assert.match(text, /figure\.cautious.*?45 aUEC.*?before&lt;110 aUEC/s);
});

test('a route without a plan before it shows nothing', () => {
    assert.equal(shown(null), 'null');
});

test('a renewed route compares the last price with the last price and highlights either', () => {
    const at = (price, lastPrice) => route([stop('a', [trade('PURCHASE', { price, lastPrice })])]);
    const became = (before, after) =>
        renewalDeviations(at(...before), at(...after)).stops[0].trades[0];

    const jumped = became([100, 100], [102, 130]);
    assert.equal(jumped.price.percent, 2);
    assert.equal(jumped.lastPrice.percent, 30);
    assert.equal(jumped.priceHighlighted, true);
    assert.equal(became([100, 100], [115, 100]).priceHighlighted, true);
    assert.equal(became([100, 120], [102, 120]).priceHighlighted, false);
});
