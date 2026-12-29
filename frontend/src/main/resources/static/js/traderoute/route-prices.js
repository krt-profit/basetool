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

/** What is known about the price of a trade (REQ-TRADE-199, REQ-TRADE-200). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { besideExpected } from '/js/traderoute/route-cautious.js';
import { age, decimal } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'TradeRouteTrade'>} Trade */
/** @typedef {ApiDto<'TradeRouteDifference'>} Difference */

/**
 * Writes a price per SCU.
 *
 * @param {number | null | undefined} price the price in aUEC
 * @returns {string} the price without its unit
 */
export function perScu(price) {
    return decimal(price ?? 0, 2);
}

/**
 * Tells the last reported price, which the terminal showed.
 *
 * @param {Trade} trade the trade
 * @returns {string} the price with its age, the age alone when the plan counts with that price
 */
function lastReport({ price, lastPrice, reportedAt }) {
    const told = age(reportedAt);
    return typeof lastPrice === 'number' && lastPrice !== price
        ? `${routeText('price.last', perScu(lastPrice))} · ${told}`
        : routeText('price.age', told);
}

/**
 * Tells between which prices a trade's price moved.
 *
 * @param {Trade} trade the trade
 * @returns {string} the range, empty while too little is known
 */
function rangeOf({ priceRange }) {
    const { state, low, high } = priceRange ?? {};
    if (state === 'MOVED') return routeText('price.range', perScu(low), perScu(high));
    return state === 'UNMOVED' ? routeText('price.unmoved') : '';
}

/**
 * Renders the facts that stand below the expected price of a trade.
 *
 * @param {Trade} trade the trade
 * @returns {KrtHtml[]} the last report, the cautious price and the range, each only where it is known
 */
export function priceFacts(trade) {
    const { price, cautiousPrice, priceRange } = trade;
    return [
        lastReport(trade),
        besideExpected(price, cautiousPrice, perScu),
        rangeOf(trade),
        priceRange?.beforePatch ? routeText('price.beforePatch') : '',
    ]
        .filter(Boolean)
        .map((fact) => krtHtml`<span>${fact}</span>`);
}

/**
 * Says once for a whole route of how many prices the range is known.
 *
 * @param {ApiDto<'TradeRouteStop'>[]} stops the stops
 * @returns {KrtHtml | null} the line, or null when every range is known or the route tells none
 */
export function rangeNote(stops) {
    const ranges = stops.flatMap(({ trades = [] }) =>
        trades.flatMap(({ priceRange }) => priceRange ?? []),
    );
    const known = ranges.filter(({ state }) => state !== 'UNKNOWN').length;
    if (known === ranges.length) return null;
    return krtHtml`<p class="form-hint">${
        known === 0 ? routeText('ranges.none') : routeText('ranges.some', known, ranges.length)
    }</p>`;
}

/**
 * Finds the change that says more about a trade: that of the expected or that of the last price.
 *
 * @param {ApiDto<'TradeRouteTradeDeviation'>} deviation what became of the trade
 * @returns {{ change: Difference, write: (text: string) => string }} the larger change, and what
 *     writes a price of its kind
 */
export function tellingChange({ price, lastPrice }) {
    const size = (/** @type {Difference | undefined} */ change) => Math.abs(change?.percent ?? 0);
    return lastPrice && size(lastPrice) > size(price)
        ? { change: lastPrice, write: (text) => routeText('price.last', text) }
        : { change: price ?? {}, write: (text) => text };
}
