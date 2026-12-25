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
 * Groups what the place list shows by celestial body (REQ-MAP-025). It knows nothing of the page.
 */

import { compareKinds } from '/js/starmap/starmap-kinds.js';
import { isPlace } from '/js/starmap/starmap-model.js';

/** @import { MapObject, MapVector, StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * A celestial body with its places, or the places and star that stand free in the system.
 *
 * @typedef {object} PlaceGroup
 * @property {MapObject | null} body the planet or moon, or null for the free ones
 * @property {MapObject[]} rows the star and the places
 */

/**
 * Where the star of a system stands.
 *
 * @type {MapVector}
 */
const STAR_POSITION = [0, 0, 0];

/**
 * Orders the planets of a system, or the moons of a planet, from the centre outwards. An object
 * without a position comes last.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} focus the star system or planet
 * @returns {(a: MapObject, b: MapObject) => number} the order
 */
export function fromCentreOutwards(model, focus) {
    const centre = model.objects.get(focus)?.position ?? STAR_POSITION;
    const farness = (/** @type {MapObject} */ { position }) =>
        position
            ? Math.hypot(...position.map((value, axis) => value - centre[axis]))
            : Number.MAX_VALUE;
    return (a, b) => farness(a) - farness(b) || a.name.localeCompare(b.name);
}

/**
 * Orders the star first, then the places by kind and name.
 *
 * @param {MapObject} a a star or place
 * @param {MapObject} b another one
 * @returns {number} negative when `a` comes first
 */
export function comparePlaces(a, b) {
    return (
        Number(isPlace(a)) - Number(isPlace(b)) ||
        compareKinds(a.kind, b.kind) ||
        a.name.localeCompare(b.name)
    );
}

/**
 * Groups the objects of a level by celestial body: the free ones, then every planet with its moons,
 * both from their centre outwards.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} focus the star system, planet or moon on screen
 * @param {(object: MapObject) => boolean} [visible] whether a member of the level is on screen; a
 *     body stands for everything on it
 * @returns {PlaceGroup[]} the groups that hold something
 */
export function placeGroups(model, focus, visible = () => true) {
    /** @type {PlaceGroup[]} */
    const groups = [];
    /**
     * @param {string} id the star system or body
     * @param {MapObject | null} body the body, or null for the system
     * @param {(object: MapObject) => boolean} accept which members to take
     */
    const collect = (id, body, accept) => {
        const members = model
            .membersOf(id)
            .filter((object) => model.lists(object) && accept(object));
        const rows = members.filter((object) => isPlace(object) || object.body === 'STAR');
        if (body || rows.length > 0) groups.push({ body, rows: rows.sort(comparePlaces) });
        members
            .filter((object) => !rows.includes(object))
            .sort(fromCentreOutwards(model, id))
            .forEach((object) => collect(object.id, object, () => true));
    };
    collect(focus, model.objects.get(focus) || null, visible);
    return groups;
}
