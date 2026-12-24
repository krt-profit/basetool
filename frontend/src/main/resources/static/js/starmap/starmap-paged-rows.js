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
import { retryNote, waitNote } from '/js/starmap/starmap-load-notes.js';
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
        /** Whether a button asked for what is being read. */
        this.pressed = false;
        /** The place of the first row the last answer brought, or -1. */
        this.firstNew = -1;
    }

    /** @returns {number} how many pages there are once the running read is done */
    get coming() {
        return this.pages + (this.state === 'loading' ? 1 : 0);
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
        this.pressed = false;
        return this.more();
    }

    /** Reads the next page for a button, unless one is being read. */
    press() {
        if (this.state === 'loading') return;
        this.pressed = true;
        this.more();
    }

    /**
     * Whether another list has more pages, or is reading one, that this one can still read.
     *
     * @param {PagedRows<T> | undefined} other the other list, if there is one
     * @returns {boolean} false as well once a page failed
     */
    isBehind(other) {
        return (
            this.pages < (other?.coming ?? 0) &&
            this.state !== 'failed' &&
            (this.pages === 0 || this.rest > 0)
        );
    }

    /**
     * Reads as many pages as another list has by then, so one that is read again shows as much.
     *
     * @param {PagedRows<T> | undefined} other the other list, if there is one
     * @returns {Promise<void>} settles when they are read, or one of them failed
     */
    async catchUp(other) {
        while (this.isBehind(other)) await this.more();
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
        this.firstNew = -1;
        this.onChange();
        /** @type {RowPage<T> | null} */
        let answer;
        try {
            answer = await this.read(this.query, page);
        } catch (_e) {
            answer = null;
        }
        if (question !== this.asked) return;
        this.pressed = false;
        if (answer) {
            if (answer.content.length > 0) this.firstNew = page === 0 ? 0 : this.rows.length;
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
export function renderMore({ state, rest, pressed }, id) {
    const action = krtHtml`data-more="${id}"`;
    if (state === 'loading') return waitNote(pressed ? action : null);
    if (state === 'failed') return retryNote(action);
    return rest > 0
        ? krtHtml`<div class="place-facts"><button type="button" class="btn btn-ghost" ${action}>${mapText('more', amountText(rest))}</button></div>`
        : krtHtml``;
}

/**
 * Marks the first row an answer brought, which takes the focus of the button that asked for it.
 *
 * @param {PagedRows<any>} rows the rows
 * @param {string} id what the button's `data-more` names
 * @param {number} index the place of a row
 * @returns {KrtHtml | string} its attributes, or nothing for any other row
 */
export function newRowMark({ firstNew }, id, index) {
    return index === firstNew ? krtHtml` tabindex="-1" data-first-new="${id}"` : '';
}
