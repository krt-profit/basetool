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
import { CHOICES, job, load, route, SHIPS, stop } from './route-harness.mjs';

const { RouteChoices, changeBlock, changeGroups } = load(
    ['route-choices', 'route-changes'],
    ['RouteChoices', 'changeBlock', 'changeGroups'],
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
function shown(change, extra = {}, about = {}) {
    const edited = route([stop('a', []), stop('b', [])], { change, ...extra });
    const choices = new RouteChoices(CHOICES, SHIPS);
    return String(changeBlock({ route: edited, job: job([edited], about), choices }));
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

test('an estimated drive marks the duration an edit led to, not the one before', () => {
    const change = { before: { seconds: 600, profitPerHour: 0 }, lines: [] };
    const ships = [{ values: { drive: { estimates: ['SUBSTITUTE_VALUES'] } } }];
    const text = shown(change, {}, { ships });

    assert.match(text, /≈ 15 min/);
    assert.doesNotMatch(text, /≈ 10 min/);
    assert.doesNotMatch(shown(change), /≈/);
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

test('a route without a plan before it shows nothing', () => {
    assert.equal(shown(null), 'null');
});
