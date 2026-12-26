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

import { distance, duration } from '/js/traderoute/route-format.js';
import { countText, estimateText, routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'RouteJob'>} RouteJob */

/** From this mean on a place counts as highly dangerous. */
const HIGH_DANGER = 3.5;

/**
 * A warning.
 *
 * @typedef {object} RouteWarning
 * @property {'detour' | 'danger' | 'demand' | 'stale' | 'care' | 'estimated' | 'marks' | 'forced'
 *     | 'cut'} kind what it is about
 * @property {string} text what it says
 */

/**
 * Whether the place of a stop counts as highly dangerous.
 *
 * @param {ApiDto<'TradeRouteStop'>} stop the stop
 * @returns {boolean} true once enough members rate it so
 */
export function isDangerous({ danger }) {
    return danger?.conclusive === true && (danger.value ?? 0) >= HIGH_DANGER;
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
function estimates({ legs = [], stops = [] }, { ships = [] }) {
    const reasons = [
        ...legs.flatMap((leg) => leg.estimates ?? []),
        ...stops.flatMap((stop) => stop.estimates ?? []),
        ...ships.flatMap((ship) => ship.values?.drive?.estimates ?? []),
        ...ships.flatMap((ship) => (ship.values?.scuEstimated ? ['HOLD'] : [])),
    ];
    return names(reasons.map(estimateText));
}

/**
 * Lists the warnings of a route.
 *
 * @param {Route} route the route
 * @param {RouteJob} job its job
 * @param {RouteChoices} choices the choices, which know the commodities and terminals
 * @returns {RouteWarning[]} the warnings, each kind once and only while it holds
 */
export function warningsOf(route, job, choices) {
    const { stops = [], marks = [], missingForcedTerminalIds = [] } = route;
    const trades = stops.flatMap(({ trades: own = [], terminalName }) =>
        own.map((trade) => ({ ...trade, terminalName })),
    );
    const dangerous = stops.filter(isDangerous);
    const unknown = trades.filter(
        ({ side, offeredScu }) =>
            side === 'SALE' && (offeredScu === null || offeredScu === undefined),
    );
    const stale = trades.filter(({ age }) => age === 'STALE');
    const care = trades.filter(
        ({ commodityId }) => (choices.commodity(commodityId)?.warnings ?? []).length > 0,
    );
    const reasons = estimates(route, job);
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
        ['detour', detours(route)],
        [
            'danger',
            dangerous.length > 0 &&
                routeText('warn.danger', names(dangerous.map(({ terminalName }) => terminalName))),
        ],
        [
            'demand',
            unknown.length > 0 &&
                routeText(
                    'warn.demand',
                    names(
                        unknown.map(
                            ({ commodityName, terminalName }) =>
                                `${commodityName} (${terminalName})`,
                        ),
                    ),
                ),
        ],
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
