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

/** Compares what a stored route holds with what was sent (REQ-TRADE-111). */

import { flightOf } from '/js/traderoute/mission-plan.js';

/** @import { RouteFlight } from '/js/traderoute/mission-plan.js' */
/** @import { RouteJob } from '/js/traderoute/route-job.js' */
/** @import { ComputedRoute } from '/js/traderoute/route-work.js' */

/**
 * What a route holds, in a form that can be compared.
 *
 * @typedef {object} SentContent
 * @property {string} figures the stop sequence and the figures a list shows
 * @property {string | null} cargo the stops with their jobs and the ship types, null when the page
 *     knows the route from a list only
 * @property {RouteFlight | null} flight how it is flown, null under the same condition
 */

/**
 * A computed route to store.
 *
 * @typedef {object} StorableRoute
 * @property {ComputedRoute} route the job and the position in its result
 * @property {SentContent | null} content what it holds, null when the result no longer has it
 */

/**
 * The part of a listed route that tells its content.
 *
 * @typedef {object} ListedContent
 * @property {string} [title] the stop sequence
 * @property {number} [stops] how many stops it has
 * @property {number | unknown[]} [ships] its ships, or how many it has
 * @property {number} [profit] the aUEC it earns
 * @property {number | null} [cautiousProfit] the profit with the safety margin
 * @property {number | null} [seconds] how long it takes
 */

/**
 * Writes down the figures of a listed route.
 *
 * @param {ListedContent} line the route
 * @returns {string} the figures
 */
export function figuresOf({ title, stops, ships, profit, cautiousProfit, seconds = null }) {
    return JSON.stringify([
        title,
        stops,
        Array.isArray(ships) ? ships.length : ships,
        profit,
        cautiousProfit ?? profit,
        seconds,
    ]);
}

/**
 * Writes down what is traded where and which types of ship fly it.
 *
 * @param {ApiDto<'TradeRouteStop'>[]} [stops] the stops in flying order
 * @param {{ shipTypeId?: string }[]} [ships] the ships
 * @returns {string} the cargo
 */
export function cargoOf(stops = [], ships = []) {
    return JSON.stringify([
        stops.map(({ terminalId, trades = [] }) => [
            terminalId,
            trades.map(({ commodityId, side, scu }) => [commodityId, side, scu]),
        ]),
        ships.map(({ shipTypeId = '' }) => shipTypeId).toSorted(),
    ]);
}

/**
 * Reads the content of a route a job found.
 *
 * @param {RouteJob} job the job with its result
 * @param {number} index the position of the route
 * @returns {SentContent | null} the content, null without such a route
 */
export function contentOf(job, index) {
    const { ships = [], result } = job;
    const route = result?.routes?.[index];
    if (!route) return null;
    const { roundTrip, stops = [] } = route;
    return {
        figures: figuresOf({
            ...route,
            cautiousProfit: route.cautious?.profit,
            stops: roundTrip ? stops.length - 1 : stops.length,
            ships,
        }),
        cargo: cargoOf(stops, ships),
        flight: flightOf(job),
    };
}

/**
 * Reads what a list tells of the content of a stored route.
 *
 * @param {ListedContent} line the route
 * @returns {SentContent} the content without its cargo and its flight
 */
export function listedContent(line) {
    return { figures: figuresOf(line), cargo: null, flight: null };
}
