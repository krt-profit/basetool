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
 * Turns the ways of the layers into what a level draws of them (REQ-MAP-031): the lines between the
 * points it shows, dots at the waypoints, a text, and a mark where a way leaves or enters the level.
 * It knows nothing of the page.
 */

import {
    gapBetween,
    lengthOf,
    movedRight,
    partedRuns,
    pointAlong,
} from '/js/starmap/starmap-courses.js';
import { runsThrough } from '/js/starmap/starmap-lines.js';
import { SIGN_SIZE } from '/js/starmap/starmap-node-signs.js';
import { EDGE, leastCovered, LINE_OVER, overlap, roomCost } from '/js/starmap/starmap-room.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { WayKind } from '/js/kernel/krt-way-course.js' */
/** @import { WayRun } from '/js/starmap/starmap-courses.js' */
/** @import { MapFrame, MapNode, MapSize, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { LayerPath, LayerSign, LayerState } from '/js/starmap/starmap-layers.js' */
/** @import { MapLeader } from '/js/starmap/starmap-leaders.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */

/**
 * What stands for an object on a level.
 *
 * @typedef {object} MapAnchor
 * @property {string} id the object, group, body or system that stands there
 * @property {number} x its place from the left in pixels
 * @property {number} y its place from the top in pixels
 * @property {number} r its radius in pixels
 * @property {boolean} through whether it shines through the globe
 * @property {boolean} dot whether it is a waypoint without a marker of its own
 * @property {boolean} seen whether it lies on screen
 * @property {MapNode | null} node its node, or null for an object without one
 */

/**
 * A way as a level draws it.
 *
 * @typedef {object} PlacedWay
 * @property {WayRun[]} runs its lines
 * @property {LayerState} state how it is drawn
 * @property {LayerPath['look']} look the colour and stroke
 * @property {{ at: ScreenPoint, text: string, box: ScreenBox } | null} label its text, `at` the middle;
 *     null without a text or without room for it
 * @property {{ at: ScreenPoint, angle: number }} middle the middle of its longest line, and the
 *     direction there in degrees
 * @property {LayerPath} path the way of the layer
 */

/**
 * The mark where ways leave or enter the level.
 *
 * @typedef {object} WayExit
 * @property {ScreenPoint} at its middle
 * @property {number} width its width in pixels
 * @property {string} to the level where they go on or come from
 * @property {string} text what it says
 */

/**
 * A sign on the level.
 *
 * @typedef {object} PlacedSign
 * @property {ScreenPoint} at its middle
 * @property {LayerSign['sign']} sign what it shows
 * @property {number} angle how far it is turned, in degrees
 */

/**
 * The placed ways.
 *
 * @typedef {object} PlacedWays
 * @property {PlacedWay[]} paths the ways
 * @property {{ at: ScreenPoint, look: LayerPath['look'], through: boolean }[]} points the waypoints
 * @property {WayExit[]} exits where ways leave or enter the level
 * @property {PlacedSign[]} signs the signs in the middle of ways
 */

/**
 * The level the ways are placed on.
 *
 * @typedef {object} WayGround
 * @property {(id: string) => MapAnchor | null} anchor finds what stands for an object
 * @property {Pick<MapFrame, 'course' | 'direct'>} frame how the view leads a way
 * @property {StarmapModel} model the loaded objects
 * @property {string | null} focus the level, or null for the overview
 * @property {MapSize} size the map area
 * @property {LayerSign[]} signs the signs of the layers, those beside nodes included
 * @property {ScreenBox[]} taken what no text may cover; every placed sign and text is added
 * @property {MapLeader[]} leaders the lines of the names that stand apart, which no text may cover
 */

/**
 * A way led over the level, before its text and signs have a place.
 *
 * @typedef {object} LedWay
 * @property {LayerPath} path the way of the layer
 * @property {WayRun[]} runs its lines
 * @property {ScreenPoint[]} longest its longest line
 * @property {PlacedWay['middle']} middle the middle of that line
 */

