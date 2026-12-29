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
 * Tests of the ways the layers of the starmap draw (REQ-MAP-031): waypoints and arcs, the two lines of
 * a way there and back, the mark where a way leaves the level, the part behind the globe, and lines
 * and texts that keep clear of the names, in all three views.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const source = flattenModule([
    'starmap/starmap-view-top.js',
    'starmap/starmap-view-schema.js',
    'starmap/starmap-view-globe.js',
    'starmap/starmap-scene.js',
    'starmap/starmap-svg.js',
    'starmap/starmap-layers.js',
]);
globalThis.window = {
    krtMapI18n: new Proxy({}, { get: (_target, key) => `${String(key)} {0}` }),
    krtI18nText: (value) => value,
};
const {
    StarmapModel,
    TopView,
    SchemaView,
    GlobeView,
    composeScene,
    sceneMarkup,
    LayerRegistry,
    exitAt,
    placeLabels,
    placeWays,
    placeBadges,
    SIGN_SIZE,
} = vm.runInThisContext(`(() => { ${source}
return { StarmapModel, TopView, SchemaView, GlobeView, composeScene, sceneMarkup, LayerRegistry, exitAt,
    placeLabels, placeWays, placeBadges, SIGN_SIZE }; })()`);

const SIZE = { width: 1000, height: 800, touch: false };
const PHONE = { width: 360, height: 640, touch: true };
const VIEWS = { top: TopView, schema: SchemaView, globe: GlobeView };
const HURSTON_AT = 12_850_457;

/** One object of an answer at a position in kilometres. */
function object(id, kind, [x, y, z], extra = {}) {
    return {
        id,
        name: id,
        kind,
        position: { x: x * 1000, y: y * 1000, z: z * 1000 },
        drawn: true,
        shownAtFirst: true,
        ...extra,
    };
}

/** Places something at an offset from Hurston, in kilometres. */
const onHurston = (id, kind, [x, y, z], extra = {}) =>
    object(id, kind, [HURSTON_AT + x, y, z], { bodyId: 'hurston', ...extra });

/** Two systems: one with a planet, a waypoint that shows nowhere and a gateway; one behind it. */
function twoSystems() {
    const model = new StarmapModel();
    model.setOverview({
        systems: ['pyro', 'stanton'].map((id) => ({ id, name: id, counts: [] })),
        connections: [{ firstSystemId: 'pyro', secondSystemId: 'stanton' }],
    });
    model.setSystem({
        id: 'stanton',
        checksum: 'a',
        tones: {},
        objects: [
            object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
            object('hurston', 'CELESTIAL_BODY', [HURSTON_AT, 0, 0], {
                body: 'PLANET',
                radius: 1_000_000,
                surfaceType: 'DESERT',
            }),
            onHurston('lorville', 'LANDING_ZONE', [0, -1000, 0]),
            onHurston('edmond', 'OUTPOST', [1000, 0, 0]),
            onHurston('rear', 'OUTPOST', [0, 1000, 0]),
            onHurston('everus', 'STATION', [0, -2500, 0]),
            object('west', 'STATION', [-20_000_000, 0, 0]),
            object('point', 'LAGRANGE_POINT', [0, 18_000_000, 0], { shownAtFirst: false }),
            object('to-pyro', 'GATEWAY', [0, -30_000_000, 0]),
        ],
    });
    model.setSystem({
        id: 'pyro',
        checksum: 'b',
        tones: {},
        objects: [
            object('to-stanton', 'GATEWAY', [5_000_000, 0, 0]),
            object('ruin', 'STATION', [-9_000_000, 0, 0]),
        ],
    });
    return model;
}

/** A way of a route over the given objects. */
const way = (points, extra = {}) => ({ points, state: 'planned', look: 'route', ...extra });

/** Draws a level with the given data of one layer. */
function draw(
    model,
    focus,
    data,
    { view = new TopView(), size = SIZE, names, chosen = { selected: null, cursor: null } } = {},
) {
    const layers = new LayerRegistry();
    layers.register({ id: 'test', name: 'Test', order: 1, on: true, supply: () => data });
    const over = layers.collect(model);
    model.bringForward(over);
    const scene = composeScene(
        view.frame(model, focus, size),
        size,
        chosen,
        { layers: over, model },
        names,
    );
    return { scene, overlay: scene.overlay, markup: String(sceneMarkup(scene)) };
}

/** The spot of a node. */
const spotOf = (scene, id) => {
    const { x, y } = scene.nodes.find((node) => node.id === id);
    return [x, y];
};

/** A top view that is near an empty corner of a level. */
function awayFrom(model, focus) {
    const view = new TopView();
    view.zoom(24, [0, 0], SIZE, focus);
    view.pan(-1e6, -1e6, SIZE, focus);
    return view;
}

/** Whether two points are the same but for rounding. */
const same = (a, b) => Math.hypot(a[0] - b[0], a[1] - b[1]) < 1e-6;

/** Whether two boxes overlap by more than their edges. */
const covers = (a, b) => a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];

/** Whether a line runs through a box. */
const runsThrough = (points, [left, top, right, bottom]) =>
    points.slice(1).some((to, index) =>
        Array.from({ length: 401 }, (_, step) => step / 400).some((share) => {
            const [x, y] = points[index].map((from, axis) => from + (to[axis] - from) * share);
            return x > left && x < right && y > top && y < bottom;
        }),
    );

for (const [name, View] of Object.entries(VIEWS)) {
    for (const ends of [
        ['west', 'hurston'],
        ['west', 'to-pyro'],
        ['hurston', 'to-pyro'],
    ]) {
        const data = { paths: [way(ends)] };
        const { scene, overlay, markup } = draw(twoSystems(), 'stanton', data, {
            view: new View(),
        });
        const { points } = overlay.paths[0].runs[0];
        const struck = scene.labels.filter(({ box }) => runsThrough(points, box));
        assert.deepEqual(
            struck.map(({ text }) => text),
            [],
            `${name}: the way ${ends.join(' to ')} runs through no name`,
        );
        assert.equal(scene.labels.length, 4, `${name}: and every name shows`);
        assert.ok(
            markup.lastIndexOf('map-path__line') < markup.indexOf('class="map-label'),
            `${name}: names lie over the ways`,
        );
    }
    const between = { paths: [way(['west', 'ruin'])] };
    const { markup } = draw(twoSystems(), null, between, { view: new View() });
    assert.ok(
        markup.lastIndexOf('map-path__line') < markup.indexOf('class="map-label'),
        `${name}: so do the names of the systems`,
    );
    assert.equal(markup.match(/class="map-label map-label--body"/g).length, 2, name);
}
for (const [name, View] of [
    ['top', TopView],
    ['globe', GlobeView],
]) {
    const view = new View();
    const { kept } = draw(twoSystems(), 'stanton', {}, { view }).scene;
    const across = { paths: [way(['west', 'hurston'])] };
    const struck = (moving) => {
        const { scene, overlay } = draw(twoSystems(), 'stanton', across, {
            view,
            names: { kept, moving, now: 0 },
        });
        assert.equal(scene.labels.length, 4, `${name}: every name shows`);
        const { points } = overlay.paths[0].runs[0];
        return scene.labels.filter(({ box }) => runsThrough(points, box)).map(({ id }) => id);
    };
    assert.notDeepEqual(struck(true), [], `${name}: a name keeps its spot in a movement`);
    assert.deepEqual(struck(false), [], `${name}: at rest it gives way to a new way`);
}

