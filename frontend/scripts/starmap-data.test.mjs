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
 * Tests of what the starmap page loads and how it reads it (REQ-MAP-011, REQ-MAP-013, REQ-MAP-025):
 * the order of the systems, a failed system beside the others, the levels, and the place list's
 * groups by celestial body.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/**
 * Loads a module of the starmap and hands out what the tests name.
 *
 * @param {string} entry the module below `starmap/`
 * @param {string[]} names the names to hand out
 * @returns {Record<string, any>} the exports
 */
function load(entry, names) {
    const source = flattenModule(`starmap/${entry}`);
    return vm.runInThisContext(`(() => { ${source}\nreturn { ${names.join(', ')} }; })()`);
}

const { StarmapLoader } = load('starmap-loader.js', ['StarmapLoader']);
const { StarmapModel, placeGroups } = load('starmap-place-groups.js', [
    'StarmapModel',
    'placeGroups',
]);

/** Waits until every promise that is due has run. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

/** Builds a loader over answers the test gives by hand. */
function loader(ids = ['nyx', 'pyro', 'stanton']) {
    const asked = [];
    const open = new Map();
    const shown = [];
    const under = new StarmapLoader({
        readOverview: () =>
            Promise.resolve({ systems: ids.map((id) => ({ id })), connections: [] }),
        readSystem: (id) => {
            asked.push(id);
            return new Promise((resolve, reject) => open.set(id, { resolve, reject }));
        },
        onOverview: () => shown.push('overview'),
        onSystem: (system) => shown.push(system.id),
        onState: () => {},
    });
    return {
        under,
        asked,
        shown,
        answer: async (id) => {
            open.get(id).resolve({ id });
            await settle();
        },
        fail: async (id) => {
            open.get(id).reject(new Error('down'));
            await settle();
        },
    };
}

{
    const h = loader();
    h.under.start();
    await settle();
    assert.deepEqual(h.asked, ['nyx'], 'one system loads at a time');
    h.under.want('stanton');
    await h.answer('nyx');
    assert.deepEqual(h.asked, ['nyx', 'stanton'], 'the wanted system overtakes the others');
    assert.equal(h.under.complete(), false, 'a missing system keeps the map incomplete');
    await h.answer('stanton');
    await h.answer('pyro');
    assert.deepEqual(h.shown, ['overview', 'nyx', 'stanton', 'pyro']);
    assert.equal(h.under.complete(), true);
}

{
    const h = loader();
    h.under.start();
    await settle();
    await h.fail('nyx');
    assert.deepEqual(h.under.in('failed'), ['nyx']);
    assert.deepEqual(h.asked, ['nyx', 'pyro'], 'a failed system does not stop the others');
    await h.answer('pyro');
    await h.answer('stanton');
    assert.equal(h.under.complete(), false);
    h.under.retry('nyx');
    await settle();
    assert.deepEqual(h.asked, ['nyx', 'pyro', 'stanton', 'nyx'], 'only the failed one loads again');
    await h.answer('nyx');
    assert.equal(h.under.complete(), true);
    await h.under.retry('nyx');
    assert.equal(h.asked.length, 4, 'a system that is there is not read again');
}

{
    let answers = [() => Promise.reject(new Error('down'))];
    const seen = [];
    const under = new StarmapLoader({
        readOverview: () => answers.shift()(),
        readSystem: () => Promise.reject(new Error('unused')),
        onOverview: () => seen.push('overview'),
        onSystem: () => {},
        onState: () => {},
    });
    await under.start();
    assert.equal(under.overview, 'failed');
    assert.equal(under.complete(), false, 'a map without its overview is not complete');
    answers = [() => Promise.resolve({ systems: [], connections: [] })];
    await under.start();
    assert.equal(under.overview, 'ready');
    assert.deepEqual(seen, ['overview']);
}

/** One object of an answer. */
function object(id, kind, extra = {}) {
    return {
        id,
        name: id,
        kind,
        position: { x: 1, y: 0, z: 0 },
        drawn: true,
        shownAtFirst: true,
        ...extra,
    };
}

const ANSWER = {
    id: 'stanton',
    checksum: 'a',
    tones: { Hurston: 'hurston', Arial: 'hurston' },
    objects: [
        object('Sun', 'CELESTIAL_BODY', { body: 'STAR', position: { x: 0, y: 0, z: 0 } }),
        object('ArcCorp', 'CELESTIAL_BODY', { body: 'PLANET', position: { x: 28, y: 0, z: 0 } }),
        object('Hurston', 'CELESTIAL_BODY', { body: 'PLANET', position: { x: 12, y: 0, z: 0 } }),
        object('Arial', 'CELESTIAL_BODY', { body: 'MOON', bodyId: 'Hurston' }),
        object('HDMS-Edmond', 'OUTPOST', { bodyId: 'Hurston' }),
        object('Everus Harbor', 'STATION', { bodyId: 'Hurston' }),
        object('Lorville', 'LANDING_ZONE', { bodyId: 'Hurston' }),
        object('HDMS-Bezdek', 'OUTPOST', { bodyId: 'Arial' }),
        object('Relay', 'INSTALLATION', { bodyId: 'Arial', shownAtFirst: false }),
        object('Pyro Gateway', 'GATEWAY'),
        object('Lost', 'OUTPOST', { position: null, drawn: false, mark: 'POSITION_UNKNOWN' }),
    ],
};

