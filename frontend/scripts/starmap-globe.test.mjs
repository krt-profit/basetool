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
 * Tests of the starmap's view *3D* (REQ-MAP-026, REQ-MAP-028): how it turns, zooms and hides the far
 * side, and that the 3D drawing, run with three.js and a renderer that only keeps what it is given,
 * shows every body where the view places its marker.
 */

import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';

const SCRIPTS = new URL('../src/main/resources/static', import.meta.url);
registerHooks({
    resolve: (specifier, context, next) =>
        specifier.startsWith('/js/')
            ? { url: `${SCRIPTS}${specifier}`, format: 'module', shortCircuit: true }
            : next(specifier, context),
});
globalThis.window = {
    devicePixelRatio: 3,
    getComputedStyle: () => ({ getPropertyValue: () => '#336699' }),
};
globalThis.document = { documentElement: {} };

const { GlobeView } = await import('/js/starmap/starmap-view-globe.js');
const { axesOf, facing, projected, PITCH_LIMIT } =
    await import('/js/starmap/starmap-globe-space.js');
const { GlobeDrawing } = await import('/js/starmap/starmap-globe.js');
const { StarmapModel } = await import('/js/starmap/starmap-model.js');
const { starsInView } = await import('/js/starmap/starmap-starfield.js');
const { ColorManagement, Vector3 } = await import('/js/vendor/three.js');

const KM = 1000;
const SIZE = { width: 1000, height: 800, touch: false };
const FAR = 12_850_457;

/** Compares two numbers with a tolerance. */
function near(actual, expected, message = '', tolerance = 1e-6) {
    assert.ok(Math.abs(actual - expected) < tolerance, `${message} ${actual} is not ${expected}`);
}

/** One object of an answer at a position in kilometres from Hurston, which lies on the x axis. */
function object(id, kind, [x, y, z], extra = {}) {
    return {
        id,
        name: id,
        kind,
        bodyId: 'hurston',
        position: { x: (FAR + x) * KM, y: y * KM, z: z * KM },
        drawn: true,
        shownAtFirst: true,
        ...extra,
    };
}

const model = new StarmapModel();
model.setOverview({ systems: [{ id: 'stanton', name: 'Stanton', counts: [] }], connections: [] });
model.setSystem({
    id: 'stanton',
    checksum: 'a',
    tones: {},
    objects: [
        object('sun', 'CELESTIAL_BODY', [-FAR, 0, 0], { body: 'STAR', bodyId: null }),
        object('hurston', 'CELESTIAL_BODY', [0, 0, 0], {
            body: 'PLANET',
            bodyId: null,
            radius: 1000 * KM,
            surfaceType: 'DESERT',
        }),
        object('arial', 'CELESTIAL_BODY', [0, -50_000, 9000], { body: 'MOON', radius: 300 * KM }),
        object('near-side', 'OUTPOST', [0, -1000, 0]),
        object('far-side', 'OUTPOST', [0, 1000, 0]),
        object('north', 'OUTPOST', [0, 0, 1000]),
        object('occulted', 'STATION', [0, 3000, -100]),
    ],
});

/** The node of an object on a level. */
const nodeOf = (view, id, focus = 'hurston') =>
    view.frame(model, focus, SIZE).nodes.find((node) => node.id === id);

{
    const straight = axesOf({ yaw: 0, pitch: Math.PI / 2 });
    [
        [straight.right, [1, 0, 0]],
        [straight.up, [0, 1, 0]],
        [straight.towards, [0, 0, 1]],
    ].forEach(([axis, wanted]) =>
        axis.forEach((value, index) => near(value, wanted[index], 'from above it is Aufsicht')),
    );
    for (const at of [
        [1, 2, 0.5],
        [-1, -0.2, -2],
        [0, 0, 1],
    ]) {
        const turn = facing(at, { yaw: 20, pitch: 0 });
        const { x, depth } = projected(at, axesOf(turn));
        near(x, 0, 'a faced point lies on the middle line');
        assert.ok(depth > 0 && Math.abs(turn.pitch) <= PITCH_LIMIT);
        assert.ok(Math.abs(turn.yaw - 20) <= Math.PI, 'the globe turns the shorter way');
    }
}

{
    const view = new GlobeView();
    const frame = view.frame(model, 'hurston', SIZE);
    const ids = frame.nodes.map(({ id }) => id);
    assert.deepEqual(ids.sort(), ['arial', 'hurston', 'near-side', 'north']);
    assert.deepEqual([...frame.behind].sort(), ['far-side', 'occulted'], 'the globe hides them');
    assert.deepEqual(
        frame.globe.spheres.map(({ id, surface }) => [id, surface]),
        [['hurston', 'desert']],
        'a small moon stays a disc',
    );
    assert.equal(nodeOf(view, 'hurston').solid, true);
    assert.equal(nodeOf(view, 'arial').solid, false);
    assert.equal(frame.globe.rings.length, 1);
    assert.ok(frame.globe.rings[0].z > 0, 'the ring runs at the height of its moon');

    view.bringIntoView('far-side', model, 'hurston', SIZE);
    const turned = nodeOf(view, 'far-side');
    near(turned.x, SIZE.width / 2, 'a chosen place on the far side comes to the front');
    near(turned.y, SIZE.height / 2);
    assert.ok(view.frame(model, 'hurston', SIZE).behind.has('near-side'));
    view.reset();
    assert.ok(view.frame(model, 'hurston', SIZE).behind.has('far-side'));
}

