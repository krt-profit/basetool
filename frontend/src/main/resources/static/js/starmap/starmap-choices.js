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
 * Remembers view, layers, star field, kinds, equipment and the conditions of a measurement per browser
 * (REQ-UI-017).
 */

import { ALL_EQUIPMENT } from '/js/starmap/starmap-equipment.js';
import { ALL_KINDS } from '/js/starmap/starmap-kinds.js';

/** @import { FilterChoices } from '/js/starmap/starmap-filter.js' */

/**
 * What the member measures with.
 *
 * @typedef {object} MeasuringChoice
 * @property {{ own: string | null, type: string | null, drive: string | null } | null} ship an own ship
 *     or a ship type with the drive chosen for it, or null for none
 * @property {boolean} avoid whether the avoided connections and systems count
 */

/**
 * What the member chose on the page.
 *
 * @typedef {object} MapChoices
 * @property {string | null} view the view, or null while none was chosen
 * @property {Record<string, boolean>} layers the switched layers
 * @property {boolean} stars whether the star field shows
 * @property {MeasuringChoice} measure what the member measures with
 * @property {FilterChoices} filter the switched kinds and the wanted equipment
 */

/** The key of the stored choices. */
const STORAGE_KEY = 'starmap_choices';

/** @returns {MapChoices} the choices of a member who made none */
function untouched() {
    return {
        view: null,
        layers: {},
        stars: true,
        filter: { kinds: {}, equipment: [] },
        measure: { ship: null, avoid: false },
    };
}

/**
 * Reads the conditions of a measurement.
 *
 * @param {any} stored what is stored of them
 * @returns {MeasuringChoice} the conditions; a ship needs one source
 */
function measuringChoice(stored) {
    const id = (/** @type {unknown} */ value) => (typeof value === 'string' ? value : null);
    const { own, type, drive } = stored?.ship ?? {};
    const ship = { own: id(own), type: id(type), drive: id(drive) };
    return {
        ship: (ship.own === null) === (ship.type === null) ? null : ship,
        avoid: stored?.avoid === true,
    };
}

/**
 * Reads stored switches.
 *
 * @param {Record<string, unknown> | undefined} stored the switches by name
 * @param {(name: string) => boolean} known whether a switch of that name exists
 * @returns {Record<string, boolean>} the switches that can be used
 */
function switchesOf(stored, known) {
    /** @type {Record<string, boolean>} */
    const switches = {};
    for (const [name, on] of Object.entries(stored || {})) {
        if (typeof on === 'boolean' && known(name)) switches[name] = on;
    }
    return switches;
}

/**
 * Reads the choices.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the browser's storage, which may refuse
 * @returns {MapChoices} the stored choices; what is missing or broken starts anew
 */
export function readChoices(storage) {
    try {
        const stored = JSON.parse(storage().getItem(STORAGE_KEY) || '{}') || {};
        const { kinds, equipment } = stored.filter || {};
        return {
            view: typeof stored.view === 'string' ? stored.view : null,
            layers: switchesOf(stored.layers, () => true),
            stars: stored.stars !== false,
            filter: {
                kinds: switchesOf(kinds, (kind) => ALL_KINDS.includes(kind)),
                equipment: ALL_EQUIPMENT.filter((part) => (equipment || []).includes(part)),
            },
            measure: measuringChoice(stored.measure),
        };
    } catch (_ignored) {
        return untouched();
    }
}

/**
 * Stores the choices. A browser that refuses storage forgets them.
 *
 * @param {() => Pick<Storage, 'setItem'>} storage opens the browser's storage, which may refuse
 * @param {MapChoices} choices the choices
 */
export function storeChoices(storage, choices) {
    try {
        storage().setItem(STORAGE_KEY, JSON.stringify(choices));
    } catch (_ignored) {
        return;
    }
}
