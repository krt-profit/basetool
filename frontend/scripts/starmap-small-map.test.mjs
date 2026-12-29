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

/** Tests of the drawing of a star system in a small field of another page (REQ-TRADE-195). */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';
import { PYRO } from './starmap-figures.mjs';

const METRES = 1000;

/** Turns a figure into an object of an answer. */
const toDto = ([name, what, x, y, z]) => {
    const isBody = ['STAR', 'PLANET', 'MOON'].includes(what);
    return {
        id: name,
        name,
        kind: isBody ? 'CELESTIAL_BODY' : what,
        body: isBody ? what : null,
        position: { x: x * METRES, y: y * METRES, z: z * METRES },
        drawn: true,
        shownAtFirst: true,
    };
};

const SYSTEMS = {
    pyro: PYRO.map(toDto),
    stanton: [toDto(['Stanton', 'STAR', 0, 0, 0]), toDto(['Port', 'STATION', 9e6, 0, 0])],
    nyx: [toDto(['Nyx', 'STAR', 0, 0, 0]), toDto(['Rock', 'STATION', 9e6, 0, 0])],
};

/** Loads the module with a backend that counts its reads. */
function load({ fails = () => false } = {}) {
    const asked = [];
    const answerOf = (url) => {
        if (url.endsWith('/overview')) {
            return {
                systems: Object.keys(SYSTEMS).map((id) => ({ id, name: id, counts: [] })),
                connections: [],
            };
        }
        const id = url.split('/').at(-1);
        return { id, checksum: 'a', tones: {}, objects: SYSTEMS[id] };
    };
    globalThis.window = {
        krtMapI18n: {},
        krtI18nText: (value, key) => {
            throw new Error(`${key} is no text of another page`);
        },
        krtFetch: {
            getJson: async (url) => {
                asked.push(url);
                if (fails()) throw new Error('read');
                return answerOf(url);
            },
        },
    };
    vm.runInThisContext(
        bundleModule('starmap/starmap-small-map.js', {
            '/js/kernel/krt-small-map.js':
                'export const offerSmallMap = (map) => (window.smallMap = map);',
            '/js/kernel/krt-fetch.js': 'export const krtFetch = window.krtFetch;',
            '/js/kernel/krt-html.js': `export const krtHtml = (parts, ...values) => ({
                text: parts.reduce((all, part, at) => all + show(values[at - 1]) + part),
            });
            const show = (value) => Array.isArray(value) ? value.map(show).join('')
                : value?.text ?? (value === false || value == null ? '' : String(value));
            krtHtml.set = (element, markup) => { element.markup = markup.text; };`,
        }),
    );
    return { ...globalThis.window.smallMap, asked };
}

/** Builds a field of a size with the name of its star system at the bottom left. */
function fieldOf(width, height) {
    const attributes = {};
    return {
        drawing: {
            clientWidth: width,
            clientHeight: height,
            markup: '',
            attributes,
            setAttribute: (name, value) => (attributes[name] = value),
            getBoundingClientRect: () => ({ left: 0, top: 0, right: width, bottom: height }),
            querySelectorAll: () => [],
        },
        name: {
            getBoundingClientRect: () => ({
                left: 8,
                top: height - 28,
                right: 60,
                bottom: height - 8,
            }),
        },
    };
}

const DATA = {
    paths: [{ points: ['Port', 'Stanton Gateway', 'Checkmate'], state: 'planned', look: 'route' }],
    badges: [
        { on: 'Port', text: '1', state: 'planned', look: 'route' },
        { on: 'Checkmate', text: '2', state: 'planned', look: 'route' },
    ],
    single: ['Port', 'Checkmate', 'Stanton Gateway'],
};

test('only the systems of the route are read, and each of them once', async () => {
    const { read, asked } = load();
    const wanted = { names: new Set(['pyro', 'stanton']), objects: ['Stanton Gateway'] };
    await read(wanted);
    await read(wanted);

    assert.deepEqual(asked, [
        '/starmap/overview',
        '/starmap/systems/pyro',
        '/starmap/systems/stanton',
    ]);
});

test('the other systems are read when an object lies in none of those', async () => {
    const { read, asked } = load();
    const model = await read({ names: new Set(['pyro']), objects: ['Rock'] });

    assert.equal(asked.length, 4);
    assert.equal(model.objects.get('Rock').systemId, 'nyx');
});

test('a failed read is tried again', async () => {
    let failing = true;
    const { read } = load({ fails: () => failing });
    const wanted = { names: new Set(['pyro']), objects: [] };
    await assert.rejects(read(wanted));
    failing = false;
    assert.ok((await read(wanted)).objects.has('Checkmate'));
});

test('a system is drawn with its way and stops, but without anything to press', async () => {
    const { read, draw } = load();
    const model = await read({ names: new Set(['pyro', 'stanton']), objects: [] });
    for (const [width, height] of [
        [400, 190],
        [310, 130],
    ]) {
        const { drawing, name } = fieldOf(width, height);
        assert.equal(draw(drawing, { model, system: 'pyro', data: DATA, name }), true);

        const [, , drawnWidth, drawnHeight] = drawing.attributes.viewBox.split(' ').map(Number);
        assert.ok(Math.abs(drawnWidth / drawnHeight - width / height) < 0.001);
        for (const [, x, y] of drawing.markup.matchAll(
            /<g class="map-marker" transform="translate\((\S+) (\S+)\)">/g,
        )) {
            assert.ok(x > 11 && x < drawnWidth - 11 && y > 8 && y < drawnHeight - 8, `${x} ${y}`);
        }
        assert.match(drawing.markup, /map-path__line/);
        assert.match(drawing.markup, /map-badge__text[^>]*>2</);
        assert.doesNotMatch(drawing.markup, /map-badge__text[^>]*>1</);
        assert.doesNotMatch(drawing.markup, /tabindex|role=|map-exit|url\(/);
    }
});

test('a field without room is not drawn', async () => {
    const { read, draw } = load();
    const model = await read({ names: new Set(['pyro']), objects: [] });
    const { drawing, name } = fieldOf(0, 0);

    assert.equal(draw(drawing, { model, system: 'pyro', data: DATA, name }), false);
    assert.equal(drawing.markup, '');
});
