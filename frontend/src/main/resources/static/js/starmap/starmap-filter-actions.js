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
 * The steps a button of the filter panel, of the chips, of the place list or of a count can take. A
 * button names its step in `data-map-filter`.
 */

/** @import { MapFilter } from '/js/starmap/starmap-filter.js' */
/** @import { StockBlock } from '/js/starmap/starmap-stock-places.js' */

/** Separates a step from what it is about. */
const ABOUT = ':';

/** Separates several kinds. */
const LIST = ',';

/** The steps, each with the filter and what the step is about. */
const FILTER_STEPS = {
    /** Switches a kind. */
    kind: (/** @type {MapFilter} */ filter, /** @type {string} */ kind) =>
        filter.switchKind(kind, !filter.isOn(kind)),
    /** Switches kinds on. */
    show: (/** @type {MapFilter} */ filter, /** @type {string} */ kinds) =>
        kinds.split(LIST).forEach((kind) => filter.switchKind(kind, true)),
    /** Asks for a piece of equipment, or no longer. */
    equipment: (/** @type {MapFilter} */ filter, /** @type {string} */ part) =>
        filter.toggleEquipment(part),
    /** Filters by no commodity or item any more. */
    good: (/** @type {MapFilter} */ filter) => filter.setGood(null),
    /** Leaves one kind of place. */
    only: (/** @type {MapFilter} */ filter, /** @type {string} */ kind) => filter.onlyKind(kind),
    /** Asks for a piece of equipment. */
    want: (/** @type {MapFilter} */ filter, /** @type {string} */ part) => {
        filter.equipment.add(part);
    },
    /** Leaves the places with stock of one source, named by its block and section. */
    from: (/** @type {MapFilter} */ filter, /** @type {string} */ source) => {
        const [block, section] = source.split(LIST);
        filter.setWithStock(true, { block: /** @type {StockBlock} */ (block), section });
    },
    /** Shows places without stock again. */
    stock: (/** @type {MapFilter} */ filter) => filter.setWithStock(false),
    /** Counts the stock of every source again. */
    source: (/** @type {MapFilter} */ filter) => filter.setWithStock(true),
    /** Brings the kinds back to their starting state. */
    kinds: (/** @type {MapFilter} */ filter) => filter.resetKinds(),
    /** Clears every filter besides the kinds. */
    clear: (/** @type {MapFilter} */ filter) => filter.clearMatches(),
    /** Brings everything back to the starting state. */
    reset: (/** @type {MapFilter} */ filter) => filter.reset(),
};

/**
 * Names a step.
 *
 * @param {keyof typeof FILTER_STEPS} step the step
 * @param {...string} about what it is about
 * @returns {string} the value of `data-map-filter`
 */
export function filterStep(step, ...about) {
    return about.length === 0 ? step : `${step}${ABOUT}${about.join(LIST)}`;
}

/**
 * Takes the step of a clicked button.
 *
 * @param {MapFilter} filter the filters
 * @param {Event} event the click
 * @returns {boolean} whether a button with a step was clicked
 */
export function takeFilterStep(filter, event) {
    const button = /** @type {Element} */ (event.target).closest('[data-map-filter]');
    const named = button instanceof HTMLElement ? button.dataset.mapFilter : undefined;
    if (!named) return false;
    const [step, about = ''] = named.split(ABOUT);
    if (!Object.hasOwn(FILTER_STEPS, step)) return false;
    FILTER_STEPS[/** @type {keyof typeof FILTER_STEPS} */ (step)](filter, about);
    return true;
}
