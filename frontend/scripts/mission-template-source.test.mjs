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
 * Regression tests for the template editor's starting content taken from a mission
 * (REQ-MISSION-036): the mission's instants become times of day in the viewer's zone, and a unit of
 * a ship type missions refuse enters without the type and with the hint naming it.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

process.env.TZ = 'Europe/Berlin';

const context = vm.createContext({ document: { documentElement: { lang: 'de' } } });
vm.runInContext(flattenModule('mission/mission-template-source.js'), context);
const templateFromSourceMission = vm.runInContext('templateFromSourceMission', context);

/**
 * Copies a value the module built inside the `vm` realm into plain values of this realm, so a deep
 * comparison sees its content and not its foreign prototype.
 *
 * @param {unknown} value the value from the module
 * @returns {unknown} the same content as plain values
 */
const plain = (value) => JSON.parse(JSON.stringify(value));

const HINT = 'Typ nicht wählbar: {0}';
const escort = { id: 'type-escort', name: 'Gladius' };
const hauler = { id: 'type-hauler', name: 'Hull C', hidden: true };
const outpost = {
    id: 'type-outpost',
    name: 'Pioneer',
    notInGame: true,
    typeStatus: 'CONCEPT_SHIP',
};

const draft = {
    template: {
        owningOrgUnitId: 'unit-a',
        name: 'Convoy',
        description: 'Bring fuel',
        meetingPoint: null,
        isInternal: true,
        meetingTime: null,
        plannedStartTime: null,
        plannedEndTime: null,
        frequencies: [],
        objectives: [{ title: 'Deliver', kind: 'PRIMARY' }],
        steps: [],
        units: [
            { name: 'Escort', shipTypeId: escort.id, note: null, highValueUnit: false },
            {
                name: 'Hauler',
                shipTypeId: hauler.id,
                note: 'Cargo',
                highValueUnit: true,
                frequency: 131.5,
            },
            { name: 'Outpost', shipTypeId: outpost.id, note: null, highValueUnit: false },
        ],
    },
    refusedShipTypes: [hauler, outpost],
    meetingTime: '2026-11-20T18:30:00Z',
    plannedStartTime: '2026-11-20T19:05:00Z',
    plannedEndTime: null,
};

assert.deepEqual(
    plain(templateFromSourceMission(draft, HINT)),
    {
        owningOrgUnitId: 'unit-a',
        name: 'Convoy',
        description: 'Bring fuel',
        meetingPoint: null,
        isInternal: true,
        meetingTime: '19:30',
        plannedStartTime: '20:05',
        frequencies: [],
        objectives: [{ title: 'Deliver', kind: 'PRIMARY' }],
        steps: [],
        units: [
            { name: 'Escort', shipTypeId: escort.id, note: null, highValueUnit: false },
            {
                name: 'Hauler',
                shipTypeId: null,
                note: 'Cargo',
                highValueUnit: true,
                frequency: 131.5,
                refusedShipType: 'Typ nicht wählbar: Hull C',
            },
            {
                name: 'Outpost',
                shipTypeId: null,
                note: null,
                highValueUnit: false,
                refusedShipType: 'Typ nicht wählbar: Pioneer',
            },
        ],
    },
    'a hidden type and a concept ship enter without the type, each with the hint naming it, and ' +
        'the instants become times of day in the viewer zone',
);

assert.deepEqual(
    plain(
        templateFromSourceMission(
            { template: { ...draft.template, units: [draft.template.units[0]] } },
            HINT,
        ).units,
    ),
    [draft.template.units[0]],
    'a draft that lists no refused type keeps every unit as the mission has it',
);

const invalid = templateFromSourceMission(
    { template: draft.template, meetingTime: 'not an instant', refusedShipTypes: [] },
    HINT,
);
assert.equal(invalid.meetingTime, undefined, 'an unreadable instant sets no time of day');
assert.equal(invalid.plannedStartTime, undefined, 'an absent instant sets no time of day');
