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

/** The tab *Bestand* of the place details: own stock and the unit's, by source (REQ-MAP-020). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { LiveRows, UPDATED } from '/js/starmap/starmap-live-rows.js';
import { newRowMark, PagedRows, renderMore } from '/js/starmap/starmap-paged-rows.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { amountText, dueText } from '/js/starmap/starmap-values.js';

/** @import { DetailsTab } from '/js/starmap/starmap-details.js' */
/** @import { MapObject } from '/js/starmap/starmap-model.js' */
/** @import { RowPage } from '/js/starmap/starmap-paged-rows.js' */

/** @typedef {ApiDto<'MapStockRow'>} StockRow */
/** @typedef {ApiDto<'StarmapStockSectionDto'>} StockSection */

/** How many decimals an amount of cargo shows. */
const CARGO_DECIMALS = 3;

/** The address of a place's stock. */
const STOCK_URL = '/starmap/places/stock';

/**
 * The page each section comes from, filtered to a place by its id.
 *
 * @type {Record<string, (place: string) => string>}
 */
const SECTION_PAGES = {
    OWN_LAGER: (place) => `/inventory?storage=my&locationIds=${place}`,
    OWN_INVENTORY: (place) => `/personal-inventory?locationId=${place}`,
    OWN_SHIPS: (place) => `/hangar?locationId=${place}`,
    OWN_REFINERY_ORDERS: (place) => `/refinery-orders?locationId=${place}&onlyMine=true`,
    UNIT_LAGER: (place) => `/inventory?storage=all&locationIds=${place}`,
    UNIT_REFINERY_ORDERS: (place) => `/refinery-orders?locationId=${place}`,
};

/**
 * Writes an amount with its unit.
 *
 * @param {number} amount the amount
 * @param {string | null | undefined} unit what it counts
 * @returns {string} the text
 */
function quantityText(amount, unit) {
    return mapText(`stock.unit.${unit || 'PIECE'}`, amountText(amount, CARGO_DECIMALS));
}

/**
 * Names rows by what they stand for, since an answer carries no ids: the second of two alike is
 * another row.
 *
 * @param {StockRow[]} rows the rows
 * @returns {string[]} their names
 */
function idsOf(rows) {
    /** @type {Map<string, number>} */
    const seen = new Map();
    return rows.map(({ name, detail, unit, orgUnit, dueAt }) => {
        const stands = JSON.stringify([name, detail, unit, orgUnit, dueAt]);
        const nth = (seen.get(stands) ?? 0) + 1;
        seen.set(stands, nth);
        return `${stands} ${nth}`;
    });
}

/**
 * Renders a row.
 *
 * @param {StockRow} row the row
 * @param {boolean} updated whether its value just changed
 * @param {boolean} allUnits whether it names its org unit
 * @param {KrtHtml | string} mark the attributes of the first new row, or nothing
 * @returns {KrtHtml} the row
 */
function stockRow(
    { name, nameDe, detail, amount, unit, ownAmount, orgUnit, state, dueAt },
    updated,
    allUnits,
    mark,
) {
    const facts = [
        detail,
        allUnits ? orgUnit : null,
        ownAmount == null ? null : mapText('stock.own', quantityText(ownAmount, unit)),
    ].filter(Boolean);
    const value =
        amount != null
            ? quantityText(amount, unit)
            : state === 'RUNNING' && dueAt
              ? mapText('stock.running', dueText(dueAt))
              : state === 'READY'
                ? mapText('stock.ready')
                : null;
    return krtHtml`<li><div class="master-row place-list__fact"${mark}><span class="place-list__main">${
        localisedName(name, nameDe) || mapText('stock.order')
    }${
        facts.length === 0 ? '' : krtHtml`<span class="place-list__sub">${facts.join(' · ')}</span>`
    }</span>${
        value === null
            ? ''
            : krtHtml`<span class="place-list__value${updated ? UPDATED : ''}">${value}</span>`
    }</div></li>`;
}

/**
 * Shows a section as a page of its rows.
 *
 * @param {StockSection} section the section
 * @returns {RowPage<StockRow>} the page
 */
function pageOf({ rows = [], totalRows = 0 }) {
    return { content: rows, totalElements: totalRows };
}

/**
 * The tab with what is read of its long sections.
 *
 * @implements {DetailsTab}
 */
export class StockTab {
    constructor() {
        this.id = 'stock';
        this.source = /** @type {const} */ ('stock');
        this.atOnce = true;
        this.fresh = true;
        this.outOfGame = true;
        /** @type {Map<string, PagedRows<StockRow>>} */
        this.lists = new Map();
        /**
         * The rows on screen by section.
         *
         * @type {Map<string, LiveRows>}
         */
        this.shown = new Map();
        this.place = '';
        this.asked = 0;
        this.again = () => {};
    }