/**
 * The ways led over the level.
 *
 * @typedef {object} LedWays
 * @property {LedWay[]} drawn the ways that have a line on the level
 * @property {PlacedWays['points']} points the waypoints
 * @property {WayCrossing[]} crossings where ways cross the edge of the level
 */

/**
 * Where a way crosses the edge of the level.
 *
 * @typedef {object} WayCrossing
 * @property {MapAnchor} at the last or first anchor on the level
 * @property {string} to the level on the other side
 * @property {boolean} entering whether the way comes from there
 * @property {LayerPath} path the way
 */

/** How far a way there and a way back lie from the middle between them, in pixels. */
const LANE = 4;

/** The room of the text of a way, and how far it stands off its line at most, in pixels. */
const WAY_TEXT = { character: 6.4, height: 13, gap: 5, reach: 30 };

/** Where on its longest line the text of a way may stand, the best place first. */
const TEXT_PLACES = [0.5, 0.35, 0.65, 0.2, 0.8];

/** The size of an exit mark, and how far it stands off its gateway, in pixels. */
const EXIT = { character: 6.6, padding: 20, height: 22, touch: 44, gap: 28 };

/** How the search for the spot of an exit mark widens around its gateway; `step` is in pixels. */
const EXIT_SEARCH = { step: 24, rings: 14, turns: 12 };

/**
 * Splits a way into its steps. A view that leaves the waypoints out goes straight from one end or
 * gateway to the next, and past a gateway it does not show.
 *
 * @param {LayerPath} path the way
 * @param {boolean} direct whether the waypoints are left out
 * @param {(id: string) => boolean} missing whether the level lacks an object that lies on it
 * @returns {{ from: string, to: string, kind: WayKind }[]} the steps
 */
function stepsOf({ points, ways = [] }, direct, missing) {
    const steps = points.slice(1).map((to, index) => ({
        from: points[index],
        to,
        kind: ways[index] ?? /** @type {WayKind} */ ('line'),
    }));
    if (!direct) return steps;
    /** @type {typeof steps} */
    const joined = [];
    for (const step of steps) {
        const last = joined.at(-1);
        const tunnel = last?.kind === 'tunnel' || step.kind === 'tunnel';
        if (last && (!tunnel || missing(last.to))) {
            last.to = step.to;
            if (tunnel) last.kind = 'tunnel';
        } else {
            joined.push({ ...step });
        }
    }
    return joined;
}

/**
 * Finds the level on the other side of the edge a way crosses.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} focus the present level
 * @param {string} to the object beyond the edge
 * @returns {string | null} the nearest level above that holds the object, else its star system; null
 *     when the object is not loaded or lies on the level
 */
function nextLevel(model, focus, to) {
    const object = model.objects.get(to);
    if (!object || model.liesIn(to, focus)) return null;
    for (let level = model.parentOf(focus); level !== null; level = model.parentOf(level)) {
        if (model.liesIn(to, level)) return level;
    }
    return object.systemId;
}

/**
 * Leads a step from one anchor to the other.
 *
 * @param {{ from: string, to: string, kind: WayKind }} step the step
 * @param {MapAnchor} start where it begins
 * @param {MapAnchor} end where it ends
 * @param {WayGround['frame']} frame how the view leads a way
 * @returns {WayRun[]} its lines, from anchor to anchor
 */
function courseOf({ from, to, kind }, start, end, frame) {
    const ends = /** @type {[ScreenPoint, ScreenPoint]} */ ([
        [start.x, start.y],
        [end.x, end.y],
    ]);
    const own = frame.direct || (start.id === from && end.id === to);
    const led = own ? frame.course?.(start.id, end.id, kind === 'arc') : null;
    if (!led) {
        return partedRuns(ends.map((at) => ({ at, through: start.through && end.through })));
    }
    const last = led.length - 1;
    return led.map(({ points, through }, index) => {
        const moved = [...points];
        if (index === 0) moved[0] = ends[0];
        if (index === last) moved[moved.length - 1] = ends[1];
        return { points: moved, through };
    });
}

