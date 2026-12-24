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

/** Supplies a measurement to the map as a layer (REQ-MAP-008, REQ-MAP-031). */

import { mapText } from '/js/starmap/starmap-text.js';
import { flightText, wayText } from '/js/starmap/starmap-travel-text.js';

/** @import { LayerData, LayerPath, LayerSign, WayKind } from '/js/starmap/starmap-layers.js' */
/** @import { MeasuredSection, MeasurementView, SectionState } from '/js/starmap/starmap-measurement.js' */

/** From how many points on the other places of a narrow map lose their names. */
const NAMED_FROM = 2;

/** What the map writes at a section without a value. */
const LABELS = /** @type {Partial<Record<SectionState, string>>} */ ({
    unknown: 'measure.unknown',
    unreachable: 'measure.unreachable',
});

/**
 * Tells how the map draws the way over some steps between two objects it has.
 *
 * @param {string[]} kinds the kinds of the steps
 * @returns {WayKind} through a tunnel if one of them is, over the body for a lone arc, else straight
 */
function wayKind(kinds) {
    if (kinds.includes('TUNNEL')) return 'tunnel';
    return kinds.length === 1 && kinds[0] === 'ARC' ? 'arc' : 'line';
}

/**
 * Finds the objects a known section passes. A point the map has no object for is left out.
 *
 * @param {MeasuredSection} section the section
 * @param {[string, string]} ends its measuring points
 * @returns {Pick<LayerPath, 'points' | 'ways'>} the objects and the ways between them
 */
function sectionCourse({ path = [], steps = [] }, ends) {
    /** @type {string[]} */
    const points = [];
    /** @type {WayKind[]} */
    const ways = [];
    let from = 0;
    path.forEach(({ starmapObjectId }, at) => {
        if (!starmapObjectId) return;
        if (points.length > 0) {
            ways.push(wayKind(steps.slice(from, at).map(({ kind }) => kind ?? '')));
        }
        points.push(starmapObjectId);
        from = at;
    });
    return points.length > 1 ? { points, ways } : { points: ends };
}

/**
 * Marks a section that takes a detour.
 *
 * @param {MeasuredSection} section the section
 * @param {[string, string]} ends its measuring points
 * @returns {LayerSign[]} the warning in the middle of its way, or nothing
 */
function detourSign(section, ends) {
    if (!section.detour) return [];
    const { points } = sectionCourse(section, ends);
    return [{ on: { from: points[0], to: points[points.length - 1] }, sign: 'warning' }];
}

/**
 * Writes the values of a section.
 *
 * @param {MeasuredSection} section the section
 * @returns {string} the distance, and the flight time when there is one
 */
export function sectionText({ metres, seconds }) {
    return [
        ...(typeof metres === 'number' ? [wayText(metres)] : []),
        ...(typeof seconds === 'number' ? [flightText(seconds)] : []),
    ].join(' · ');
}

/**
 * Describes a measurement as the data of a layer. The line breaks off at a missing point.
 *
 * @param {MeasurementView} view the measurement
 * @param {boolean} narrow whether the map has room for the names of the points alone
 * @returns {LayerData} the data
 */
export function measureLayer({ points, sections }, narrow) {
    const there = points.filter(({ state }) => state !== 'missing');
    const ids = there.map(({ id }) => id);
    return {
        paths: sections.flatMap(({ state, section }, index) => {
            if (state === 'broken') return [];
            const [from, to] = [points[index], points[index + 1]];
            const label = LABELS[state];
            const known = state === 'known' && section !== null;
            return [
                {
                    ...(known
                        ? sectionCourse(section, [from.id, to.id])
                        : { points: [from.id, to.id] }),
                    state: known ? 'planned' : 'unknown',
                    look: 'measure',
                    label: known ? sectionText(section) : label && mapText(label),
                    next: to.letter,
                },
            ];
        }),
        badges: there.map(({ id, letter }) => ({
            on: id,
            text: letter,
            state: 'planned',
            look: 'measure',
        })),
        signs: sections.flatMap(({ section }, index) =>
            section ? detourSign(section, [points[index].id, points[index + 1].id]) : [],
        ),
        single: ids,
        ...(narrow && points.length >= NAMED_FROM ? { named: ids } : {}),
    };
}
