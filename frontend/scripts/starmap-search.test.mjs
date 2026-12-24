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

/** Tests of the starmap's search (REQ-MAP-022): what is found by which name, and in which order. */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const context = vm.createContext({
    window: {
        krtMapI18n: new Proxy({}, { get: (_target, key) => `${String(key)}{0}` }),
        krtI18nText: (value) => value,
    },
});

/** Loads a module of the starmap and hands out what the tests name. */
function load(entry, names) {
    const source = flattenModule(`starmap/${entry}`);
    return vm.runInContext(`(() => { ${source}\nreturn { ${names.join(', ')} }; })()`, context);
}

const { findPlaces } = load('starmap-search.js', ['findPlaces']);
const { StarmapModel } = load('starmap-model.js', ['StarmapModel']);
const { renderHits } = load('starmap-search-list.js', ['renderHits']);

const place = (id, name, extra = {}) => ({
    id,
    name,
    kind: 'OUTPOST',
    shownAtFirst: true,
    ...extra,
});

const model = new StarmapModel();
model.setOverview({
    systems: ['stanton', 'pyro'].map((id) => ({ id, name: id, counts: [] })),
    connections: [],
});
model.setSystem({
    id: 'stanton',
    checksum: 'a',
    tones: {},
    objects: [
        place('hurston', 'Hurston', { kind: 'CELESTIAL_BODY', body: 'PLANET' }),
        place('lorville', 'Lorville', {
            bodyId: 'hurston',
            storagePlace: 'Lorville Lager',
            uexNames: [{ name: 'Lorville City', code: 'LRV-7', nickname: 'Teasa' }],
            terminals: [{ id: 't', name: 'CBD Lorville', code: 'CBD' }],
            shops: [
                {
                    id: 's',
                    name: "Tammany's <General>",
                    gameName: 'SCShop_Tammany_LRV',
                    kind: null,
                },
            ],
        }),
        place('hill', 'Old Lorville Hill', { bodyId: 'hurston' }),
        place('lost', 'Lost', { drawn: false, mark: 'POSITION_UNKNOWN' }),
        place('off', 'Wreck', { shownAtFirst: false, nameDe: 'Überrest Süd' }),
    ],
});
model.setSystem({
    id: 'pyro',
    checksum: 'b',
    tones: {},
    objects: [
        place('ruin', 'Lorville Ruin'),
        place('depot', 'Depot', { uexNames: [{ name: 'Lorville Depot' }] }),
    ],
});

/** The ids a term finds. */
const ids = (term, area = null) =>
    [...findPlaces(model, term, area)].map(({ object }) => object.id);

for (const term of ['lorville', 'LRV-7', 'rv-7', 'teasa', 'lorville lager', '  Lorville City ']) {
    assert.ok(ids(term).includes('lorville'), `${term} finds the place`);
}
for (const term of ['überrest', 'UEBERREST', 'uberrest sud', 'ueberrest sued']) {
    assert.deepEqual(ids(term), ['off'], `${term} finds a place whose kind is off`);
}
assert.deepEqual(ids('lost'), ['lost'], 'a place without a marker is found');
assert.deepEqual(ids('nothing'), []);
assert.deepEqual(ids('   '), [], 'blanks search nothing');
assert.deepEqual(ids('city teasa'), [], 'no hit spans two names');

assert.deepEqual(
    ids('lorville'),
    ['lorville', 'ruin', 'hill', 'depot'],
    'a name that begins with the term, one that holds it, then another name',
);
assert.deepEqual(ids('lorville', 'pyro'), ['ruin', 'depot', 'lorville', 'hill']);
assert.deepEqual(ids('lorville', 'hurston'), ['lorville', 'hill', 'ruin', 'depot']);

const [byTerminal] = findPlaces(model, 'cbd', null);
assert.equal(byTerminal.object.id, 'lorville');
assert.equal(byTerminal.by.name, 'CBD Lorville');
assert.equal(findPlaces(model, 'tammany', null)[0].by.part, 'shop');
assert.equal(
    findPlaces(model, 'scshop_tammany', null)[0].by.name,
    "Tammany's <General>",
    'the name of the game finds a shop, which keeps its shown name',
);
assert.deepEqual(ids('general scshop'), [], 'no hit spans the two names of a shop');
assert.equal(findPlaces(model, 'lorville', null)[0].by, null, 'the own name comes first');

/** The markup of a search from an area. */
const shown = (term, area = null, missing = {}) =>
    String(
        renderHits(
            {
                hits: findPlaces(model, term, area),
                area: area && 'Area',
                loading: [],
                failed: [],
                ...missing,
            },
            { model, selected: null },
        ),
    );
assert.match(
    shown('tammany'),
    /Lorville<span class="place-list__sub">by\.shopTammany&#39;s &lt;General&gt; · kind\.OUTPOST\{0\} · Hurston · stanton/,
    'a hit says what was found, what it is and where it lies',
);
assert.match(shown('lorville', 'pyro'), /Area.*Lorville Ruin.*Depot.*elsewhere.*Old Lorville/s);
assert.doesNotMatch(shown('lorville'), /elsewhere/);
assert.match(shown('nothing'), /noHits/);
assert.doesNotMatch(shown('nothing', null, { loading: ['Nyx'] }), /noHits/);
assert.match(shown('lorville', null, { failed: ['Nyx'] }), /failedNyx.*Lorville/s);

console.log('starmap search: all checks passed');
