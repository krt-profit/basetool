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

/** Plans a route anew whose job cannot be read any more (REQ-TRADE-050). */

import { compared } from '/js/traderoute/route-changes.js';
import { draftOf } from '/js/traderoute/route-request.js';
import { editStops } from '/js/traderoute/route-stops.js';

/** @import { EditBody } from '/js/traderoute/route-editor.js' */
/** @import { ShownState } from '/js/traderoute/route-work.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'TradeRouteStop'>} Stop */
/** @typedef {ApiDto<'TradeRouteTrade'>} Trade */

/** From which change on a price stands out, in percent. */
const NOTABLE_PERCENT = 10;

/**
 * Names a shown route by its request and its stops instead of its job.
 *
 * @param {ShownState} state the state of the route
 * @param {Partial<Pick<EditBody, 'request' | 'stops' | 'marks'>>} [changes] what is different from
 *     the shown route
 * @returns {EditBody} the edit without a base
 */
export function withoutBase({ job, index, asked }, { request, stops, marks } = {}) {
    const route = /** @type {Route} */ (job.result?.routes?.[index]);
    return {
        request: request ?? asked ?? draftOf(job.request),
        stops: stops ?? editStops(route),
        marks: marks ?? route.marks ?? [],
        removedTerminalIds: route.removedTerminalIds ?? [],
    };
}

/**
 * Finds the stop a renewed one goes back to.
 *
 * @param {Stop[]} before the stops before
 * @param {Stop[]} after the renewed stops
 * @param {number} index the position of the renewed stop
 * @returns {Stop | undefined} the stop at the same terminal, counted along the route
 */
function formerStop(before, after, index) {
    const at = (/** @type {Stop[]} */ stops) =>
        stops.filter(({ terminalId }) => terminalId === after[index].terminalId);
    return at(before)[at(after.slice(0, index)).length];
}

/**
 * Compares a trade with what became of it.
 *
 * @param {Trade} trade the trade before
 * @param {Trade | undefined} now the renewed trade, left out for one the plan has no more
 * @returns {ApiDto<'TradeRouteTradeDeviation'>} the deviation
 */
function tradeDeviation({ side, commodityId, commodityName, scu = 0, price, lastPrice }, now) {
    const expected = compared(price, now?.price ?? price);
    const last = compared(lastPrice, now?.lastPrice ?? lastPrice);
    const planned = now?.scu ?? 0;
    return {
        side,
        commodityId,
        commodityName,
        plannedScu: scu,
        remainingScu: planned,
        kinds: planned < scu ? ['AMOUNT_SHORT'] : [],
        price: expected,
        lastPrice: last,
        priceHighlighted: [expected, last].some(
            ({ percent }) => Math.abs(percent ?? 0) >= NOTABLE_PERCENT,
        ),
    };
}

/**
 * Compares a renewed route with the one it replaces.
 *
 * @param {Route} before the route before
 * @param {Route} after the renewed route
 * @returns {ApiDto<'TradeRouteDeviations'>} the figures and trades that became others
 */
export function renewalDeviations(before, after) {
    const stops = after.stops ?? [];
    return {
        computable: true,
        profit: compared(before.profit, after.profit),
        seconds: compared(before.seconds, after.seconds),
        profitPerHour: compared(before.profitPerHour, after.profitPerHour),
        stops: stops.map(({ trades = [] }, stop) => ({
            stop,
            trades: (formerStop(before.stops ?? [], stops, stop)?.trades ?? []).map((trade) =>
                tradeDeviation(
                    trade,
                    trades.find(
                        ({ side, commodityId }) =>
                            side === trade.side && commodityId === trade.commodityId,
                    ),
                ),
            ),
        })),
        ships: [],
        changedDetours: [],
    };
}