/**
 * Joins lines that follow each other and look the same.
 *
 * @param {WayRun[]} runs the lines in flying order
 * @returns {WayRun[]} the joined lines
 */
function joinedRuns(runs) {
    /** @type {WayRun[]} */
    const joined = [];
    for (const run of runs) {
        const last = joined.at(-1);
        const end = last?.points.at(-1);
        const [x, y] = run.points[0];
        if (last && end && last.through === run.through && end[0] === x && end[1] === y) {
            last.points.push(...run.points.slice(1));
        } else {
            joined.push({ points: [...run.points], through: run.through });
        }
    }
    return joined;
}

/**
 * Finds the spot of a text beside a line that lies beyond what a nearer one covers.
 *
 * @param {ScreenBox} near the box of the nearer spot
 * @param {number} line where the line lies from the left
 * @param {ScreenBox[]} taken the taken boxes
 * @returns {number} the middle of the spot from the left
 */
function beyond(near, line, taken) {
    const covered = taken.filter((box) => overlap(box, near) > 0);
    const [left, , right] = near;
    const half = (right - left) / 2;
    return left < line
        ? Math.min(right, ...covered.map(([from]) => from - WAY_TEXT.gap)) - half
        : Math.max(left, ...covered.map(([, , to]) => to + WAY_TEXT.gap)) + half;
}

/**
 * Measures the gap between the lines of a way and a box.
 *
 * @param {WayRun[]} runs the lines
 * @param {ScreenBox} box the box
 * @returns {number} the gap to the nearest line in pixels
 */
function gapTo(runs, box) {
    return Math.min(...runs.map(({ points }) => gapBetween(points, box)));
}

/**
 * Makes a measure for how badly a text fits between everything else on the level.
 *
 * @param {Pick<WayGround, 'size' | 'taken' | 'leaders'>} ground the level
 * @returns {(box: ScreenBox) => number} the measure, 0 for a free spot
 */
function textCost({ size, taken, leaders }) {
    const cost = roomCost(size, taken);
    return (box) => cost(box) + leaders.filter((line) => runsThrough(line, box)).length * LINE_OVER;
}

/**
 * Places the text of a way beside its longest line, where nothing else lies and no other way is
 * nearer. It may stand beyond a sign or badge, but only so far that it still seems to belong to its
 * line.
 *
 * @param {LedWay} way the way
 * @param {string} text the text
 * @param {LedWay[]} others the other ways of the level
 * @param {Pick<WayGround, 'size' | 'taken' | 'leaders'>} ground the level
 * @returns {{ at: ScreenPoint, text: string, box: ScreenBox } | null} the placed text, or null
 *     without a free spot
 */
function placeText({ runs, longest }, text, others, { size, taken, leaders }) {
    const width = text.length * WAY_TEXT.character;
    const [beside, above] = [width / 2 + WAY_TEXT.gap, WAY_TEXT.height / 2 + WAY_TEXT.gap];
    const spot = (/** @type {number} */ x, /** @type {number} */ y) => ({
        at: /** @type {ScreenPoint} */ ([x, y]),
        text,
        box: boxAround(x, y, width, WAY_TEXT.height),
    });
    const places = TEXT_PLACES.map((share) => pointAlong(longest, share).at);
    const near = places.flatMap(([x, y]) => [
        spot(x, y - above),
        spot(x, y + above),
        spot(x - beside, y),
        spot(x + beside, y),
    ]);
    const most = width / 2 + WAY_TEXT.reach;
    const far = places.flatMap(([x, y]) =>
        [spot(x - beside, y), spot(x + beside, y)]
            .map(({ box }) => beyond(box, x, taken))
            .filter((middle) => Math.abs(middle - x) <= most)
            .map((middle) => spot(middle, y)),
    );
    const cost = textCost({ size, taken, leaders });
    const belongs = (/** @type {ScreenBox} */ box) => {
        const own = gapTo(runs, box);
        return others.every((other) => gapTo(other.runs, box) >= own);
    };
    const free = [...near, ...far].find(({ box }) => cost(box) === 0 && belongs(box));
    if (!free) return null;
    taken.push(free.box);
    return free;
}

