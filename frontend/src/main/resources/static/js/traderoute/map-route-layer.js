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
import { crossings, legTime } from '/js/traderoute/route-leg-text.js';
import { countText, routeText } from '/js/traderoute/route-text.js';
import { isDangerous } from '/js/traderoute/route-warnings.js';

/** @import { WayKind } from '/js/kernel/krt-way-course.js' */
/** @import { LayerData, LayerPath, LayerSign } from '/js/starmap/starmap-layers.js' */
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
 * Draws a leg between the spots of its stops.
 *
 * @param {Leg} leg the leg
 * @param {StopSpot} from where it starts
 * @param {StopSpot} to where it ends
 * @param {{ next: number, objects: StarmapModel['objects'], muted: boolean }} around the number of the
 *     stop it leads to, the loaded objects, and whether something else is in front
 * @returns {LayerPath[]} its way, nothing between two stops at one place
 */
function legPath(leg, from, to, { next, objects, muted }) {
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
            state: !known ? 'unknown' : muted ? 'done' : 'planned',
            look: 'route',
            direct: [
                legTime(leg),
                distance(metres),
                ...(jumps > 0 ? [countText('leg.jumps', jumps)] : []),
            ].join(' · '),
            next: routeText('map.stop', next),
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
 * Describes a route as the data of a layer. Its line breaks off at a stop the map cannot place.
 *
 * @param {Route} route the route
 * @param {Pick<StarmapModel, 'objects'>} model the loaded objects
 * @param {boolean} muted whether a measurement is in front of it, so nothing steps back for the route
 * @returns {LayerData} the data
 */
export function routeLayer(route, model, muted) {
    const { stops = [], legs = [] } = route;
    const spots = spotsOf(route, model);
    const drawn = legs.flatMap((leg, index) => {
        const [from, to] = [spots[index], spots[index + 1]];
        if (!from || !to) return [];
        return legPath(leg, from, to, { next: index + 2, objects: model.objects, muted }).map(
            (path) => ({ path, detoured: Boolean(leg.detour) }),
        );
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
                          state: !spot.exact ? 'unknown' : muted ? 'done' : 'planned',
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
                detoured ? [warningSign({ from: points[0], to: points[points.length - 1] })] : [],
            ),
        ],
        single: [...standing, ...paths.flatMap(gatewaysOf)],
        ...(muted ? {} : { front: [...standing, ...paths.flatMap(({ points }) => points)] }),
    };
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
