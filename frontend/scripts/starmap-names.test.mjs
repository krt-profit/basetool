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
 * Tests of the names on crowded levels (REQ-MAP-012) with the figures of an export: at every size of the
 * map a name lies on no other name, marker, body or button, and starts beyond the outermost ring.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';
import { AROUND_HURSTON, HURSTON_RADIUS, PYRO } from './starmap-figures.mjs';

globalThis.window = {
    krtMapI18n: new Proxy({}, { get: (_target, key) => String(key) }),
    krtI18nText: (value) => value,
};
const source = flattenModule([
    'starmap/starmap-view-top.js',
    'starmap/starmap-view-schema.js',
    'starmap/starmap-view-globe.js',
    'starmap/starmap-scene.js',
    'starmap/starmap-svg.js',
    'starmap/starmap-layers.js',
]);
const {
    StarmapModel,
    TopView,
    SchemaView,
    GlobeView,
    composeScene,
    sceneMarkup,
    LayerRegistry,
    overlap,
} = vm.runInThisContext(`(() => { ${source}
return { StarmapModel, TopView, SchemaView, GlobeView, composeScene, sceneMarkup, LayerRegistry,
    overlap }; })()`);

const METRES = 1000;
const HURSTON = 'Hurston';
const NOTHING = { selected: null, cursor: null };

/** Turns a figure into an object of an answer. */
function toDto([name, what, x, y, z], bodyId = null) {
    const isBody = ['STAR', 'PLANET', 'MOON'].includes(what);
    return {
        id: name,
        name,
        kind: isBody ? 'CELESTIAL_BODY' : what,
        body: isBody ? what : null,
        position: { x: x * METRES, y: y * METRES, z: z * METRES },
        bodyId,
        drawn: true,
        shownAtFirst: true,
    };
}

/** Builds a model of one star system. */
function modelOf(id, objects) {
    const model = new StarmapModel();
    model.setOverview({ systems: [{ id, name: id, counts: [] }], connections: [] });
    model.setSystem({ id, checksum: 'a', tones: {}, objects });
    return model;
}

const pyro = modelOf(
    'pyro',
    PYRO.map((figure) => toDto(figure)),
);
const quietPyro = modelOf(
    'pyro',
    PYRO.filter(([, what]) => what !== 'STATION' && what !== 'GATEWAY').map((figure) =>
        toDto(figure),
    ),
);
const hurston = modelOf('stanton', [
    { ...toDto([HURSTON, 'PLANET', 0, 0, 0]), radius: HURSTON_RADIUS * METRES },
    ...AROUND_HURSTON.map((figure) => toDto(figure, HURSTON)),
]);

/** Draws a level. */
function draw(view, model, focus, size, chosen = NOTHING) {
    const over = { layers: new LayerRegistry().collect(model), model };
    return composeScene(view.frame(model, focus, size), size, chosen, over);
}

/** The buttons over the map: its menus in rows at the top left, and four in a column at the lower right. */
function buttonsOf(width, height, rows) {
    return [...rows, [width - 56, height - 212, width - 12, height - 12]];
}

const ONE_ROW = [
    [12, 12, 153, 56],
    [161, 12, 258, 56],
    [266, 12, 373, 56],
];
const TWO_ROWS = [...ONE_ROW.slice(0, 2), [12, 72, 119, 116]];

/** The map area as the page has it in some windows. */
const SIZES = Object.entries({
    '375x812': { width: 375, height: 301, touch: true, rows: TWO_ROWS },
    '844x390': { width: 464, height: 242, touch: true, rows: ONE_ROW },
    '1024x768': { width: 644, height: 583, touch: false, rows: ONE_ROW, roomy: true },
    '1280x420': { width: 980, height: 242, touch: false, rows: ONE_ROW },
    '1280x800': { width: 980, height: 615, touch: false, rows: ONE_ROW, roomy: true },
}).map(([window, { rows, roomy = false, ...area }]) => ({
    window,
    roomy,
    size: { ...area, covered: buttonsOf(area.width, area.height, rows) },
}));

