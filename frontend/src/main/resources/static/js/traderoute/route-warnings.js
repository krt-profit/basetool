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

/** Finds what a member has to know before flying a route (REQ-TRADE-075). */

import { decimal, distance, duration } from '/js/traderoute/route-format.js';
import { countText, estimateText, routeText } from '/js/traderoute/route-text.js';
import { driveEstimates, goneLoadoutText, shipLabel } from '/js/traderoute/route-timeline.js';

/** @import { TimelineSource } from '/js/traderoute/route-timeline.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'RouteJob'>} RouteJob */

/** From this mean on a place counts as highly dangerous. */
const HIGH_DANGER = 3.5;

/**
 * A warning.
 *
 * @typedef {object} RouteWarning
 * @property {'detour' | 'danger' | 'demand' | 'stale' | 'care' | 'estimated' | 'marks' | 'forced'
 *     | 'cut' | 'loadout' | 'standIn' | 'hold'} kind what it is about
 * @property {string} text what it says
 */

/**
 * Whether the place of a stop counts as highly dangerous.
 *
 * @param {ApiDto<'TradeRouteStop'>} stop the stop
 * @returns {boolean} true once enough members rate it so
 */
export function isDangerous({ danger }) {
    return (danger?.value ?? 0) >= HIGH_DANGER;
}

/**
 * Lists names once each.
 *
 * @param {(string | null | undefined)[]} listed the names
 * @returns {string} the names, separated by commas
 */
function names(listed) {
    return [...new Set(listed.filter(Boolean))].join(', ');
}

/**
 * Sums up the detours.
 *
 * @param {Route} route the route
 * @returns {string | null} how many legs fly a detour and what it costs, or null without one
 */
function detours({ legs = [] }) {
    const detoured = legs.flatMap(({ detour }) => (detour ? [detour] : []));
    if (detoured.length === 0) return null;
    const timed = detoured.every(({ extraSeconds }) => typeof extraSeconds === 'number');
    const extra = timed
        ? duration(detoured.reduce((sum, { extraSeconds }) => sum + (extraSeconds ?? 0), 0))
        : distance(detoured.reduce((sum, { extraMetres }) => sum + (extraMetres ?? 0), 0));
    return countText('warn.detour', detoured.length, extra);
}

/**
 * Names why the duration or the cargo of a route is an estimate.
 *
 * @param {Route} route the route
 * @param {RouteJob} job its job, which names the ships
 * @returns {string} the reasons, or an empty text without one
 */
function estimates({ legs = [], stops = [] }, job) {
    const reasons = [
        ...legs.flatMap((leg) => leg.estimates ?? []),
        ...stops.flatMap((stop) => stop.estimates ?? []),
        ...driveEstimates(job),
    ];
    return names(reasons.map(estimateText));
}

/**
 * Says for each ship whose chosen loadout is gone what counts instead. The deviations of an opened
 * route say it themselves.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @returns {string[]} one text per ship
 */
function goneLoadouts(source) {
    const { ships = [], result } = source.job;
    if (result?.deviations) return [];
    return ships.flatMap(({ loadout }, index) =>
        loadout?.chosenGone ? [goneLoadoutText(source, index)] : [],
    );
}

/**
 * Names the slots on which a factory part counts instead of what the loadout sets.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @returns {string} each kind of slot with its ship, the reason and how often it occurs, or an empty
 *     text without one
 */
function standIns(source) {
    return (source.job.ships ?? [])
        .flatMap(({ loadout }, index) => {
            /** @type {Map<string, number>} */
            const slots = new Map();
            for (const { kind, reason } of loadout?.standIns ?? []) {
                const slot = `${routeText(`slot.${kind ?? 'FORMER'}`)} (${routeText(`standIn.${reason}`)})`;
                slots.set(slot, (slots.get(slot) ?? 0) + 1);
            }
            return [...slots].map(
                ([slot, times]) =>
                    `${shipLabel(source, index)}: ${times > 1 ? `${times}× ` : ''}${slot}`,
            );
        })
        .join(', ');
}