{
    const [x, y] = [500, 400];
    const node = { id: 'hurston', type: 'planet', name: 'Hurston', x, y, r: 10, count: null };
    const state = { selected: null, cursor: null, single: new Set(), front: null, named: null };
    const place = (drawn, names) => placeLabels([node], SIZE, state, drawn, names);
    const right = [{ node: null, box: [x + 12, y - 5, x + 60, y + 5] }];
    const { kept } = place({ marks: right, ways: [] }, { kept: null, moving: false, now: 0 });
    assert.equal(kept.get('hurston').anchor, 'end', 'a badge of a neighbour sends the name left');
    const everywhere = [x - 20, x + 20].map((at) => [
        [at, 0],
        [at, SIZE.height],
    ]);
    const { labels } = place({ marks: [], ways: everywhere }, { kept, moving: false, now: 0 });
    assert.equal(
        labels[0].anchor,
        'end',
        'a name moves to no spot that a way runs through as well',
    );

    const left = { marks: [{ node: null, box: [x - 60, y - 5, x - 12, y + 5] }], ways: [] };
    const passing = place(left, { kept, moving: true, now: 0 }).labels;
    assert.equal(passing[0]?.anchor, 'end', 'the moving name of a body passes under a badge');
    const station = { ...node, type: 'place' };
    const near = placeLabels([station], SIZE, state, left, { kept, moving: true, now: 0 });
    assert.deepEqual(near.labels, [], 'that of a place gives way to it');

    const chip = [x + 20, y - 14, x + 100, y + 14];
    const nothing = { marks: [], ways: [] };
    const underChip = (one, chosen) => {
        const chosenState = { ...state, selected: chosen };
        const rest = { kept: null, moving: false, now: 0 };
        const before = placeLabels([one], SIZE, chosenState, nothing, rest);
        assert.equal(before.labels[0].anchor, 'start', 'the chip comes over the name');
        const names = { kept: before.kept, moving: true, now: 0 };
        return placeLabels([one], { ...SIZE, chips: [chip] }, chosenState, nothing, names).labels;
    };
    assert.deepEqual(underChip(station, null), [], 'the name of a place is left out under a chip');
    const [clear] = underChip(station, 'hurston');
    assert.ok(clear && !covers(clear.box, chip), 'the chosen name moves clear of a chip');

    const first = kept.get('hurston');
    const apart = { ...first, anchor: 'start', across: 60, down: 0, place: null };
    const led = { kept: new Map([['hurston', apart]]), moving: true, now: 0 };
    const between = [x + 30, y - 4, x + 38, y + 4];
    const onLine = (size, marks) =>
        placeLabels([node], size, state, { marks, ways: [] }, led).labels;
    const [passed] = onLine(SIZE, [{ node: null, box: between }]);
    assert.ok(passed && runsThrough(passed.leader, between), 'a moving line passes under a badge');
    assert.deepEqual(onLine({ ...SIZE, chips: [between] }, []), [], 'but not under a chip');
}
{
    const at = { id: 'gate', x: 500, y: 400, r: 8, through: false, dot: false, seen: true };
    const led = {
        drawn: [],
        points: [],
        crossings: [{ at, to: 'pyro', entering: false, path: way(['gate']) }],
    };
    const exitWith = (leaders) =>
        placeWays(led, {
            frame: {},
            model: twoSystems(),
            size: SIZE,
            signs: [],
            taken: [],
            leaders,
        }).exits[0];
    const [x, y] = exitWith([]).at;
    const line = [
        [x - 200, y],
        [x + 200, y],
    ];
    const { at: aside, width } = exitWith([line]);
    const box = [aside[0] - width / 2, aside[1] - 8, aside[0] + width / 2, aside[1] + 8];
    assert.ok(!runsThrough(line, box), 'the mark where a way leaves lies on no line of a name');
}
for (const [name, View] of Object.entries(VIEWS)) {
    const { scene, overlay, markup } = draw(
        twoSystems(),
        'hurston',
        {
            paths: [way(['lorville', 'everus'], { label: '4 min' })],
            badges: [{ on: 'lorville', text: '1', state: 'planned', look: 'route' }],
            signs: [
                { on: 'everus', sign: 'stock-own' },
                { on: { from: 'lorville', to: 'everus' }, sign: 'ship' },
            ],
        },
        { view: new View() },
    );
    const [run] = overlay.paths[0].runs;
    assert.ok(same(run.points[0], spotOf(scene, 'lorville')), `${name}: the way begins there`);
    assert.ok(same(run.points.at(-1), spotOf(scene, 'everus')), `${name}: and ends there`);
    assert.match(markup, /class="map-path__line"/, name);
    assert.match(markup, /class="map-path__label"[^>]*>4 min</, name);
    assert.match(markup, /class="map-badge"/, name);
    assert.match(markup, /class="map-stock" href="#krt-map-stock-own"/, name);
    assert.match(markup, /class="map-ship" href="#krt-map-ship"[^>]*rotate/, name);
    assert.doesNotMatch(markup, /NaN|undefined|null|style=/, name);
}

for (const [name, View] of Object.entries(VIEWS)) {
    for (const sign of ['ship', 'warning']) {
        const ends = ['lorville', 'everus'];
        const data = {
            paths: [way(ends, { label: '4:10 min · 28,4 Gm' })],
            signs: [{ on: { from: ends[0], to: ends[1] }, sign }],
        };
        const { overlay } = draw(twoSystems(), 'hurston', data, { view: new View() });
        const [x, y] = overlay.signs[0].at;
        const box = [x - 10, y - 10, x + 10, y + 10];
        assert.ok(!covers(overlay.paths[0].label.box, box), `${name}: text beside a ${sign}`);
    }
}

