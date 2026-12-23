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

/** Rows of a long list, read page by page and searched on the server. */

import { krtHtml } from '/js/kernel/krt-html.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { amountText } from '/js/starmap/starmap-values.js';

/** @import { LoadState } from '/js/starmap/starmap-loader.js' */

/**
 * One page of the rows.
 *
 * @template T
 * @typedef {object} RowPage
 * @property {T[]} content the rows
 * @property {number} totalElements how many rows there are on all pages
 */

/**
 * Holds the rows that are read so far.
 *
 * @template T
 */
export class PagedRows {
    /**
     * @param {(query: string, page: number) => Promise<RowPage<T>>} read reads one page
     * @param {() => void} onChange hears that something was read
     * @param {RowPage<T> | null} [first] the first page, when it is there already
     */
    constructor(read, onChange, first = null) {
        this.read = read;
        this.onChange = onChange;
        this.query = '';
        /** @type {T[]} */
        this.rows = first?.content ?? [];
        this.total = first?.totalElements ?? 0;
        this.pages = first ? 1 : 0;
        /** @type {LoadState} */
        this.state = first ? 'ready' : 'waiting';
        this.asked = 0;
    }

    /** @returns {number} how many rows are still to be read */
    get rest() {
        return Math.max(0, this.total - this.rows.length);
    }

    /**
     * Starts over with another search.
     *
     * @param {string} query the search; empty for every row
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
        /** @type {RowPage<T> | null} */
        let answer;
        try {
            answer = await this.read(this.query, page);
        } catch (_e) {
            answer = null;
        }
        if (question !== this.asked) return;
        if (answer) {
            this.rows = page === 0 ? answer.content : [...this.rows, ...answer.content];
            this.total = answer.totalElements;
            this.pages = page + 1;
        }
        this.state = answer ? 'ready' : 'failed';
        this.onChange();
    }
}

/**
 * Renders what stands below the rows: that more are being read, that this failed, or the button for
 * them.
 *
 * @param {PagedRows<any>} rows the rows
 * @param {string} id what the button's `data-more` names
 * @returns {KrtHtml} the end of the list, empty when nothing is left
 */
export function renderMore({ state, rest }, id) {
    if (state === 'loading') {
        return krtHtml`<p class="empty-state"><span class="krt-spinner" aria-hidden="true"></span> ${mapText('details.loading')}</p>`;
    }
    if (state === 'failed') {
        return krtHtml`<div class="empty-state"><p>${mapText('details.failed')}</p><button type="button" class="btn btn-ghost" data-more="${id}">${mapText('retry')}</button></div>`;
    }
    return rest > 0
        ? krtHtml`<div class="place-facts"><button type="button" class="btn btn-ghost" data-more="${id}">${mapText('more', amountText(rest))}</button></div>`
        : krtHtml``;
}
