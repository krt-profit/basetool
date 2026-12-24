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
 * Tests of the generated surfaces of the starmap's bodies (REQ-MAP-029): the same body always looks
 * the same, every type has its pattern in the four colours of its tokens, and each surface is painted
 * once and one per frame.
 */

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const PALETTE = [
    [40, 40, 40],
    [80, 80, 80],
    [120, 120, 120],
    [200, 160, 100],
];
const SIZE = 48;
const SURFACES = ['rock', 'ice', 'desert', 'gas', 'city', 'temperate', 'volcanic', 'star'];

/** What waits for the next frame. */
const frames = [];
globalThis.window = {
    requestAnimationFrame: (run) => frames.push(run),
    getComputedStyle: () => ({ getPropertyValue: (name) => ` #${tokens.get(name)}` }),
};
globalThis.ImageData = class {
    constructor(data, width) {
        Object.assign(this, { data, width });
    }
};

/** The colour tokens of the app. */
const css = readFileSync(
    new URL('../src/main/resources/static/css/kernel/styles.css', import.meta.url),
    'utf8',
);
const tokens = new Map(
    [...css.matchAll(/(--[\w-]+): #([0-9a-f]{6});/g)].map(([, name, hex]) => [name, hex]),
);

/** An element that keeps what is put into it. */
class FakeElement {
    constructor(name) {
        this.name = name;
        this.children = [];
        this.innerHTML = '';
        this.namespaceURI = 'svg';
    }

    append(child) {
        this.children.push(child);
    }

    getContext() {
        return { putImageData: (image) => (this.image = image) };
    }

    toDataURL() {
        return `data:painted-${this.width}-${this.image.width}`;
    }
}
globalThis.document = {
    documentElement: new FakeElement('html'),
    createElement: (name) => new FakeElement(name),
    createElementNS: (_namespace, name) => new FakeElement(name),
};

const { SurfacePainter, paletteOf, paintDisc, seedOf, surfaceKey, surfaceSteps } =
    vm.runInThisContext(`(() => { ${flattenModule(['starmap/starmap-painter.js'])}
return { SurfacePainter, paletteOf, paintDisc, seedOf, surfaceKey, surfaceSteps }; })()`);

/** Paints a body in the test colours. */
const paint = (surface, id = 'hurston') => paintDisc({ id, surface }, PALETTE, SIZE);

/** Reads a pixel. */
const pixel = (pixels, column, row) => [
    ...pixels.slice((row * SIZE + column) * 4, (row * SIZE + column) * 4 + 4),
];

{
    assert.deepEqual(paint('ice'), paint('ice'), 'a body always looks the same');
    assert.notDeepEqual(paint('ice'), paint('ice', 'arial'), 'two bodies look different');
    assert.notEqual(seedOf('hurston'), seedOf('hurstom'));
    const looks = new Set(SURFACES.map((surface) => paint(surface).join()));
    assert.equal(looks.size, SURFACES.length - 1, 'rock and ice share the plain pattern');
}

{
    const disc = paint('gas');
    assert.deepEqual(pixel(disc, 0, 0), [0, 0, 0, 0], 'outside the disc it is transparent');
    assert.equal(pixel(disc, SIZE / 2, SIZE / 2)[3], 255);
    const most = Math.max(...disc.filter((_, index) => index % 4 === 0));
    assert.ok(most <= Math.ceil(200 * 0.62), 'a planet is dimmed below its symbols and names');
    assert.equal(Math.max(...paint('star').filter((_, i) => i % 4 === 0)), 200, 'a star is not');
}

for (const surface of SURFACES) {
    const stepAt = surfaceSteps(surface, seedOf('arccorp'));
    const steps = new Set();
    for (let i = 0; i < 4000; i++) {
        const z = 1 - (2 * (i + 0.5)) / 4000;
        const around = Math.sqrt(1 - z * z);
        steps.add(stepAt(Math.cos(i * 2.4) * around, Math.sin(i * 2.4) * around, z));
    }
    assert.deepEqual([...steps].sort(), [0, 1, 2, 3], `${surface} uses its four colours`);
    for (const step of [1, 2, 3, 4]) {
        assert.ok(tokens.has(`--krt-body-${surface}-${step}`), `${surface} has its colour ${step}`);
    }
}

{
    const hex = tokens.get('--krt-body-gas-1');
    assert.deepEqual(paletteOf('gas')[0], [
        parseInt(hex.slice(0, 2), 16),
        parseInt(hex.slice(2, 4), 16),
        parseInt(hex.slice(4), 16),
    ]);
    const light = (name) =>
        [0, 2, 4]
            .map((at) => parseInt(tokens.get(name).slice(at, at + 2), 16) / 255)
            .map((value) => (value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4))
            .reduce((sum, value, index) => sum + value * [0.2126, 0.7152, 0.0722][index], 0);
    const contrast = (light('--color-gray-2-text') + 0.05) / (light('--color-canvas') + 0.05);
    assert.ok(contrast >= 3, `the edge of a body reaches 3 : 1, not ${contrast}`);
}

{
    const defs = new FakeElement('defs');
    const painter = new SurfacePainter(defs);
    const planet = { id: 'hurston', surface: 'desert', r: 40 };
    const moon = { id: 'arial', surface: 'rock', r: 30 };
    const small = { id: 'ita', surface: 'ice', r: 25 };
    const place = { id: 'lorville', surface: null, r: 60 };
    painter.provide([planet, moon, small, place]);
    painter.provide([planet, moon]);
    assert.equal(frames.length, 1);
    frames.shift()();
    assert.equal(defs.children.length, 1, 'one surface per frame');
    while (frames.length > 0) frames.shift()();
    assert.deepEqual(
        defs.children.map(({ innerHTML }) => /id="([^"]*)"/.exec(String(innerHTML))[1]),
        [surfaceKey(planet), surfaceKey(moon)],
        'only bodies shown large are painted, each once',
    );
    assert.match(String(defs.children[0].innerHTML), /href="data:painted-320-320"/);
    painter.provide([{ ...planet, surface: 'gas' }]);
    frames.shift()();
    assert.equal(defs.children.length, 3, 'a changed type is painted anew');
}

console.log('starmap surfaces: all checks passed');