for (const [name, View] of Object.entries(VIEWS)) {
    const there = { from: 'lorville', to: 'everus' };
    const back = { from: 'everus', to: 'lorville' };
    const placed = (signs) => {
        const data = { paths: [there, back].map(({ from, to }) => way([from, to])), signs };
        return draw(twoSystems(), 'hurston', data, { view: new View() }).overlay.signs;
    };
    const apart = (signs) =>
        signs.every(({ at: [x, y] }, index) =>
            signs.slice(index + 1).every(({ at }) => Math.hypot(at[0] - x, at[1] - y) >= 20),
        );
    const both = placed([
        { on: there, sign: 'warning' },
        { on: there, sign: 'ship' },
    ]);
    assert.equal(both.length, 2);
    assert.ok(apart(both), `${name}: the signs of one way stand side by side`);

    const shipped = placed([
        { on: there, sign: 'warning' },
        { on: back, sign: 'warning' },
        { on: there, sign: 'ship' },
    ]);
    assert.equal(shipped.length, 3);
    assert.ok(apart(shipped), `${name}: also beside those of the way back`);

    const late = placed([
        { on: there, sign: 'warning' },
        { on: back, sign: 'ship' },
    ]);
    const alone = placed([{ on: back, sign: 'ship' }]);
    const of = (signs, wanted) => signs.find(({ sign }) => sign === wanted);
    assert.ok(
        same(of(late, 'ship').at, of(alone, 'ship').at),
        `${name}: the ship has the middle of its way, whichever way is named first`,
    );

    const twice = placed([
        { on: there, sign: 'warning' },
        { on: there, sign: 'warning' },
    ]);
    assert.equal(twice.length, 1, `${name}: a way flown twice warns once`);
}

{
    const there = { from: 'west', to: 'hurston' };
    const back = { from: 'hurston', to: 'west' };
    const data = {
        paths: [there, back].map(({ from, to }) => way([from, to])),
        signs: [there, back].map((on) => ({ on, sign: 'warning' })),
    };
    const { signs, paths } = draw(twoSystems(), 'stanton', data).overlay;
    const lines = paths.map(({ runs }) => runs.flatMap(({ points }) => points));
    signs.forEach(({ at: [x, y] }, index) => {
        const box = [x - 1, y - 1, x + 1, y + 1];
        assert.ok(runsThrough(lines[index], box), 'with room for both, each stands on its line');
    });
}

{
    const data = { paths: [way(['west', 'point', 'everus'], { label: '9 min' })] };
    const { scene, overlay, markup } = draw(twoSystems(), 'stanton', data);
    assert.ok(!scene.nodes.some(({ id }) => id === 'point'), 'a waypoint shows no marker');
    assert.equal(overlay.points.length, 1, 'but a dot');
    assert.match(markup, /<circle class="map-path__point"/);
    const { points } = overlay.paths[0].runs[0];
    assert.equal(points.length, 3, 'the line bends at the waypoint');
    assert.ok(same(points[1], overlay.points[0].at));
    assert.ok(same(points[2], spotOf(scene, 'hurston')), 'the planet stands for what lies on it');
    assert.equal((markup.match(/map-path__label/g) || []).length, 1, 'one text for the whole way');

    const schema = draw(twoSystems(), 'stanton', data, { view: new SchemaView() });
    assert.equal(schema.overlay.points.length, 0, 'Schema leaves the waypoints out');
    assert.equal(schema.overlay.paths[0].runs.length, 1);
    const told = {
        paths: [way(['west', 'point', 'everus'], { label: '9 min', direct: '2 jumps' })],
    };
    const direct = draw(twoSystems(), 'stanton', told, { view: new SchemaView() });
    assert.match(direct.markup, />2 jumps</, 'and may say something else instead');
    assert.match(draw(twoSystems(), 'stanton', told).markup, />9 min</);
}

{
    const low = { width: 800, height: 260, touch: false };
    const model = twoSystems();
    model.bringForward({ single: new Set(), paths: [way(['west', 'to-pyro'])] });
    const { nameWidth } = new SchemaView().frame(model, 'stanton', low);
    assert.ok(nameWidth > 150, `the room for the ways takes none from the names: ${nameWidth}`);
}
{
    const data = { paths: [way(['west', 'to-pyro']), way(['to-pyro', 'west'])] };
    for (const View of Object.values(VIEWS)) {
        const { overlay } = draw(twoSystems(), 'stanton', data, { view: new View() });
        const [there, back] = overlay.paths.map(({ runs }) => runs[0].points);
        const gap = Math.hypot(there[0][0] - back.at(-1)[0], there[0][1] - back.at(-1)[1]);
        assert.ok(Math.abs(gap - 8) < 1e-6, `the way back runs beside the way there: ${gap}`);
    }
    const { scene, overlay } = draw(twoSystems(), 'stanton', data);
    const [from, to] = ['west', 'to-pyro'].map((id) => spotOf(scene, id));
    const start = overlay.paths[0].runs[0].points[0];
    const [dx, dy] = [to[0] - from[0], to[1] - from[1]];
    const side = dx * (start[1] - from[1]) - dy * (start[0] - from[0]);
    assert.ok(side > 0, 'each on the right in flight direction');
}

{
    const data = {
        paths: [
            way(['lorville', 'to-pyro', 'to-stanton', 'ruin'], {
                ways: ['line', 'tunnel', 'line'],
                next: 'B',
                label: '20 min',
            }),
        ],
        badges: [
            { on: 'lorville', text: 'A', state: 'planned', look: 'route' },
            { on: 'ruin', text: 'B', state: 'planned', look: 'route' },
        ],
    };
    for (const [name, View] of Object.entries(VIEWS)) {
        const view = new View();
        const { overlay, markup } = draw(twoSystems(), 'stanton', data, { view });
        assert.equal(overlay.exits.length, 1, `${name}: the way leaves the system at its gateway`);
        const [exit] = overlay.exits;
        assert.equal(exit.to, 'pyro');
        const beyond = draw(twoSystems(), 'pyro', data, { view }).overlay;
        assert.deepEqual(
            beyond.exits.map(({ to, text }) => [to, text]),
            [['stanton', '\u2039 entry stanton']],
            `${name}: the way enters the other system at its gateway`,
        );
        assert.match(markup, /class="map-exit" role="button" tabindex="0" data-map-exit="pyro"/);
        assert.match(markup, /exit pyro · B ›/);
        assert.equal(exitAt(overlay.exits, exit.at[0], exit.at[1] + 20), exit, 'within 44 pixels');
        assert.equal(exitAt(overlay.exits, exit.at[0], exit.at[1] + 23), null);

        assert.equal(beyond.paths[0].runs.length, 1);
        assert.deepEqual(
            beyond.badges.map(({ text }) => text),
            ['B'],
        );
        for (const level of ['stanton', 'pyro']) {
            const model = twoSystems();
            const { exits } = draw(model, level, data, { view: awayFrom(model, level) }).overlay;
            assert.equal(exits.length, 0, 'a gateway off the map carries no mark');
        }
        const whole = draw(twoSystems(), null, data, { view }).overlay;
        assert.equal(whole.paths[0].runs.length, 1, `${name}: the overview shows the chain`);
        assert.equal(whole.exits.length, 0);
    }
    const near = draw(twoSystems(), 'hurston', data).overlay.exits;
    assert.deepEqual(
        near.map(({ to }) => to),
        ['stanton'],
        'a way that leaves a planet goes on in its system',
    );
    const again = { paths: [data.paths[0], { ...data.paths[0], next: 'D' }] };
    const { exits } = draw(twoSystems(), 'stanton', again).overlay;
    assert.deepEqual(
        exits.map(({ text }) => text),
        ['exit pyro · B · D ›'],
        'two ways through one gateway share its mark',
    );
}

