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
 * Tests of the drawing core of the starmap (REQ-MAP-011, REQ-MAP-012, REQ-MAP-026, REQ-MAP-029): the
 * compressed layout, the overview's jump connections, groups and markers pushed aside, the names,
 * the zoom of the view *Aufsicht*, and the SVG it becomes.
 */

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const TEXTS = new Proxy({}, { get: (_target, key) => `${String(key)}{0}` });

const source = flattenModule([
    'starmap/starmap-view-top.js',
    'starmap/starmap-view-schema.js',
    'starmap/starmap-view-globe.js',
    'starmap/starmap-scene.js',
    'starmap/starmap-svg.js',
    'starmap/starmap-layers.js',
    'starmap/starmap-starfield.js',
    'starmap/starmap-rows.js',
]);
globalThis.window = { krtMapI18n: TEXTS, krtI18nText: (value) => value };
const {
    StarmapModel,
    TopView,
    SchemaView,
    GlobeView,
    layOutLevel,
    composeScene,
    shownIn,
    nodeAt,
    pushApart,
    sceneMarkup,
    symbolOf,
    LayerRegistry,
    joinBadges,
    scatterStars,
    starfieldMarkup,
    placeLabels,
    freeRoom,
    hiddenArea,
    overlap,
    rowSymbol,
} = vm.runInThisContext(`(() => { ${source}
return { StarmapModel, TopView, SchemaView, GlobeView, layOutLevel, composeScene, shownIn, nodeAt, pushApart, sceneMarkup,
    symbolOf, LayerRegistry, joinBadges, scatterStars, starfieldMarkup, placeLabels, freeRoom, hiddenArea, overlap, rowSymbol }; })()`);

/** Composes a scene, without layers unless some are given. */
function compose(frame, size, chosen, model = new StarmapModel(), layers = undefined) {
    const over = { layers: layers ?? new LayerRegistry().collect(model), model };
    return composeScene(frame, size, chosen, over);
}

const KM = 1000;
const MOUSE = { width: 1000, height: 800, touch: false };
const PHONE = { width: 360, height: 300, touch: true };
const NOTHING = { selected: null, cursor: null };

/** Compares two numbers with a tolerance. */
function near(actual, expected, message) {
    assert.ok(Math.abs(actual - expected) < 1e-6, `${message ?? ''} ${actual} is not ${expected}`);
}

/** One object of an answer at a position in kilometres. */
function object(id, kind, [x, y, z], extra = {}) {
    return {
        id,
        name: id,
        kind,
        position: { x: x * KM, y: y * KM, z: z * KM },
        drawn: true,
        shownAtFirst: true,
        ...extra,
    };
}

/** Builds a model of one system with the given objects. */
function model(objects, connections = []) {
    const under = new StarmapModel();
    under.setOverview({
        systems: ['nyx', 'pyro', 'stanton'].map((id) => ({
            id,
            name: id,
            counts: [{ kind: 'OUTPOST', count: 2, shownAtFirst: 2 }],
        })),
        connections,
    });
    under.setSystem({ id: 'stanton', checksum: 'a', tones: { hurston: 'hurston' }, objects });
    return under;
}

const HURSTON = object('hurston', 'CELESTIAL_BODY', [12_850_457, 0, 0], {
    body: 'PLANET',
    surfaceType: 'DESERT',
    radius: 1000 * KM,
});

/** Places something at an offset from Hurston, in kilometres. */
function onHurston(id, kind, [x, y, z], extra = {}) {
    return object(id, kind, [12_850_457 + x, y, z], { bodyId: 'hurston', ...extra });
}

/** Finds a laid object by its name. */
const laidAt = (level, id) => level.objects.find((entry) => entry.object.id === id);

{
    const system = model([
        object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
        HURSTON,
        object('far', 'STATION', [0, -40_000_000, 0], { shownAtFirst: false }),
    ]);
    const level = layOutLevel(system, 'stanton');
    assert.equal(level.radius, 0);
    assert.deepEqual(laidAt(level, 'sun').at, [0, 0, 0]);
    near(laidAt(level, 'hurston').at[0], (12_850_457 / 40_000_000) ** 0.6);
    assert.equal(laidAt(level, 'far'), undefined, 'a kind switched off is not shown');
}

{
    const level = layOutLevel(
        model([
            HURSTON,
            onHurston('ground', 'OUTPOST', [0, 0, 1000.2]),
            onHurston('low', 'STATION', [0, 1099, 0]),
            onHurston('orbit', 'STATION', [0, 1101, 0]),
            onHurston('edge', 'LAGRANGE_POINT', [-51_000, 0, 0]),
        ]),
        'hurston',
    );
    near(level.radius, 0.62, 'a planet without moons');
    assert.equal(laidAt(level, 'low').surface, true, 'below 100 km a place stands on the ground');
    assert.equal(laidAt(level, 'orbit').surface, false);
    near(Math.hypot(...laidAt(level, 'ground').at), level.radius);
    assert.ok(Math.hypot(...laidAt(level, 'orbit').at) > level.radius * 1.14);
    near(laidAt(level, 'edge').at[0], -1, 'the farthest object lies at the edge');
    assert.equal(level.objects[0].object.id, 'hurston', 'the own body comes first');
    const withMoon = layOutLevel(
        model([HURSTON, onHurston('arial', 'CELESTIAL_BODY', [50_000, 0, 0], { body: 'MOON' })]),
        'hurston',
    );
    near(withMoon.radius, 0.36, 'moons take room from their planet');
}

