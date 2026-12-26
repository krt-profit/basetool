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
 * Lays a level of the starmap out in unit space: directions are true, distances follow
 * `(d / dmax)^0.6` (ADR-0482), and everything lies within a radius of 1. It knows nothing of the
 * page.
 */

/** @import { MapObject, MapVector, StarmapModel } from '/js/starmap/starmap-model.js' */

/** The exponent that compresses the distances. */
const COMPRESSION = 0.6;

/** Below this height over the surface a place stands on it, in metres. */
const SURFACE_HEIGHT = 100_000;

/** The radius a level's own body is drawn with, by what lies around it. */
const BODY_RADIUS = { moon: 0.72, planetWithMoons: 0.36, planet: 0.62 };

/** How far from the centre the free objects around a body begin, in radii of the body. */
const CLEARANCE = 1.14;

/** The least distance the outer edge of a body's level stands for, in radii of the body. */
const LEAST_REACH = 1.5;

/**
 * An object with its place in unit space.
 *
 * @typedef {object} LaidObject
 * @property {MapObject} object the object
 * @property {MapVector} at its place, the level's centre at the origin
 * @property {boolean} surface whether it stands on the surface of the level's own body
 * @property {boolean} marked whether it has a marker; without one a way only passes it
 */

/**
 * A level in unit space.
 *
 * @typedef {object} LaidLevel
 * @property {number} radius the radius of the level's own body, 0 for a star system
 * @property {LaidObject[]} objects the level's own body, if it has one, then what the level shows and
 *     what a way passes
 */

/**
 * Subtracts an origin from a position.
 *
 * @param {MapVector} at the position
 * @param {MapVector} origin the origin
 * @returns {MapVector} the difference
 */
function relativeTo(at, origin) {
    return [at[0] - origin[0], at[1] - origin[1], at[2] - origin[2]];
}

/**
 * Moves a vector to a distance from the origin and keeps its direction.
 *
 * @param {MapVector} vector the vector
 * @param {number} distance the distance
 * @returns {MapVector} the moved vector; the origin itself moves straight up
 */
function atDistance(vector, distance) {
    const length = Math.hypot(...vector);
    if (length === 0) return [0, 0, distance];
    const scale = distance / length;
    return [vector[0] * scale, vector[1] * scale, vector[2] * scale];
}

/**
 * Lists the drawn objects of a level with their positions.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} focus the star system, planet or moon
 * @returns {{ object: MapObject, position: MapVector }[]} the objects
 */
function positioned(model, focus) {
    return model
        .childrenOf(focus)
        .flatMap((object) =>
            object.drawn && object.position ? [{ object, position: object.position }] : [],
        );
}

/**
 * Whether a level needs the place of an object.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {MapObject} object the object
 * @returns {boolean} true when it shows or a way passes it
 */
function isNeeded(model, object) {
    return model.shows(object) || model.passed.has(object.id);
}

/**
 * Lays a star system out around its star. The reach is that of every drawn object, so a switched
 * kind moves nothing.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} focus the star system
 * @returns {LaidLevel} the level
 */
function layOutSystem(model, focus) {
    const all = positioned(model, focus);
    const reach = Math.max(1, ...all.map(({ position }) => Math.hypot(...position)));
    return {
        radius: 0,
        objects: all
            .filter(({ object }) => isNeeded(model, object))
            .map(({ object, position }) => {
                const distance = Math.hypot(...position);
                const at = distance === 0 ? position : atDistance(position, share(distance, reach));
                return { object, at, surface: false, marked: model.shows(object) };
            }),
    };
}

/**
 * Compresses a distance.
 *
 * @param {number} distance the distance
 * @param {number} reach the distance that stands for 1
 * @returns {number} its share from 0 to 1
 */
function share(distance, reach) {
    return Math.min(1, distance / reach) ** COMPRESSION;
}

/**
 * Lays a planet or moon out with what belongs to it.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {MapObject} body the planet or moon
 * @returns {LaidLevel} the level
 */
function layOutBody(model, body) {
    const centre = body.position || /** @type {MapVector} */ ([0, 0, 0]);
    const ground = body.radius || 0;
    const all = positioned(model, body.id).map(({ object, position }) => {
        const offset = relativeTo(position, centre);
        const height = Math.hypot(...offset) - ground;
        return { object, offset, height, surface: height < SURFACE_HEIGHT };
    });
    const radius =
        body.body === 'MOON'
            ? BODY_RADIUS.moon
            : all.some(({ object }) => object.body === 'MOON')
              ? BODY_RADIUS.planetWithMoons
              : BODY_RADIUS.planet;
    const reach = Math.max(
        1,
        ground * (LEAST_REACH - 1),
        ...all.filter(({ surface }) => !surface).map(({ height }) => height),
    );
    const inner = radius * CLEARANCE;
    return {
        radius,
        objects: [
            {
                object: body,
                at: /** @type {MapVector} */ ([0, 0, 0]),
                surface: false,
                marked: true,
            },
            ...all
                .filter(({ object }) => isNeeded(model, object))
                .map(({ object, offset, height, surface }) => ({
                    object,
                    at: atDistance(
                        offset,
                        surface ? radius : inner + (1 - inner) * share(height, reach),
                    ),
                    surface,
                    marked: model.shows(object),
                })),
        ],
    };
}

/**
 * Lays a level out.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} focus the star system, planet or moon
 * @returns {LaidLevel} the level in unit space
 */
export function layOutLevel(model, focus) {
    const body = model.objects.get(focus);
    return body ? layOutBody(model, body) : layOutSystem(model, focus);
}

/**
 * Places the star systems of the overview on an oval in the order of their names, so no jump
 * connection crosses a system.
 *
 * @param {string[]} ids the star systems
 * @returns {Map<string, [number, number]>} their places from -1 to 1, y downwards
 */
export function layOutOverview(ids) {
    const oval = ids.length > 1 ? { x: 0.62, y: 0.56 } : { x: 0, y: 0 };
    return new Map(
        ids.map((id, index) => {
            const angle = (index / ids.length) * 2 * Math.PI - Math.PI / 2;
            return [id, [oval.x * Math.cos(angle), oval.y * Math.sin(angle)]];
        }),
    );
}