{
    const view = new GlobeView();
    const before = nodeOf(view, 'near-side');
    view.pan(3, 0, SIZE, 'hurston');
    const moved = nodeOf(view, 'near-side');
    near(moved.x - before.x, 3, 'the ground follows the finger', 0.1);
    view.pan(0, 1e6, SIZE, 'hurston');
    assert.equal(view.turn.pitch, PITCH_LIMIT, 'the globe never tips over');
    const seen = view.look();
    view.reset();
    view.lookAt(seen);
    assert.deepEqual(view.look(), seen, 'a glide can bring the globe back');

    view.reset();
    const moon = nodeOf(view, 'arial');
    view.zoom(2, [moon.x, moon.y], SIZE, 'hurston');
    near(nodeOf(view, 'arial').x, moon.x, 'the point zoomed about stays');
    near(nodeOf(view, 'arial').y, moon.y);
    view.zoom(0.1, [0, 0], SIZE, 'hurston');
    assert.deepEqual([view.scale, view.centre], [1, { x: 0, y: 0 }]);

    const overview = view.frame(model, null, SIZE);
    assert.deepEqual(overview.globe.spheres, []);
    const system = overview.nodes[0];
    view.zoom(2, [500, 400], SIZE, null);
    view.pan(40, 0, SIZE, null);
    near(view.frame(model, null, SIZE).nodes[0].x, system.x + 40, 'the overview moves');
}

{
    const calls = [];
    const renderer = {
        setPixelRatio: (ratio) => calls.push(['ratio', ratio]),
        setSize: (...size) => calls.push(['size', ...size]),
        setClearAlpha: (alpha) => calls.push(['clearAlpha', alpha]),
        clear: () => calls.push(['clear']),
        clearDepth: () => calls.push(['clearDepth']),
        render: (scene, camera) => {
            scene.updateMatrixWorld();
            camera.updateMatrixWorld();
            calls.push(['render', scene, camera]);
        },
    };
    const drawing = new GlobeDrawing({}, renderer);
    const view = new GlobeView();
    const COVERED = { ...SIZE, covered: [[920, 500, 988, 788]] };
    view.pan(120, -60, COVERED, 'hurston');
    view.zoom(3, [620, 300], COVERED, 'hurston');
    const frame = view.frame(model, 'hurston', COVERED);
    drawing.draw(frame.globe, COVERED, true);
    assert.deepEqual(
        calls.map(([name]) => name),
        ['ratio', 'size', 'clearAlpha', 'clear', 'render', 'clearDepth', 'render'],
        'the star field first, then the bodies over it',
    );
    assert.deepEqual(calls[0], ['ratio', 2], 'a very fine screen is drawn at two pixels per pixel');
    assert.deepEqual(calls[1], ['size', 1000, 800, false]);
    assert.deepEqual(calls[2], ['clearAlpha', 0], 'the canvas colour of the page shows through');

    const [, space, camera] = calls.at(-1);
    const onScreen = (point) => {
        const { x, y } = point.project(camera);
        return [((x + 1) / 2) * SIZE.width, ((1 - y) / 2) * SIZE.height];
    };
    const own = frame.nodes.find(({ id }) => id === 'hurston');
    const body = space.children.find((child) => child.isMesh);
    const [x, y] = onScreen(body.position.clone());
    near(x, own.x, 'the sphere lies under its node', 1e-3);
    near(y, own.y, '', 1e-3);
    const edge = body.position.clone();
    edge.addScaledVector(new Vector3(...frame.globe.axes.right), body.scale.x);
    near(onScreen(edge)[0] - x, own.r, 'and is as large', 1e-3);
    const ring = space.children.find((child) => child.isLineLoop);
    const moon = frame.nodes.find(({ id }) => id === 'arial');
    const onRing = new Vector3(0, -1, 0).applyMatrix4(ring.matrixWorld);
    onScreen(onRing).forEach((value, axis) =>
        near(value, axis === 0 ? moon.x : moon.y, 'the ring runs through its moon', 1e-3),
    );

    const [, sky, skyCamera] = calls[4];
    const stars = sky.children[0].geometry.getAttribute('position').count;
    assert.equal(stars, starsInView(SIZE, Math.PI / 3));
    let seen = 0;
    const places = sky.children[0].geometry.getAttribute('position');
    for (let index = 0; index < stars; index++) {
        const point = new Vector3().fromBufferAttribute(places, index);
        const ahead = point.dot(new Vector3(...frame.globe.axes.towards)) < 0;
        const at = point.project(skyCamera);
        if (ahead && Math.abs(at.x) < 1 && Math.abs(at.y) < 1) seen += 1;
    }
    near(seen, (SIZE.width * SIZE.height) / 5200, 'one star per 5,200 square pixels', 30);

    const [at, uv] = ['position', 'uv'].map((name) => body.geometry.getAttribute(name));
    const top = Array.from({ length: uv.count }, (_none, index) => index).filter(
        (index) => uv.getY(index) === 1,
    );
    assert.ok(top.length > 0);
    top.forEach((index) => near(at.getZ(index), 1, 'the north of a painted surface lies on +z'));

    calls.length = 0;
    const painted = body.material.map;
    drawing.draw(view.frame(model, null, SIZE).globe, SIZE, false);
    assert.equal(calls.filter(([name]) => name === 'render').length, 1, 'no star field when off');
    assert.equal(body.visible, false, 'the overview shows no sphere');
    assert.equal(ring.visible, false);
    drawing.draw(view.frame(model, 'hurston', SIZE).globe, SIZE, false);
    assert.equal(body.visible, true);
    assert.equal(body.material.map, painted, 'a body is painted once');
    assert.equal(ColorManagement.enabled, true, 'only a renderer of its own changes the colours');
}

console.log('starmap globe: all checks passed');