    /**
     * Counts the entries; a place has the tab only once some are known.
     *
     * @param {MapObject} _object the place
     * @param {ApiDto<'StarmapStockDto'> | null} data its stock, or null before it is read
     * @returns {number} the count
     */
    count(_object, data) {
        return data?.entries ?? 0;
    }

    /**
     * Reads the stock at a place, as many pages of each section as are shown by then. The rows of an
     * answer a later question overtook are dropped.
     *
     * @param {string} place the place
     * @returns {Promise<ApiDto<'StarmapStockDto'>>} the stock; rejects when a page failed, which leaves
     *     the rows on screen as they are
     */
    async read(place) {
        const question = ++this.asked;
        const about = `id=${encodeURIComponent(place)}`;
        /** @type {Map<string, PagedRows<StockRow>>} */
        const shown = place === this.place ? this.lists : new Map();
        /** @type {ApiDto<'StarmapStockDto'>} */
        const stock = await krtFetch.getJson(`${STOCK_URL}?${about}`);
        /** @type {Map<string, PagedRows<StockRow>>} */
        const lists = new Map();
        for (const section of stock.sections ?? []) {
            const id = section.section ?? '';
            /** @type {PagedRows<StockRow>} */
            const list = new PagedRows(
                async (_query, page) =>
                    pageOf(await krtFetch.getJson(`${STOCK_URL}/${id}?${about}&page=${page}`)),
                () => {
                    if (this.lists.get(id) === list) this.again();
                },
                pageOf(section),
            );
            lists.set(id, list);
        }
        const behind = () => [...lists].filter(([id, list]) => list.isBehind(shown.get(id)));
        for (let late = behind(); late.length > 0; late = behind()) {
            await Promise.all(late.map(([id, list]) => list.catchUp(shown.get(id))));
        }
        if ([...lists.values()].some(({ state }) => state === 'failed')) {
            throw new Error('A page of the stock was not read again');
        }
        if (question === this.asked) {
            this.place = place;
            this.lists = lists;
        }
        return stock;
    }

    /**
     * Renders the blocks with their sections.
     *
     * @param {MapObject} object the place
     * @param {ApiDto<'StarmapStockDto'>} data its stock
     * @returns {KrtHtml} the content
     */
    render({ id }, { sections = [] }) {
        const blocks = Map.groupBy(sections, ({ block }) => block);
        return krtHtml`${[...blocks.values()].map((block) => this.block(id, block))}`;
    }

    /**
     * Renders a block.
     *
     * @param {string} place the place
     * @param {StockSection[]} sections its sections
     * @returns {KrtHtml} the block
     */
    block(place, sections) {
        const [{ block, allUnits, rows = [] }] = sections;
        const unit = rows[0]?.orgUnit;
        const title =
            block === 'OWN'
                ? mapText('stock.mine')
                : allUnits || !unit
                  ? mapText('stock.allUnits')
                  : mapText('stock.oneUnit', unit);
        return krtHtml`<h3 class="place-list__title">${title}</h3>${sections.map((section) => this.section(place, section))}`;
    }

    /**
     * Renders a section with the rows that are read of it, its title leading to its page.
     *
     * @param {string} place the place
     * @param {StockSection} section the section
     * @returns {KrtHtml} the section
     */
    section(place, { section: id, entries = 0, allUnits = false }) {
        const list = this.lists.get(id ?? '');
        if (!id || !list) return krtHtml``;
        const [name, page] = [mapText(`stock.${id}`), SECTION_PAGES[id]];
        const live = this.shown.get(id) ?? new LiveRows(() => this.again());
        this.shown.set(id, live);
        const ids = idsOf(list.rows);
        const rows = live.arrange(
            list.rows,
            (_row, index) => ids[index],
            ({ amount, state }) => [`${amount} ${state}`],
        );
        return krtHtml`<h4 class="place-facts stock-title">${page ? krtHtml`<a href="${page(encodeURIComponent(place))}">${name}</a>` : name} <span class="tab-count">${amountText(
            entries,
        )}</span></h4><ul class="place-list">${rows.map(({ row, changed }, index) =>
            stockRow(row, changed[0] === true, allUnits, newRowMark(list, id, index)),
        )}</ul>${renderMore(list, id)}`;
    }

    /** Takes the rows in the order of the next answer. */
    reset() {
        this.shown.forEach((rows) => rows.forget());
        this.shown = new Map();
    }

    /**
     * Connects the buttons for more rows.
     *
     * @param {HTMLElement} body the details' body
     * @param {() => void} again renders the tab
     */
    bind(body, again) {
        this.again = again;
        body.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('[data-more]');
            if (button instanceof HTMLElement) this.lists.get(button.dataset.more ?? '')?.press();
        });
    }
}
