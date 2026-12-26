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
 * Tests of the starmap's filters (REQ-MAP-010, REQ-MAP-023): which places a kind or a piece of
 * equipment leaves, what stays on the map, and what the counts and the storage know of it.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const source = flattenModule([
    'starmap/starmap-model.js',
    'starmap/starmap-filter.js',
    'starmap/starmap-choices.js',
]);
const { StarmapModel, MapFilter, readChoices } = vm.runInContext(
    `(() => { ${source}\nreturn { StarmapModel, MapFilter, readChoices }; })()`,
    vm.createContext({ window: { krtMapI18n: {}, krtI18nText: (value) => value } }),
);

/** One object of an answer. */
const object = (id, kind, equipment = [], extra = {}) => ({
    id,
    name: id,
    kind,
    equipment,
    drawn: true,
    shownAtFirst: true,
    position: { x: 0, y: 0, z: 0 },
    ...extra,
});

/** A loaded system beside one that is still missing. */
function model(choices) {
    const loaded = new StarmapModel();
    loaded.setOverview({
        systems: [
            {
                id: 'stanton',
                name: 'Stanton',
                counts: [{ kind: 'STATION', count: 9, shownAtFirst: 7 }],
            },
            { id: 'pyro', name: 'Pyro', counts: [{ kind: 'STATION', count: 2, shownAtFirst: 2 }] },
        ],
        connections: [],
    });
    loaded.setSystem({
        id: 'stanton',
        tones: {},
        objects: [
            object('hurston', 'CELESTIAL_BODY', [], { body: 'PLANET' }),
            object('aberdeen', 'CELESTIAL_BODY', [], { body: 'MOON', bodyId: 'hurston' }),
            object('lorville', 'LANDING_ZONE', ['CLINIC', 'REFUEL'], { bodyId: 'hurston' }),
            object('camp', 'OUTPOST', ['REFUEL'], { bodyId: 'aberdeen' }),
            object('station', 'STATION', ['CLINIC', 'REFUEL']),
            object('gate', 'GATEWAY'),
            object('base', 'ASTEROID_BASE', ['REFUEL']),
            object('wreck', 'INSTALLATION', ['CLINIC'], { shownAtFirst: false }),
        ],
    });
    loaded.filter = new MapFilter(choices);
    return loaded;
}

/** The objects the map shows, by name. */
const shown = (loaded) =>
    [...loaded.objects.values()]
        .filter((entry) => loaded.shows(entry))
        .map(({ id }) => id)
        .sort();

const EVERYTHING = ['aberdeen', 'base', 'camp', 'gate', 'hurston', 'lorville', 'station'];

{
    const start = model();
    assert.deepEqual(shown(start), EVERYTHING, 'a UEX link shows one object of a kind that is off');
    assert.equal(start.filter.isOn('ASTEROID_BASE'), false);
    assert.equal(start.filter.changed, false);
    assert.equal(start.placesIn('stanton'), 7, 'the overview knows the count itself');
    assert.equal(start.hiddenMatches().length, 0);

    start.filter.switchKind('ASTEROID_BASE', true);
    assert.ok(shown(start).includes('base'));
    start.filter.switchKind('ASTEROID_BASE', false);
    assert.ok(!shown(start).includes('base'), 'off means off for all objects of the kind');
    start.filter.reset();
    assert.deepEqual(shown(start), EVERYTHING, 'reset brings the starting state back');
}

{
    const two = model();
    two.filter.toggleEquipment('CLINIC');
    two.filter.toggleEquipment('REFUEL');
    assert.deepEqual(
        shown(two),
        ['aberdeen', 'gate', 'hurston', 'lorville', 'station'],
        'two pieces of equipment leave places that have both; bodies and gateways stay',
    );
    assert.equal(two.lists(two.objects.get('gate')), false, 'the list names matches alone');
    assert.equal(two.placesOn('hurston'), 1);
    assert.equal(two.placesOn('aberdeen'), 0);
    assert.equal(two.placesIn('stanton'), 2, 'a gateway that does not match does not count');
    assert.equal(two.placesIn('pyro'), null, 'a missing system has no count');
    const listed = (id) => two.lists(two.objects.get(id));
    assert.equal(listed('hurston'), true, 'a planet with a match is listed');
    assert.equal(listed('aberdeen'), false, 'a moon without one is on the map alone');
    two.chosen = 'camp';
    assert.ok(shown(two).includes('camp'), 'the chosen object stays');
    assert.equal(listed('aberdeen'), true, 'the way to the chosen object stays listed');
    two.chosen = 'aberdeen';
    assert.equal(listed('aberdeen'), true, 'and so does a chosen moon');

    two.filter.toggleEquipment('REFUEL');
    assert.deepEqual(
        [...two.hiddenMatches()].map(({ id }) => id),
        ['wreck'],
        'a match whose kind is off is told',
    );
    two.bringForward({ single: new Set(['wreck']), paths: [] });
    assert.equal(two.hiddenMatches().length, 0, 'one a layer keeps shown is not hidden');
    two.bringForward({ single: new Set(), paths: [] });
    two.filter.switchKind('INSTALLATION', true);
    assert.ok(shown(two).includes('wreck'));
    two.filter.clearMatches();
    assert.equal(two.filter.changed, true, 'the kinds stay as they were switched');
}

{
    const kinds = model();
    for (const kind of ['LANDING_ZONE', 'GATEWAY', 'ASTEROID_BASE']) {
        kinds.filter.switchKind(kind, false);
    }
    assert.deepEqual(
        shown(kinds),
        ['aberdeen', 'camp', 'hurston', 'station'],
        'two kinds leave places of either',
    );
    kinds.filter.switchKind('CELESTIAL_BODY', false);
    assert.ok(shown(kinds).includes('hurston'), 'a planet that holds a place is the way to it');
    assert.equal(kinds.lists(kinds.objects.get('aberdeen')), true);
    kinds.filter.switchKind('OUTPOST', false);
    assert.deepEqual(shown(kinds), ['station'], 'one without a place leaves');
    kinds.chosen = 'lorville';
    assert.deepEqual(shown(kinds), ['hurston', 'lorville', 'station']);
}

{
    const same = (actual, expected) =>
        assert.equal(JSON.stringify(actual), JSON.stringify(expected));
    const read = (filter) =>
        readChoices(() => ({ getItem: () => JSON.stringify({ filter }) })).filter;
    same(read(undefined), { kinds: {}, equipment: [] });
    same(read({ kinds: 7, equipment: null }), { kinds: {}, equipment: [] });
    same(
        read({
            kinds: { STATION: false, MOON: true, OUTPOST: 'no' },
            equipment: ['BAR', 'CLINIC'],
        }),
        {
            kinds: { STATION: false },
            equipment: ['CLINIC'],
        },
    );
    const filter = new MapFilter(read({ kinds: { STATION: false }, equipment: ['CLINIC'] }));
    same(filter.choices, { kinds: { STATION: false }, equipment: ['CLINIC'] });
}