/**
 * Builds a box around its middle.
 *
 * @param {number} x its middle from the left
 * @param {number} y its middle from the top
 * @param {number} width its width
 * @param {number} height its height
 * @returns {ScreenBox} the box
 */
function boxAround(x, y, width, height) {
    return [x - width / 2, y - height / 2, x + width / 2, y + height / 2];
}

/**
 * Places the signs that stand in the middle of a way. A ship turns with it.
 *
 * @param {{ path: LayerPath, middle: PlacedWay['middle'] }[]} ways the drawn ways
 * @param {Pick<WayGround, 'signs' | 'taken'>} ground the level
 * @returns {PlacedSign[]} the signs
 */
function placeWaySigns(ways, { signs, taken }) {
    return signs.flatMap(({ on, sign }) => {
        if (typeof on === 'string') return [];
        const way = ways.find(
            ({ path }) => path.points[0] === on.from && path.points.at(-1) === on.to,
        );
        if (!way) return [];
        const { at } = way.middle;
        const angle = sign === 'ship' ? way.middle.angle : 0;
        const [width, height] = SIGN_SIZE[sign];
        const turn = (angle * Math.PI) / 180;
        const [along, across] = [Math.abs(Math.cos(turn)), Math.abs(Math.sin(turn))];
        taken.push(
            boxAround(...at, width * along + height * across, width * across + height * along),
        );
        return [{ at, sign, angle }];
    });
}

/**
 * Places the marks where ways leave or enter the level. Ways that cross at one place to the same
 * level in the same direction share one.
 *
 * @param {WayCrossing[]} crossings where ways cross the edge
 * @param {Pick<WayGround, 'model' | 'size' | 'taken' | 'leaders'>} ground the level
 * @returns {WayExit[]} the marks
 */
function placeExits(crossings, { model, size, taken, leaders }) {
    /** @type {Map<string, { at: MapAnchor, to: string, entering: boolean, next: string[] }>} */
    const marks = new Map();
    for (const { at, to, entering, path } of crossings) {
        const key = `${at.id}|${to}|${entering}`;
        const mark = marks.get(key) ?? { at, to, entering, next: [] };
        if (!entering && path.next && !mark.next.includes(path.next)) mark.next.push(path.next);
        marks.set(key, mark);
    }
    return [...marks.values()].map(({ at: start, to, entering, next }) => {
        const name = (model.objects.get(to) ?? model.systems.get(to))?.name ?? '';
        const text = entering
            ? `‹ ${mapText('entry', name)}`
            : `${[mapText('exit', name), ...next].join(' · ')} ›`;
        const width = text.length * EXIT.character + EXIT.padding;
        const [beside, below] = [start.r + EXIT.gap / 2 + width / 2, start.r + EXIT.gap];
        const around = Array.from({ length: EXIT_SEARCH.rings }, (_, ring) =>
            Array.from({ length: EXIT_SEARCH.turns }, (_, turn) => {
                const angle = (turn * 2 * Math.PI) / EXIT_SEARCH.turns;
                const reach = below + (ring + 1) * EXIT_SEARCH.step;
                return [start.x + reach * Math.cos(angle), start.y + reach * Math.sin(angle)];
            }),
        ).flat();
        const spots = [
            [start.x, start.y + below],
            [start.x, start.y - below],
            [start.x - beside, start.y],
            [start.x + beside, start.y],
            ...around,
        ].map(([x, y]) => {
            const half = width / 2 + EDGE;
            const cx = Math.max(half, Math.min(Math.max(half, size.width - half), x));
            return {
                at: /** @type {ScreenPoint} */ ([cx, y]),
                box: boxAround(cx, y, width, EXIT.height),
            };
        });
        const cost = textCost({ size, taken, leaders });
        const { at, box } = spots.find((spot) => cost(spot.box) === 0) ?? leastCovered(spots, cost);
        taken.push(box);
        return { at, width, to, text };
    });
}