/** Builds the model with one loaded and one missing system. */
function model() {
    const under = new StarmapModel();
    under.setOverview({
        systems: [
            { id: 'pyro', name: 'Pyro', counts: [{ kind: 'OUTPOST', count: 3, shownAtFirst: 3 }] },
            {
                id: 'stanton',
                name: 'Stanton',
                counts: [
                    { kind: 'CELESTIAL_BODY', count: 4, shownAtFirst: 4 },
                    { kind: 'LANDING_ZONE', count: 1, shownAtFirst: 1 },
                    { kind: 'GATEWAY', count: 1, shownAtFirst: 1 },
                    { kind: 'STATION', count: 1, shownAtFirst: 1 },
                    { kind: 'OUTPOST', count: 3, shownAtFirst: 3 },
                    { kind: 'INSTALLATION', count: 1, shownAtFirst: 0 },
                ],
            },
        ],
        connections: [],
    });
    under.setSystem(ANSWER);
    return under;
}

{
    const under = model();
    const listed = placeGroups(under, 'stanton').flatMap((group) => group.rows);
    assert.equal(
        under.systems.get('stanton').places,
        listed.filter(({ body }) => body === null).length,
        'a system counts the places its list names',
    );
    assert.deepEqual(
        [null, 'stanton', 'Hurston', 'Arial'].map((id) => under.levelOf(id)),
        ['overview', 'system', 'planet', 'moon'],
    );
    assert.deepEqual(
        under.pathTo('Arial').map((step) => step.name),
        ['Stanton', 'Hurston', 'Arial'],
    );
    assert.equal(under.parentOf('HDMS-Bezdek'), 'Arial');
    assert.equal(under.parentOf('Pyro Gateway'), 'stanton', 'a free place belongs to its system');
    assert.equal(under.parentOf('stanton'), null, 'above a system lies the overview');
    assert.equal(under.homeOf(under.objects.get('Lorville')), 'Hurston');
    assert.equal(under.homeOf(under.objects.get('Arial')), 'Arial', 'a moon is a level itself');
    assert.equal(under.placesOn('Hurston'), 4, 'a planet counts the places of its moons');
    assert.equal(under.objects.get('Arial').tone, 'hurston');
    under.setSystem({ ...ANSWER, objects: [ANSWER.objects[0]] });
    assert.equal(under.objects.size, 1, 'a system read again replaces what it had');
    assert.deepEqual(under.membersOf('Hurston'), []);
}

{
    const names = (groups) =>
        groups.map((group) => [group.body?.name ?? null, group.rows.map((row) => row.name)]);
    assert.deepEqual(names(placeGroups(model(), 'stanton')), [
        [null, ['Sun', 'Pyro Gateway', 'Lost']],
        ['Hurston', ['Lorville', 'Everus Harbor', 'HDMS-Edmond']],
        ['Arial', ['HDMS-Bezdek']],
        ['ArcCorp', []],
    ]);
    assert.deepEqual(names(placeGroups(model(), 'Arial')), [['Arial', ['HDMS-Bezdek']]]);
    assert.deepEqual(
        names(placeGroups(model(), 'stanton', (entry) => entry.name === 'Hurston')),
        [
            ['Hurston', ['Lorville', 'Everus Harbor', 'HDMS-Edmond']],
            ['Arial', ['HDMS-Bezdek']],
        ],
        'a body on screen stands for everything on it',
    );
}

{
    const under = model();
    const at = (x, y) => ({ position: { x, y, z: 0 } });
    under.setSystem({
        ...ANSWER,
        objects: [
            object('Hurston', 'CELESTIAL_BODY', { body: 'PLANET', ...at(100, 0) }),
            object('Outer', 'CELESTIAL_BODY', { body: 'MOON', bodyId: 'Hurston', ...at(70, 0) }),
            object('Inner', 'CELESTIAL_BODY', { body: 'MOON', bodyId: 'Hurston', ...at(110, 0) }),
        ],
    });
    assert.deepEqual(
        placeGroups(under, 'stanton').map(({ body }) => body?.name),
        ['Hurston', 'Inner', 'Outer'],
        'moons follow from their planet outwards, not from the star',
    );
}
