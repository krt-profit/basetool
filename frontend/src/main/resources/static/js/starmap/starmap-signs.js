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

/** Finds the stock signs of the rows in a list (REQ-MAP-021, REQ-MAP-025). */

/** @import { LayerSign } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/** @typedef {Map<string, Set<LayerSign['sign']>>} RowSigns */

/** The signs that mark stock. */
const STOCK_SIGNS = new Set(['stock-own', 'stock-unit']);

/**
 * Gives every place its stock signs, and each body and system those of what lies below it.
 *
 * @param {LayerSign[]} signs the signs of the layers
 * @param {StarmapModel} model the loaded objects
 * @returns {RowSigns} the signs by object or system
 */
export function stockSigns(signs, model) {
    /** @type {RowSigns} */
    const found = new Map();
    for (const { on, sign } of signs) {
        if (typeof on !== 'string' || !STOCK_SIGNS.has(sign)) continue;
        for (let at = /** @type {string | null} */ (on); at !== null; at = model.parentOf(at)) {
            found.set(at, (found.get(at) ?? new Set()).add(sign));
        }
    }
    return found;
}