/**
 * Leads the ways over a level.
 *
 * @param {LayerPath[]} paths the ways
 * @param {Pick<WayGround, 'anchor' | 'frame' | 'model' | 'focus'>} ground the level
 * @returns {LedWays} their lines, waypoints and crossings
 */
export function leadWays(paths, { anchor, frame, model, focus }) {
    /** @type {WayCrossing[]} */
    const crossings = [];
    /** @type {Map<string, PlacedWays['points'][number]>} */
    const points = new Map();
    const missing = (/** @type {string} */ id) =>
        focus !== null && !anchor(id) && model.liesIn(id, focus);
    const led = paths.map((path) =>
        stepsOf(path, frame.direct === true, missing).flatMap((step) => {
            const [start, end] = [anchor(step.from), anchor(step.to)];
            for (const stop of [start, end]) {
                if (!stop?.dot || !stop.seen) continue;
                const { x, y, through } = stop;
                points.set(`${path.look}|${stop.id}`, { at: [x, y], look: path.look, through });
            }
            const entering = !start;
            const at = entering ? end : start;
            if (at?.seen && focus !== null && !(start && end)) {
                const to = nextLevel(model, focus, entering ? step.from : step.to);
                if (to !== null) crossings.push({ at, to, entering, path });
            }
            return start && end && start.id !== end.id ? [{ step, start, end }] : [];
        }),
    );
    const flown = new Set(led.flat().map(({ start, end }) => `${start.id}|${end.id}`));
    const drawn = paths.flatMap((path, index) => {
        const runs = joinedRuns(
            led[index].flatMap(({ step, start, end }) => {
                const course = courseOf(step, start, end, frame);
                return flown.has(`${end.id}|${start.id}`) ? movedRight(course, LANE) : course;
            }),
        );
        if (runs.length === 0) return [];
        const longest = runs
            .map((run) => run.points)
            .reduce((a, b) => (lengthOf(b) > lengthOf(a) ? b : a));
        return [{ path, runs, longest, middle: pointAlong(longest, 0.5) }];
    });
    return { drawn, points: [...points.values()], crossings };
}

/**
 * Places the texts, signs and marks of led ways.
 *
 * @param {LedWays} led the ways
 * @param {Omit<WayGround, 'anchor' | 'focus'>} ground the level
 * @returns {PlacedWays} what the level draws of them
 */
export function placeWays({ drawn, points, crossings }, ground) {
    const signs = placeWaySigns(drawn, ground);
    const exits = placeExits(crossings, ground);
    return {
        paths: drawn.map((way) => {
            const { path, runs, middle } = way;
            const others = drawn.filter((other) => other !== way);
            const text = (ground.frame.direct ? path.direct : undefined) ?? path.label;
            return {
                runs,
                state: path.state,
                look: path.look,
                label: text ? placeText(way, text, others, ground) : null,
                middle,
                path,
            };
        }),
        points,
        exits,
        signs,
    };
}

/**
 * Finds the exit mark a tap or click takes; it is 44 pixels high.
 *
 * @param {WayExit[]} exits the marks on screen
 * @param {number} x from the left in pixels
 * @param {number} y from the top in pixels
 * @returns {WayExit | null} the mark, or null for none
 */
export function exitAt(exits, x, y) {
    return (
        exits.find(
            ({ at, width }) =>
                Math.abs(at[0] - x) <= width / 2 && Math.abs(at[1] - y) <= EXIT.touch / 2,
        ) ?? null
    );
}
