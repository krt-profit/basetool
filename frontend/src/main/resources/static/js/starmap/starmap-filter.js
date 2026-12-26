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
 * What the member filters the map by (REQ-MAP-010, REQ-MAP-023): the kinds they switched, the
 * equipment a place must have, the commodity or item it must trade, and whether stock must lie there.
 * It knows nothing of the page.
 */

import { ALL_KINDS, BODY_KIND, startsOn } from '/js/starmap/starmap-kinds.js';

/** @import { Good } from '/js/starmap/starmap-good.js' */
/** @import { MapObject } from '/js/starmap/starmap-model.js' */
/** @import { StockSource } from '/js/starmap/starmap-stock-places.js' */

/**
 * The filters a browser remembers.
 *
 * @typedef {object} FilterChoices
 * @property {Record<string, boolean>} kinds the switched kinds
 * @property {string[]} equipment the equipment a place must have
 */

/**
 * Everything a member set.
 *
 * @typedef {object} FilterState
 * @property {FilterChoices} choices the switched kinds and the wanted equipment
 * @property {Good | null} good the commodity or item
 * @property {boolean} withStock whether stock must lie at a place
 * @property {StockSource | null} source the only source of stock that counts
 */

/** The filters of the map; every one that is set applies. */
export class MapFilter {
    /** @param {FilterChoices} [choices] what the member chose before */
    constructor(choices = { kinds: {}, equipment: [] }) {
        /** @type {Map<string, boolean>} */
        this.kinds = new Map();
        /** @type {Set<string>} */
        this.equipment = new Set();
        this.choose(choices);
        /** @type {Good | null} */
        this.good = null;
        /**
         * The places the backend found for a good, null while it has not answered.
         *
         * @type {ReadonlySet<string> | null}
         */
        this.goodPlaces = null;
        /** Whether only places with stock match. */
        this.withStock = false;
        /** @type {StockSource | null} */
        this.source = null;
        /**
         * The places with the wanted stock, null while the backend has not answered.
         *
         * @type {ReadonlySet<string> | null}
         */
        this.stockPlaces = null;
    }

    /**
     * Takes kinds and equipment over.
     *
     * @param {FilterChoices} choices the choices
     */
    choose({ kinds, equipment }) {
        this.kinds = new Map(Object.entries(kinds));
        this.equipment = new Set(equipment);
    }

    /** @returns {FilterState} what is set, for `restore` */
    get state() {
        const { choices, good, withStock, source } = this;
        return { choices, good, withStock, source };
    }

    /**
     * Sets everything as it was.
     *
     * @param {FilterState} state what was set
     */
    restore({ choices, good, withStock, source }) {
        this.choose(choices);
        this.setGood(good);
        this.setWithStock(withStock, source);
    }

    /** @returns {FilterChoices} what the browser remembers */
    get choices() {
        return { kinds: Object.fromEntries(this.kinds), equipment: [...this.equipment] };
    }

    /** @returns {boolean} whether a filter besides the kinds is set */
    get narrows() {
        return this.equipment.size > 0 || this.goodPlaces !== null || this.stockPlaces !== null;
    }

    /** @returns {boolean} whether anything differs from the starting state */
    get changed() {
        return this.narrows || this.good !== null || this.withStock || this.kinds.size > 0;
    }

    /**
     * Whether a kind is switched on.
     *
     * @param {string} kind the kind
     * @returns {boolean} its switch, or its starting state while nobody switched it
     */
    isOn(kind) {
        return this.kinds.get(kind) ?? startsOn(kind);
    }

    /**
     * Whether the kinds let an object show. In the starting state a single object of a kind that is
     * off can show; a kind that was switched holds for all its objects.
     *
     * @param {MapObject} object the object
     * @returns {boolean} true for a shown one
     */
    showsKind({ kind, shownAtFirst }) {
        return this.kinds.get(kind) ?? shownAtFirst;
    }

    /**
     * Whether an object passes every filter besides the kinds.
     *
     * @param {MapObject} object the object
     * @returns {boolean} true for a match, also while no such filter is set
     */
    matches({ id, equipment }) {
        return (
            (this.goodPlaces?.has(id) ?? true) &&
            (this.stockPlaces?.has(id) ?? true) &&
            [...this.equipment].every((part) => equipment.has(part))
        );
    }

    /**
     * Switches a kind. One that is on again as at first counts as not switched.
     *
     * @param {string} kind the kind
     * @param {boolean} on whether its objects show
     */
    switchKind(kind, on) {
        if (on && startsOn(kind)) this.kinds.delete(kind);
        else this.kinds.set(kind, on);
    }

    /**
     * Leaves one kind of place. The celestial bodies stay as they are.
     *
     * @param {string} only the kind
     */
    onlyKind(only) {
        ALL_KINDS.filter((kind) => kind !== BODY_KIND).forEach((kind) =>
            this.switchKind(kind, kind === only),
        );
    }

    /**
     * Asks for a piece of equipment, or no longer.
     *
     * @param {string} part the equipment
     */
    toggleEquipment(part) {
        if (!this.equipment.delete(part)) this.equipment.add(part);
    }

    /** Brings the kinds back to their starting state. */
    resetKinds() {
        this.kinds.clear();
    }

    /**
     * Filters by a good, or no longer.
     *
     * @param {Good | null} good the good
     */
    setGood(good) {
        this.good = good;
        if (good === null) this.goodPlaces = null;
    }

    /**
     * Leaves only places with stock, or all again.
     *
     * @param {boolean} on whether stock must lie at a place
     * @param {StockSource | null} [source] the only source that counts, or null for every shown one
     */
    setWithStock(on, source = null) {
        this.withStock = on;
        this.source = on ? source : null;
        if (!on) this.stockPlaces = null;
    }

    /** Clears every filter besides the kinds. */
    clearMatches() {
        this.equipment.clear();
        this.setGood(null);
        this.setWithStock(false);
    }

    /** Brings everything back to the starting state. */
    reset() {
        this.resetKinds();
        this.clearMatches();
    }
}
