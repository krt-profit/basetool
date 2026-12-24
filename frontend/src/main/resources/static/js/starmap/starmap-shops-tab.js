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

/** The tab *Läden* of the place details: the shops and the items of an open one (REQ-MAP-018). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { newRowMark, PagedRows, renderMore } from '/js/starmap/starmap-paged-rows.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { ageText, amountText, priceText } from '/js/starmap/starmap-values.js';

/** @import { DetailsTab } from '/js/starmap/starmap-details.js' */
/** @import { MapObject } from '/js/starmap/starmap-model.js' */

/** @typedef {ApiDto<'StarmapShopDto'>} Shop */
/** @typedef {ApiDto<'StarmapShopItemDto'>} ShopItem */

/** How long the search waits for the next letter, in milliseconds. */
const SEARCH_DELAY = 250;

/** What the button for more items names. */
const MORE_ITEMS = 'items';

/**
 * Names what a shop is.
 *
 * @param {Shop} shop the shop
 * @returns {string} the game's kind of it, else what its terminal is for
 */
function kindText({ kind, terminalKind }) {
    if (kind) return mapText(`shopKind.${kind}`);
    return mapText(`shopKind.${terminalKind || 'ITEM'}`);
}

/**
 * Renders a shop in the list; one without items is only named.
 *
 * @param {Shop} shop the shop
 * @returns {KrtHtml} the row
 */
function shopRow(shop) {
    const main = krtHtml`<span class="place-list__main">${shop.name}<span class="place-list__sub">${kindText(
        shop,
    )}</span></span>`;
    return shop.itemCount
        ? krtHtml`<li><button type="button" class="master-row" data-shop-id="${shop.id}">${main}<span class="place-list__value">${amountText(
              shop.itemCount,
          )}</span></button></li>`
        : krtHtml`<li><div class="master-row place-list__fact">${main}</div></li>`;
}

/**
 * Counts items in words.
 *
 * @param {number} count how many items
 * @returns {string} the text
 */
function itemsInWords(count) {
    return count === 1 ? mapText('shop.item') : mapText('shop.items', amountText(count));
}

/**
 * Renders an item of a shop.
 *
 * @param {ShopItem} item the item
 * @param {KrtHtml | string} mark the attributes of the first new row, or nothing
 * @returns {KrtHtml} the row
 */
function itemRow({ name, nameDe, buyPrice, sellPrice, reportedAt, old }, mark) {
    const prices = [
        buyPrice == null ? null : priceText(buyPrice),
        sellPrice == null ? null : mapText('trade.sell', priceText(sellPrice)),
    ].filter(Boolean);
    const told = ageText(reportedAt);
    return krtHtml`<li><div class="master-row place-list__fact"${mark}><span class="place-list__main">${localisedName(
        name,
        nameDe,
    )}</span>${
        prices.length === 0
            ? krtHtml`<span class="place-list__value text-muted">${mapText('shop.unpriced')}</span>`
            : krtHtml`<span class="place-list__value">${prices.map(
                  (price) => krtHtml`<span class="place-list__price">${price}</span>`,
              )}<span class="place-list__sub">${
                  old ? mapText('shop.old', told) : told
              }</span></span>`
    }</div></li>`;
}

/**
 * Renders what is read of a shop's items.
 *
 * @param {PagedRows<ShopItem>} items the items
 * @returns {KrtHtml} the items and how to read more
 */
function itemList(items) {
    const { rows, state, query } = items;
    if (state === 'ready' && rows.length === 0) {
        return krtHtml`<p class="empty-state">${mapText('shop.noHits', query)}</p>`;
    }
    return krtHtml`<ul class="place-list">${rows.map((row, index) =>
        itemRow(row, newRowMark(items, MORE_ITEMS, index)),
    )}</ul>${renderMore(items, MORE_ITEMS)}`;
}

/**
 * The tab with its open shop.
 *
 * @implements {DetailsTab}
 */
export class ShopsTab {
    /** @param {(text: string) => void} say says to a screen reader how many items there are */
    constructor(say) {
        this.say = say;
        this.id = 'shops';
        this.atOnce = false;
        this.outOfGame = false;
        this.place = '';
        /** @type {string | null} */
        this.opened = null;
        /** @type {PagedRows<ShopItem> | null} */
        this.items = null;
        this.timer = 0;
    }