/**
 * Checks whether a sale lacks a quantity.
 *
 * @param {ApiDto<'TradeRouteTrade'>} trade the planned trade
 * @returns {boolean} whether the demand is unknown
 */
function unknownDemand({ side, offeredScu }) {
    return side === 'SALE' && typeof offeredScu !== 'number';
}

/**
 * Checks whether the plan relies on unknown demand.
 *
 * @param {Route} route the plan to check
 * @returns {boolean} whether a sale lacks a quantity
 */
export function hasUnknownDemand({ stops = [] }) {
    return stops.some(({ trades = [] }) => trades.some(unknownDemand));
}

/**
 * Lists quantities at risk by buyer and commodity.
 *
 * @param {Route} route the current plan
 * @param {(stop: number, trade: ApiDto<'TradeRouteTrade'>) => number} [quantity] the open SCU
 * @returns {string[]} the sales still relying on unconfirmed demand
 */
export function uncertainSales({ stops = [] }, quantity = (_, trade) => trade.scu ?? 0) {
    return stops.flatMap(({ terminalName, trades = [] }, index) =>
        trades.filter(unknownDemand).flatMap((trade) => {
            const scu = quantity(index, trade);
            return scu > 0 ? [`${decimal(scu)} SCU ${trade.commodityName} (${terminalName})`] : [];
        }),
    );
}

/**
 * Lists the warnings of a route.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @returns {RouteWarning[]} the warnings, each only while it holds
 */
export function warningsOf(source) {
    const { route, job, choices } = source;
    const { stops = [], marks = [], missingForcedTerminalIds = [] } = route;
    const trades = stops.flatMap(({ trades: own = [], terminalName }) =>
        own.map((trade) => ({ ...trade, terminalName })),
    );
    const dangerous = stops.filter(isDangerous);
    const unknown = uncertainSales(route);
    const stale = trades.filter(({ age }) => age === 'STALE');
    const care = trades.filter(
        ({ commodityId }) => (choices.commodity(commodityId)?.warnings ?? []).length > 0,
    );
    const reasons = estimates(route, job);
    const factoryParts = standIns(source);
    const unread = names(
        (job.ships ?? []).map(({ values }, index) =>
            values?.scuEstimated ? shipLabel(source, index) : null,
        ),
    );
    /** @type {[RouteWarning['kind'], string | null | false][]} */
    const found = [
        ['cut', job.status === 'DEADLINE' && routeText('warn.deadline')],
        ['cut', job.status === 'STOPPED' && routeText('warn.stopped')],
        [
            'forced',
            missingForcedTerminalIds.length > 0 &&
                countText(
                    'warn.forced',
                    missingForcedTerminalIds.length,
                    names(
                        missingForcedTerminalIds.map(
                            (id) => choices.terminal(id)?.name ?? routeText('chip.gone'),
                        ),
                    ),
                ),
        ],
        ...goneLoadouts(source).map(
            (text) => /** @type {[RouteWarning['kind'], string]} */ (['loadout', text]),
        ),
        ['standIn', factoryParts !== '' && routeText('warn.standIn', factoryParts)],
        ['hold', unread !== '' && routeText('warn.hold', unread)],
        ['detour', detours(route)],
        [
            'danger',
            dangerous.length > 0 &&
                routeText('warn.danger', names(dangerous.map(({ terminalName }) => terminalName))),
        ],
        ['demand', unknown.length > 0 && routeText('warn.demand', unknown.join(', '))],
        [
            'stale',
            stale.length > 0 &&
                routeText(
                    'warn.stale',
                    names(
                        stale.map(
                            ({ commodityName, terminalName }) =>
                                `${commodityName} (${terminalName})`,
                        ),
                    ),
                ),
        ],
        [
            'care',
            care.length > 0 &&
                routeText('warn.care', names(care.map(({ commodityName }) => commodityName))),
        ],
        ['estimated', reasons !== '' && routeText('warn.estimated', reasons)],
        ['marks', marks.length > 0 && countText('warn.marks', marks.length)],
    ];
    return found.flatMap(([kind, text]) => (text ? [{ kind, text }] : []));
}
