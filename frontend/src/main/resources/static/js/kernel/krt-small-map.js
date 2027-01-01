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
 * Where the starmap offers its small drawing to the pages of other parts (ADR-0483). It stands between
 * them, so that neither imports the other. A page that wants it links `starmap-small-map.js` before its
 * own script.
 */

/** @import { LayerData } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * What a small map needs to draw a star system.
 *
 * @typedef {object} SmallMapScene
 * @property {StarmapModel} model the loaded objects
 * @property {string} system the star system
 * @property {LayerData} data what lies over it
 * @property {HTMLElement | null} name the name that lies over the drawing
 */

/**
 * Reads and draws small maps.
 *
 * @typedef {object} SmallMap
 * @property {(wanted: { names: Set<string>, objects: string[] }) => Promise<StarmapModel>} read reads
 *     the star systems of these names, and the others when one of the objects lies in none of them
 * @property {(drawing: SVGSVGElement, scene: SmallMapScene) => boolean} draw draws a star system; false
 *     when the field has no room
 */

/** @type {SmallMap | null} */
let offered = null;

/**
 * Offers the drawing to the page.
 *
 * @param {SmallMap} drawing reads and draws
 */
export function offerSmallMap(drawing) {
    offered = drawing;
}

/** @type {(() => Promise<unknown>) | undefined} */
let load;

/**
 * Registers a page's deferred drawing.
 *
 * @param {() => Promise<unknown>} read loads the module that offers the drawing
 */
export function deferSmallMap(read) {
    load = read;
}

/** @returns {Promise<SmallMap | null>} the offered drawing, or null on a page without one */
export async function smallMap() {
    if (!offered) await load?.();
    return offered;
}
