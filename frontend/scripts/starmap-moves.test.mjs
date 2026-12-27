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
 * Tests of the movement through the levels of the starmap (REQ-MAP-011, REQ-MAP-012, REQ-MAP-027):
 * keyboard, tap, zoom and pinch, the pause after a level, the smooth movement and its cut, and the
 * words a screen reader hears.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';
import { TEXTS } from './starmap-dictionary.mjs';

const source = flattenModule([
    'starmap/starmap-navigator.js',
    'starmap/starmap-view-top.js',
    'starmap/starmap-view-schema.js',
    'starmap/starmap-scene.js',
    'starmap/starmap-layers.js',
    'starmap/starmap-glide.js',
    'starmap/starmap-gestures.js',
    'starmap/starmap-keys.js',
    'starmap/starmap-voice.js',
]);
globalThis.window = {
    krtMapI18n: TEXTS,
    krtI18nText: (value) => value,
};
const {
    StarmapModel,
    TopView,
    SchemaView,
    MapNavigator,
    composeScene,
    LayerRegistry,
    Glide,
    bindGestures,
    keyAction,
    describeNode,
    describeStep,
} = vm.runInThisContext(`(() => { ${source}
return { StarmapModel, TopView, SchemaView, MapNavigator, composeScene, LayerRegistry, Glide, bindGestures, keyAction,
    describeNode, describeStep }; })()`);

const KM = 1000;
const SIZE = { width: 1000, height: 800, touch: false };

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

/** Builds a navigator over three systems, one with a planet, its moon and an outpost there. */
function navigator(extra = [], view = new TopView(), size = SIZE) {
    const model = new StarmapModel();
    model.setOverview({
        systems: ['nyx', 'pyro', 'stanton'].map((id) => ({ id, name: id, counts: [] })),
        connections: [],
    });
    model.setSystem({
        id: 'stanton',
        checksum: 'a',
        tones: {},
        objects: [
            object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
            object('hurston', 'CELESTIAL_BODY', [10_000_000, 0, 0], {
                body: 'PLANET',
                radius: 1e6,
            }),
            object('arial', 'CELESTIAL_BODY', [10_050_000, 0, 0], {
                body: 'MOON',
                bodyId: 'hurston',
                radius: 3e5,
            }),
            object('outpost', 'OUTPOST', [10_050_100, 100, 260], { bodyId: 'arial' }),
            object('gate', 'GATEWAY', [0, 40_000_000, 0]),
            ...extra,
        ],
    });
    const under = new MapNavigator(model, view);
    const nodes = () => {
        const { focus, selected, cursor } = under.place;
        return composeScene(
            under.view.frame(model, focus, size),
            size,
            { selected, cursor },
            { layers: new LayerRegistry().collect(model), model },
        ).nodes;
    };
    /** Does what the page does for a key. */
    const press = (key, held = false) => {
        const action = keyAction({ key });
        const screen = { size, nodes: nodes(), held };
        if (action.does === 'move') under.moveCursor(action.direction, screen);
        else if (action.does === 'zoom') under.step(action.direction, screen);
        else if (action.does === 'escape') under.escape();
        else
            under.activate(
                screen.nodes.find(({ id }) => id === under.place.cursor),
                size,
            );
    };
    return { under, nodes, press };
}

/** Moves the cursor with the arrow keys until it stands on a node. */
function walkTo({ under, nodes, press }, id) {
    for (let step = 0; step < 12 && under.place.cursor !== id; step++) {
        const from = nodes().find((node) => node.id === under.place.cursor);
        const to = nodes().find((node) => node.id === id);
        assert.ok(to, `${id} is on screen`);
        const [dx, dy] = from ? [to.x - from.x, to.y - from.y] : [1, 0];
        press(
            Math.abs(dx) > Math.abs(dy)
                ? dx > 0
                    ? 'ArrowRight'
                    : 'ArrowLeft'
                : dy > 0
                  ? 'ArrowDown'
                  : 'ArrowUp',
        );
    }
    assert.equal(under.place.cursor, id, `the arrow keys reach ${id}`);
}

for (const View of [TopView, SchemaView]) {
    const map = navigator([], new View());
    for (const id of ['stanton', 'hurston', 'arial']) {
        walkTo(map, id);
        map.press('Enter');
        assert.equal(map.under.place.focus, id, `Enter goes into ${id}`);
    }
    walkTo(map, 'outpost');
    map.press('Enter');
    assert.equal(map.under.place.selected, 'outpost');
    map.press('Escape');
    assert.equal(map.under.place.selected, null, 'Escape clears the selection first');
    for (const [level, left] of [
        ['hurston', 'arial'],
        ['stanton', 'hurston'],
        [null, 'stanton'],
    ]) {
        map.press('Escape');
        assert.equal(map.under.place.focus, level);
        assert.equal(map.under.place.cursor, left, 'the cursor stands on what was left');
    }
    assert.equal(map.under.escape(), false, 'the overview has no level above');
}