    /**
     * Counts the shops.
     *
     * @param {MapObject} object the place
     * @returns {number} the count
     */
    count({ shopCount }) {
        return shopCount;
    }

    /**
     * Reads the shops of a place and closes the open one.
     *
     * @param {string} id the place
     * @returns {Promise<ApiDto<'StarmapShopsDto'>>} the shops
     */
    read(id) {
        this.place = id;
        this.close();
        return krtFetch.getJson(this.url());
    }

    /**
     * Renders the shops, or the frame around the items of the open one.
     *
     * @param {MapObject} _object the place
     * @param {ApiDto<'StarmapShopsDto'>} data its shops
     * @returns {KrtHtml} the content
     */
    render(_object, { shops = [] }) {
        const shop = shops.find(({ id }) => id === this.opened);
        if (!shop) return krtHtml`<ul class="place-list">${shops.map(shopRow)}</ul>`;
        const search = mapText('shop.search');
        return krtHtml`<div class="place-facts shop-head"><button type="button" class="btn btn-ghost" data-shop-back data-shop-id="${shop.id}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-chevron-left"></use></svg> <span>${mapText('shop.back')}</span></button><h3 class="shop-head__title">${shop.name}</h3><p class="shop-head__meta">${kindText(
            shop,
        )} · ${itemsInWords(shop.itemCount ?? 0)}</p><div class="toolbar__search"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-search"></use></svg><input type="search" autocomplete="off" placeholder="${search}" aria-label="${search}" data-shop-search></div></div><div data-shop-items tabindex="-1"></div>`;
    }

    /**
     * Writes the items of the open shop, so its search field stays as the member left it.
     *
     * @param {HTMLElement} body the details' body
     */
    fill(body) {
        const region = /** @type {HTMLElement | null} */ (body.querySelector('[data-shop-items]'));
        if (region && this.items) {
            region.setAttribute('aria-busy', String(this.items.state === 'loading'));
            updateRegion(region, itemList(this.items));
        }
    }

    /**
     * Connects the rows, the way back, the search and the button for more items.
     *
     * @param {HTMLElement} body the details' body
     * @param {() => void} again renders the tab
     */
    bind(body, again) {
        body.addEventListener('click', (event) => {
            const target = /** @type {Element} */ (event.target);
            const row = target.closest('[data-shop-id]');
            if (target.closest(`[data-more="${MORE_ITEMS}"]`)) this.items?.press();
            else if (target.closest('[data-shop-back]')) {
                this.close();
                again();
            } else if (row instanceof HTMLElement && row.dataset.shopId) {
                this.open(row.dataset.shopId, again);
                body.scrollTop = 0;
            }
        });
        body.addEventListener('input', (event) => {
            const field = /** @type {HTMLInputElement} */ (event.target);
            if (!field.matches('[data-shop-search]')) return;
            window.clearTimeout(this.timer);
            this.timer = window.setTimeout(
                () => this.items?.search(field.value.trim()),
                SEARCH_DELAY,
            );
        });
        body.addEventListener('keydown', (event) => {
            const field = /** @type {HTMLInputElement} */ (event.target);
            if (event.key !== 'Escape' || !field.matches('[data-shop-search]')) return;
            if (field.value === '') return;
            event.preventDefault();
            window.clearTimeout(this.timer);
            field.value = '';
            this.items?.search('');
        });
    }

    /**
     * Opens a shop and reads its first items.
     *
     * @param {string} id the shop
     * @param {() => void} again renders the tab
     */
    open(id, again) {
        this.opened = id;
        const url = `${this.url()}/${encodeURIComponent(id)}/items`;
        const items = new PagedRows(
            (query, page) =>
                krtFetch.getJson(`${url}?${new URLSearchParams({ query, page: String(page) })}`),
            () => {
                if (this.items !== items) return;
                again();
                if (items.state === 'ready' && items.pages === 1) this.announce(items);
            },
        );
        this.items = items;
        items.more();
    }

    /**
     * Says how many items a search found, or the shop has.
     *
     * @param {PagedRows<ShopItem>} items the items
     */
    announce({ total, query }) {
        this.say(total === 0 ? mapText('shop.noHits', query) : itemsInWords(total));
    }

    /** Closes the open shop. */
    close() {
        window.clearTimeout(this.timer);
        this.opened = null;
        this.items = null;
    }

    /** @returns {string} the address of the place's shops */
    url() {
        return `/starmap/places/${encodeURIComponent(this.place)}/shops`;
    }
}