{
    const model = twoSystems();
    for (const id of ['to-pyro', 'to-stanton']) model.objects.get(id).shownAtFirst = false;
    const data = {
        paths: [
            way(['lorville', 'to-pyro', 'to-stanton', 'ruin'], {
                ways: ['line', 'tunnel', 'line'],
                next: 'B',
            }),
        ],
    };
    for (const [name, View] of Object.entries(VIEWS)) {
        const marksOn = (level) => {
            const { scene, overlay } = draw(model, level, data, { view: new View() });
            assert.ok(!scene.nodes.some(({ id }) => id.startsWith('to-')), 'no gateway shows');
            return overlay.exits.map(({ to, text }) => [to, text]);
        };
        assert.deepEqual(
            marksOn('stanton'),
            [['pyro', 'exit pyro · B ›']],
            `${name}: the way leaves the system although its gateway is not shown`,
        );
        assert.deepEqual(marksOn('pyro'), [['stanton', '\u2039 entry stanton']], name);
    }
}
{
    const arc = { paths: [way(['lorville', 'edmond'], { ways: ['arc'] })] };
    const { overlay } = draw(twoSystems(), 'hurston', arc);
    assert.ok(overlay.paths[0].runs[0].points.length > 8, 'an arc bends over the body');
    const far = { paths: [way(['lorville', 'rear'], { ways: ['arc'], label: '3 min' })] };
    const globe = draw(twoSystems(), 'hurston', far, { view: new GlobeView() });
    const runs = globe.overlay.paths[0].runs.map(({ through }) => through);
    assert.deepEqual(runs, [false, true], 'the part behind the globe shines through');
    assert.match(globe.markup, /map-path__line is-through/);
    const hidden = draw(
        twoSystems(),
        'hurston',
        { badges: [{ on: 'rear', text: '2', state: 'planned', look: 'route' }] },
        { view: new GlobeView() },
    );
    assert.deepEqual(
        hidden.overlay.badges.map(({ text, state }) => [text, state]),
        [['2', 'through']],
    );
    assert.match(hidden.markup, /map-badge is-through/);
}

for (const size of [SIZE, PHONE]) {
    const paths = [
        way(['west', 'to-pyro'], { label: '4:10 min · 28,4 Gm' }),
        way(['to-pyro', 'hurston'], { label: '5:41 min · 38,4 Gm' }),
        way(['hurston', 'west'], { label: '3:22 min · 22,8 Gm' }),
    ];
    const { scene, overlay } = draw(
        twoSystems(),
        'stanton',
        { paths },
        { view: new SchemaView(), size },
    );
    const names = scene.labels.map(({ box }) => box);
    const spots = overlay.paths.flatMap(({ runs }) => runs.flatMap(({ points }) => points));
    for (const [x, y] of spots) {
        assert.ok(!names.some((box) => covers(box, [x, y, x, y])), 'no line crosses a name');
        assert.ok(x > 0, 'and none leaves the map');
    }
    const texts = overlay.paths.map(({ label }) => label.box);
    texts.forEach((box, index) => {
        assert.ok(!names.some((name) => covers(name, box)), 'no text covers a name');
        assert.ok(!texts.slice(index + 1).some((other) => covers(other, box)), 'nor another text');
        assert.ok(box[0] >= 0);
    });
}

{
    const model = twoSystems();
    const view = new SchemaView();
    const many = Array.from({ length: 60 }, (_, index) =>
        object(`outpost-${index}`, 'OUTPOST', [0, 1_000_000 * (index + 1), 0]),
    );
    model.setSystem({ id: 'stanton', checksum: 'c', tones: {}, objects: many });
    const { scene, overlay } = draw(
        model,
        'stanton',
        { paths: [way(['outpost-0', 'outpost-59'], { label: '1 min' })] },
        { view },
    );
    const [first, last] = ['outpost-0', 'outpost-59'].map((id) => spotOf(scene, id));
    assert.notEqual(first[0], last[0], 'the places stand in two columns');
    const { points } = overlay.paths[0].runs[0];
    points.slice(1).forEach((to, index) => {
        const from = points[index];
        for (let step = 0; step <= 40; step++) {
            const [x, y] = from.map((value, axis) => value + ((to[axis] - value) * step) / 40);
            assert.ok(!scene.labels.some(({ box }) => covers(box, [x, y, x, y])));
        }
    });
}

{
    const model = twoSystems();
    const data = { single: ['point'], named: ['point'] };
    const { scene } = draw(model, 'stanton', data);
    assert.ok(
        scene.nodes.some(({ id }) => id === 'point'),
        'what a layer keeps shows whatever its kind says',
    );
    assert.deepEqual(
        scene.labels.map(({ id }) => id).sort(),
        ['hurston', 'point', 'sun'],
        'a layer may leave only its places and the bodies a name',
    );
    assert.equal(
        draw(model, 'stanton', {}).scene.nodes.some(({ id }) => id === 'point'),
        false,
    );
}

{
    const view = new TopView();
    const model = twoSystems();
    const data = { paths: [way(['west', 'to-pyro'])] };
    view.frame(model, 'stanton', SIZE);
    view.zoom(8, spotOf(draw(model, 'stanton', data).scene, 'west'), SIZE, 'stanton');
    const { scene, overlay } = draw(model, 'stanton', data, { view });
    assert.ok(!scene.nodes.some(({ id }) => id === 'to-pyro'), 'the gateway is off the screen');
    assert.equal(overlay.paths[0].runs.length, 1, 'the line still runs towards it');
}

