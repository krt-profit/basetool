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

/** Tests of what a route page says about its route (REQ-TRADE-108). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { load } from './route-harness.mjs';

const { contributorText, factList, sharedFacts, unitFacts } = load(
    ['route-facts'],
    ['contributorText', 'factList', 'sharedFacts', 'unitFacts'],
);

const ROUTE = {
    unit: { id: 'alpha', name: 'Alpha' },
    contributorName: 'Ada',
    own: false,
    note: 'With escort',
    ships: 3,
    snapshotAt: '2954-06-15T12:00:00Z',
};

test('a unit route names its contributor, the reader and one who left', () => {
    assert.equal(contributorText(ROUTE), 'Ada');
    assert.equal(contributorText({ ...ROUTE, own: true }), 'facts.you<Ada|{1}>');
    assert.equal(contributorText({ own: false }), 'facts.former<{0}|{1}>');
});

test('a unit route shows its unit, contributor, note, ships and snapshot', () => {
    const names = (route) => unitFacts(route).map(([name]) => name.split('<')[0]);

    assert.deepEqual(names(ROUTE), [
        'facts.unit',
        'facts.contributor',
        'facts.note',
        'facts.ships',
        'facts.snapshot',
    ]);
    assert.ok(!names({ ...ROUTE, note: null }).includes('facts.note'));
});

test('a shared route shows its code in groups', () => {
    assert.equal(sharedFacts({ code: 'R7KQ2M9XPD' })[0][1], 'R7KQ-2M9X-PD');
});

test('a fact is written as text', () => {
    assert.ok(!String(factList([['Note', '<b>x</b>']])).includes('<b>'));
});
