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

/** Supplies a route to the starmap as a layer (REQ-TRADE-189, REQ-TRADE-190, REQ-TRADE-192). */

import { courseOver } from '/js/kernel/krt-way-course.js';
import { distance } from '/js/traderoute/route-format.js';
import { crossings, legTime } from '/js/traderoute/route-way.js';
import { countText, routeText } from '/js/traderoute/route-text.js';
import { isDangerous } from '/js/traderoute/route-warnings.js';
import { placeAt, stepOfLeg, stepOfStop } from '/js/traderoute/flight-steps.js';

/** @import { WayKind } from '/js/kernel/krt-way-course.js' */
/** @import { LayerData, LayerPath, LayerSign, LayerState } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'TradeRouteStop'>} Stop */
/** @typedef {ApiDto<'TradeRouteLeg'>} Leg */

/**
 * Where a stop stands on the map.
 *
 * @typedef {object} StopSpot
 * @property {string} on the object of its place, or of the body it is known to lie at
 * @property {boolean} exact whether that is its place
 */

/** How the map draws a section of a leg. */
const WAYS = /** @type {Partial<Record<string, WayKind>>} */ ({ CROSSING: 'tunnel', ARC: 'arc' });

/**
 * Finds where the stops of a route stand. A place the map does not draw or does not know gives way to
 * the body.
 *
 * @param {Route} route the route
 * @param {Pick<StarmapModel, 'objects'>} model the loaded objects
 * @returns {(StopSpot | null)[]} the spots, null for a stop the map cannot place
 */
export function spotsOf({ stops = [] }, { objects }) {
    return stops.map(({ placeId, bodyId }) => {
        const at = [placeId, bodyId].find((id) => id && objects.get(id)?.drawn);
        return at ? { on: at, exact: at === placeId } : null;
    });
}

/**
 * Whether a member marked something at a stop.
 *
 * @param {Stop} stop the stop
 * @param {Route} route its route
 * @returns {boolean} true with a mark at its terminal
 */
export function isMarked({ terminalId }, { marks = [] }) {
    return marks.some((mark) => mark.terminalId === terminalId);
}

/**
 * Tells how a stop or leg is drawn.
 *
 * @param {number} own its own step of the route
 * @param {{ step: number | null, muted: boolean, known: boolean }} drawing the step of the flight, null
 *     for a route nobody flies, whether something else is in front, and whether the map knows its place
 * @returns {LayerState} the state; what is flown stays muted even where its place is unknown
 */
function wayState(own, { step, muted, known }) {
    if (step !== null && own < step) return 'done';
    if (!known) return 'unknown';
    if (muted) return 'done';
    return own === step ? 'current' : 'planned';
}

/**
 * Draws a leg between the spots of its stops.
 *
 * @param {Leg} leg the leg
 * @param {StopSpot} from where it starts
 * @param {StopSpot} to where it ends
 * @param {{ index: number, objects: StarmapModel['objects'], muted: boolean, step: number | null }} around
 *     its position, the loaded objects, whether something else is in front, and the step of the flight
 * @returns {LayerPath[]} its way, nothing between two stops at one place
 */
function legPath(leg, from, to, { index, objects, muted, step }) {
    const { points = [], sections = [], gap, metres } = leg;
    const course = courseOver(
        [
            from.on,
            ...points
                .slice(1, -1)
                .map(({ starmapObjectId: id }) => (id && objects.has(id) ? id : null)),
            to.on,
        ],
        sections.map(({ kind }) => WAYS[kind ?? ''] ?? 'line'),
    );
    if (course.points.every((id) => id === from.on)) return [];
    const known = from.exact && to.exact && !gap;
    const jumps = crossings(leg).length;
    return [
        {
            ...course,
            state: wayState(stepOfLeg(index), { step, muted, known }),
            look: 'route',
            direct: [
                legTime(leg),
                distance(metres),
                ...(jumps > 0 ? [countText('leg.jumps', jumps)] : []),
            ].join(' · '),
            next: routeText('map.stop', index + 2),
        },
    ];
}

/**
 * Finds the ends of the tunnels a way passes.
 *
 * @param {LayerPath} path the way
 * @returns {string[]} the gateways
 */
function gatewaysOf({ points, ways = [] }) {
    return ways.flatMap((way, index) => (way === 'tunnel' ? points.slice(index, index + 2) : []));
}

/**
 * Describes a route as the data of a layer. Its line breaks off at a stop the map cannot place. The
 * ship of a flight marks its step, not where the ship really is.
 *
 * @param {Route} route the route
 * @param {Pick<StarmapModel, 'objects'>} model the loaded objects
 * @param {boolean} muted whether a measurement is in front of it, so nothing steps back for the route
 * @param {number | null} [step] the step of the flight, left out for a route nobody flies
 * @returns {LayerData} the data
 */
export function routeLayer(route, model, muted, step = null) {
    const { stops = [], legs = [] } = route;
    const spots = spotsOf(route, model);
    const drawn = legs.flatMap((leg, index) => {
        const [from, to] = [spots[index], spots[index + 1]];
        if (!from || !to) return [];
        const around = { index, objects: model.objects, muted, step };
        return legPath(leg, from, to, around).map((path) => ({
            path,
            index,
            detoured: Boolean(leg.detour),
        }));
    });
    const paths = drawn.map(({ path }) => path);
    const standing = spots.flatMap((spot) => (spot ? [spot.on] : []));
    return {
        paths,
        badges: spots.flatMap((spot, index) =>
            spot
                ? [
                      {
                          on: spot.on,
                          text: String(index + 1),
                          state: wayState(stepOfStop(index), { step, muted, known: spot.exact }),
                          look: 'route',
                      },
                  ]
                : [],
        ),
        signs: [
            ...stops.flatMap((stop, index) => {
                const spot = spots[index];
                return spot && (isDangerous(stop) || isMarked(stop, route))
                    ? [warningSign(spot.on)]
                    : [];
            }),
            ...drawn.flatMap(({ path: { points }, detoured }) =>
                detoured ? [warningSign(endsOf(points))] : [],
            ),
            ...shipSigns(spots, drawn, step),
        ],
        single: [...standing, ...paths.flatMap(gatewaysOf)],
        ...(muted ? {} : { front: [...standing, ...paths.flatMap(({ points }) => points)] }),
    };
}

/**
 * Names the ends of a way, in whose middle a sign stands.
 *
 * @param {string[]} points the objects of the way
 * @returns {{ from: string, to: string }} the ends
 */
function endsOf(points) {
    return { from: points[0], to: points[points.length - 1] };
}

/**
 * Puts the ship of a flight on the map.
 *
 * @param {(StopSpot | null)[]} spots where the stops stand
 * @param {{ path: LayerPath, index: number }[]} drawn the drawn legs with their positions
 * @param {number | null} step the step of the flight, null for a route nobody flies
 * @returns {LayerSign[]} the sign at the stop or on the leg, none where the map has no place for it
 */
function shipSigns(spots, drawn, step) {
    if (step === null) return [];
    const { stop, onLeg } = placeAt(step);
    const [from, to] = [spots[stop], spots[stop + 1]];
    if (!onLeg) return from ? [{ on: from.on, sign: 'ship' }] : [];
    const leg = drawn.find(({ index }) => index === stop);
    if (leg) return [{ on: endsOf(leg.path.points), sign: 'ship' }];
    return from && to ? [{ on: to.on, sign: 'ship' }] : [];
}

/**
 * Puts a warning on the map.
 *
 * @param {LayerSign['on']} on where it stands
 * @returns {LayerSign} the sign
 */
function warningSign(on) {
    return { on, sign: 'warning' };
}