/** Reads the boxes of what a pattern finds in a drawing: a middle, then its rectangle around it. */
function drawnBoxes(markup, pattern) {
    const rest =
        '[^>]*translate\\((-?[\\d.]+) (-?[\\d.]+)\\)[^>]*?>?(?:<rect class="map-badge__box")? x="(-?[\\d.]+)" y="(-?[\\d.]+)" width="([\\d.]+)" height="([\\d.]+)"';
    return [...markup.matchAll(new RegExp(`${pattern}${rest}`, 'g'))].map((found) => {
        const [x, y, left, top, width, height] = found.slice(1).map(Number);
        return [x + left, y + top, x + left + width, y + top + height];
    });
}

/** Checks that no badge of a level lies on a name, a sign, another badge or a foreign marker. */
function badgesAreFree({ scene, markup }, holders, about) {
    const badges = drawnBoxes(markup, 'class="map-badge[^"]*"');
    const signs = drawnBoxes(markup, 'class="map-stock"');
    assert.ok(badges.length >= holders.length, `${about}: the badges are drawn`);
    badges.forEach((badge, index) => {
        const others = [
            ...signs.map((box) => ['a sign', box]),
            ...badges.slice(index + 1).map((box) => ['a badge', box]),
            ...scene.labels.map(({ id, box }) => [`the name of ${id}`, box]),
            ...scene.nodes
                .filter(({ id, own }) => !own && !holders.includes(id))
                .map(({ id, x, y, r }) => [`the marker of ${id}`, [x - r, y - r, x + r, y + r]]),
        ];
        for (const [what, box] of others) {
            assert.ok(!covers(badge, box), `${about}: badge ${index} lies on ${what}`);
        }
    });
}

/** The box around the ring that shows the cursor or the choice at a place, as it is drawn. */
function ringBox({ scene, markup }, { selected, cursor }) {
    const [state, part] =
        cursor === null ? ['is-selected', 'map-marker__disc'] : ['is-cursor', 'map-marker__cursor'];
    const ring = new RegExp(`class="map-marker[^"]*${state}.*?${part}"[^>]* r="([\\d.]+)"`, 's');
    const reach = Number(ring.exec(markup)[1]) + 1;
    const [x, y] = spotOf(scene, cursor ?? selected);
    return [x - reach, y - reach, x + reach, y + reach];
}

/** The map area of a phone held sideways, beside the list. */
const LOW = { width: 464, height: 269, touch: true };

/** An object with both the cursor and the choice, and with the choice alone. */
const marksAt = (id) => [
    { selected: id, cursor: id },
    { selected: id, cursor: null },
];

for (const [name, View] of Object.entries(VIEWS)) {
    for (const [focus, from, to] of [
        ['stanton', 'west', 'to-pyro'],
        ['hurston', 'lorville', 'everus'],
        ['hurston', 'edmond', 'lorville'],
    ]) {
        for (const chosen of [from, to].flatMap(marksAt)) {
            for (const [size, text] of [
                [PHONE, '21,8 Gm · 2:22 min'],
                [LOW, '21,8 Gm'],
            ]) {
                const data = { paths: [way([from, to], { label: text })] };
                const drawn = draw(twoSystems(), focus, data, { view: new View(), size, chosen });
                const { label } = drawn.overlay.paths[0];
                const about = `${name}, ${size.width}: ${from} to ${to}, ${JSON.stringify(chosen)}`;
                assert.ok(label, `${about}: the way has its text`);
                assert.ok(
                    !covers(label.box, ringBox(drawn, chosen)),
                    `${about}: the text is off the ring`,
                );
            }
        }
    }
    for (const from of ['lorville', 'rear']) {
        for (const chosen of marksAt('edmond')) {
            const data = { paths: [way([from, 'west'])] };
            const drawn = draw(twoSystems(), 'hurston', data, {
                view: new View(),
                size: LOW,
                chosen,
            });
            const [{ at, width }] = drawn.overlay.exits;
            const box = [at[0] - width / 2, at[1] - 11, at[0] + width / 2, at[1] + 11];
            assert.ok(
                !covers(box, ringBox(drawn, chosen)),
                `${name}: the exit mark of ${from} is off the ring, ${JSON.stringify(chosen)}`,
            );
        }
    }
}

/** The boxes of the name and the number under each system of the overview, as they are drawn. */
function systemTexts(markup) {
    const pattern =
        /translate\(([\d.]+) ([\d.]+)\)"><text class="map-label map-label--body" y="([\d.]+)"[^>]*>([^<]*)<\/text><text class="map-label" y="([\d.]+)"[^>]*><tspan[^>]*>([^<]*)</g;
    return [...markup.matchAll(pattern)].flatMap(([, x, y, nameLine, name, countLine, count]) =>
        [
            { text: name, line: Number(y) + Number(nameLine), half: name.length * 3.5, tall: 9 },
            { text: count, line: Number(y) + Number(countLine), half: count.length * 3, tall: 8 },
        ].map(({ text, line, half, tall }) => ({
            text,
            box: [x - half, line - tall, Number(x) + half, line],
        })),
    );
}

for (const [name, View] of Object.entries(VIEWS)) {
    for (const [width, height] of [
        [320, 200],
        [375, 301],
        [464, 269],
        [844, 390],
        [1000, 800],
    ]) {
        const data = { paths: [way(['ruin', 'west'], { label: '95,7 Gm · 8:32 min' })] };
        const { overlay, markup } = draw(twoSystems(), null, data, {
            view: new View(),
            size: { width, height, touch: true },
        });
        const about = `${name}, overview at ${width} x ${height}`;
        const { label } = overlay.paths[0];
        assert.ok(label, `${about}: the way has its text`);
        const texts = systemTexts(markup);
        assert.equal(texts.length, 4, `${about}: two systems with name and number`);
        const struck = texts.filter(({ box }) => covers(label.box, box));
        assert.deepEqual(
            struck.map(({ text }) => text),
            [],
            `${about}: the text of the way lies on no text of a system`,
        );
    }
}

const badge = (on, text, look = 'measure') => ({ on, text, state: 'planned', look });
const crate = (on) => ({ on, sign: 'stock-own' });

/** The two systems and two more around them, one with a long name. */
function fourSystems(wide) {
    const model = twoSystems();
    for (const id of ['nyx', 'oya']) {
        model.systems.set(id, { ...model.systems.get('pyro'), id, name: id });
    }
    model.systems.get(wide).name = 'E2E Measuring System';
    return model;
}