{
    const under = model(
        [HURSTON],
        [
            { firstSystemId: 'pyro', secondSystemId: 'stanton' },
            { firstSystemId: 'nyx', secondSystemId: 'pyro' },
        ],
    );
    const scene = compose(new TopView().frame(under, null, MOUSE), MOUSE, NOTHING);
    assert.deepEqual([...shownIn(scene)], ['nyx', 'pyro', 'stanton']);
    assert.equal(scene.lines.length, 2, 'one line per jump connection');
    assert.ok(scene.lines.every(({ type }) => type === 'jump'));
    for (const node of scene.nodes) {
        assert.ok(node.x - node.r > 0 && node.x + node.r < MOUSE.width);
        assert.ok(node.y - node.r > 0 && node.y + node.r < MOUSE.height);
    }
    const [nyx, pyro, stanton] = scene.nodes;
    for (const [a, b] of [
        [nyx, pyro],
        [pyro, stanton],
        [stanton, nyx],
    ]) {
        assert.ok(Math.hypot(a.x - b.x, a.y - b.y) > a.r + b.r, 'no two systems overlap');
    }
    assert.equal(stanton.planets.length, 1);
    assert.equal(pyro.planets.length, 0, 'a system still loading shows no planet');
}

/** A planet with 72 places close together, as Hurston has them. */
const CROWDED = [
    HURSTON,
    onHurston('lorville', 'LANDING_ZONE', [30, 20, 1000]),
    onHurston('teasa', 'LANDING_ZONE', [31, 21, 1000]),
    onHurston('everus', 'STATION', [400, 300, 1200]),
    ...Array.from({ length: 69 }, (_, index) => {
        const angle = index * 2.4;
        const flat = 1000 * Math.sqrt((index + 0.5) / 69);
        return onHurston(`outpost-${index}`, 'OUTPOST', [
            flat * Math.cos(angle),
            flat * Math.sin(angle),
            Math.sqrt(1000 ** 2 - flat ** 2) * (index % 2 ? -1 : 1),
        ]);
    }),
];

for (const size of [PHONE, MOUSE]) {
    const under = model(CROWDED);
    const view = new TopView();
    const scene = compose(view.frame(under, 'hurston', size), size, NOTHING);
    const shown = shownIn(scene);
    for (const { id } of CROWDED) assert.ok(shown.has(id), `${id} has a marker or a group`);
    const singles = scene.nodes.filter(({ type }) => type === 'place').map(({ id }) => id);
    for (const id of ['lorville', 'teasa', 'everus']) {
        assert.ok(singles.includes(id), `${id} is never grouped`);
        const chosen = { selected: id, cursor: null };
        const { labels } = compose(view.frame(under, 'hurston', size), size, chosen);
        assert.ok(
            labels.some((label) => label.id === id),
            `${id} shows its name when it is chosen`,
        );
    }
    assert.ok(
        scene.labels.some(({ id }) => id === 'everus'),
        'a station with room beside it shows its name',
    );
    const pair = ['lorville', 'teasa'].map((id) => scene.nodes.find((node) => node.id === id));
    assert.ok(Math.hypot(pair[0].x - pair[1].x, pair[0].y - pair[1].y) > 12);
    assert.ok(
        pair.some(({ from }) => from !== null),
        'a marker pushed aside keeps its true spot',
    );

    const group = scene.nodes.find(({ type }) => type === 'group');
    assert.ok(group, 'a crowded planet has groups');
    const chosen = compose(view.frame(under, 'hurston', size), size, {
        selected: group.members[1],
        cursor: null,
    });
    assert.ok(
        chosen.nodes.some(({ id, type }) => id === group.members[1] && type === 'place'),
        'the chosen place leaves its group',
    );
}

{
    const at = (id, type, x, y, extra = {}) => ({
        id,
        type,
        name: id,
        x,
        y,
        r: type === 'place' ? 11 : 20,
        own: false,
        kind: 'STATION',
        members: [],
        count: null,
        from: null,
        ...extra,
    });
    const apart = pushApart(
        [
            at('a', 'place', 100, 100),
            at('b', 'place', 100, 100),
            at('moon', 'moon', 200, 100),
            at('c', 'place', 205, 100),
        ],
        MOUSE,
    );
    const [a, b, moon, c] = apart;
    assert.ok(Math.hypot(a.x - b.x, a.y - b.y) > 23.9, 'two markers on one spot part');
    assert.deepEqual([moon.x, moon.y], [200, 100], 'a body stays where it is');
    assert.ok(Math.hypot(c.x - moon.x, c.y - moon.y) > 31.9);
    assert.deepEqual(c.from, [205, 100]);
    assert.equal(nodeAt(apart, 200, 110).id, 'moon');
    assert.equal(nodeAt(apart, c.x + 20, c.y).id, 'c', 'a tap within 22 pixels takes the marker');
    assert.equal(nodeAt(apart, c.x + 23, c.y), null);
    assert.equal(nodeAt([at('own', 'planet', 50, 50, { own: true })], 50, 50), null);
}

