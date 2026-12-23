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

/** The items of one open shop, read page by page and searched on the server (REQ-MAP-018). */

/** @import { LoadState } from '/js/starmap/starmap-loader.js' */

/** @typedef {ApiDto<'StarmapShopItemDto'>} ShopItem */

/**
 * One page of a shop's items.
 *
 * @typedef {object} ItemPage
 * @property {ShopItem[]} content the items
 * @property {number} totalElements how many items there are
 */

/** Holds the items that are read so far. */
export class ShopItems {
    /**
     * @param {(query: string, page: number) => Promise<ItemPage>} read reads one page
     * @param {() => void} onChange hears that something was read
     */
    constructor(read, onChange) {
        this.read = read;
        this.onChange = onChange;
        this.query = '';
        /** @type {ShopItem[]} */
        this.items = [];
        this.total = 0;
        this.pages = 0;
        /** @type {LoadState} */
        this.state = 'waiting';
        this.asked = 0;
    }

    /** @returns {number} how many items are still to be read */
    get rest() {
        return Math.max(0, this.total - this.items.length);
    }

    /**
     * Starts over with another search.
     *
     * @param {string} query a part of an item's name; empty for every item
     * @returns {Promise<void>} settles when the first page is read
     */
    search(query) {
        this.query = query;
        this.pages = 0;
        return this.more();
    }

    /**
     * Reads the next page. What is listed stays until the first page of another search is there; an
     * answer a later question overtook is dropped.
     *
     * @returns {Promise<void>} settles when it is read
     */
    async more() {
        const question = ++this.asked;
        const page = this.pages;
        this.state = 'loading';
        this.onChange();
        /** @type {ItemPage | null} */
        let answer;
        try {
            answer = await this.read(this.query, page);
        } catch (_e) {
            answer = null;
        }
        if (question !== this.asked) return;
        if (answer) {
            this.items = page === 0 ? answer.content : [...this.items, ...answer.content];
            this.total = answer.totalElements;
            this.pages = page + 1;
        }
        this.state = answer ? 'ready' : 'failed';
        this.onChange();
    }
}
