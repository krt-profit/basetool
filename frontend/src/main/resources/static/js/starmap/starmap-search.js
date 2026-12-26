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
 * Finds places by name among the loaded map objects (REQ-MAP-022): by every name of the object itself
 * and by the names of its terminals and shops, a shop's name in the game included. It knows nothing of the page.
 */

import { krtSearchFold, krtSearchScore } from '/js/kernel/krt-search.js';

/** @import { MapObject, NamedPart, StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * A found object.
 *
 * @typedef {object} SearchHit
 * @property {MapObject} object the object
 * @property {{ part: 'terminal' | 'shop', name: string } | null} by the terminal or shop that was
 *     found, or null when the object itself was
 * @property {boolean} here whether it lies in the area on screen
 */

/**
 * The folded names of an object.
 *
 * @typedef {object} FoldedNames
 * @property {string} name its name
 * @property {string} aliases its other names, one per line
 * @property {{ part: 'terminal' | 'shop', name: string, folded: string }[]} parts its terminals and
 *     shops
 */

/** The score of a hit on a terminal or shop, behind every hit on the object itself. */
const PART_SCORE = 3;

/** Separates the names of one object, so that no hit spans two of them. */
const BETWEEN = '\n';

/** @type {WeakMap<MapObject, FoldedNames>} */
const foldedNames = new WeakMap();

/**
 * Folds the names of an object once.
 *
 * @param {MapObject} object the object
 * @returns {FoldedNames} its folded names
 */
function namesOf(object) {
    const known = foldedNames.get(object);
    if (known) return known;
    const parts = (/** @type {'terminal' | 'shop'} */ part, /** @type {NamedPart[]} */ all) =>
        all.map(({ name, gameName }) => ({
            part,
            name,
            folded: [name, gameName].map(krtSearchFold).join(BETWEEN),
        }));
    const names = {
        name: krtSearchFold(object.name),
        aliases: object.aliases.map(krtSearchFold).join(BETWEEN),
        parts: [...parts('terminal', object.terminals), ...parts('shop', object.shops)],
    };
    foldedNames.set(object, names);
    return names;
}

/**
 * Matches one object.
 *
 * @param {MapObject} object the object
 * @param {string} query the folded query
 * @returns {{ score: number, by: SearchHit['by'] } | null} how well it matches, 0 best, or null
 */
function matchOf(object, query) {
    const { name, aliases, parts } = namesOf(object);
    const score = krtSearchScore(name, aliases, query);
    if (score >= 0) return { score, by: null };
    const found = parts.find(({ folded }) => folded.includes(query));
    return found ? { score: PART_SCORE, by: { part: found.part, name: found.name } } : null;
}

/**
 * Finds the objects whose names contain a term: those in the area on screen first, then by how well
 * they match, then by name.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} term the term as typed
 * @param {string | null} area the star system, planet or moon on screen, or null for the overview
 * @returns {SearchHit[]} the hits, none for an empty term
 */
export function findPlaces(model, term, area) {
    const query = krtSearchFold(term.trim());
    if (query === '') return [];
    return [...model.objects.values()]
        .flatMap((object) => {
            const match = matchOf(object, query);
            const here = area !== null && model.liesIn(object.id, area);
            return match ? [{ object, by: match.by, here, score: match.score }] : [];
        })
        .sort(
            (a, b) =>
                Number(b.here) - Number(a.here) ||
                a.score - b.score ||
                a.object.name.localeCompare(b.object.name),
        )
        .map(({ object, by, here }) => ({ object, by, here }));
}