for (const [name, View] of Object.entries(VIEWS)) {
    for (const [width, height] of [
        [375, 301],
        [464, 269],
        [844, 390],
    ]) {
        for (const wide of ['nyx', 'oya', 'pyro', 'stanton']) {
            const on = ['ruin', 'lorville'];
            const data = {
                badges: on.map((id) => badge(id, '1 · 2 · 3', 'route')),
                signs: on.map(crate),
            };
            const { overlay, markup } = draw(fourSystems(wide), null, data, {
                view: new View(),
                size: { width, height, touch: true },
            });
            assert.equal(overlay.badges.length, 2);
            const marks = drawnBoxes(markup, 'class="map-(?:badge|stock)[^"]*"');
            assert.equal(marks.length, 4);
            const texts = systemTexts(markup);
            assert.equal(texts.length, 8);
            assert.deepEqual(
                texts
                    .filter(({ box }) => marks.some((mark) => covers(mark, box)))
                    .map(({ text }) => text),
                [],
                `${name}, overview at ${width} x ${height}: badges and signs are off the texts`,
            );
            const signs = on.flatMap((id) =>
                Object.keys(SIGN_SIZE).map((sign) => ({ on: id, sign })),
            );
            const alone = draw(
                fourSystems(wide),
                null,
                { signs },
                {
                    view: new View(),
                    size: { width, height, touch: true },
                },
            );
            const rows = alone.overlay.signs.map(({ at: [x, y], sign }) => {
                const [wide, high] = SIGN_SIZE[sign].map((side) => side / 2);
                return [x - wide, y - high, x + wide, y + high];
            });
            assert.equal(rows.length, 8);
            assert.deepEqual(
                systemTexts(alone.markup)
                    .filter(({ box }) => rows.some((row) => covers(row, box)))
                    .map(({ text }) => text),
                [],
                `${name}, overview at ${width} x ${height}: signs alone are off the texts`,
            );
        }
    }
}

for (const [name, View] of Object.entries(VIEWS)) {
    const at = (data, model = twoSystems()) => draw(model, 'hurston', data, { view: new View() });

    for (const text of ['A', 'A · C · +3']) {
        const signed = { badges: [badge('everus', text)], signs: [crate('everus')] };
        badgesAreFree(at(signed), ['everus'], `${name}, ${text} beside signs`);
    }

    const both = {
        badges: [badge('everus', '1 · 3', 'route'), badge('everus', 'A · B')],
        signs: [crate('everus')],
    };
    badgesAreFree(at(both), ['everus'], `${name}, route and measurement at one place`);

    const held = ['lorville', 'everus'];
    const flown = at({
        paths: [way(held, { label: '4:10 min · 28,4 Gm' })],
        badges: held.map((on) => badge(on, 'A')),
        signs: held.map(crate),
    });
    const [{ label }] = flown.overlay.paths;
    const marks = drawnBoxes(flown.markup, 'class="map-(?:badge|stock)[^"]*"');
    assert.equal(marks.length, 4);
    for (const box of marks) {
        assert.ok(!covers(label.box, box), `${name}: the text of a way keeps clear of both`);
    }

    for (const [x, y] of [
        [1, 1],
        [1, -1],
        [-1, 1],
        [-1, -1],
    ]) {
        const model = twoSystems();
        const { objects } = model;
        const beside = onHurston('beside', 'STATION', [250 * x, -2500 + 250 * y, 250 * y]);
        model.setSystem({
            id: 'stanton',
            checksum: 'n',
            tones: {},
            objects: [...objects.values()]
                .filter(({ systemId }) => systemId === 'stanton')
                .concat(beside),
        });
        const near = at({ badges: [badge('everus', 'A')] }, model);
        badgesAreFree(near, ['everus'], `${name}, a neighbour at ${x} ${y}`);
    }
}

{
    const data = {
        paths: [way(['lorville', 'everus'])],
        badges: [badge('everus', '1', 'route'), badge('everus', 'A')],
    };
    const drawn = draw(twoSystems(), 'hurston', data, { view: new SchemaView() });
    const [x] = spotOf(drawn.scene, 'everus');
    for (const [, , right] of drawnBoxes(drawn.markup, 'class="map-badge[^"]*"')) {
        assert.ok(right < x, 'with room for both, both badges stand left of the marker');
    }
}

/** The two systems with further places on Hurston, seen from above beside its middle. */
function placesAround(places) {
    const model = twoSystems();
    const { objects } = model;
    model.setSystem({
        id: 'stanton',
        checksum: 'm',
        tones: {},
        objects: [...objects.values()]
            .filter(({ systemId }) => systemId === 'stanton')
            .concat(
                places.map(([right, up], index) =>
                    onHurston(`near-${index}`, 'OUTPOST', [right, up, 990]),
                ),
            ),
    });
    return model;
}

/** How far a box lies from a point. */
const apartFrom = ([left, top, right, bottom], [x, y]) =>
    Math.hypot(Math.max(left - x, 0, x - right), Math.max(top - y, 0, y - bottom));

for (const [name, View] of Object.entries({ top: TopView, globe: GlobeView })) {
    for (const size of [SIZE, PHONE]) {
        const plain = draw(twoSystems(), 'hurston', {}, { view: new View(), size }).scene;
        const [x, y] = spotOf(plain, 'hurston');
        for (const beside of [
            [],
            [[90, -90]],
            [
                [90, -90],
                [-90, 90],
            ],
        ]) {
            const about = `${name} at ${size.width} with ${beside.length} beside the middle`;
            const view = new View();
            const ends = ['west', 'hurston'];
            const drawn = draw(
                placesAround(beside),
                'hurston',
                { paths: [way(ends)], badges: [badge('hurston', 'B')] },
                { view, size },
            );
            const [{ box }] = drawn.overlay.badges;
            assert.ok(
                apartFrom(box, [x, y]) < 40,
                `${about}: the letter stands where the way ends`,
            );
            badgesAreFree(drawn, ['hurston'], about);
        }
    }
}

for (const size of [SIZE, PHONE]) {
    for (const moving of [false, true]) {
        for (const step of [
            [10, 0],
            [-10, 0],
            [0, 10],
            [0, -10],
        ]) {
            const about = `at ${size.width}, dragged by ${step}, moving ${moving}`;
            const view = new TopView();
            const model = twoSystems();
            const data = { paths: [way(['west', 'hurston'])], badges: [badge('hurston', 'B')] };
            let { scene } = draw(model, 'hurston', data, { view, size });
            view.zoom(4, spotOf(scene, 'hurston'), size, 'hurston');
            const offsets = [];
            let left = 0;
            for (let frame = 0; frame < 140; frame += 1) {
                view.pan(...step, size, 'hurston');
                const names = { kept: scene.kept, moving, now: frame * 16 };
                const drawn = draw(model, 'hurston', data, { view, size, names });
                ({ scene } = drawn);
                const [x, y] = spotOf(scene, 'hurston');
                const onMap = x >= 0 && y >= 0 && x <= size.width && y <= size.height;
                const { badges } = drawn.overlay;
                assert.equal(badges.length, onMap ? 1 : 0, `${about}: middle at ${x} ${y}`);
                if (onMap) offsets.push([badges[0].box[0] - x, badges[0].box[1] - y]);
                else left += 1;
            }
            const jumps = offsets.slice(1).filter((at, index) => !same(at, offsets[index]));
            assert.ok(jumps.length <= 1, `${about}: the letter jumps ${jumps.length} times`);
            assert.ok(left > 5, `${about}: the middle has left the map`);
        }
    }
}

