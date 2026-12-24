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

/** What the page reads from the server besides the tabs of a place (REQ-MAP-035). */

import { krtFetch } from '/js/kernel/krt-fetch.js';

/** @import { Good, GoodAnswer } from '/js/starmap/starmap-good.js' */
/** @import { MapOverview, MapSystemAnswer } from '/js/starmap/starmap-model.js' */
/** @import { StockBlock } from '/js/starmap/starmap-stock-places.js' */
/** @import { ObjectAddress } from '/js/starmap/starmap-target.js' */

/** The page's path, also the base of its reads. */
const PAGE_URL = '/starmap';

/** The HTTP status of an object the map does not have. */
const NOT_FOUND = 404;

/** @returns {Promise<MapOverview>} the overview */
export function readOverview() {
    return krtFetch.getJson(`${PAGE_URL}/overview`);
}

/**
 * Reads a star system.
 *
 * @param {string} id the star system
 * @returns {Promise<MapSystemAnswer>} the system
 */
export function readSystem(id) {
    return krtFetch.getJson(`${PAGE_URL}/systems/${encodeURIComponent(id)}`);
}

/**
 * Asks where an object lies.
 *
 * @param {string} id its present or a former id
 * @returns {Promise<ObjectAddress | null>} where it lies, or null when the map does not have it
 */
export async function readObject(id) {
    try {
        return await krtFetch.getJson(`${PAGE_URL}/objects/${encodeURIComponent(id)}`);
    } catch (error) {
        if (/** @type {KrtReadError} */ (error).status === NOT_FOUND) return null;
        throw error;
    }
}

/**
 * Reads the places of a commodity or item.
 *
 * @param {Good} good the good
 * @returns {Promise<GoodAnswer>} its places
 */
export function readOffers({ type, id, side }) {
    const query = new URLSearchParams({ id });
    if (type === 'commodity') query.set('side', side);
    return krtFetch.getJson(`${PAGE_URL}/matches/${type}?${query}`);
}

/**
 * Reads the places of a stock block.
 *
 * @param {StockBlock} block the block
 * @returns {Promise<ApiDto<'StarmapStockPlacesDto'>>} its places
 */
export function readStockPlaces(block) {
    return krtFetch.getJson(`${PAGE_URL}/matches/stock?block=${block}`);
}
