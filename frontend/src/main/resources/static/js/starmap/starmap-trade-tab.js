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
import { mapText } from '/js/starmap/starmap-text.js';
import { ageText, amountText, priceText } from '/js/starmap/starmap-values.js';

/** @import { DetailsTab } from '/js/starmap/starmap-details.js' */

/** @typedef {ApiDto<'MapCommodityOffer'>} Offer */

/** The ages of a price that are named beside its time. */
const NAMED_AGES = new Set(['STALE', 'EXPIRED']);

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
 * @param {Offer} offer the commodity
 * @returns {KrtHtml} the row
 */
function offerRow({
    materialId,
    name,
    nameDe,
    buyPrice,
    stock,
    sellPrice,
    demand,
    reportedAt,
    age = 'FRESH',
}) {
    const amounts = [
        buyPrice == null ? null : amountOf('stock', stock),
        sellPrice == null ? null : amountOf('demand', demand),
    ].filter(Boolean);
    const prices = [
        buyPrice == null ? null : mapText('trade.buy', priceText(buyPrice)),
        sellPrice == null ? null : mapText('trade.sell', priceText(sellPrice)),
    ].filter(Boolean);
    const told = ageText(reportedAt);
    return krtHtml`<li><a class="master-row" href="/materials/${materialId}"><span class="place-list__main">${localisedName(
        name,
        nameDe,
    )}${
        amounts.length === 0
            ? ''
            : krtHtml`<span class="place-list__sub">${amounts.join(' · ')}</span>`
    }</span><span class="place-list__value${age === 'EXPIRED' ? ' text-muted' : ''}">${prices.map(
        (price) => krtHtml`<span class="place-list__price">${price}</span>`,
    )}<span class="place-list__sub">${
        NAMED_AGES.has(age) ? mapText(`age.${age}`, told) : told
    }</span></span></a></li>`;
}

/**
 * Renders a commodity terminal.
 *
 * @param {ApiDto<'MapTradeTerminal'>} terminal the terminal
 * @returns {KrtHtml} its loading modes, its largest box and its commodities by name
 */
function terminalSection({
    name,
    autoLoad,
    loadingDock,
    freightElevator,
    largestBox,
    offers = [],
}) {
    const chips = [
        autoLoad ? mapText('trade.autoLoad') : null,
        loadingDock ? mapText('equipment.LOADING_DOCK') : null,
        freightElevator ? mapText('equipment.FREIGHT_ELEVATOR') : null,
        largestBox == null ? null : mapText('trade.largestBox', largestBox),
    ].filter(Boolean);
    const named = (/** @type {Offer} */ offer) => localisedName(offer.name, offer.nameDe);
    const sorted = offers.toSorted((one, other) => named(one).localeCompare(named(other)));
    return krtHtml`<h3 class="place-list__title">${name}</h3>${
        chips.length === 0
            ? ''
            : krtHtml`<div class="place-facts chip-line">${chips.map(
                  (chip) => krtHtml`<span class="chip chip--data">${chip}</span>`,
              )}</div>`
    }${
        sorted.length === 0
            ? krtHtml`<p class="place-facts text-muted">${mapText('trade.none')}</p>`
            : krtHtml`<ul class="place-list">${sorted.map(offerRow)}</ul>`
    }`;
}

/** @type {DetailsTab} */
export const tradeTab = {
    id: 'trade',
    atOnce: false,
    outOfGame: false,
    count: ({ tradeCount }) => tradeCount,
    read: (id) => krtFetch.getJson(`/starmap/places/${encodeURIComponent(id)}/trade`),
    render: (_object, /** @type {ApiDto<'StarmapTradeDto'>} */ { terminals = [] }) =>
        krtHtml`${terminals.map(terminalSection)}`,
};