{
    const node = (id, x, y, r, own = false) => ({ id, type: 'place', x, y, r, own, members: [] });
    const body = node('body', 200, 130, 60, true);
    const place = (markers, entries, ways = []) => {
        const nodes = [
            body,
            ...markers.map(([x, y], index) => node(`${index}`, 200 + x, 130 + y, 11)),
        ];
        const badges = entries.map(([on, text]) => {
            const at = nodes.find(({ id }) => id === on);
            return { anchor: { ...at, through: false, dot: false, seen: true, node: at }, text };
        });
        const ground = {
            nodes,
            names: [],
            size: { width: 464, height: 269 },
            ways,
            arranged: false,
        };
        const placed = placeBadges(badges, ground, { selected: null, cursor: null });
        return new Map(placed.map(({ text, box }) => [text, [...box]]));
    };
    const spotBeside = (markers, ways) => place(markers, [['body', 'B']], ways).get('B');
    const [left, , , bottom] = spotBeside([]);
    assert.ok(left > 200 && bottom < 130, 'the letter stands above right of the end of the way');
    const crowd = [
        [-12, 0],
        [0, 19],
        [-18, 37],
        [21, 54],
        [33, 0],
    ];
    assert.ok(
        apartFrom(spotBeside(crowd), [200, 130]) < 24,
        'between markers the letter takes the nearest of its spots',
    );
    const both = [
        ['body', '1'],
        ['body', 'A'],
        ['0', 'C'],
    ];
    const neighbour = [[14, 10]];
    const together = place(neighbour, both);
    assert.deepEqual(
        together.get('C'),
        place(neighbour, both.slice(2)).get('C'),
        'the badge of a place keeps its spot beside two of the body',
    );
    const [one, two, three] = together.values();
    assert.ok(!covers(one, two) && !covers(one, three) && !covers(two, three), 'and none overlap');
    for (const turn of [0, 45, 90, 135, 200, 315]) {
        const angle = (turn * Math.PI) / 180;
        const line = [
            [200, 130],
            [200 + 60 * Math.cos(angle), 130 + 60 * Math.sin(angle)],
        ];
        const box = spotBeside([], [line]);
        assert.ok(
            !runsThrough(line, box),
            `the letter lies off a way that ends at ${turn} degrees`,
        );
        assert.ok(apartFrom(box, [200, 130]) < 8, `and beside its end at ${turn} degrees`);
    }
}

for (const size of [SIZE, PHONE]) {
    for (const [focus, root] of [
        ['stanton', 'sun'],
        ['hurston', 'hurston'],
    ]) {
        for (const badges of [
            [badge(root, 'A')],
            [badge(root, 'A · C · +3')],
            [badge(root, '1', 'route'), badge(root, 'A')],
        ]) {
            const view = new SchemaView();
            const about = `schema, ${root} at ${size.width} with ${badges.length}`;
            const drawn = draw(
                twoSystems(),
                focus,
                { badges, signs: [crate(root)] },
                { view, size },
            );
            badgesAreFree(drawn, [root], about);
            const sign = drawnBoxes(drawn.markup, 'class="map-stock"')[0];
            const name = drawn.scene.labels.find(({ id }) => id === root).box;
            assert.ok(!covers(sign, name), `${about}: the sign keeps clear of the name`);
            for (const [left, top, right, bottom] of drawnBoxes(
                drawn.markup,
                'class="map-badge[^"]*"',
            )) {
                const inside =
                    left >= 0 && top >= 0 && right <= size.width && bottom <= size.height;
                assert.ok(inside, `${about}: the badge at the root is whole`);
            }
        }
    }
}

/** The part of a phone's map above a half-open sheet, with the buttons that lie on it. */
const LOW_PHONE = {
    width: 375,
    height: 300,
    touch: true,
    covered: [
        [12, 12, 249, 56],
        [12, 72, 119, 116],
        [319, 90, 363, 290],
    ],
};

/** How far a text stands off its line at most, in pixels, with a pixel for rounding. */
const MOST_GAP = 31;

/** How far the sampled gap to a line may be off, in pixels. */
const ROUNDING = 1;

/** How many of two texts find a free spot in Stanton on that part. */
const LOW_PHONE_TEXTS = { top: 1, schema: 2, globe: 0 };

/** Stanton with four planets and Hurston with four moons, two stations and a crowd of outposts. */
function crowded() {
    const model = twoSystems();
    const around = (angle, distance) => [distance * Math.cos(angle), distance * Math.sin(angle), 0];
    const planets = ['Crusader', 'ArcCorp', 'microTech'].map((id, index) =>
        object(id, 'CELESTIAL_BODY', around(2 * index + 2.5, HURSTON_AT * (1 + index)), {
            body: 'PLANET',
            radius: 1e6,
        }),
    );
    const moons = ['Aberdeen', 'Arial', 'Ita', 'Magda'].map((id, index) =>
        onHurston(id, 'CELESTIAL_BODY', around(1.6 * index + 0.8, 60_000 + 10_000 * index), {
            body: 'MOON',
            radius: 3e5,
        }),
    );
    const camps = Array.from({ length: 30 }, (_, index) =>
        onHurston(`camp-${index}`, 'OUTPOST', around(index * 0.7, 100 * (index % 10))),
    );
    model.setSystem({
        id: 'stanton',
        checksum: 'crowd',
        tones: {},
        objects: [
            ...[...model.objects.values()].filter(({ systemId }) => systemId === 'stanton'),
            ...planets,
            ...moons,
            ...camps,
        ],
    });
    return model;
}

/** Lists what a text or mark must not lie on: names, badges, foreign markers and buttons. */
const obstacles = ({ scene, markup }, { covered = [] }) => [
    ...scene.labels.map(({ id, box }) => [`the name of ${id}`, box]),
    ...drawnBoxes(markup, 'class="map-badge[^"]*"').map((box) => ['a badge', box]),
    ...scene.nodes
        .filter(({ own }) => !own)
        .map(({ id, x, y, r }) => [`the marker of ${id}`, [x - r, y - r, x + r, y + r]]),
    ...covered.map((box) => ['a button', box]),
];

