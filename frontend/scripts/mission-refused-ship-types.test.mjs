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
 * Regression tests for the template units of a ship type missions refuse (REQ-MISSION-035,
 * REQ-MISSION-037, REQ-P4K-080, REQ-P4K-086): the chip each refused type shows in the template
 * editor, a concept ship's with RSI's stage included, and the create draft that takes such a unit without its type and with the hint
 * naming it.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const context = vm.createContext({ document: { documentElement: { lang: 'de' } } });
vm.runInContext(flattenModule('mission/mission-refused-ship-types.js'), context);
const refusalOf = vm.runInContext('refusalOf', context);
const refusedShipTypeLabel = vm.runInContext('refusedShipTypeLabel', context);
const indexRefusedShipTypes = vm.runInContext('indexRefusedShipTypes', context);
const draftUnits = vm.runInContext('draftUnits', context);

/**
 * Copies a value the module built inside the `vm` realm into plain values of this realm, so a deep
 * comparison sees its content and not its foreign prototype.
 *
 * @param {unknown} value the value from the module
 * @returns {unknown} the same content as plain values
 */
const plain = (value) => JSON.parse(JSON.stringify(value));

const CHIPS = {
    noLongerInGame: 'Nicht mehr im Spiel',
    conceptShip: 'Konzeptschiff',
    inConcept: 'Im Konzept',
    inProduction: 'In Produktion',
    notInGame: 'Nicht im Spiel',
    hidden: 'Ausgeblendet',
};

assert.equal(
    refusalOf({ noLongerInGame: true, notInGame: true, hidden: true, typeStatus: 'CONCEPT_SHIP' }),
    'noLongerInGame',
    'a retired type shows that it left the game',
);
assert.equal(
    refusalOf({ notInGame: true, hidden: true, typeStatus: 'CONCEPT_SHIP' }),
    'conceptShip',
    'a concept ship shows its chip in place of the not-in-game one',
);
assert.equal(
    refusalOf({ notInGame: false, typeStatus: 'CONCEPT_SHIP' }),
    'conceptShip',
    'a concept ship the game files list shows its chip too',
);
assert.equal(
    refusalOf({ notInGame: true, hidden: true, typeStatus: 'IN_CONCEPT' }),
    'inConcept',
    'a concept ship RSI shows as a concept names that stage in place of the not-in-game chip',
);
assert.equal(
    refusalOf({ notInGame: false, typeStatus: 'IN_PRODUCTION' }),
    'inProduction',
    'a concept ship RSI shows as in production names that stage',
);
assert.equal(
    refusalOf({ noLongerInGame: true, typeStatus: 'IN_PRODUCTION' }),
    'noLongerInGame',
    'a retired type in production still shows that it left the game first',
);
assert.equal(
    refusalOf({ notInGame: true, typeStatus: 'NOT_IN_GAME' }),
    'notInGame',
    'a type the game files never listed that is no concept ship',
);
assert.equal(
    refusalOf({ noLongerInGame: false, notInGame: true, hidden: true }),
    'notInGame',
    'a type the game files never listed shows that before its hidden flag',
);
assert.equal(refusalOf({ notInGame: false, hidden: true }), 'hidden', 'a type an admin hid');
assert.equal(
    refusalOf({ noLongerInGame: false, notInGame: false, hidden: false }),
    null,
    'a refusal none of the three states names shows no chip',
);

assert.deepEqual(
    plain(refusedShipTypeLabel({ name: 'Javelin', nameDe: 'Speer', notInGame: true }, CHIPS)),
    { name: 'Javelin', chip: 'Nicht im Spiel' },
    'the editor names the type as the server-rendered pages do, with its chip',
);
assert.deepEqual(
    plain(
        refusedShipTypeLabel(
            { name: 'Javelin', notInGame: false, typeStatus: 'CONCEPT_SHIP' },
            CHIPS,
        ),
    ),
    { name: 'Javelin', chip: 'Konzeptschiff' },
    'the editor names a concept ship with the concept chip',
);
assert.deepEqual(
    plain(
        refusedShipTypeLabel(
            { name: 'Galaxy', notInGame: true, typeStatus: 'IN_PRODUCTION' },
            CHIPS,
        ),
    ),
    { name: 'Galaxy', chip: 'In Produktion' },
    'the editor names a concept ship in production with the chip of its stage',
);
assert.deepEqual(
    plain(refusedShipTypeLabel({ name: 'Idris-P' }, CHIPS)),
    { name: 'Idris-P', chip: '' },
    'no chip without a named state',
);

const escort = { id: 'type-escort', name: 'Gladius' };
const hauler = { id: 'type-hauler', name: 'Hull C', hidden: true };
assert.deepEqual(
    [...indexRefusedShipTypes([hauler]).keys()],
    ['type-hauler'],
    'refused types are found by id',
);
assert.equal(indexRefusedShipTypes(undefined).size, 0, 'a draft without the list refuses nothing');

const template = {
    units: [
        { name: 'Escort', shipTypeId: escort.id, highValueUnit: false },
        {
            name: 'Hauler',
            shipTypeId: hauler.id,
            note: 'Cargo',
            highValueUnit: true,
            frequency: 131.5,
        },
        { name: 'Spare', highValueUnit: false },
    ],
    refusedShipTypes: [hauler],
};
assert.deepEqual(
    plain(draftUnits(template, 'Typ nicht wählbar: {0}')),
    [
        { name: 'Escort', shipTypeId: escort.id, highValueUnit: false },
        {
            name: 'Hauler',
            shipTypeId: null,
            note: 'Cargo',
            highValueUnit: true,
            frequency: 131.5,
            refusedShipType: 'Typ nicht wählbar: Hull C',
        },
        { name: 'Spare', highValueUnit: false },
    ],
    'a unit of a refused type enters without the type and keeps its name, note, flag and frequency',
);
assert.deepEqual(
    plain(draftUnits({ units: template.units }, 'Typ nicht wählbar: {0}')),
    plain(template.units),
    'a template that names no refused type enters as it is',
);
assert.deepEqual(plain(draftUnits({}, '{0}')), [], 'a template without units enters none');
