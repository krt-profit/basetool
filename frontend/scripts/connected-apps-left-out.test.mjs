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

/**
 * Regression tests for the items and loadouts an undo names as lost or inactive (REQ-LOADOUT-019,
 * REQ-LXCH-008): one line per slot or paint and per loadout, and a closing line when the answer
 * lists only a part of them.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const context = vm.createContext({ document: { documentElement: { lang: 'de' } } });
vm.runInContext(flattenModule('exchange/connected-apps-left-out.js'), context);
const leftOutLines = vm.runInContext('leftOutLines', context);
const lostLoadoutLines = vm.runInContext('lostLoadoutLines', context);
const inactiveLoadoutLines = vm.runInContext('inactiveLoadoutLines', context);

const TEXTS = { paint: 'Lackierung', more: '\u2026 und {0} weitere' };

/**
 * Reads the lines as plain values of this realm.
 *
 * @param {object} result the undo's answer
 * @returns {string[]} the lines
 */
const lines = (result) => [...leftOutLines(result, TEXTS)];

const paint = { loadout: 'Escort', slot: null, part: 'Twilight', partDe: null };
const gun = { loadout: 'Escort', slot: 'nose/gun', part: 'Badger', partDe: 'Dachs' };
const unnamed = { loadout: 'Racing', slot: 'tail' };

assert.deepEqual(
    lines({ leftOut: [paint, gun, unnamed], leftOutTotal: 3 }),
    ['Escort: Lackierung \u2013 Twilight', 'Escort: nose/gun \u2013 Badger', 'Racing: tail'],
    'a lost item is named by its loadout, its slot or the paint, and its name where one was kept',
);
assert.deepEqual(
    lines({ leftOut: [gun], leftOutTotal: 8 }),
    ['Escort: nose/gun \u2013 Badger', '\u2026 und 7 weitere'],
    'a cut list says how many items it does not show',
);
assert.deepEqual(
    lines({ leftOut: [], leftOutTotal: 0 }),
    [],
    'an undo that lost nothing lists nothing',
);
assert.deepEqual(
    [
        ...lostLoadoutLines(
            { lostLoadouts: [{ loadout: 'Cargo', shipType: 'Polaris' }], lostLoadoutsTotal: 3 },
            TEXTS,
        ),
    ],
    ['Polaris: Cargo', '\u2026 und 2 weitere'],
    'a loadout that went with a loaner is named by the loaner and its own name',
);
assert.deepEqual(
    [...inactiveLoadoutLines({ inactiveLoadouts: ['Cargo'], inactiveLoadoutsTotal: 2 }, TEXTS)],
    ['Cargo', '\u2026 und 1 weitere'],
    'a loadout that came back inactive is named by its own name',
);
