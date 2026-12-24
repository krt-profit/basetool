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
 * The star systems and map objects the starmap page has loaded, and how they lie in each other: a
 * place or moon belongs to its nearest body, everything else to its system (REQ-MAP-011). It knows
 * nothing of the page.
 */

import { BODY_KIND } from '/js/starmap/starmap-kinds.js';

/** @import { LayerView } from '/js/starmap/starmap-layers.js' */

/** @typedef {[number, number, number]} MapVector */

/** @typedef {'overview' | 'system' | 'planet' | 'moon'} MapLevel */

/**
 * An object of the starmap.
 *
 * @typedef {object} MapObject
 * @property {string} id the object
 * @property {string} name its English name
 * @property {string} kind its kind
 * @property {string | null} body `STAR`, `PLANET` or `MOON`, or null for a place
 * @property {string} systemId the star system it lies in
 * @property {string | null} bodyId the planet or moon it belongs to, or null when it stands free
 * @property {MapVector | null} position its position in metres, the star at the origin
 * @property {number | null} radius the radius of a body's surface in metres
 * @property {string | null} surface how a body looks when it is shown large, as the `<type>` of the
 *     tokens `--krt-body-<type>-1` to `-4`, or null for a place
 * @property {boolean} drawn whether the map draws it; otherwise only the list names it
 * @property {string | null} mark what the map says about it
 * @property {boolean} shownAtFirst whether it shows before the member switches its kind
 * @property {string | null} tone the planet tone of a planet or moon
 * @property {boolean} linked whether UEX has a place for it
 * @property {string[]} aliases its German name, the name of its storage place, and how UEX names it
 * @property {NamedPart[]} terminals its terminals
 * @property {NamedPart[]} shops its shops
 * @property {number} tradeCount how many of its terminals trade commodities
 * @property {number} shopCount how many shops it has besides them
 */

/**
 * A terminal or shop at a place.
 *
 * @typedef {object} NamedPart
 * @property {string} id the terminal or shop
 * @property {string} name its name
 */

/**
 * A star system, known from the overview on.
 *
 * @typedef {object} MapSystem
 * @property {string} id the star system
 * @property {string} name its name
 * @property {number} places how many places it holds that show in the starting state
 */

/**
 * What the page reads first.
 *
 * @typedef {object} MapOverview
 * @property {{ id: string, name: string, checksum: string, counts: ApiDto<'StarmapKindCountDto'>[] }[]} systems
 *     the star systems
 * @property {ApiDto<'StarmapConnectionDto'>[]} connections the jump connections
 */

/**
 * One star system as the page reads it.
 *
 * @typedef {object} MapSystemAnswer
 * @property {string} id the star system
 * @property {string} checksum the checksum of its objects
 * @property {ApiDto<'StarmapObjectDto'>[]} objects its objects
 * @property {Record<string, string>} tones the planet tone of its planets and moons
 */

/** The surface of a planet or moon whose type nobody has set. */
const UNKNOWN_SURFACE = 'rock';

/**
 * Finds how a body looks when it is shown large.
 *
 * @param {ApiDto<'StarmapObjectDto'>} dto the object
 * @returns {string | null} its surface, or null for a place
 */
function surfaceOf({ body, surfaceType }) {
    if (!body) return null;
    if (body === 'STAR') return 'star';
    return surfaceType ? surfaceType.toLowerCase() : UNKNOWN_SURFACE;
}

/**
 * Names the terminals or shops of a place.
 *
 * @param {{ id?: string, name?: string | null }[]} [parts] the terminals or shops
 * @returns {NamedPart[]} those with a name
 */
function namedParts(parts = []) {
    return parts.flatMap(({ id, name }) => (id && name ? [{ id, name }] : []));
}

/**
 * Lists the other names of an object.
 *
 * @param {ApiDto<'StarmapObjectDto'>} dto the object
 * @returns {string[]} the names, without the one it is shown with
 */
function aliasesOf({ nameDe, storagePlace, uexNames = [] }) {
    const names = uexNames.flatMap(({ name, code, nickname }) => [name, code, nickname]);
    return [nameDe, storagePlace, ...names].flatMap((name) => (name ? [name] : []));
}

/**
 * Turns an object of an answer into a map object.
 *
 * @param {ApiDto<'StarmapObjectDto'>} dto the object
 * @param {MapSystemAnswer} answer the answer that carries it
 * @returns {MapObject} the map object
 */
function toMapObject(dto, answer) {
    const id = dto.id || '';
    const at = dto.position;
    return {
        id,
        name: dto.name || '',
        kind: dto.kind || '',
        body: dto.body || null,
        systemId: answer.id,
        bodyId: dto.bodyId || null,
        position: at ? [at.x || 0, at.y || 0, at.z || 0] : null,
        radius: dto.radius ?? null,
        surface: surfaceOf(dto),
        drawn: dto.drawn === true,
        mark: dto.mark || null,
        shownAtFirst: dto.shownAtFirst === true,
        tone: answer.tones[id] || null,
        linked: (dto.uexNames ?? []).length > 0,
        aliases: aliasesOf(dto),
        terminals: namedParts(dto.terminals),
        shops: namedParts(dto.shops),
        tradeCount: dto.tradeCount ?? 0,
        shopCount: dto.shopCount ?? 0,
    };
}

/**
 * Whether an object is a place, that is no star, planet or moon.
 *
 * @param {MapObject} object the object
 * @returns {boolean} true for a place
 */
export function isPlace(object) {
    return object.kind !== BODY_KIND;
}

/**
 * Whether an object is a planet or moon, which the map enters as a level of its own.
 *
 * @param {MapObject} object the object
 * @returns {boolean} true for a planet or moon
 */