/** The width of each name in the typeface as a multiple of its font size. */
const WIDTHS = new Map([...PYRO, ...AROUND_HURSTON].map(([name, , , , , width]) => [name, width]));

/** The room of the number after a name, two digits and the gap before them, in pixels. */
const COUNT = 20;

/** The box the letters of a name take, by the metrics of the typeface. */
function letters({ x, y, anchor, text, count, body }) {
    const size = body ? 12.8 : 11.2;
    const width = WIDTHS.get(text) * size + (count === null ? 0 : COUNT);
    const left = x - { start: 0, middle: width / 2, end: width }[anchor];
    return [left, y - size / 2, left + width, y + size / 2];
}

/** Widens a box to both sides. */
const widened = ([left, top, right, bottom], by) => [left - by, top, right + by, bottom];

/** Checks that every name keeps clear of the other names, the markers and the buttons. */
function assertNamesStandFree({ nodes, labels }, { covered }, at) {
    labels.forEach((label, index) => {
        const box = widened(letters(label), 2);
        for (const other of labels.slice(index + 1)) {
            assert.equal(overlap(box, letters(other)), 0, `${at}: ${label.text} on ${other.text}`);
        }
        for (const { id, own, x, y, r, type } of nodes) {
            if (own) continue;
            const over = overlap(letters(label), [x - r, y - r, x + r, y + r]);
            assert.equal(over, 0, `${at}: ${label.text} on ${type} ${id}`);
        }
        for (const button of covered) {
            assert.equal(overlap(letters(label), button), 0, `${at}: ${label.text} on a button`);
        }
    });
}

for (const { window, size, roomy } of SIZES) {
    for (const [name, View] of Object.entries({ TopView, GlobeView })) {
        for (const [model, focus, chosen] of [
            [pyro, 'pyro', [null, 'Bloom', 'Pyro I', 'Pyro']],
            [quietPyro, 'pyro', [null, 'Bloom', 'Pyro I', 'Pyro']],
            [hurston, HURSTON, [null, 'Lorville', 'HDMS-Edmond', 'Arial']],
        ]) {
            for (const [id, cursor] of chosen.flatMap((one) => [
                [one, null],
                [one, one],
            ])) {
                const scene = draw(new View(), model, focus, size, { selected: id, cursor });
                const at = `${window}, ${name}, ${focus}, ${id}, ${cursor}, ${model.objects.size} objects`;
                assertNamesStandFree(scene, size, at);
                const named = new Set(scene.labels.map((label) => label.id));
                assert.ok(id === null || named.has(id), `${at}: the chosen one has its name`);
                if (!roomy || name === 'GlobeView') continue;
                const unnamed = scene.nodes.filter(
                    (node) =>
                        !node.own &&
                        node.type !== 'place' &&
                        node.type !== 'group' &&
                        !named.has(node.id),
                );
                assert.deepEqual(
                    unnamed.map((node) => node.id),
                    [],
                    `${at}: a tall map has room for the names of all bodies`,
                );
            }
        }
    }
}
/** The outermost circle the drawing puts around the chosen body, its stroke included. */
function drawnRadius(scene) {
    const [mark] = /<g class="map-marker[^"]*is-cursor".*?map-marker__cursor[^>]*>/s.exec(
        String(sceneMarkup(scene)),
    );
    const [, r] = /map-marker__cursor"[^>]* r="([\d.]+)"/.exec(mark);
    return Number(r) + 1;
}

for (const [name, View] of Object.entries({ SchemaView, TopView, GlobeView })) {
    for (const id of ['Terminus', 'Pyro', 'Stanton Gateway']) {
        const { size } = SIZES.at(-1);
        const scene = draw(new View(), pyro, 'pyro', size, { selected: id, cursor: id });
        const [node, label] = [scene.nodes, scene.labels].map((all) =>
            all.find((entry) => entry.id === id),
        );
        const reach = Math.abs(label.x - node.x) || Math.abs(label.y - node.y);
        assert.ok(
            reach >= drawnRadius(scene) + 5 - 1e-6,
            `${name}: ${id} starts ${reach} px from its middle`,
        );
    }
}
