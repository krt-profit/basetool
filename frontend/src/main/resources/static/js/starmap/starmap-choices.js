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

/** Remembers view, layers and star field per browser (REQ-UI-017). */

/**
 * What the member chose in the map menu.
 *
 * @typedef {object} MapChoices
 * @property {string | null} view the view, or null while none was chosen
 * @property {Record<string, boolean>} layers the switched layers
 * @property {boolean} stars whether the star field shows
 */

/** The key of the stored choices. */
const STORAGE_KEY = 'starmap_choices';

/** @returns {MapChoices} the choices of a member who made none */
function untouched() {
    return { view: null, layers: {}, stars: true };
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
        const layers = Object.entries(stored.layers || {}).filter(
            ([, on]) => typeof on === 'boolean',
        );
        return {
            view: typeof stored.view === 'string' ? stored.view : null,
            layers: Object.fromEntries(layers),
            stars: stored.stars !== false,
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