export function isEnterable(object) {
    return object.body === 'PLANET' || object.body === 'MOON';
}

/** The loaded star systems and map objects. */
export class StarmapModel {
    constructor() {
        /** @type {Map<string, MapSystem>} */
        this.systems = new Map();
        /** @type {ApiDto<'StarmapConnectionDto'>[]} */
        this.connections = [];
        /** @type {Map<string, MapObject>} */
        this.objects = new Map();
        /** @type {Map<string, MapObject[]>} */
        this.children = new Map();
        /**
         * The chosen object, which stays whatever would hide it (REQ-MAP-023).
         *
         * @type {string | null}
         */
        this.chosen = null;
        /** The objects a layer keeps shown whatever would hide them. */
        this.kept = /** @type {Set<string>} */ (new Set());
        /** The objects the ways of the layers pass, which need a place even without a marker. */
        this.passed = /** @type {Set<string>} */ (new Set());
    }

    /**
     * Keeps what the layers need on the map.
     *
     * @param {Pick<LayerView, 'single' | 'paths'>} layers the data of the layers
     */
    bringForward({ single, paths }) {
        this.kept = single;
        this.passed = new Set(paths.flatMap(({ points }) => points));
    }

    /**
     * Takes the overview over.
     *
     * @param {MapOverview} overview the systems and jump connections
     */
    setOverview(overview) {
        this.systems = new Map(
            overview.systems.map((system) => [
                system.id,
                {
                    id: system.id,
                    name: system.name,
                    places: system.counts
                        .filter((entry) => entry.kind !== BODY_KIND)
                        .reduce((sum, entry) => sum + (entry.shownAtFirst || 0), 0),
                },
            ]),
        );
        this.connections = overview.connections;
    }

    /**
     * Takes the objects of one star system over in place of those it had.
     *
     * @param {MapSystemAnswer} answer the system
     */
    setSystem(answer) {
        for (const object of [...this.objects.values()]) {
            if (object.systemId === answer.id) this.objects.delete(object.id);
        }
        for (const dto of answer.objects) {
            const object = toMapObject(dto, answer);
            this.objects.set(object.id, object);
        }
        this.children = new Map();
        for (const object of this.objects.values()) {
            const parent = this.parentOf(object.id) || object.systemId;
            const siblings = this.children.get(parent);
            if (siblings) siblings.push(object);
            else this.children.set(parent, [object]);
        }
    }

    /**
     * Names the level a focus stands for.
     *
     * @param {string | null} focus a star system, planet or moon, or null for the overview
     * @returns {MapLevel} the level
     */
    levelOf(focus) {
        if (focus === null) return 'overview';
        const object = this.objects.get(focus);
        if (!object) return 'system';
        return object.body === 'MOON' ? 'moon' : 'planet';
    }

    /**
     * Finds the level one step up.
     *
     * @param {string | null} id a star system or an object
     * @returns {string | null} the body it belongs to, else its system, or null for the overview
     */
    parentOf(id) {
        const object = id === null ? undefined : this.objects.get(id);
        if (!object) return null;
        const body = object.bodyId === null ? undefined : this.objects.get(object.bodyId);
        return body ? body.id : object.systemId;
    }

    /**
     * Whether an object is a body or lies below it.
     *
     * @param {string} id the object
     * @param {string} area a star system, planet or moon
     * @returns {boolean} true when the way up from the object passes the area
     */
    liesIn(id, area) {
        for (let at = /** @type {string | null} */ (id); at !== null; at = this.parentOf(at)) {
            if (at === area) return true;
        }
        return false;
    }

    /**
     * Finds the level that shows an object: a planet or moon is a level itself.
     *
     * @param {MapObject} object the object
     * @returns {string} the focus of that level
     */
    homeOf(object) {
        return isEnterable(object) ? object.id : this.parentOf(object.id) || object.systemId;
    }

    /**
     * Lists the levels from the system down to a focus.
     *
     * @param {string | null} focus a star system, planet or moon, or null for the overview
     * @returns {{ id: string, name: string }[]} the levels, empty for the overview
     */
    pathTo(focus) {
        /** @type {{ id: string, name: string }[]} */
        const path = [];
        for (let id = focus; id !== null; id = this.parentOf(id)) {
            const step = this.objects.get(id) || this.systems.get(id);
            if (!step) break;
            path.unshift({ id, name: step.name });
        }
        return path;
    }

    /**
     * Lists what belongs directly to a star system or body.
     *
     * @param {string} id the star system or body
     * @returns {MapObject[]} the objects
     */
    childrenOf(id) {
        return this.children.get(id) || [];
    }

    /**
     * Whether the map and the list show an object: its kind is on, it is the chosen one, or a layer
     * keeps it.
     *
     * @param {MapObject} object the object
     * @returns {boolean} true for a shown one
     */
    shows({ id, shownAtFirst }) {
        return shownAtFirst || id === this.chosen || this.kept.has(id);
    }

    /**
     * Lists what belongs directly to a star system or body and shows.
     *
     * @param {string} id the star system or body
     * @returns {MapObject[]} the objects
     */
    membersOf(id) {
        return this.childrenOf(id).filter((object) => this.shows(object));
    }

    /**
     * Counts the places on a body, those of its moons included.
     *
     * @param {string} id the body
     * @returns {number} how many places of a kind that is on lie there
     */
    placesOn(id) {
        return this.childrenOf(id)
            .filter((object) => object.shownAtFirst)
            .reduce((sum, object) => sum + (isPlace(object) ? 1 : this.placesOn(object.id)), 0);
    }
}