{
    const lagrange = model([
        object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
        ...Array.from({ length: 12 }, (_, index) =>
            object(`HUR-L${index % 5} Faithful Dream Station ${index}`, 'STATION', [
                1000 * Math.cos(index / 2),
                1000 * Math.sin(index / 2),
                0,
            ]),
        ),
    ]);
    const scene = compose(new TopView().frame(lagrange, 'stanton', PHONE), PHONE, NOTHING);
    assert.equal(scene.labels.length, 13, 'bodies and stations always show a name');
    assert.ok(
        scene.labels.some(({ text }) => /^HUR-L\d$/.test(text)),
        'a name without room is shortened',
    );
}

{
    const under = model([
        HURSTON,
        object('stray', 'OUTPOST', [0, 30_000_000, 0]),
        object('far', 'OUTPOST', [-30_000_000, 0, 0]),
    ]);
    const view = new TopView();
    const find = (id) => view.frame(under, 'stanton', MOUSE).nodes.find((node) => node.id === id);
    assert.ok(find('stray').y < 400, 'north lies up');
    const before = find('hurston');
    assert.equal(view.zoom(2, [before.x, before.y], MOUSE, 'stanton'), true);
    near(find('hurston').x, before.x, 'the point under the pointer stays');
    near(find('hurston').y, before.y);
    assert.equal(view.zoom(100, [500, 400], MOUSE, 'stanton'), true);
    assert.equal(view.scale, 24);
    assert.equal(view.zoom(2, [500, 400], MOUSE, 'stanton'), false, 'the view ends at 24 times');
    view.pan(-1e6, 0, MOUSE, 'stanton');
    near(view.centre.x, 1.05, 'the level cannot be lost');
    const shown = shownIn(compose(view.frame(under, 'stanton', MOUSE), MOUSE, NOTHING));
    assert.equal(shown.has('far'), false, 'what lies outside the map area is not on screen');
    assert.equal(view.zoom(0.0001, [0, 0], MOUSE, 'stanton'), true);
    assert.deepEqual([view.scale, view.centre], [1, { x: 0, y: 0 }]);
    assert.equal(view.zoom(0.5, [0, 0], MOUSE, 'stanton'), false);
    view.bringIntoView('hurston', under, 'stanton', MOUSE);
    near(find('hurston').x, 500);
    near(find('hurston').y, 400);
    assert.equal(view.scale, 3);
    view.reset();
    const whole = view.look();
    view.bringIntoView('nowhere', under, 'stanton', MOUSE);
    assert.deepEqual(view.look(), whole, 'an object that is not on the level moves nothing');
}

/** A layer that marks places with stock. */
const stockLayer = (sign, places) => ({
    id: sign,
    name: sign,
    order: 1,
    on: true,
    supply: () => ({ signs: places.map((on) => ({ on, sign })) }),
});

/** The boxes of the drawn stock marks. */
function markBoxes(scene) {
    const drawn = String(sceneMarkup(scene)).matchAll(
        /<use class="map-stock"[^>]*translate\((\S+) (\S+)\)" x="(\S+)" y="(\S+)" width="(\d+)" height="(\d+)"/g,
    );
    return [...drawn].map((found) => {
        const [x, y, left, top, width, height] = found.slice(1).map(Number);
        return [x + left, y + top, x + left + width, y + top + height];
    });
}

/** The box of a name as its placement counts it. */
function countedBox({ x, y, anchor, text, count, body }) {
    const size = body ? 12.8 : 11.2;
    const width = text.length * size * 0.56 + (count === null ? 0 : 24);
    const left = x - { start: 0, middle: width / 2, end: width }[anchor];
    return [left, y - size * 0.62, left + width, y + size * 0.62];
}

/** Checks that no stock mark lies on a name, on a marker it does not belong to or on another mark. */
function assertMarksStandFree(scene, message) {
    const marks = markBoxes(scene);
    marks.forEach((mark, index) => {
        for (const label of scene.labels) {
            assert.ok(overlap(mark, countedBox(label)) < 1, `${message}: ${label.text}`);
        }
        const touched = scene.nodes.filter(
            ({ own, x, y, r }) => !own && overlap(mark, [x - r, y - r, x + r, y + r]) > 1,
        );
        assert.ok(touched.length <= 1, `${message}: ${touched.map(({ id }) => id)}`);
        for (const other of marks.slice(index + 1)) {
            assert.ok(overlap(mark, other) < 32, `${message}: two marks lie on one spot`);
        }
    });
    return marks;
}

