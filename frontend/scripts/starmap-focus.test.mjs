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
 * Tests of where the keyboard focus goes when a part of the starmap page follows what the member did
 * there (REQ-MAP-028): a second Enter does nothing, and a part that becomes empty hands the focus on.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';
import { miniDocument } from './mini-dom.mjs';

const source = flattenModule(
    [
        'starmap/starmap-list.js',
        'starmap/starmap-measure-panel.js',
        'starmap/starmap-measure-conditions.js',
        'starmap/starmap-message.js',
        'starmap/starmap-notes.js',
        'starmap/starmap-model.js',
    ],
    {
        ...UI_STUBS,
        '/js/kernel/krt-searchable-select.js': 'const krtSearchableSelect = () => {};',
    },
);
globalThis.window = globalThis;
/** What the page listens to on its window. */
const heard = {};
globalThis.addEventListener = (type, hear) => (heard[type] = hear);
globalThis.HTMLSelectElement = class {};
globalThis.Node = class {
    static [Symbol.hasInstance](value) {
        return value !== null && typeof value === 'object';
    }
};
globalThis.krtMapI18n = new Proxy({}, { get: (_target, key) => String(key) });
globalThis.krtI18nText = (value) => value;
const {
    MapMessage,
    MeasuringConditions,
    renderMeasurement,
    renderNotes,
    renderPlaceList,
    StarmapModel,
    updateRegion,
} = vm.runInThisContext(
    `(() => { ${source}\nreturn { MapMessage, MeasuringConditions, renderMeasurement, renderNotes,
        renderPlaceList, StarmapModel, updateRegion }; })()`,
);

/** Builds a page of a region and the parts beside it. */
function pageOf(...beside) {
    const page = miniDocument(
        `<div id="region"></div>${beside.map((id) => `<div id="${id}" tabindex="0"></div>`).join('')}`,
    );
    globalThis.document = page;
    return { page, region: page.getElementById('region') };
}

test('taking a point out leaves the next one that is gone alone', () => {
    const { page, region } = pageOf();
    const show = (...ids) => {
        const points = ids.map((id) => ({
            id,
            letter: id,
            name: id,
            state: 'bc'.includes(id) ? 'missing' : 'known',
        }));
        const view = {
            points,
            sections: [],
            total: null,
            drive: null,
            state: 'rest',
            reason: null,
        };
        updateRegion(region, renderMeasurement(view, { hint: null, body: null, flight: null }));
    };
    show('a', 'b', 'c', 'd');
    page.querySelector('[data-measure-remove="1"]').focus();
    show('a', 'c', 'd');
    assert.equal(page.activeElement, region, 'not on the button that takes out another one');
    page.querySelector('[data-measure-remove="1"]').focus();
    show('a', 'c', 'd', 'e');
    assert.equal(page.activeElement.dataset.measureRemove, '1', 'the same one keeps it');
});

test('entering a level does not stand on the row of its details', () => {
    const { page, region } = pageOf();
    const model = new StarmapModel();
    model.setOverview({ systems: [{ id: 'sun', name: 'sun', counts: [] }], connections: [] });
    const place = { drawn: true, shownAtFirst: true, position: { x: 1, y: 1, z: 0 } };
    model.setSystem({
        id: 'sun',
        checksum: 'a',
        tones: {},
        objects: [
            { ...place, id: 'planet', name: 'planet', kind: 'CELESTIAL_BODY', body: 'PLANET' },
            { ...place, id: 'town', name: 'town', kind: 'LANDING_ZONE', bodyId: 'planet' },
        ],
    });
    const show = (focus, selected = null) =>
        renderPlaceList(region, {
            model,
            focus,
            selected,
            search: null,
            offers: null,
            loading: 'ready',
        });
    const row = (id) => page.querySelector(`[data-map-id="${id}"]`);
    for (const [from, id] of [
        [null, 'sun'],
        ['sun', 'planet'],
    ]) {
        show(from);
        row(id).focus();
        show(id);
        assert.ok(row(id), `${id} has a row for its details`);
        assert.equal(page.activeElement, region, `${id}: Enter would open them`);
    }
    row('planet').focus();
    show('planet', 'planet');
    assert.equal(page.activeElement, row('planet'), 'opening the details keeps the row');
});

test('taking a step back on the map hands the focus to the map', () => {
    const { page, region } = pageOf('map');
    const map = page.getElementById('map');
    const message = new MapMessage(region, map);
    let undone = 0;
    message.show('done', () => {
        undone += 1;
    });
    page.querySelector('[data-map-undo]').focus();
    page.activeElement.click();
    assert.equal(undone, 1);
    assert.equal(page.activeElement, map);
    message.show('done');
    page.getElementById('region').blur?.();
    message.clear();
    assert.equal(page.activeElement, map, 'a message without the focus moves none');
});

test('a pressed button takes back what its message tells, not what came after it', async () => {
    const { page, region } = pageOf('map');
    const message = new MapMessage(region, page.getElementById('map'));
    const undone = [];
    message.show('first', () => undone.push('first'));
    const target = page.querySelector('[data-map-undo]');
    heard.pointerdown({ isPrimary: true, button: 0, target });
    message.show('second', () => undone.push('second'));
    assert.match(region.textContent, /first/);
    heard.pointerup({ isPrimary: true });
    heard.click({ target });
    target.click();
    await new Promise((resolve) => setTimeout(resolve));
    assert.deepEqual(undone, ['first']);
});

test('the area of the map takes a focus, and the next Tab leads to the map', () => {
    const template = readFileSync(
        new URL('../src/main/resources/templates/starmap/starmap.html', import.meta.url),
        'utf8',
    );
    const [, area, rest] = template.match(/<section ([^>]*id="starmap-stage"[^>]*)>([^]*)/);
    assert.match(area, /tabindex="-1"/);
    assert.match(area, /th:aria-label="#\{starmap\.page\.map\}"/, 'it says what it is');
    const [first] = rest.match(/<(?:a|button|input|select)\b[^>]*>|<[^>]*tabindex="0"[^>]*>/);
    assert.match(first, /id="starmap-canvas"/);
});

test('trying a system again hands the focus to the map', () => {
    const { page, region } = pageOf('map', 'status');
    const map = page.getElementById('map');
    const regions = { status: page.getElementById('status'), alerts: region, map };
    const model = { systems: new Map() };
    const loader = (state) => ({ overview: state, in: () => [] });
    renderNotes(regions, loader('failed'), model, []);
    page.querySelector('[data-map-retry]').focus();
    renderNotes(regions, loader('loading'), model, []);
    assert.equal(page.activeElement, map);
});

test('reading the ships again hands the focus to the next control', () => {
    const { page, region } = pageOf('avoid', 'hint', 'drive');
    const avoid = page.getElementById('avoid');
    const shown = {
        fields: {
            driveField: page.getElementById('drive'),
            drive: page.getElementById('drive'),
            note: region,
            avoid,
            avoidHint: page.getElementById('hint'),
        },
        ports: {
            choice: { avoid: false },
            readAvoided: () => ({ connections: [], starSystemIds: [] }),
        },
        drives: null,
        lost: 'ships',
        noteMarkup: MeasuringConditions.prototype.noteMarkup,
    };
    const render = () => MeasuringConditions.prototype.render.call(shown);
    render();
    page.querySelector('[data-measure-reload]').focus();
    shown.lost = null;
    render();
    assert.equal(page.activeElement, avoid);
});
