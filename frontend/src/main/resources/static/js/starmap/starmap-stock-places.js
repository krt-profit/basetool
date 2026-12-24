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
 * Reads where the member has stock (REQ-MAP-021): one answer for their own stock and one for the
 * unit's.
 */

import { MapRead } from '/js/starmap/starmap-read.js';

/** @typedef {'OWN' | 'UNIT'} StockBlock */

/**
 * One source of stock.
 *
 * @typedef {object} StockSource
 * @property {StockBlock} block whose stock it is
 * @property {string} section the backend's name of the source, such as `OWN_LAGER`
 */

/**
 * The blocks, the member's own first.
 *
 * @type {StockBlock[]}
 */
export const STOCK_BLOCKS = ['OWN', 'UNIT'];

/** Holds the places with stock by block. */
export class StockPlaces {
    /**
     * @param {(block: StockBlock) => Promise<ApiDto<'StarmapStockPlacesDto'>>} read reads a block
     * @param {() => void} onState hears of every change
     */
    constructor(read, onState) {
        this.blocks = {
            OWN: new MapRead(() => read('OWN'), onState),
            UNIT: new MapRead(() => read('UNIT'), onState),
        };
        /**
         * The only source its block shows, or null for all of them.
         *
         * @type {StockSource | null}
         */
        this.source = null;
    }

    /**
     * Finds the read of a block.
     *
     * @param {StockBlock} block the block
     * @returns {MapRead<ApiDto<'StarmapStockPlacesDto'>>} its state and answer
     */
    of(block) {
        return this.blocks[block];
    }

    /**
     * Lists the places of a block.
     *
     * @param {StockBlock} block the block
     * @returns {string[]} the places, each once
     */
    placesOf(block) {
        const only = this.source?.block === block ? this.source.section : null;
        const places = (this.of(block).answer?.sections ?? [])
            .filter(({ section }) => only === null || section === only)
            .flatMap(({ places = [] }) => places.flatMap(({ placeId }) => placeId ?? []));
        return [...new Set(places)];
    }

    /**
     * Lists the places a filter by stock leaves.
     *
     * @param {StockBlock[]} shown the blocks the map shows
     * @returns {Set<string> | null} the places, or null while one of the blocks was never read
     */
    matches(shown) {
        const blocks = this.source === null ? shown : [this.source.block];
        if (blocks.some((block) => this.of(block).answer === null)) return null;
        return new Set(blocks.flatMap((block) => this.placesOf(block)));
    }
}
