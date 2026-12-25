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

/** Tests of what an edit does to the stops of a route (REQ-TRADE-052 to REQ-TRADE-064). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { load, route, stop } from './route-harness.mjs';

const {
    accepting,
    canInsert,
    canRemove,
    editStops,
    inserted,
    moved,
    pinSwitched,
    releasing,
    without,
} = load(
    ['route-stops'],
    [
        'accepting',
        'canInsert',
        'canRemove',
        'editStops',
        'inserted',
        'moved',
        'pinSwitched',
        'releasing',
        'without',
    ],
);

const line = (...ids) => route(ids.map((id) => stop(id, [])));
const round = (...ids) => ({ ...line(...ids, ids[0]), roundTrip: true });
const names = (stops) => stops.map(({ terminalId }) => terminalId).join('');

test("a round trip's return is no stop of its own and follows the first one", () => {
    const stops = editStops(round('a', 'b', 'c'));

    assert.equal(names(stops), 'abc');
    assert.equal(names(moved(stops, 1, -1)), 'bac');
    assert.equal(names(without(stops, 0)), 'bc');
});

test('a route of two different terminals offers no removal', () => {
    assert.equal(canRemove(round('a', 'b')), false);
    assert.equal(canRemove(line('a', 'b')), false);
    assert.equal(canRemove(line('a', 'b', 'c')), true);
});

test('the first stop does not move up, nor the last one down', () => {
    const stops = editStops(line('a', 'b'));

    assert.equal(moved(stops, 0, -1), null);
    assert.equal(moved(stops, 1, 1), null);
});

test('an inserted stop starts pinned, and a pin changes one stop', () => {
    const stops = inserted(editStops(line('a', 'b')), 1, 'c');

    assert.equal(names(stops), 'acb');
    assert.deepEqual(
        stops.map(({ pinned }) => pinned),
        [false, true, false],
    );
    assert.deepEqual(
        pinSwitched(stops, 1).map(({ pinned }) => pinned),
        [false, false, false],
    );
});

test('at the route limit no further stop fits, the return counted', () => {
    assert.equal(canInsert(round('a', 'b'), 3), false);
    assert.equal(canInsert(line('a', 'b'), 3), true);
});

test('a removed terminal leaves the request, an inserted one its exclusions', () => {
    const request = {
        startTerminalId: 'a',
        endTerminalId: 'b',
        forcedTerminalIds: ['a', 'c'],
        excludedTerminalIds: ['d'],
    };

    assert.deepEqual(releasing(request, 'a'), {
        startTerminalId: null,
        endTerminalId: 'b',
        forcedTerminalIds: ['c'],
        excludedTerminalIds: ['d'],
    });
    assert.deepEqual(accepting(request, 'd').excludedTerminalIds, []);
});