for (const View of [TopView, SchemaView]) {
    const { under, nodes } = navigator([], new View());
    under.go('arial');
    const about = [500, 400];
    /** Zooms out by a wheel that turns without a rest from one time to another. */
    const turn = (from, to) => {
        for (let now = from; now <= to; now += 50) {
            under.zoomBy(0.8, about, { size: SIZE, nodes: nodes(), now });
        }
    };
    turn(0, 5000);
    assert.equal(under.place.focus, 'hurston', 'one movement leaves exactly one level');
    turn(5400, 5500);
    assert.equal(under.place.focus, 'hurston', 'the next one rests 0.6 s');
    turn(6200, 7000);
    assert.equal(under.place.focus, 'stanton');
}

for (const View of [TopView, SchemaView]) {
    const { under, nodes } = navigator([], new View());
    under.go('stanton');
    const planet = nodes().find(({ id }) => id === 'hurston');
    for (let now = 0; under.place.focus === 'stanton' && now < 2000; now += 50) {
        under.zoomBy(1.2, [planet.x, planet.y], { size: SIZE, nodes: nodes(), now });
    }
    assert.equal(under.place.focus, 'hurston', 'zooming into a planet enters it');
    assert.equal(under.view.scale, 1, 'the new level is shown whole');
}

for (const size of [
    SIZE,
    { width: 1600, height: 500, touch: false },
    { width: 360, height: 640, touch: true },
]) {
    for (const View of [TopView, SchemaView]) {
        for (const id of ['nyx', 'pyro', 'stanton']) {
            const { under, nodes } = navigator([], new View(), size);
            const { x, y } = nodes().find((node) => node.id === id);
            for (let now = 0; under.place.focus === null && now < 5000; now += 50) {
                under.zoomBy(1.2, [x, y], { size, nodes: nodes(), now });
            }
            assert.equal(under.place.focus, id, `the wheel enters ${id} on ${size.width} px`);
        }
    }
}

{
    const { under, press } = navigator();
    under.go('stanton');
    press('+');
    assert.equal(under.view.scale, 1.6);
    press('-');
    assert.equal(under.view.scale, 1);
    press('-', true);
    assert.equal(under.place.focus, 'stanton', 'a held key never leaves a level');
    press('-');
    assert.equal(under.place.focus, null);
}

{
    const { under, press } = navigator();
    under.go('stanton');
    under.view.zoom(20, [500, 400], SIZE, 'stanton');
    const before = under.view.look();
    press('ArrowLeft');
    press('ArrowLeft');
    assert.ok(under.view.look().centre.x < before.centre.x, 'a zoomed level moves by arrow keys');
}

{
    const twins = ['a', 'b', 'c'].map((id) => object(id, 'OUTPOST', [0, -20_000_000, 0]));
    const { under, nodes } = navigator(twins);
    under.go('stanton');
    const group = () => nodes().find(({ type }) => type === 'group');
    let taps = 0;
    while (under.place.listed === null && taps++ < 10) under.activate(group(), SIZE);
    assert.deepEqual(
        [...under.place.listed].sort(),
        ['a', 'b', 'c'],
        'places of one spot are listed',
    );
    assert.ok(under.view.scale > 8, 'after the group was zoomed into');
    under.open('b', SIZE);
    assert.equal(under.place.selected, 'b');
    assert.equal(under.place.listed, null);
    under.activate(null, SIZE);
    assert.equal(under.place.selected, null, 'the empty map clears the selection');
}

{
    const { under, nodes } = navigator([
        object('wreck', 'INSTALLATION', [0, -20_000_000, 0], { shownAtFirst: false }),
    ]);
    const { model } = under;
    const shown = () => model.shows(model.objects.get('wreck'));
    const look = () => {
        under.look('wreck', SIZE);
        assert.equal(under.place.selected, null);
        assert.equal(shown(), true, 'what a member looks at shows');
    };
    look();
    under.activate(null, SIZE);
    assert.equal(shown(), false, 'until they choose the empty map');
    look();
    under.view.reset();
    under.activate(
        nodes().find(({ id }) => id === 'gate'),
        SIZE,
    );
    under.deselect();
    assert.equal(shown(), false, 'or something else');
}

{
    const { under } = navigator();
    under.open('outpost', SIZE);
    assert.deepEqual([under.place.focus, under.place.selected], ['arial', 'outpost']);
    assert.equal(under.view.scale, 3, 'a place opened from the list is shown nearer');
}

/** Runs a glide with frames fired by hand and collects the drawn zooms. */
function glide(still) {
    const view = {
        point: { centre: { x: 0, y: 0 }, scale: 1 },
        look: () => view.point,
        lookAt: (point) => {
            view.point = point;
        },
    };
    const frames = [];
    const drawn = [];
    const clock = {
        request: (step) => frames.push(step),
        cancel: () => frames.splice(0),
        still: () => still,
    };
    const running = new Glide(view, () => drawn.push(view.point.scale), clock);
    const zoom = (scale, same = true) =>
        running.run(() => {
            view.point = { centre: { x: 1, y: 0 }, scale };
            return same;
        });
    return { view, frames, drawn, running, zoom };
}

