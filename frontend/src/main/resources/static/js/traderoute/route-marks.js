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

/** What a member found sold out or unwanted on a route (REQ-TRADE-059, REQ-TRADE-060). */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'RouteMark'>} RouteMark */
/** @typedef {ApiDto<'TradeRouteAlternative'>} Alternative */

/**
 * A trade of a route.
 *
 * @typedef {object} TradeAtStop
 * @property {number} stop the position of its stop
 * @property {string} commodityId its commodity
 * @property {'PURCHASE' | 'SALE'} side what the route does with it there
 */

/**
 * Finds the mark of a trade.
 *
 * @param {Route} route the route
 * @param {TradeAtStop} trade the trade
 * @returns {(mark: RouteMark) => boolean} tells whether a mark is about the trade
 */
function about({ stops = [] }, { stop, commodityId, side }) {
    const terminalId = stops[stop]?.terminalId;
    return (mark) =>
        mark.terminalId === terminalId && mark.commodityId === commodityId && mark.side === side;
}

/**
 * Whether a trade is marked.
 *
 * @param {Route} route the route
 * @param {TradeAtStop} trade the trade
 * @returns {boolean} true once the member found it sold out or unwanted
 */
export function isMarked(route, trade) {
    return (route.marks ?? []).some(about(route, trade));
}

/**
 * Marks a trade, in the place of an earlier mark of it.
 *
 * @param {Route} route the route
 * @param {TradeAtStop} trade the trade
 * @param {number} remainingScu how much is left for all ships together
 * @returns {RouteMark[]} every mark of the route
 */
export function withMark(route, trade, remainingScu) {
    const { commodityId, side } = trade;
    const terminalId = /** @type {string} */ (route.stops?.[trade.stop].terminalId);
    return [...withoutMark(route, trade), { terminalId, commodityId, side, remainingScu }];
}

/**
 * Takes the mark of a trade back.
 *
 * @param {Route} route the route
 * @param {TradeAtStop} trade the trade
 * @returns {RouteMark[]} the other marks of the route
 */
export function withoutMark(route, trade) {
    const own = about(route, trade);
    return (route.marks ?? []).filter((mark) => !own(mark));
}

/**
 * Finds the stop a commodity was bought at for a sale, in the plans before its mark.
 *
 * @param {Route} route the shown route
 * @param {Route[]} earlier the plans before it, the newest first
 * @param {TradeAtStop} sale the marked sale
 * @returns {number | null} the position in the shown route, or null when no plan tells
 */
export function boughtAt(route, earlier, { stop, commodityId }) {
    const here = route.stops?.[stop]?.terminalId;
    for (const { stops = [], lots = [] } of earlier) {
        const lot = lots.find(
            ({ commodityId: carried, sellStop = -1 }) =>
                carried === commodityId && stops[sellStop]?.terminalId === here,
        );
        const buyTerminal = lot && stops[lot.buyStop ?? -1]?.terminalId;
        const position = (route.stops ?? []).findIndex(
            ({ terminalId }) => terminalId === buyTerminal,
        );
        if (lot && position >= 0 && position < stop) return position;
    }
    return null;
}

/**
 * Tells which alternatives no longer fit beside the chosen ones.
 *
 * @param {Alternative[]} alternatives the alternatives
 * @param {Set<number>} chosen the positions of the chosen ones
 * @param {number[]} free the free SCU of all ships on each leg
 * @returns {Set<number>} the positions of those the hold has no room for
 */
export function crowdedOut(alternatives, chosen, free) {
    const room = [...free];
    const legsOf = (/** @type {Alternative} */ { buyStop = 0, sellStop = 0 }) =>
        room.map((_free, leg) => leg).filter((leg) => leg >= buyStop && leg < sellStop);
    alternatives.forEach((alternative, index) => {
        if (!chosen.has(index)) return;
        for (const leg of legsOf(alternative)) room[leg] -= alternative.scu ?? 0;
    });
    return new Set(
        alternatives.flatMap((alternative, index) =>
            !chosen.has(index) &&
            legsOf(alternative).some((leg) => room[leg] < (alternative.scu ?? 0))
                ? [index]
                : [],
        ),
    );
}
