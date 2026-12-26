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
globalThis.triedSpots = 0;
/** The module that prices a spot, with a count of the spots priced. */
const ROOM = flattenModule('starmap/starmap-room.js').replace(
    'function roomCost(',
    `function roomCost(size, taken) {
    const cost = pricedRoom(size, taken);
    return (box) => {
        globalThis.triedSpots += 1;
        return cost(box);
    };
}
function pricedRoom(`,
);
const source = flattenModule(
    [
        'starmap/starmap-view-top.js',
        'starmap/starmap-view-schema.js',
        'starmap/starmap-view-globe.js',
        'starmap/starmap-scene.js',
        'starmap/starmap-svg.js',
        'starmap/starmap-layers.js',
    ],
    { '/js/starmap/starmap-room.js': ROOM },
);
const {
    StarmapModel,
    TopView,
    SchemaView,
    GlobeView,
    composeScene,
    sceneMarkup,
    LayerRegistry,
    outerRadius,
    overlap,
    runsThrough,
} = vm.runInThisContext(`(() => { ${source}
return { StarmapModel, TopView, SchemaView, GlobeView, composeScene, sceneMarkup, LayerRegistry,
    outerRadius, overlap, runsThrough }; })()`);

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

/** Draws a level, with the names as they stood in the drawing before when one is given. */
function draw(view, model, focus, size, chosen = NOTHING, names = undefined) {
    const over = { layers: new LayerRegistry().collect(model), model };
    return composeScene(view.frame(model, focus, size), size, chosen, over, names);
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

/** How far beside a mark its name begins at most, in pixels; one farther away stands apart. */
const BESIDE = 10;

/** How far apart a name may stand from its mark, in pixels. */
const APART = 48;

/** By how much the letters are narrower than the drawing reckons, at most, in pixels. */
const NARROWER = 6;

/** The empty edge of the symbol of a place, in pixels. */
const SYMBOL_EDGE = 1;

/** The map area as the page has it in some windows. */
const SIZES = Object.entries({
    '375x812': { width: 375, height: 301, touch: true, rows: TWO_ROWS },
    '844x390': { width: 464, height: 269, touch: true, rows: ONE_ROW },
    '1024x768': { width: 644, height: 583, touch: false, rows: ONE_ROW, roomy: true },
    '1280x420': { width: 980, height: 291, touch: false, rows: ONE_ROW },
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

/** Measures how far a point lies from a box. */
const toBox = ([x, y], [left, top, right, bottom]) =>
    Math.hypot(Math.max(left - x, 0, x - right), Math.max(top - y, 0, y - bottom));

/** The points of a line, one pixel apart or closer. */
function pointsOf([from, to]) {
    const steps = Math.ceil(Math.hypot(to[0] - from[0], to[1] - from[1]));
    return Array.from({ length: steps + 1 }, (_, step) =>
        [0, 1].map((axis) => from[axis] + ((to[axis] - from[axis]) * step) / steps),
    );
}

/** Whether two lines cross. */
function cross(one, other) {
    const side = ([from, to], [x, y]) =>
        Math.sign((to[0] - from[0]) * (y - from[1]) - (to[1] - from[1]) * (x - from[0]));
    return (
        side(one, other[0]) !== side(one, other[1]) && side(other, one[0]) !== side(other, one[1])
    );
}

/** Whether a node is a star, a planet or a moon that a name may belong to. */
const isBody = ({ type }) => ['star', 'planet', 'moon'].includes(type);

/** Checks that a name has a line exactly when it stands apart, and that the line leads to its mark. */
function assertLeadersLead({ nodes, labels, state }, { width, height, covered }, at) {
    for (const label of labels) {
        const node = nodes.find(({ id }) => id === label.id);
        const reach = outerRadius(node, state);
        const gap = toBox([node.x, node.y], letters(label)) - reach;
        const named = `${at}: ${label.text}, ${gap} px away,`;
        assert.ok(gap <= APART + NARROWER, `${named} is too far away`);
        if (label.leader === null) {
            assert.ok(gap <= BESIDE + NARROWER, `${named} has no line`);
            continue;
        }
        assert.ok(gap > BESIDE, `${named} has a line beside its mark`);
        assert.ok(label.body || label.selected, `${named} is a body or the chosen place`);
        const [from, to] = label.leader;
        const start = Math.hypot(from[0] - node.x, from[1] - node.y) - reach;
        assert.ok(start >= 0 && start <= 2, `${named} has a line from its own ring`);
        assert.ok(toBox(to, letters(label)) <= 3 + NARROWER, `${named} has a line to its name`);
        const map = [0, 0, width, height];
        const mayLeave = label.selected && toBox([node.x, node.y], map) > 0;
        for (const point of pointsOf(label.leader)) {
            assert.ok(mayLeave || toBox(point, map) === 0, `${named} has a line outside`);
            for (const other of nodes) {
                if (other === node || label.selected || (other.own && !isBody(node))) continue;
                const drawn = outerRadius(other, state) - (isBody(other) ? 0 : SYMBOL_EDGE);
                const away = Math.hypot(point[0] - other.x, point[1] - other.y);
                assert.ok(
                    away >= drawn - 1e-6,
                    `${named} has a line over ${other.type} ${other.id}`,
                );
            }
            for (const other of labels) {
                if (other === label) continue;
                assert.ok(
                    toBox(point, letters(other)) > 0,
                    `${named} has a line over ${other.text}`,
                );
            }
            for (const button of covered) {
                assert.ok(toBox(point, button) > 0, `${named} has a line under a button`);
            }
        }
        if (label.selected) continue;
        const lines = labels.filter((one) => one !== label && one.leader).map((one) => one.leader);
        for (const line of lines) {
            assert.ok(!cross(label.leader, line), `${named} has a line across another`);
        }
        for (const other of nodes.filter((one) => isBody(one) && !one.own && one !== node)) {
            const away = toBox([other.x, other.y], letters(label)) - other.r;
            assert.ok(away > BESIDE, `${named} reads as the name of ${other.id}`);
        }
    }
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
                assertLeadersLead(scene, size, at);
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

/** Checks that only the chosen object has a name when it lies wholly outside the map. */
function assertNamedAreSeen({ nodes, labels, state }, { width, height }, at) {
    for (const label of labels) {
        const node = nodes.find(({ id }) => id === label.id);
        const seen = toBox([node.x, node.y], [0, 0, width, height]) < outerRadius(node, state);
        assert.ok(seen || label.selected, `${at}: ${label.text} is out of sight`);
    }
}

const TURN = Math.PI / 180;

for (const { window, size } of SIZES) {
    for (const [name, View] of Object.entries({ TopView, GlobeView })) {
        for (const [model, focus] of [
            [pyro, 'pyro'],
            [hurston, HURSTON],
        ]) {
            for (const scale of [1, 1.5, 3, 6]) {
                for (const degrees of name === 'GlobeView' ? [0, 45, 60, 135, 200, 290] : [0]) {
                    for (const [x, y] of [
                        [0, 0],
                        [0.5, 0],
                        [0, -0.5],
                    ]) {
                        const view = new View();
                        view.lookAt({ centre: { x, y, yaw: degrees * TURN, pitch: 0.6 }, scale });
                        const scene = draw(view, model, focus, size);
                        const at = `${window}, ${name}, ${focus}, ${scale}, ${degrees}, ${x}, ${y}`;
                        assertLeadersLead(scene, size, at);
                        assertNamedAreSeen(scene, size, at);
                    }
                }
            }
        }
    }
}

/** Where each name stands relative to its object, by the object's id, in tenths of a pixel. */
function spotsOf({ nodes, labels }) {
    const rounded = (value) => Math.round(value * 10) / 10;
    return new Map(
        labels.map((label) => {
            const { x, y } = nodes.find(({ id }) => id === label.id);
            return [label.id, [rounded(label.x - x), rounded(label.y - y)]];
        }),
    );
}

/** How far a name in a drawing stands from the outermost ring of its object. */
const gapOf = ({ across, down, outer }) => Math.hypot(across, down) - outer;

/** From where on a name has jumped, in pixels relative to its object. */
const JUMP = 5;

/** The direction in which a name stands from its object, in radians. */
const directionOf = ({ across, down }) => Math.atan2(down, across);

/** The time between two drawings of a movement, in milliseconds. */
const FRAME = 1000 / 60;

/** How long a name stays shown or away at least while the map moves, in milliseconds. */
const HOLD = 300;

/** How much wider and higher the box is that the drawing keeps free around letters, at most. */
const KEPT_FREE = 12;

/** The letters of a name at the spot it is remembered at, or null without its object. */
function lettersAt({ text, anchor, across, down }, id, { nodes }) {
    const node = nodes.find((one) => one.id === id);
    if (!node) return null;
    const [x, y] = [node.x + across, node.y + down];
    return letters({ x, y, anchor, text, count: node.count, body: isBody(node) });
}

/** Makes a box larger on every side. */
const grown = ([left, top, right, bottom], by) => [left - by, top - by, right + by, bottom + by];

/** Whether something stands on or right beside the letters of a name. */
const isNear = (box, others) => others.some((other) => overlap(grown(box, KEPT_FREE), other) > 0);

/** The boxes of the other marks on the map. */
const marksOf = ({ nodes }, without) =>
    nodes
        .filter(({ own, id }) => !own && id !== without)
        .map(({ x, y, r }) => [x - r, y - r, x + r, y + r]);

/**
 * Checks the names of a map that moves: a place's keeps clear of everything; a body's may lie over
 * marks, but not over a name, and only a held one under a button. One with a line stands beside no other
 * body.
 */
function assertNamesMayPass(scene, { covered }, isHeld, at) {
    for (const label of scene.labels) {
        const box = letters(label);
        for (const other of scene.labels) {
            if (other === label) continue;
            const over = overlap(widened(box, 2), letters(other));
            assert.equal(over, 0, `${at}: ${label.text} on ${other.text}`);
            if (!label.leader || isHeld(label.id) || isHeld(other.id)) continue;
            for (const point of pointsOf(label.leader)) {
                const away = toBox(point, letters(other));
                assert.ok(away > 0, `${at}: the line of ${label.text} over ${other.text}`);
            }
        }
        for (const other of label.leader ? scene.nodes : []) {
            if (!isBody(other) || other.own || other.id === label.id) continue;
            const away = toBox([other.x, other.y], box) - other.r;
            assert.ok(away > BESIDE, `${at}: ${label.text} stands beside ${other.id}`);
        }
        const kept = [
            ...(label.body ? [] : marksOf(scene, label.id)),
            ...(isHeld(label.id) ? [] : covered),
        ];
        for (const other of kept) {
            assert.equal(overlap(box, other), 0, `${at}: ${label.text} on a mark or a button`);
        }
    }
}

/** Follows which names show from drawing to drawing, and how often each comes or goes. */
class NameWatch {
    constructor({ labels }) {
        this.names = new Map(
            labels.map(({ id, body }) => [id, { body, shown: true, since: -Infinity, changes: 0 }]),
        );
        this.drawings = 0;
        this.bodies = 0;
    }

    /** Whether a name has come back so lately that it stays. */
    isHeld(id, now) {
        const { shown, since } = this.names.get(id);
        return shown && now - since < HOLD;
    }

    /** Takes in the next drawing and checks what has come and gone. */
    follow(scene, last, now, { selected, at }) {
        const shown = new Set(scene.labels.map(({ id }) => id));
        for (const id of shown) assert.ok(this.names.has(id), `${at}: ${id} is a new name`);
        for (const [id, name] of this.names) {
            if (name.shown === shown.has(id)) continue;
            const passed = now - name.since;
            if (name.shown && passed < HOLD) {
                const box = lettersAt(last.get(id), id, scene);
                const others = scene.nodes.filter((node) => isBody(node) && node.id !== id);
                const misleads =
                    box &&
                    last.get(id).place === null &&
                    others.some(({ x, y, r }) => toBox([x, y], box) - r <= BESIDE + KEPT_FREE);
                const mayGo = !box || misleads || isNear(box, scene.labels.map(letters));
                assert.ok(mayGo, `${at}: ${id} goes after ${passed} ms`);
            } else if (!name.shown && id !== selected) {
                assert.ok(name.body, `${at}: the place ${id} comes back`);
                assert.ok(passed >= HOLD - 1e-6, `${at}: ${id} is back after ${passed} ms`);
            }
            Object.assign(name, { shown: shown.has(id), since: now, changes: name.changes + 1 });
        }
        this.drawings += 1;
        this.bodies += scene.labels.filter(({ body }) => body).length;
    }

    /** How often a name came or went, on average. */
    get changes() {
        const all = [...this.names.values()];
        return all.reduce((sum, { changes }) => sum + changes, 0) / all.length;
    }
}

/** How often a name may come or go in a full turn, on average. */
const MOST_CHANGES = 2;

/** How many of the seven bodies have a name in a full turn on a desktop at least, on average. */
const BODIES_IN_A_TURN = 5;

/** The movements that are checked: a full turn, a zoom in and out again, and drags over the map. */
const MOVEMENTS = [
    {
        named: 'turn',
        View: GlobeView,
        steps: Array.from({ length: 360 }, (_, step) => ({ yaw: step * TURN, scale: 1 })),
    },
    ...Object.values({ TopView, GlobeView }).map((View) => ({
        named: `zoom of ${View.name}`,
        View,
        steps: Array.from({ length: 80 }, (_, step) => ({
            yaw: 0,
            scale: 1.03 ** (40 - Math.abs(40 - step)),
        })),
    })),
    {
        named: 'zoom of a turned view',
        View: GlobeView,
        steps: Array.from({ length: 11 }, (_, step) => ({
            yaw: 45 * TURN,
            scale: 1.25 * 1.04 ** step,
        })),
    },
    ...[1, 1.5, 2, 2.5].map((scale) => ({
        named: `drag at ${scale}`,
        View: TopView,
        steps: Array.from({ length: 60 }, (_, step) => ({
            yaw: 0,
            scale,
            x: (step - 30) / 60,
            y: (30 - step) / 90,
        })),
    })),
];

/** The movements after which a name that keeps its spot leaves no room for two others. */
const twoMissing = [];

for (const { window, size } of SIZES) {
    for (const { named, View, steps } of MOVEMENTS) {
        for (const selected of [null, 'Bloom']) {
            const view = new View();
            const chosen = { selected, cursor: null };
            const look = ({ yaw, scale, x = 0, y = 0 }) =>
                view.lookAt({ centre: { x, y, yaw, pitch: 0.6 }, scale });
            look(steps[0]);
            let scene = draw(view, pyro, 'pyro', size, chosen);
            const watch = new NameWatch(scene);
            for (const [step, at] of steps.entries()) {
                const [now, { kept }] = [step * FRAME, scene];
                look(at);
                globalThis.triedSpots = 0;
                scene = draw(view, pyro, 'pyro', size, chosen, { kept, moving: true, now });
                const tried = globalThis.triedSpots;
                const where = `${window}, ${named}, ${selected}, step ${step}`;
                if (selected === null) {
                    assert.ok(tried <= kept.size, `${where}: ${tried} spots tried`);
                }
                watch.follow(scene, kept, now, { selected, at: where });
                for (const { id } of scene.labels.filter((one) => one.id !== selected)) {
                    const [spot, last] = [scene.kept.get(id), kept.get(id)];
                    const drift = Math.abs(gapOf(spot) - gapOf(last));
                    const turned = Math.abs(directionOf(spot) - directionOf(last));
                    assert.ok(drift < 0.01, `${where}: ${id} drifts away`);
                    assert.ok(turned < 0.001, `${where}: ${id} jumps to another side`);
                }
                if (selected === null) {
                    assertNamesMayPass(scene, size, (id) => watch.isHeld(id, now), where);
                } else if (scene.nodes.some(({ id }) => id === selected)) {
                    assert.ok(spotsOf(scene).has(selected), `${where}: the chosen name shows`);
                }
            }
            if (named === 'turn') {
                const often = watch.changes;
                assert.ok(often <= MOST_CHANGES, `${window}: a name changes ${often} times`);
                const seen = watch.bodies / watch.drawings;
                const enough = window !== '1280x800' || seen >= BODIES_IN_A_TURN;
                assert.ok(enough, `${window}: only ${seen} bodies have a name in a turn`);
            }
            const rest = draw(view, pyro, 'pyro', size, chosen, {
                kept: scene.kept,
                moving: false,
                now: steps.length * FRAME,
            });
            assertLeadersLead(rest, size, `${window}, ${named}, at rest`);
            if (selected === null) assertNamesStandFree(rest, size, `${window}, ${named}, at rest`);
            for (const label of selected === null ? scene.labels : []) {
                const { id, text, leader, body } = label;
                const isFree = !isNear(letters(label), marksOf(scene, id));
                if (leader !== null || text !== id || !body || !isFree) continue;
                const [now, last] = [rest, scene].map((one) => spotsOf(one).get(id));
                assert.deepEqual(now, last, `${window}, ${named}: ${id} has no reason to move`);
            }
            const again = draw(view, pyro, 'pyro', size, chosen, {
                kept: rest.kept,
                moving: false,
                now: steps.length * FRAME,
            });
            assert.deepEqual(
                spotsOf(again),
                spotsOf(rest),
                `${window}, ${named}: names stay at rest`,
            );
            const bodiesOf = ({ labels }) => labels.filter(({ body }) => body).length;
            const opened = bodiesOf(draw(view, pyro, 'pyro', size, chosen));
            const missing = opened - bodiesOf(rest);
            assert.ok(missing <= 2, `${window}, ${named}: ${missing} names are not back at rest`);
            if (missing === 2) twoMissing.push(`${window}, ${named}, ${selected}`);
        }
    }
}

assert.ok(twoMissing.length <= 1, `two names are missing after ${twoMissing.join('; ')}`);

/** Draws Pyro with signs at every object. */
function drawSigned(view, size, signs, names) {
    const everywhere = signs.flatMap((sign) => PYRO.map(([on]) => ({ on, sign })));
    const layers = { ...new LayerRegistry().collect(pyro), signs: everywhere };
    const over = { layers, model: pyro };
    return composeScene(view.frame(pyro, 'pyro', size), size, NOTHING, over, names);
}

{
    const { size } = SIZES.find(({ window }) => window === '1280x800');
    const show = (names) => drawSigned(new TopView(), size, ['stock-own', 'stock-unit'], names);
    const opened = show({ kept: null, moving: false, now: 0 });
    const moved = show({ kept: opened.kept, moving: true, now: FRAME });
    assert.ok(opened.labels.length > 0);
    assert.deepEqual(moved.labels, opened.labels, 'a name beyond its own signs stays as it is');
}

{
    const { size } = SIZES.find(({ window }) => window === '1280x800');
    const scene = drawSigned(new GlobeView(), size, ['stock-own', 'warning']);
    const { x, y } = scene.nodes[0];
    scene.overlay.badges.push({
        box: [x - 10, y - 8, x + 10, y + 8],
        text: '3',
        state: 'planned',
        look: 'route',
    });
    const markup = String(sceneMarkup(scene));
    const lastSign = markup.lastIndexOf('href="#krt-map-warning"');
    assert.ok(lastSign > 0 && markup.indexOf('class="map-label') > lastSign, 'names cover signs');
    const badge = markup.indexOf('class="map-badge');
    assert.ok(badge > markup.lastIndexOf('class="map-label'), 'badges cover names');
}

/** Checks that a name without a line starts right beyond the ring or the signs of its object. */
function assertNamesStartBeside({ nodes, labels, state, overlay }, signSize, at) {
    for (const label of labels.filter(({ leader }) => leader === null)) {
        const node = nodes.find(({ id }) => id === label.id);
        const gap = toBox([node.x, node.y], letters(label)) - outerRadius(node, state);
        const toSign = Math.min(...overlay.signs.map((sign) => toBox(sign.at, letters(label))));
        const isBeside = gap <= BESIDE + NARROWER || toSign <= signSize + BESIDE + NARROWER;
        assert.ok(isBeside, `${at}: ${label.text} stands ${gap} px away without a line`);
    }
}

for (const { window, size } of SIZES) {
    for (const [name, View] of Object.entries({ TopView, GlobeView })) {
        for (const signs of [
            ['stock-own', 'stock-unit'],
            ['ship', 'warning'],
        ]) {
            const view = new View();
            let { kept } = drawSigned(view, size, signs);
            for (const scale of [1, 1.2, 1.5, 2, 1.4, 1]) {
                view.lookAt({ centre: { x: 0, y: 0, yaw: 0, pitch: 0.6 }, scale });
                const at = `${window}, ${name}, ${signs}, ${scale}`;
                const moved = drawSigned(view, size, signs, { kept, moving: true, now: 0 });
                const rest = drawSigned(view, size, signs, {
                    kept: moved.kept,
                    moving: false,
                    now: 0,
                });
                assertNamesStartBeside(rest, 13, at);
                const bare = draw(view, pyro, 'pyro', size, NOTHING, {
                    kept: rest.kept,
                    moving: false,
                    now: 0,
                });
                assertLeadersLead(bare, size, `${at}, signs switched off`);
                kept = rest.kept;
            }
        }
    }
}

/** Whether a label with some room around it lies on the map and clear of the buttons. */
const isInSight = (label, { width, height, covered }, room = 0) => {
    const [left, top, right, bottom] = letters(label);
    const box = [left - room, top - room, right + room, bottom + room];
    return (
        box[0] >= 0 &&
        box[1] >= 0 &&
        box[2] <= width &&
        box[3] <= height &&
        covered.every((button) => overlap(box, button) === 0)
    );
};

/** The steps of a drag to every side, in pixels. */
const DRAGS = [
    [4, 0],
    [-4, 0],
    [0, 4],
    [0, -4],
];

/** Whether the middle of an object lies off the map. */
const isOut = ({ nodes }, object, { width, height }) => {
    const node = nodes.find(({ id }) => id === object);
    return !node || toBox([node.x, node.y], [0, 0, width, height]) > 0;
};

/** The room the drawing keeps free around letters and reckons them too wide by, at most, in pixels. */
const SPARE = 20;

for (const { window, size } of SIZES) {
    for (const selected of ['Bloom', 'Pyro I', 'Terminus', 'Stanton Gateway', 'PYR6 L2']) {
        for (const [across, down] of DRAGS) {
            const view = new TopView();
            const chosen = { selected, cursor: null };
            view.lookAt({ centre: { x: 0, y: 0 }, scale: 1.5 });
            let scene = draw(view, pyro, 'pyro', size, chosen);
            let lastHop = -Infinity;
            for (let step = 0; step < 80; step++) {
                const before = scene.labels.find(({ id }) => id === selected);
                const from = spotsOf(scene).get(selected);
                view.pan(across, down, size, 'pyro');
                scene = draw(view, pyro, 'pyro', size, chosen, {
                    kept: scene.kept,
                    moving: true,
                    now: step * FRAME,
                });
                if (isOut(scene, selected, size)) break;
                const node = scene.nodes.find(({ id }) => id === selected);
                const at = `${window}, ${selected}, dragged by ${across}, ${down}, step ${step}`;
                const label = scene.labels.find(({ id }) => id === selected);
                assert.ok(label && isInSight(label, size), `${at}: the chosen name is in sight`);
                const [x, y] = spotsOf(scene).get(selected);
                if (!from || Math.hypot(x - from[0], y - from[1]) < JUMP) continue;
                const stayed = { ...before, x: node.x + from[0], y: node.y + from[1] };
                assert.ok(!isInSight(stayed, size, SPARE), `${at}: the name hops without need`);
                assert.ok(step - lastHop > 1, `${at}: the name hops in every step`);
                lastHop = step;
            }
        }
    }
}

/**
 * Drags the top view with one object chosen as long as that is on the map, and hands over every move of
 * its name to another spot, with its number in that drag and its name in the same view opened at rest.
 */
function* movesOfChosen(model, selected, size) {
    const chosen = { selected, cursor: null };
    for (const [across, down] of DRAGS) {
        const view = new TopView();
        view.lookAt({ centre: { x: 0, y: 0 }, scale: 1.5 });
        let scene = draw(view, model, 'pyro', size, chosen);
        let count = 0;
        for (let step = 0; step < 80; step++) {
            const from = spotsOf(scene).get(selected);
            view.pan(across, down, size, 'pyro');
            scene = draw(view, model, 'pyro', size, chosen, {
                kept: scene.kept,
                moving: true,
                now: step * FRAME,
            });
            if (isOut(scene, selected, size)) break;
            const to = spotsOf(scene).get(selected);
            if (!from || !to || Math.hypot(to[0] - from[0], to[1] - from[1]) < JUMP) continue;
            count++;
            const rest = draw(view, model, 'pyro', size, chosen);
            const [moved, opened] = [scene, rest].map((drawn) => {
                const label = drawn.labels.find(({ id }) => id === selected);
                return { ...label, covers: coveredBy(label, drawn, size) };
            });
            const at = `dragged by ${across}, ${down}, step ${step}`;
            yield { at, count, moved, opened };
        }
    }
}

/** How far from the edge and the buttons a name can surely move on with the map, in pixels. */
const ROOM_TO_MOVE = 28;

/** How often the name of a chosen object moves in one drag at most. */
const MOST_MOVES = 3;

/** What a line over something counts as, in covered square pixels. */
const LINE_OVER = 60;

{
    let compared = 0;
    for (const { window, size } of SIZES) {
        for (const [selected] of PYRO) {
            for (const { at, count, moved, opened } of movesOfChosen(pyro, selected, size)) {
                assert.ok(count <= MOST_MOVES, `${window}, ${selected}, ${at}: move ${count}`);
                if (!isInSight(opened, size, ROOM_TO_MOVE + SPARE)) continue;
                const [now, least] = [moved.covers, opened.covers];
                compared++;
                assert.ok(
                    now <= least + LINE_OVER,
                    `${window}, ${selected}, ${at}: covers ${now} px², ${least} px² is possible`,
                );
            }
        }
    }
    assert.ok(compared > 0, 'a chosen name moves where a roomy spot is there');
}

{
    const [code, long] = ['HUR-L1', 'HUR-L1 Green Glade Station'];
    WIDTHS.set(code, 3.4).set(long, 12.6);
    const named = PYRO.map((figure) => toDto(figure)).map((dto) =>
        dto.id === 'Checkmate' ? { ...dto, name: long } : dto,
    );
    const model = modelOf('pyro', named);
    let whole = 0;
    let short = 0;
    for (const { window, size } of SIZES) {
        for (const { at, moved, opened } of movesOfChosen(model, 'Checkmate', size)) {
            if (opened.leader !== null || opened.covers > 0) continue;
            assert.equal(moved.leader, null, `${window}, ${at}: a name has room beside`);
            if (moved.text === code) short++;
            if (opened.text !== long) continue;
            whole++;
            assert.equal(moved.text, long, `${window}, ${at}: the whole name has room beside`);
        }
    }
    assert.ok(whole > 0, 'the whole name has room beside its object somewhere');
    assert.ok(short > 0, 'only the short code has room beside its object somewhere');
}

{
    const { size } = SIZES.find(({ window }) => window === '375x812');
    for (const [selected] of PYRO) {
        for (const [across, down] of DRAGS) {
            const view = new TopView();
            view.lookAt({ centre: { x: 0, y: 0 }, scale: 1.5 });
            for (let step = 0; step < 80; step += 4) {
                const scene = draw(view, pyro, 'pyro', size, { selected, cursor: null });
                if (isOut(scene, selected, size)) break;
                const label = scene.labels.find(({ id }) => id === selected);
                const at = `${selected}, moved by ${across * step}, ${down * step}`;
                assert.ok(isInSight(label, size), `${at}: the chosen name rests in sight`);
                view.pan(4 * across, 4 * down, size, 'pyro');
            }
        }
    }
}

{
    let apart = 0;
    for (const { window, size } of SIZES) {
        for (const [selected, what] of PYRO) {
            if (['STAR', 'PLANET', 'MOON'].includes(what)) continue;
            const chosen = { selected, cursor: null };
            const view = new TopView();
            const { kept, labels } = draw(view, pyro, 'pyro', size, chosen);
            if (!labels.some(({ id, leader }) => id === selected && leader !== null)) continue;
            apart++;
            for (const moving of [true, false]) {
                const scene = draw(view, pyro, 'pyro', size, NOTHING, { kept, moving, now: 0 });
                const lines = scene.labels.filter(({ leader, body }) => leader && !body);
                assert.equal(lines.length, 0, `${window}, ${selected} is no longer chosen`);
            }
        }
    }
    assert.ok(apart > 0, 'the name of a chosen place stands apart somewhere');
}

/** How many of the seven bodies of Pyro have a name at least, among all its stations. */
const NAMED_BODIES = {
    '375x812': { TopView: 5, GlobeView: 5 },
    '844x390': { TopView: 6, GlobeView: 5 },
    '1024x768': { TopView: 7, GlobeView: 7 },
    '1280x420': { TopView: 6, GlobeView: 6 },
    '1280x800': { TopView: 7, GlobeView: 7 },
};

for (const { window, size } of SIZES) {
    for (const [name, View] of Object.entries({ TopView, GlobeView })) {
        const scene = draw(new View(), pyro, 'pyro', size);
        const named = scene.labels.filter(({ body }) => body).map(({ text }) => text);
        const least = NAMED_BODIES[window][name];
        assert.ok(named.length >= least, `${window}, ${name}: only ${named} of ${least} bodies`);
        const drawn = String(sceneMarkup(scene)).match(/class="map-leader"/g) ?? [];
        const lines = scene.labels.filter(({ leader }) => leader !== null);
        const moved = scene.nodes.filter(({ from }) => from);
        assert.equal(drawn.length, lines.length + moved.length, 'every line is drawn');
    }
}

/** How much of the marks, names and buttons the letters of a name cover, in square pixels. */
function coveredBy(label, { nodes, labels }, { covered }) {
    const others = labels.filter((other) => other !== label).map(letters);
    const marks = nodes
        .filter(({ own, id }) => !own && id !== label.id)
        .map(({ x, y, r }) => [x - r, y - r, x + r, y + r]);
    return [...others, ...marks, ...covered].reduce(
        (sum, box) => sum + overlap(letters(label), box),
        0,
    );
}

/** Whether a line runs over the symbol of a place or over a body. */
const runsOverMark = (leader, id, { nodes, state }) =>
    pointsOf(leader).some(([x, y]) =>
        nodes.some((node) => {
            const drawn = outerRadius(node, state) - (isBody(node) ? 0 : SYMBOL_EDGE);
            return !node.own && node.id !== id && Math.hypot(x - node.x, y - node.y) < drawn - 1e-6;
        }),
    );

/** How far a chosen name may touch a mark before a line over one is better, in square pixels. */
const TOUCH = 60;

{
    for (const { size } of SIZES) {
        for (const View of [TopView, GlobeView]) {
            for (const [name] of PYRO) {
                const scene = draw(new View(), pyro, 'pyro', size, {
                    selected: name,
                    cursor: null,
                });
                const label = scene.labels.find(({ selected }) => selected);
                if (!label) continue;
                assert.ok(coveredBy(label, scene, size) <= TOUCH, `${name} covers little`);
            }
        }
    }
    const { size } = SIZES.find(({ window }) => window === '844x390');
    const scene = draw(new GlobeView(), pyro, 'pyro', size, { selected: 'Pyro I', cursor: null });
    const { leader } = scene.labels.find(({ selected }) => selected);
    assert.ok(
        leader === null || !runsOverMark(leader, 'Pyro I', scene),
        'a chosen name rather touches a mark than has a line over one',
    );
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

/** Draws Pyro in the top view with the data of one layer and with chips that lie over the level. */
function drawLayer(model, data, size, { zoom = 1, chips = [], names } = {}) {
    const layers = new LayerRegistry();
    layers.register({ id: 'test', name: 'Test', order: 1, on: true, supply: () => data });
    const view = new TopView();
    view.zoom(zoom, [size.width / 2, size.height / 2], size, 'pyro');
    const over = { layers: layers.collect(model), model };
    const frame = view.frame(model, 'pyro', size);
    return composeScene(frame, { ...size, chips }, NOTHING, over, names);
}

/** A way between two objects. */
const wayOf = (from, to) => ({ points: [from, to], state: 'planned', look: 'route' });

/** The lines of the names that stand apart. */
const linesOf = ({ labels }) => labels.flatMap(({ leader }) => (leader ? [leader] : []));

for (const [from, to, zoom, width, height] of [
    ['Pyro I', 'PYR1 L4', 1.25, 360, 640],
    ['Pyro V', 'PYR6 L1', 1.125, 360, 640],
    ['Patch City', 'PYR3 L4', 1.125, 390, 700],
    ['Pyro I', 'PYR2 L5', 1.125, 844, 390],
]) {
    const paths = [{ ...wayOf(from, to), label: '4 min' }];
    const scene = drawLayer(pyro, { paths }, { width, height, touch: true }, { zoom });
    const lines = linesOf(scene);
    const { label } = scene.overlay.paths[0];
    assert.ok(lines.length > 0, `${from} to ${to}: names stand apart`);
    assert.ok(
        !label || !lines.some((line) => runsThrough(line, label.box)),
        `${from} to ${to}: the text of a way lies on no line of a name`,
    );
}

for (const on of ['PYR1 L1', 'PYR1 L2', 'PYR1 L5', 'PYR2 L3']) {
    const size = { width: 360, height: 640, touch: true };
    const badges = [{ on, text: '12', state: 'planned', look: 'route' }];
    const scene = drawLayer(pyro, { badges }, size);
    const [{ box }] = scene.overlay.badges;
    assert.ok(
        !linesOf(scene).some((line) => runsThrough(line, box)),
        `the line of no name runs over the badge at ${on}`,
    );
}

{
    const size = { width: 644, height: 583, touch: false };
    const opened = drawLayer(pyro, {}, size);
    const { box, id } = opened.labels.find(({ leader }) => leader === null);
    const chips = [box];
    const rest = drawLayer(pyro, {}, size, { chips });
    const names = { kept: opened.kept, moving: true, now: 0 };
    const moved = drawLayer(pyro, {}, size, { chips, names });
    for (const { labels } of [rest, moved]) {
        const covered = labels.filter((label) => overlap(label.box, box) > 0);
        assert.deepEqual(
            covered.map(({ text }) => text),
            [],
            'no name stands under a filter chip',
        );
    }
    assert.ok(
        !moved.labels.some((label) => label.id === id),
        'one that comes under it is left out',
    );
}

{
    const size = { width: 360, height: 640, touch: true };
    const lines = linesOf(drawLayer(pyro, {}, size));
    assert.ok(lines.length > 0, 'names stand apart');
    for (const [from, to] of lines) {
        const [x, y] = [0, 1].map((axis) => (from[axis] + to[axis]) / 2);
        const chip = [x - 4, y - 4, x + 4, y + 4];
        const drawn = linesOf(drawLayer(pyro, {}, size, { chips: [chip] }));
        assert.ok(
            !drawn.some((line) => runsThrough(line, chip)),
            'the line of no name runs under a filter chip',
        );
    }
}

{
    const size = { width: 644, height: 583, touch: false };
    const model = modelOf(
        'pyro',
        PYRO.map((figure) => {
            const dto = toDto(figure);
            return {
                ...dto,
                name: dto.name.replace(/^PYR\d (L\d)$/, 'PYR-$1 Green Glade Station'),
            };
        }),
    );
    const { labels: before, kept } = drawLayer(model, {}, size);
    const whole = before.filter((label) => label.text.endsWith('Station'));
    let crossed = 0;
    for (const [to] of PYRO.slice(1)) {
        const path = wayOf(PYRO[0][0], to);
        const names = { kept, moving: false, now: 0 };
        const { labels, overlay } = drawLayer(model, { paths: [path] }, size, { names });
        const [{ runs }] = overlay.paths;
        for (const { id, text, box } of whole) {
            if (runs.some(({ points }) => runsThrough(points, box))) crossed++;
            if (labels.find((label) => label.id === id)?.text === text) continue;
            assert.ok(
                labels.some((other) => other.id !== id && overlap(other.box, box) > 0),
                `a way to ${to} shortens ${text} although its place is free`,
            );
        }
    }
    assert.ok(crossed > 0, 'a way runs through a whole name somewhere');
}