{
    const moving = glide(false);
    moving.zoom(4);
    for (const now of [0, 100, 240]) moving.frames.shift()(now);
    assert.equal(moving.drawn[0], 1);
    assert.ok(moving.drawn[1] > 1 && moving.drawn[1] < 4);
    assert.equal(moving.drawn[2], 4);
    assert.equal(moving.frames.length, 0, 'a movement ends');

    moving.zoom(8);
    moving.frames.shift()(0);
    moving.running.finish();
    assert.equal(moving.view.point.scale, 8, 'a new gesture ends the movement at its goal');

    const reduced = glide(true);
    reduced.zoom(4);
    assert.deepEqual([reduced.drawn, reduced.frames.length], [[4], 0], 'no movement, a cut');
    const level = glide(false);
    level.zoom(4, false);
    assert.deepEqual([level.drawn, level.frames.length], [[4], 0], 'another level appears at once');
}

{
    const listeners = {};
    const heard = [];
    const area = {
        getBoundingClientRect: () => ({ left: 10, top: 20 }),
        setPointerCapture: () => {},
        addEventListener: (type, listener) => {
            listeners[type] = listener;
        },
    };
    bindGestures(area, {
        onTap: (at) => heard.push(['tap', ...at]),
        onPan: (dx, dy) => heard.push(['pan', dx, dy]),
        onZoom: (factor, about) => heard.push(['zoom', factor, ...about]),
    });
    const fire = (type, pointerId, clientX, clientY, extra = {}) =>
        listeners[type]({
            pointerId,
            clientX,
            clientY,
            button: 0,
            pointerType: 'touch',
            preventDefault: () => {},
            ...extra,
        });
    const take = () => heard.splice(0);

    fire('pointerdown', 1, 110, 120);
    fire('pointermove', 1, 115, 120);
    fire('pointerup', 1, 115, 120);
    assert.deepEqual(take(), [['tap', 100, 100]], 'a finger that trembles still taps');

    fire('pointerdown', 1, 110, 120);
    fire('pointermove', 1, 140, 120);
    fire('pointerup', 1, 140, 120);
    assert.deepEqual(take(), [['pan', 30, 0]], 'a drag does not tap');

    fire('pointerdown', 1, 110, 120);
    fire('pointerdown', 2, 210, 120);
    fire('pointermove', 2, 310, 120);
    fire('pointerup', 2, 310, 120);
    fire('pointerup', 1, 110, 120);
    assert.deepEqual(take(), [
        ['pan', 50, 0],
        ['zoom', 2, 200, 100],
    ]);

    fire('pointerdown', 1, 110, 120, { button: 2 });
    fire('pointerup', 1, 110, 120, { button: 2 });
    assert.deepEqual(take(), [], 'the right button does nothing');

    fire('wheel', 0, 60, 70, { deltaY: -100, deltaMode: 0 });
    fire('wheel', 0, 60, 70, { deltaY: 3, deltaMode: 1 });
    const [nearer, farther] = take();
    assert.ok(nearer[1] > 1 && farther[1] < 1);
    assert.deepEqual(nearer.slice(2), [50, 50]);
}

{
    assert.equal(keyAction({ key: '+', ctrlKey: true }), null, 'the browser keeps its own zoom');
    assert.equal(keyAction({ key: 'Tab' }), null);
    assert.equal(keyAction({ key: 'constructor' }), null);
    const place = { name: 'Everus', type: 'place', kind: 'STATION', count: null, members: [] };
    assert.equal(describeNode(place), 'Everus, kind.STATION{0}');
    assert.equal(
        describeNode({ ...place, name: 'Arial', type: 'moon', count: 1 }),
        'Arial, body.MOON{0}, place{0}',
    );
    assert.equal(describeNode({ ...place, type: 'group', members: ['a', 'b'] }), 'places2');

    const nowhere = { focus: 'arial', selected: null, cursor: null, listed: null };
    const chosen = { ...nowhere, selected: 'everus' };
    const open = { ...nowhere, listed: ['a', 'b'] };
    const say = (before, after) => describeStep(before, after, (id) => id.toUpperCase());
    assert.equal(say(nowhere, chosen), 'selectedEVERUS');
    assert.equal(say(open, chosen), 'selectedEVERUS');
    assert.equal(say(nowhere, open), 'listed2');
    assert.equal(say(chosen, nowhere), 'cleared{0}');
    assert.equal(say(open, nowhere), 'cleared{0}');
    assert.equal(say(chosen, chosen), '', 'a step that keeps the choice says nothing');
    assert.equal(say(chosen, { ...nowhere, focus: 'hurston' }), '', 'a new level is named instead');
}
