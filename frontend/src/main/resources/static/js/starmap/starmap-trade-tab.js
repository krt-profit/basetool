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

/** The tab *Handel* of the place details: the commodity terminals with their prices (REQ-MAP-017). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { LiveRows, UPDATED } from '/js/starmap/starmap-live-rows.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { amountText, priceText, reportText } from '/js/starmap/starmap-values.js';

/** @import { DetailsAdditions } from '/js/starmap/starmap-additions.js' */
/** @import { DetailsTab } from '/js/starmap/starmap-details.js' */

/** @import { LiveRow } from '/js/starmap/starmap-live-rows.js' */
/** @import { MapObject } from '/js/starmap/starmap-model.js' */

/** @typedef {ApiDto<'MapCommodityOffer'>} Offer */
/** @typedef {ApiDto<'MapTradeTerminal'>} Terminal */

/**
 * Tells how much a terminal sells or buys.
 *
 * @param {'stock' | 'demand'} side the side
 * @param {number | null} [amount] the SCU, zero included; none when UEX reports none
 * @returns {string} the amount, or that it is unknown
 */
function amountOf(side, amount) {
    return amount == null
        ? mapText(`trade.${side}.unknown`)
        : mapText(`trade.${side}`, amountText(amount));
}

/**
 * Renders a commodity at a terminal. An expired price stays, muted.
 *
 * @param {LiveRow<Offer>} offer the commodity and whether its prices or amounts just changed
 * @param {(KrtHtml | null)[]} added what extensions add to it
 * @returns {KrtHtml} the row
 */
function offerRow({ row, changed: [newPrice, newAmount] }, added) {
    const { materialId, name, nameDe, buyPrice, stock, sellPrice, demand } = row;
    const { reportedAt, age = 'FRESH' } = row;
    const amounts = [
        buyPrice == null ? null : amountOf('stock', stock),
        sellPrice == null ? null : amountOf('demand', demand),
    ].filter(Boolean);
    const prices = [
        buyPrice == null ? null : mapText('trade.buy', priceText(buyPrice)),
        sellPrice == null ? null : mapText('trade.sell', priceText(sellPrice)),
    ].filter(Boolean);
    return krtHtml`<li><a class="master-row" href="/materials/${materialId}"><span class="place-list__main">${localisedName(
        name,
        nameDe,
    )}${
        amounts.length === 0
            ? ''
            : krtHtml`<span class="place-list__sub${newAmount ? UPDATED : ''}">${amounts.join(' · ')}</span>`
    }</span><span class="place-list__value${age === 'EXPIRED' ? ' text-muted' : ''}">${prices.map(
        (price) =>
            krtHtml`<span class="place-list__price${newPrice ? UPDATED : ''}">${price}</span>`,
    )}<span class="place-list__sub">${reportText(age, reportedAt)}</span></span></a>${added}</li>`;
}

/**
 * Renders a commodity terminal.
 *
 * @param {Terminal} terminal the terminal
 * @param {LiveRow<Offer>[]} offers its commodities by name
 * @param {DetailsAdditions} additions what extensions add
 * @returns {KrtHtml} its loading modes, its largest box and its commodities
 */
function terminalSection(terminal, offers, additions) {
    const { name, autoLoad, loadingDock, freightElevator, largestBox } = terminal;
    const chips = [
        autoLoad ? mapText('trade.autoLoad') : null,
        loadingDock ? mapText('equipment.LOADING_DOCK') : null,
        freightElevator ? mapText('equipment.FREIGHT_ELEVATOR') : null,
        largestBox == null ? null : mapText('trade.largestBox', largestBox),
    ].filter(Boolean);
    return krtHtml`<h3 class="place-list__title">${name}</h3>${
        chips.length === 0
            ? ''
            : krtHtml`<div class="place-facts chip-line">${chips.map(
                  (chip) => krtHtml`<span class="chip chip--data">${chip}</span>`,
              )}</div>`
    }${additions.terminal(terminal)}${
        offers.length === 0
            ? krtHtml`<p class="place-facts text-muted">${mapText('trade.none')}</p>`
            : krtHtml`<ul class="place-list">${offers.map((offer) =>
                  offerRow(offer, additions.offer(terminal, offer.row)),
              )}</ul>`
    }`;
}

/**
 * The tab, whose rows stay in place while their prices are read again.
 *
 * @implements {DetailsTab}
 */
export class TradeTab {
    /** @param {DetailsAdditions} additions what extensions add */
    constructor(additions) {
        this.additions = additions;
        this.id = 'trade';
        this.source = /** @type {const} */ ('prices');
        this.atOnce = false;
        this.outOfGame = false;
        this.rows = new LiveRows(() => this.again());
        this.again = () => {};
    }

    /**
     * Counts the commodity terminals.
     *
     * @param {MapObject} object the place
     * @returns {number} the count
     */
    count({ tradeCount }) {
        return tradeCount;
    }

    /**
     * Reads the terminals of a place.
     *
     * @param {string} id the place
     * @returns {Promise<ApiDto<'StarmapTradeDto'>>} the terminals
     */
    read(id) {
        return krtFetch.getJson(`/starmap/places/trade?id=${encodeURIComponent(id)}`);
    }

    /**
     * Hands the terminals of the place on screen to the additions.
     *
     * @param {ApiDto<'StarmapTradeDto'>} data the terminals
     */
    onRead({ terminals = [] }) {
        this.additions.onTrade(terminals);
    }

    /**
     * Renders the terminals.
     *
     * @param {MapObject} _object the place
     * @param {ApiDto<'StarmapTradeDto'>} data its terminals
     * @returns {KrtHtml} the content
     */
    render(_object, { terminals = [] }) {
        const named = (/** @type {Offer} */ offer) => localisedName(offer.name, offer.nameDe);
        const rows = this.rows.arrange(
            terminals.flatMap((terminal) =>
                (terminal.offers ?? [])
                    .toSorted((one, other) => named(one).localeCompare(named(other)))
                    .map((offer) => ({ ...offer, terminal })),
            ),
            ({ terminal, materialId }) => `${terminal.id} ${materialId}`,
            ({ buyPrice, sellPrice, stock, demand }) => [
                `${buyPrice} ${sellPrice}`,
                `${stock} ${demand}`,
            ],
        );
        return krtHtml`${terminals.map((terminal) =>
            terminalSection(
                terminal,
                rows.filter(({ row }) => row.terminal === terminal),
                this.additions,
            ),
        )}`;
    }

    /** Sorts the rows anew. */
    reset() {
        this.rows.forget();
    }

    /**
     * Keeps what renders the tab.
     *
     * @param {HTMLElement} _body the details' body
     * @param {() => void} again renders the tab
     */
    bind(_body, again) {
        this.again = again;
    }
}