/** Hurston between two Lagrange points and a star, as the system view has them. */
const NEIGHBOURS = [
    object('Stanton', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
    HURSTON,
    onHurston('lorville', 'OUTPOST', [0, 0, 1000]),
    object('Crusader', 'CELESTIAL_BODY', [-19_148_528, -2_600_000, 0], { body: 'PLANET' }),
    object('orison', 'LANDING_ZONE', [-19_148_528, -2_600_000, 1], { bodyId: 'Crusader' }),
    object('ArcCorp', 'CELESTIAL_BODY', [18_587_664, -22_151_916, 0], { body: 'PLANET' }),
    object('area18', 'LANDING_ZONE', [18_587_664, -22_151_916, 1], { bodyId: 'ArcCorp' }),
    object('CRU L3', 'STATION', [16_000_000, 2_600_000, 0]),
    object('CRU L2', 'STATION', [-23_000_000, -3_000_000, 0]),
];

for (const [name, View] of Object.entries({ TopView, GlobeView, SchemaView })) {
    for (const size of [PHONE, { width: 600, height: 614, touch: false }, MOUSE]) {
        for (const [own, unit] of [
            [
                ['lorville', 'orison', 'CRU L3'],
                ['lorville', 'orison', 'area18'],
            ],
            [['area18'], []],
            [['hurston', 'orison'], []],
        ]) {
            const under = model(NEIGHBOURS);
            const layers = new LayerRegistry();
            layers.register(stockLayer('stock-own', own));
            layers.register(stockLayer('stock-unit', unit));
            for (const [focus, chosen] of [
                [null, NOTHING],
                ['stanton', NOTHING],
                ['stanton', { selected: 'CRU L3', cursor: null }],
                ['stanton', { selected: 'hurston', cursor: 'CRU L3' }],
                ['hurston', { selected: 'lorville', cursor: null }],
            ]) {
                const frame = new View().frame(under, focus, size);
                const scene = compose(frame, size, chosen, under, layers.collect(under));
                const at = `${name} ${size.width} ${focus} ${chosen.selected}`;
                assert.ok(assertMarksStandFree(scene, at).length > 0 || focus === 'hurston', at);
            }
        }
    }
}

{
    const layers = new LayerRegistry();
    layers.register(stockLayer('stock-own', ['lorville']));
    layers.register(stockLayer('stock-unit', ['lorville']));
    const under = model([
        HURSTON,
        onHurston('lorville', 'LANDING_ZONE', [0, 0, 1000]),
        ...['a', 'b'].map((id) => onHurston(id, 'OUTPOST', [65, 25, 990])),
    ]);
    const scene = compose(
        new TopView().frame(under, 'hurston', MOUSE),
        MOUSE,
        { selected: 'lorville', cursor: null },
        under,
        layers.collect(under),
    );
    assert.ok(
        scene.nodes.some(({ type }) => type === 'group'),
        'a group stands beside the chosen place',
    );
    assert.equal(assertMarksStandFree(scene, 'beside a group').length, 2);
}

/** The map area of a phone with its menus in one corner and its buttons in another. */
const BUTTONS = [
    [12, 12, 153, 56],
    [319, 90, 363, 290],
];
/** The button that wraps into a second row, and the chip of a filter below it. */
const SECOND_ROW = [[12, 72, 119, 116]];
const CHIP = [12, 128, 304, 172];
/** The box of some rows of filter chips below the buttons. */
const chipRows = (rows) => [12, 128, 304, 128 + 52 * rows - 8];
const COVERED = { width: 375, height: 300, touch: true, covered: BUTTONS };

/** The box a name takes on screen, as wide as the widest letters. */
function nameBox({ x, y, anchor, text, count }) {
    const width = text.length * 7.2 + (count === null ? 0 : 24);
    const left = x - { start: 0, middle: width / 2, end: width }[anchor];
    return [left, y - 8, left + width, y + 8];
}

{
    assert.deepEqual(freeRoom(MOUSE), { x: 500, y: 400, width: 1000, height: 800 });
    const over = { ...MOUSE, covered: [[100, 100, 200, 200]], chips: [[300, 100, 400, 200]] };
    for (const [box, hidden, where] of [
        [[500, 500, 540, 510], 0, 'in sight'],
        [[-10, 500, 30, 510], 100, 'over the edge'],
        [[190, 150, 230, 160], 100, 'under a button'],
        [[290, 150, 330, 160], 300, 'under a filter chip'],
    ]) {
        assert.equal(hiddenArea(over, box), hidden, `a name ${where}`);
    }
    assert.deepEqual(freeRoom(COVERED), { x: 159.5, y: 178, width: 319, height: 244 });
    assert.deepEqual(
        freeRoom({ ...COVERED, covered: [[0, 0, 0, 0]] }),
        freeRoom({ ...COVERED, covered: [] }),
        'hidden buttons cover nothing',
    );
    const under = model([
        object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
        HURSTON,
        ...['Aberdeen', 'Arial', 'Ita', 'Magda'].map((id, index) => {
            const angle = (index + 0.5) * (Math.PI / 2);
            return onHurston(
                id,
                'CELESTIAL_BODY',
                [90_000 * Math.cos(angle), 90_000 * Math.sin(angle), 0],
                { body: 'MOON', radius: 300 * KM },
            );
        }),
    ]);
    for (const [name, View] of Object.entries({ TopView, GlobeView, SchemaView })) {
        for (const [focus, buttons, chips] of [null, 'stanton', 'hurston'].flatMap((level) => [
            [level, BUTTONS, []],
            [level, [...BUTTONS, ...SECOND_ROW], []],
            [level, [...BUTTONS, ...SECOND_ROW], [CHIP]],
        ])) {
            const size = { ...COVERED, covered: buttons, chips };
            const scene = compose(new View().frame(under, focus, size), size, NOTHING);
            assert.ok(scene.nodes.length > 1);
            for (const button of [...buttons, ...chips]) {
                for (const { id, x, y, r } of scene.nodes) {
                    const reach = r / Math.SQRT2;
                    const box = [x - reach, y - reach, x + reach, y + reach];
                    assert.equal(overlap(box, button), 0, `${name}: a button covers ${id}`);
                }
                for (const label of scene.labels) {
                    assert.equal(overlap(nameBox(label), button), 0, `${name}: ${label.text}`);
                }
            }
        }
    }
    for (const [name, View] of Object.entries({ TopView, GlobeView, SchemaView })) {
        for (const height of [300, 667]) {
            for (const rows of [1, 3, 5]) {
                const covered = [...BUTTONS, ...SECOND_ROW];
                const size = { ...COVERED, height, covered, chips: [chipRows(rows)] };
                const at = `${name}, ${height} px, ${rows} rows of chips`;
                const { nodes } = compose(new View().frame(under, 'hurston', size), size, NOTHING);
                const shown = nodes.filter(
                    ({ x, y, r }) =>
                        x - r >= 0 &&
                        x + r <= size.width &&
                        y - r >= 0 &&
                        y + r <= height &&
                        covered.every((box) => overlap([x - r, y - r, x + r, y + r], box) === 0),
                );
                assert.ok(shown.length > 1, `${at}: only ${shown.map(({ id }) => id)}`);
                const own = nodes.find(({ id }) => id === 'hurston');
                assert.ok(own.r >= 10 && shown.includes(own), `${at}: the planet`);
            }
        }
    }
    const tree = new SchemaView().frame(under, 'hurston', COVERED);
    const names = tree.nodes.map(({ x }) => x + tree.nameWidth);
    assert.ok(Math.max(...names) < 319, 'the rows end before the buttons');

    const view = new TopView();
    view.bringIntoView('Arial', under, 'hurston', COVERED);
    const chosen = view.frame(under, 'hurston', COVERED).nodes.find(({ id }) => id === 'Arial');
    near(chosen.x, 159.5, 'a chosen object comes to the middle of the free part');
    near(chosen.y, 178);
}

{
    const symbolOfBody = (body) => String(rowSymbol({ id: 'a', symbol: 'body', body }));
    assert.match(
        symbolOfBody('STAR'),
        /map-body map-body--star/,
        'a star has its colour in a list',
    );
    assert.match(symbolOfBody('MOON'), /map-body--moon/);
    assert.doesNotMatch(symbolOfBody(null), /map-body--/);
}

/** A wide and a tall map area, where the overview scales both axes apart. */
const STRETCHED = [
    { width: 1600, height: 500, touch: false },
    { width: 360, height: 640, touch: true },
];

for (const size of STRETCHED) {
    const under = model([HURSTON, object('far', 'OUTPOST', [0, -30_000_000, 0])]);
    for (const [focus, ids] of [
        [null, ['nyx', 'pyro', 'stanton']],
        ['stanton', ['hurston', 'far']],
    ]) {
        for (const id of ids) {
            const view = new TopView();
            const find = () => view.frame(under, focus, size).nodes.find((node) => node.id === id);
            const { x, y } = find();
            while (view.zoom(1.3, [x, y], size, focus)) {
                near(find().x, x, `${id} stays under the pointer`);
                near(find().y, y, `${id} stays under the pointer`);
            }
            const held = find();
            view.pan(-40, 25, size, focus);
            near(find().x, held.x - 40, 'the level follows the finger');
            near(find().y, held.y + 25, 'the level follows the finger');
            view.reset();
            view.bringIntoView(id, under, focus, size);
            near(find().x, size.width / 2);
            near(find().y, size.height / 2);
        }
    }
}

{
    const under = model([
        HURSTON,
        onHurston('<b>Lorville</b>', 'LANDING_ZONE', [600, 0, 1000]),
        onHurston('everus', 'STATION', [-2000, 0, 0]),
    ]);
    const view = new TopView();
    const scene = compose(view.frame(under, 'hurston', MOUSE), MOUSE, {
        selected: 'everus',
        cursor: '<b>Lorville</b>',
    });
    const markup = String(sceneMarkup(scene));
    assert.match(markup, /&lt;b&gt;Lorville&lt;&#x2F;b&gt;/, 'a name is escaped');
    assert.doesNotMatch(markup, /style=/, 'the policy of the page allows no style attribute');
    assert.doesNotMatch(markup, /NaN|undefined|null/);
    assert.equal((markup.match(/map-marker is-selected/g) || []).length, 1);
    assert.equal((markup.match(/map-marker is-cursor/g) || []).length, 1);
    assert.match(markup, /map-body--planet" data-map-tone="hurston"/);
    assert.match(
        markup,
        /map-body__surface" r="[\d.]+" fill="url\(#starmap-surface-desert-hurston\)"/,
        'a body shown large carries its surface',
    );
    assert.match(markup, /map-body__ring/, 'a body shown large carries its ring');
    assert.match(markup, /href="#krt-map-landing"/);
    const overview = String(sceneMarkup(compose(view.frame(under, null, MOUSE), MOUSE, NOTHING)));
    assert.match(overview, /places2/, 'a system names the number of its places');
    assert.doesNotMatch(overview, /map-body__surface/, 'a small body stays a plain disc');
    under.setSystem({
        id: 'stanton',
        checksum: 'b',
        tones: {},
        objects: [
            object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
            { ...HURSTON, surfaceType: null },
            object('port', 'STATION', [1, 0, 0]),
        ],
    });
    assert.deepEqual(
        ['sun', 'hurston', 'port'].map((id) => under.objects.get(id).surface),
        ['star', 'rock', null],
        'a body without a type is drawn as rock',
    );
}

{
    const sprite = readFileSync(
        new URL(
            '../src/main/resources/templates/kernel/fragments/map-symbols.html',
            import.meta.url,
        ),
        'utf8',
    );
    const kinds = [
        'LANDING_ZONE',
        'GATEWAY',
        'STATION',
        'OUTPOST',
        'LAGRANGE_POINT',
        'ASTEROID_BASE',
        'INSTALLATION',
        'SPECIAL_SITE',
    ];
    const shapes = kinds.map((kind) => {
        const found = new RegExp(`<symbol id="krt-map-${symbolOf(kind)}"[^>]*>(.*?)</symbol>`).exec(
            sprite,
        );
        assert.ok(found, `${kind} has a symbol`);
        const colours = [...found[1].matchAll(/(?:fill|stroke)="([^"]*)"/g)].map(
            ([, value]) => value,
        );
        for (const colour of colours) {
            assert.match(
                colour,
                /^(currentColor|none|var\(--map-halo\))$/,
                'shape alone tells a kind',
            );
        }
        return [...found[1].matchAll(/ (?:d|cx|cy|r)="([^"]*)"/g)].map(([, value]) => value).join();
    });
    assert.equal(new Set(shapes).size, kinds.length, 'no two kinds share a shape');
}

/** A layer as a later feature brings one: a way, badges, signs, a list, and places it needs. */
const TEST_LAYER = {
    id: 'test',
    name: 'Test',
    order: 2,
    on: true,
    supply: () => ({
        paths: [
            {
                points: ['lorville', 'everus'],
                state: 'current',
                look: 'route',
                label: '4 min',
            },
        ],
        badges: [
            { on: 'lorville', text: '1', state: 'done', look: 'route' },
            { on: 'everus', text: '2', state: 'current', look: 'route' },
            { on: 'covered', text: '3', state: 'planned', look: 'route' },
        ],
        signs: [
            { on: 'everus', sign: 'stock-own' },
            { on: { from: 'lorville', to: 'everus' }, sign: 'ship' },
        ],
        list: { title: 'Way', rows: [{ id: 'everus', name: 'Everus', detail: '4 min' }] },
        single: ['ground'],
        front: ['lorville', 'everus'],
    }),
};

/** A planet with a landing zone, a station and three outposts on one spot. */
const LAYERED = [
    HURSTON,
    onHurston('lorville', 'LANDING_ZONE', [600, 0, 700]),
    onHurston('everus', 'STATION', [-2000, 0, 0]),
    onHurston('ground', 'OUTPOST', [0, -900, 100]),
    onHurston('twin', 'OUTPOST', [0, -900, 100]),
    onHurston('third', 'OUTPOST', [0, -900, 100]),
    onHurston('covered', 'INSTALLATION', [0, 0, 1000], { shownAtFirst: false }),
];

{
    const layers = new LayerRegistry();
    layers.register(TEST_LAYER);
    layers.register({ id: 'below', name: 'Below', order: 1, on: false, supply: () => ({}) });
    assert.throws(() => layers.register(TEST_LAYER), /layer test already/);
    assert.deepEqual(
        layers.layers.map(({ id }) => id),
        ['below', 'test'],
        'the layers lie in their order',
    );
    assert.deepEqual(
        layers.layers.map((layer) => layers.isOn(layer)),
        [false, true],
    );

    const under = model(LAYERED);
    const view = new TopView();
    const draw = (focus) =>
        compose(view.frame(under, focus, MOUSE), MOUSE, NOTHING, under, layers.collect(under));
    const scene = draw('hurston');
    const node = (id) => scene.nodes.find((one) => one.id === id);
    const { paths, badges, signs } = scene.overlay;
    const { points } = paths[0].runs[0];
    assert.deepEqual(points[0], [node('lorville').x, node('lorville').y]);
    assert.deepEqual(points.at(-1), [node('everus').x, node('everus').y]);
    assert.deepEqual(
        badges.map(({ text, state }) => [text, state]),
        [
            ['1', 'done'],
            ['2', 'current'],
        ],
        'an object that is not shown leaves its own body without a badge',
    );
    assert.deepEqual(
        signs.map(({ sign }) => sign),
        ['stock-own', 'ship'],
    );
    near(signs[1].at[0], (node('lorville').x + node('everus').x) / 2, 'the ship is under way');
    assert.equal(node('ground').type, 'place', 'an object a layer needs stays single');
    assert.deepEqual(
        scene.labels.map(({ id }) => id).sort(),
        ['everus', 'lorville'],
        'what steps back shows no name',
    );
    const markup = String(sceneMarkup(scene));
    assert.match(markup, /map-path__line is-current/);
    assert.match(markup, /map-path__label"[^>]*>4 min</);
    assert.match(markup, /map-badge is-done/);
    assert.match(markup, /class="map-stock" href="#krt-map-stock-own"/);
    assert.match(markup, /class="map-ship" href="#krt-map-ship"[^>]*rotate/);
    assert.equal((markup.match(/map-marker is-aside/g) || []).length, 2);
    assert.doesNotMatch(markup, /NaN|undefined|null|style=/);

    const above = draw('stanton').overlay;
    assert.equal(above.paths.length, 0, 'a way within one body has no length above it');
    assert.deepEqual(
        above.badges.map(({ text, state }) => [text, state]),
        [['1 · 2 · 3', 'current']],
        'the body carries what lies on it',
    );
    assert.equal(draw(null).overlay.signs[0].sign, 'stock-own', 'the system carries it too');
    assert.equal(draw('pyro').overlay.badges.length, 0, 'another system shows nothing');

    for (const other of [new SchemaView(), new GlobeView()]) {
        const drawn = compose(
            other.frame(under, 'hurston', MOUSE),
            MOUSE,
            NOTHING,
            under,
            layers.collect(under),
        );
        const shown = String(sceneMarkup(drawn));
        assert.match(shown, /map-path__line is-current/, other.constructor.name);
        assert.match(shown, /map-badge is-done/, other.constructor.name);
        assert.match(shown, /class="map-stock"/, other.constructor.name);
        assert.match(shown, /class="map-ship"/, other.constructor.name);
    }

    layers.switchTo('test', false);
    const off = draw('hurston');
    assert.equal(off.overlay.badges.length, 0);
    assert.ok(off.nodes.some(({ type }) => type === 'group'));
    assert.equal(joinBadges(['1', '5', '7']), '1 · 5 · 7');
    assert.equal(joinBadges(['1', '5', '7', '9']), '1 · 5 · +2');
}

{
    const stars = scatterStars(1000, 520);
    assert.equal(stars.length, 100, 'one star on about 5,200 square pixels');
    assert.deepEqual(stars, scatterStars(1000, 520), 'the same area shows the same stars');
    for (const { x, y, r, opacity } of stars) {
        assert.ok(x >= 0 && x < 1000 && y >= 0 && y < 520);
        assert.ok(r >= 0.4 && r <= 0.85, 'a star is smaller than any marker');
        assert.ok(opacity >= 0.18 && opacity <= 0.48);
    }
    const quarters = [0, 0, 0, 0];
    stars.forEach(({ x, y }) => (quarters[Number(x >= 500) + 2 * Number(y >= 260)] += 1));
    assert.ok(Math.min(...quarters) >= 12, 'the stars cover the whole area');
    assert.equal((String(starfieldMarkup(1000, 520)).match(/<circle/g) || []).length, 100);

    const resources = '../src/main/resources/';
    const read = (path) => readFileSync(new URL(resources + path, import.meta.url), 'utf8');
    assert.match(
        read('templates/starmap/starmap.html'),
        /<g class="map-starfield" aria-hidden="true">/,
        'a screen reader does not hear the stars',
    );
    const forced = read('static/css/kernel/starmap.css').split('forced-colors: active').slice(1);
    assert.ok(
        forced.some((block) =>
            /\.map-starfield \{\s*display: none;/.test(block.split('@media')[0]),
        ),
        'forced colours show no star',
    );
}

for (const size of [PHONE, MOUSE]) {
    const under = model(CROWDED);
    const view = new SchemaView();
    const top = view.frame(under, 'hurston', size);
    assert.equal(top.nodes.length, CROWDED.length, 'every object of the level has a row');
    assert.deepEqual(
        top.nodes.slice(0, 4).map(({ id }) => id),
        ['hurston', 'lorville', 'teasa', 'everus'],
        'the body first, then the places by kind and name',
    );
    const rows = top.nodes.slice(1);
    for (const [index, a] of rows.entries()) {
        for (const b of rows.slice(index + 1)) {
            assert.ok(Math.hypot(a.x - b.x, a.y - b.y) >= 25.9, 'no two rows overlap');
        }
        assert.ok(a.x > 0 && a.x + 11 < size.width, 'no row needs sideways scrolling');
    }
    assert.equal(top.lines.filter(({ type }) => type === 'branch').length, rows.length);
    const outposts = rows.slice(3).map(({ name }) => name);
    assert.deepEqual(
        outposts,
        [...outposts].sort((a, b) => a.localeCompare(b)),
    );

    const seen = new Set();
    for (let step = 0; step < 40; step++) {
        const scene = compose(view.frame(under, 'hurston', size), size, NOTHING, under);
        assert.ok(
            scene.nodes.every(({ type }) => type !== 'group'),
            'a tree needs no groups',
        );
        shownIn(scene).forEach((id) => seen.add(id));
        view.pan(0, -size.height / 2, size);
    }
    assert.equal(seen.size, CROWDED.length, 'moving the tree reaches every row');
    assert.equal(view.whole, true, 'and the list names all of them wherever it stands');
    const end = view.look().centre.y;
    view.pan(0, -1e6, size);
    assert.equal(view.look().centre.y, end, 'the tree cannot be lost');

    view.reset();
    view.bringIntoView('outpost-9', under, 'hurston', size);
    const scene = compose(
        view.frame(under, 'hurston', size),
        size,
        { selected: 'outpost-9', cursor: null },
        under,
    );
    assert.ok(shownIn(scene).has('outpost-9'));
    assert.match(String(sceneMarkup(scene)), /map-marker is-selected/);
}

{
    const under = model([
        object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
        object('far', 'CELESTIAL_BODY', [0, 50_000_000, 0], { body: 'PLANET' }),
        HURSTON,
        object('A station whose name is much too long for its row', 'STATION', [0, 1, 0]),
    ]);
    const view = new SchemaView();
    const draw = (focus, size = PHONE) =>
        compose(view.frame(under, focus, size), size, NOTHING, under);
    const scene = draw('stanton');
    assert.deepEqual(
        scene.nodes.slice(0, 3).map(({ id }) => id),
        ['sun', 'hurston', 'far'],
        'the star is the root, the planets follow from the inside out',
    );
    assert.ok(scene.lines.some(({ type }) => type === 'trunk'));
    assert.ok(scene.nodes[0].x < scene.nodes[1].x, 'the root stands before its rows');
    const label = scene.labels.at(-1);
    assert.match(label.text, /^A station.*…$/, 'a long name is cut');
    assert.ok(label.x + label.text.length * 11.2 * 0.56 < PHONE.width);
    assert.match(String(sceneMarkup(scene)), /map-branch map-branch--trunk/);

    const hurston = () =>
        view.frame(under, 'stanton', PHONE).nodes.find(({ id }) => id === 'hurston');
    const before = hurston();
    assert.equal(view.zoom(5, [before.x, before.y], PHONE), true);
    assert.equal(view.scale, 2, 'the view ends at 2 times');
    near(hurston().y, before.y, 'the point under the pointer stays');
    assert.equal(view.zoom(2, [0, 0], PHONE), false);

    view.reset();
    const overview = draw(null, MOUSE);
    const same = compose(new TopView().frame(under, null, MOUSE), MOUSE, NOTHING, under);
    assert.deepEqual(overview.nodes, same.nodes, 'both views share the overview');
}

{
    const layers = new LayerRegistry();
    layers.register(TEST_LAYER);
    const under = model(LAYERED);
    under.bringForward(layers.collect(under));
    const drawn = [new TopView(), new SchemaView()].map((view) => {
        const chosen = { selected: 'everus', cursor: 'lorville' };
        const frame = view.frame(under, 'hurston', MOUSE);
        return compose(frame, MOUSE, chosen, under, layers.collect(under));
    });
    const [top, schema] = drawn.map((scene) => ({
        shown: [...shownIn(scene)].sort(),
        badges: scene.overlay.badges.map(({ text, state }) => [text, state]),
        signs: scene.overlay.signs.map(({ sign }) => sign),
        paths: scene.overlay.paths.map(({ state, label }) => [state, label?.text]),
        chosen: /map-marker is-selected/.test(String(sceneMarkup(scene))),
        cursor: /map-marker is-cursor/.test(String(sceneMarkup(scene))),
    }));
    assert.deepEqual(schema, top, 'both views show the same objects, choice and layers');
}

{
    const under = model([
        object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
        HURSTON,
        object('everus', 'STATION', [0, -9_000_000, 0]),
    ]);
    /** Measures how far a name begins from the middle of its node. */
    const gapOf = (scene, id) => {
        const [node, label] = [scene.nodes, scene.labels].map((all) =>
            all.find((entry) => entry.id === id),
        );
        const across = Math.abs(label.x - node.x);
        return across > 0 ? across : Math.abs(label.y - node.y) - (label.body ? 12.8 : 11.2) * 0.62;
    };
    for (const view of [new TopView(), new SchemaView()]) {
        const draw = (chosen) => compose(view.frame(under, 'stanton', MOUSE), MOUSE, chosen, under);
        const scene = draw(NOTHING);
        const star = scene.nodes.find(({ id }) => id === 'sun');
        near(gapOf(scene, 'sun'), star.r + 11.5, 'the name stands clear of the glow of a star');
        const glow = /class="map-body__glow"[^>]* r="([\d.]+)"/.exec(String(sceneMarkup(scene)));
        near(Number(glow?.[1]), star.r + 3, 'the glow');
        near(gapOf(scene, 'everus'), 16, 'and of the symbol of a place');
        near(gapOf(draw({ selected: 'everus', cursor: null }), 'everus'), 20, 'of its ring');
        near(gapOf(draw({ selected: 'everus', cursor: 'everus' }), 'everus'), 22, 'of the cursor');
    }

    const planet = { id: 'hurston', type: 'planet', name: 'Hurston', x: 500, y: 400, count: null };
    const nameOf = (r) =>
        placeLabels(
            [{ ...planet, r, surface: 'DESERT' }],
            MOUSE,
            { ...NOTHING, single: new Set(), front: null, named: null },
            { marks: [], ways: [] },
            { kept: null, moving: false, now: 0 },
        ).labels[0].x - planet.x;
    near(nameOf(20), 25, 'a small body is its disc');
    near(nameOf(26), 35, 'a painted body has a light edge');
}