/** The gap between a box and the nearest point of a line. */
const gapTo = ([left, top, right, bottom], points) =>
    Math.min(
        ...points.slice(1).flatMap((to, index) =>
            Array.from({ length: 101 }, (_, step) => {
                const [x, y] = to.map(
                    (end, axis) => points[index][axis] + ((end - points[index][axis]) * step) / 100,
                );
                return Math.hypot(
                    Math.max(left - x, 0, x - right),
                    Math.max(top - y, 0, y - bottom),
                );
            }),
        ),
    );

for (const [name, View] of Object.entries(VIEWS)) {
    for (const size of [SIZE, LOW_PHONE]) {
        const points = ['hurston', 'Crusader', 'ArcCorp'];
        const paths = [
            way(points.slice(0, 2), { label: '\u2248 31,9 Gm · 3:44 min', look: 'measure' }),
            way(points.slice(1), { label: '\u2248 42,3 Gm · 4:48 min', look: 'measure' }),
        ];
        const badges = points.map((on, index) => badge(on, 'ABC'[index]));
        const drawn = draw(crowded(), 'stanton', { paths, badges }, { view: new View(), size });
        const written = drawn.overlay.paths.filter(({ label }) => label !== null);
        assert.equal(
            written.length,
            size === SIZE ? paths.length : LOW_PHONE_TEXTS[name],
            `${name}, ${size.width}: texts with a free spot`,
        );
        for (const { label, runs } of drawn.overlay.paths) {
            if (label === null) continue;
            for (const [what, box] of obstacles(drawn, size)) {
                assert.ok(
                    !covers(label.box, box),
                    `${name}, ${size.width}: ${label.text} on ${what}`,
                );
            }
            const gap = Math.min(...runs.map((run) => gapTo(label.box, run.points)));
            assert.ok(
                gap <= MOST_GAP,
                `${name}, ${size.width}: ${label.text} lies ${gap} px off its line`,
            );
            for (const other of drawn.overlay.paths.filter((path) => path.runs !== runs)) {
                const near = Math.min(...other.runs.map((run) => gapTo(label.box, run.points)));
                assert.ok(
                    near >= gap - ROUNDING,
                    `${name}, ${size.width}: ${label.text} lies nearer to another way`,
                );
            }
        }

        const leaving = {
            paths: [way(['lorville', 'Crusader'], { next: 'B', look: 'measure' })],
            badges: [badge('lorville', 'A')],
        };
        const planet = draw(crowded(), 'hurston', leaving, { view: new View(), size });
        const [{ at, width }] = planet.overlay.exits;
        const mark = [at[0] - width / 2, at[1] - 11, at[0] + width / 2, at[1] + 11];
        for (const [what, box] of obstacles(planet, size)) {
            assert.ok(!covers(mark, box), `${name}, ${size.width}: the exit mark lies on ${what}`);
        }
    }
}

for (const [name, View] of Object.entries(VIEWS)) {
    const label = '\u2248 95,7 Gm · 5:37 min';
    for (const angle of [0.2, 0.4, 0.6, 0.8]) {
        const model = twoSystems();
        const arm = (id, turn) =>
            object(id, 'STATION', [2e7 * Math.sin(turn), 2e7 * Math.cos(turn), 0]);
        const [sun, tip] = [model.objects.get('sun'), object('tip', 'STATION', [0, -2e7, 0])];
        const objects = [sun, tip, arm('right', angle), arm('left', -angle)];
        model.setSystem({ id: 'stanton', checksum: 'narrow', tones: {}, objects });
        const paths = [
            way(['right', 'tip'], { label, look: 'measure' }),
            way(['tip', 'left'], { label, look: 'measure' }),
        ];
        const { overlay } = draw(model, 'stanton', { paths }, { view: new View(), size: PHONE });
        const [there, back] = overlay.paths;
        for (const [own, other] of [
            [there, back],
            [back, there],
        ]) {
            if (own.label === null) continue;
            const [near, far] = [own, other].map(({ runs }) =>
                Math.min(...runs.map((run) => gapTo(own.label.box, run.points))),
            );
            assert.ok(near <= far + ROUNDING, `${name}, ${angle}: a text at the wrong way`);
        }
        if (name === 'top') assert.ok(there.label && back.label, `${angle}: both have room`);
    }
}
{
    const rows = ['Aberdeen', 'Arial', 'Ita', 'Magda', 'everus', 'lorville'];
    const label = '\u2248 31,9 Mm · 3:44 min · 2 Umwege';
    const paths = rows
        .slice(1)
        .map((id, index) => way([rows[index], id], { label, look: 'measure' }));
    const badges = rows.map((on, index) => badge(on, 'ABCDEF'[index]));
    for (const size of [SIZE, LOW_PHONE, PHONE]) {
        const { overlay } = draw(
            crowded(),
            'hurston',
            { paths, badges },
            { view: new SchemaView(), size },
        );
        for (const { label: text, runs } of overlay.paths) {
            if (text === null) continue;
            const gap = Math.min(...runs.map((run) => gapTo(text.box, run.points)));
            assert.ok(gap <= MOST_GAP, `${size.width}: a long text lies ${gap} px off its line`);
        }
    }
}

{
    const far = object('to-pyro', 'GATEWAY', [-30_000_000, 0, 0]);
    const model = twoSystems();
    model.setSystem({
        id: 'stanton',
        checksum: 'edge',
        tones: {},
        objects: [model.objects.get('sun'), model.objects.get('hurston'), far],
    });
    const next = 'B · C · D · E · F · G · H';
    const paths = [way(['hurston', 'to-pyro', 'to-stanton', 'ruin'], { next })];
    const { scene, overlay } = draw(model, 'stanton', { paths }, { size: PHONE });
    const [{ at, width }] = overlay.exits;
    const [x, y] = spotOf(scene, 'to-pyro');
    assert.ok(x < width / 2, 'the mark is wider than its place allows');
    assert.equal(at[0], width / 2 + 2, 'it moves in from the edge of the map');
    const [gap, name] = [Math.abs(at[1] - y), scene.labels.find(({ id }) => id === 'to-pyro')];
    assert.ok(gap > 0 && gap < 50, 'and stays right above or below its place');
    assert.ok(!covers([at[0] - width / 2, at[1] - 11, at[0] + width / 2, at[1] + 11], name.box));
}

{
    const covered = { ...SIZE, covered: [] };
    const data = { badges: [badge('everus', 'A')] };
    const [free] = drawnBoxes(draw(twoSystems(), 'hurston', data).markup, 'class="map-badge[^"]*"');
    covered.covered.push([free[0] + 5, free[1] - 10, free[2] + 5, free[3] - 5]);
    const { markup } = draw(twoSystems(), 'hurston', data, { size: covered });
    const [moved] = drawnBoxes(markup, 'class="map-badge[^"]*"');
    assert.ok(!covers(moved, covered.covered[0]), 'a badge keeps out from under the buttons');
}
