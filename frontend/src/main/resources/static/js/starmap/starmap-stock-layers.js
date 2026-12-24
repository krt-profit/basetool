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

/** The two layers that mark the places with stock (REQ-MAP-021): the member's own and the unit's. */

import { mapText } from '/js/starmap/starmap-text.js';

/** @import { LayerRegistry, LayerSign } from '/js/starmap/starmap-layers.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { StockBlock, StockPlaces } from '/js/starmap/starmap-stock-places.js' */

/**
 * The layers, each named like the sign it sets.
 *
 * @type {{ id: 'stock-own' | 'stock-unit', block: StockBlock, order: number }[]}
 */
const STOCK_LAYERS = [
    { id: 'stock-own', block: 'OWN', order: 10 },
    { id: 'stock-unit', block: 'UNIT', order: 20 },
];

/**
 * Names a layer.
 *
 * @param {string} id the layer
 * @returns {string} its name
 */
const nameOf = (id) => mapText(`layer.${id}`);

/**
 * Registers the layers.
 *
 * @param {LayerRegistry} layers the registry
 * @param {StockPlaces} stock the places with stock
 */
export function registerStockLayers(layers, stock) {
    for (const { id, block, order } of STOCK_LAYERS) {
        layers.register({
            id,
            name: nameOf(id),
            order,
            on: false,
            supply: () => ({
                signs: stock
                    .placesOf(block)
                    .map((on) => /** @type {LayerSign} */ ({ on, sign: id })),
            }),
        });
    }
}

/**
 * Finds the block a layer shows.
 *
 * @param {string} layer the layer
 * @returns {StockBlock | null} the block, or null for a layer without stock
 */
export function blockOf(layer) {
    return STOCK_LAYERS.find(({ id }) => id === layer)?.block ?? null;
}

/**
 * Finds the layer that shows a block.
 *
 * @param {StockBlock} wanted the block
 * @returns {string} the layer
 */
export function layerOf(wanted) {
    return STOCK_LAYERS.filter(({ block }) => block === wanted)[0].id;
}

/**
 * Lists the blocks whose layer is on.
 *
 * @param {LayerRegistry} layers the registry
 * @returns {StockBlock[]} the blocks
 */
export function blocksOn(layers) {
    return layers.layers.flatMap((layer) => (layers.isOn(layer) ? (blockOf(layer.id) ?? []) : []));
}

/**
 * Lists what the map says about the reads of the layers that are on.
 *
 * @param {LayerRegistry} layers the registry
 * @param {StockPlaces} stock the places with stock
 * @returns {ReadNote[]} the notes; `retry` is the layer
 */
export function stockNotes(layers, stock) {
    const on = blocksOn(layers);
    return STOCK_LAYERS.filter(({ block }) => on.includes(block)).flatMap(({ id, block }) => {
        const state = stock.of(block).news;
        return state === null ? [] : [{ name: nameOf(id), retry: id, state }];
    });
}
