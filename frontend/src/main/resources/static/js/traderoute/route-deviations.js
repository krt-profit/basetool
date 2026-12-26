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

/** What became of a stored route since its snapshot (REQ-TRADE-085, REQ-TRADE-109). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { decimal, duration, money, rate, signed } from '/js/traderoute/route-format.js';
import { goneLoadoutText, shipLabel } from '/js/traderoute/route-timeline.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { TimelineSource } from '/js/traderoute/route-timeline.js' */

/** @typedef {ApiDto<'TradeRouteDeviations'>} Deviations */
/** @typedef {ApiDto<'TradeRouteDifference'>} Difference */
/** @typedef {ApiDto<'TradeRouteTradeDeviation'>} TradeDeviation */

/** The deviations of a ship that keep its route from being computed. */
const HARD_FOR_A_SHIP = ['HANGAR_SHIP_GONE', 'NO_CARGO_SPACE', 'NOT_USABLE'];

/**
 * Writes the change of a figure.
 *
 * @param {Difference} difference the old and the new value
 * @param {(value: number) => string} write writes a value with its unit
 * @returns {string} the change, absolute and in percent
 */
function change({ difference = 0, percent }, write) {
    const part =
        typeof percent === 'number' ? ` (${signed(percent, (value) => decimal(value, 1))} %)` : '';
    return `${signed(difference, write)}${part}`;
}

/**
 * Renders a figure with what it was before.
 *
 * @param {string} key the text that names the figure
 * @param {Difference | null | undefined} difference the old and the new value
 * @param {(value: number | null | undefined) => string} write writes a value with its unit
 * @param {boolean} moreIsBetter whether a higher value is better
 * @param {string} [mark] what marks today's value as an estimate
 * @returns {KrtHtml} the tile
 */
function tile(key, difference, write, moreIsBetter, mark = '') {
    const { before, now, difference: by = 0 } = difference ?? {};
    const better = moreIsBetter ? by > 0 : by < 0;
    const tint = by === 0 ? '' : better ? 'kpi-delta--pos' : 'kpi-delta--neg';
    return krtHtml`<div class="kpi-total kpi-total--inset"><div class="kpi-label">${routeText(
        key,
    )}</div><div class="kpi-value">${typeof now === 'number' ? mark : ''}${write(now)}</div><div class="kpi-sub">${routeText(
        'before',
        write(before),
    )}${difference ? krtHtml` <span class="kpi-delta ${tint}">${change(difference, write)}</span>` : ''}</div></div>`;
}

/**
 * Renders the three figures of an opened route beside their old values.
 *
 * @param {Deviations} deviations the deviations
 * @param {string} mark what marks today's duration as an estimate, empty for a known one
 * @returns {KrtHtml} the tiles
 */
export function comparedFigures({ profit, seconds, profitPerHour }, mark) {
    return krtHtml`<div class="route-figures">${tile('figure.profit', profit, money, true)}${tile(
        'figure.duration',
        seconds,
        duration,
        false,
        mark,
    )}${tile('figure.perHour', profitPerHour, rate, true, mark)}</div>`;
}

/**
 * Describes what became of a trade.
 *
 * @param {TradeDeviation} trade the trade
 * @returns {string[]} one text per deviation
 */
export function tradeTexts({ side, commodityName, kinds = [], plannedScu = 0, remainingScu }) {
    const what = `${routeText(`side.${side}`)} ${commodityName}`;
    return kinds.map((kind) =>
        kind === 'AMOUNT_SHORT'
            ? `${what}: ${routeText('deviation.AMOUNT_SHORT', decimal(remainingScu ?? 0), decimal(plannedScu))}`
            : `${what}: ${routeText(`deviation.${kind}`)}`,
    );
}

/**
 * Describes the price of a trade beside its old one.
 *
 * @param {TradeDeviation} trade the trade
 * @returns {string} old and new price with the change
 */
function priceText({ side, commodityName, price = {} }) {
    const write = (/** @type {number | null | undefined} */ value) => decimal(value ?? 0, 2);
    return `${routeText(`side.${side}`)} ${commodityName}: ${write(price.before)} → ${write(
        price.now,
    )} aUEC/SCU (${signed(price.percent ?? 0, (value) => decimal(value, 1))} %)`;
}

/**
 * Sorts the deviations into the groups of the box.
 *
 * @param {TimelineSource} source what the route is drawn from, with the deviations of its job
 * @returns {{ hard: string[], prices: string[], hints: string[] }} the texts per group
 */
export function deviationGroups(source) {
    const { job, route } = source;
    const { stops = [], ships = [], changedDetours = [] } = job.result?.deviations ?? {};
    const nameOf = (/** @type {number | undefined} */ stop) =>
        `${(stop ?? 0) + 1} · ${route.stops?.[stop ?? 0]?.terminalName ?? routeText('chip.gone')}`;
    /** @type {{ hard: string[], prices: string[], hints: string[] }} */
    const groups = { hard: [], prices: [], hints: [] };
    for (const { stop, obstacle, trades = [] } of stops) {
        if (obstacle) groups.hard.push(`${nameOf(stop)}: ${routeText(`obstacle.${obstacle}`)}`);
        for (const trade of trades) {
            groups.hard.push(...tradeTexts(trade).map((text) => `${nameOf(stop)}: ${text}`));
            if (trade.priceHighlighted) {
                groups.prices.push(`${nameOf(stop)}: ${priceText(trade)}`);
            }
        }
    }
    for (const { ship = 0, kinds = [], plannedScuBefore = 0, plannedScuNow } of ships) {
        for (const kind of kinds) {
            if (kind === 'CHOSEN_LOADOUT_GONE') {
                groups.hints.push(goneLoadoutText(source, ship));
                continue;
            }
            const scu =
                typeof plannedScuNow === 'number' && plannedScuNow !== plannedScuBefore
                    ? ` (${decimal(plannedScuBefore)} → ${decimal(plannedScuNow)} SCU)`
                    : '';
            const text = `${shipLabel(source, ship)}: ${routeText(`shipDeviation.${kind}`)}${scu}`;
            (HARD_FOR_A_SHIP.includes(kind) ? groups.hard : groups.hints).push(text);
        }
    }
    groups.hints.push(
        ...changedDetours.map((leg) => routeText('deviation.detour', nameOf(leg), nameOf(leg + 1))),
    );
    if ((job.vanished ?? 0) > 0)
        groups.hints.push(routeText('deviation.vanished', job.vanished ?? 0));
    return groups;
}

/**
 * Renders the reason a stored route cannot be computed.
 *
 * @param {ApiDto<'TradeRouteResult'>} result the result of its job
 * @returns {KrtHtml | null} the reason, or null when it was computed
 */
export function refusalBox({ refusal, deviations }) {
    if (!refusal && deviations?.computable !== false) return null;
    return krtHtml`<div class="alert alert-danger" role="alert"><p><strong>${routeText(
        'notComputable',
    )}</strong>${refusal ? krtHtml` ${routeText(`refused.${refusal}`)}` : ''}</p></div>`;
}

/**
 * Renders the deviation box.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml} one block per group that holds something, or that nothing deviates
 */
export function deviationBox(source) {
    const groups = deviationGroups(source);
    const block = (
        /** @type {string} */ key,
        /** @type {string} */ tint,
        /** @type {string[]} */ texts,
    ) =>
        texts.length > 0
            ? krtHtml`<div class="alert alert-${tint}"><h4>${routeText(key)}</h4><ul>${texts.map(
                  (text) => krtHtml`<li>${text}</li>`,
              )}</ul></div>`
            : null;
    const blocks = [
        block('deviations.hard', 'danger', groups.hard),
        block('deviations.prices', 'warning', groups.prices),
        block('deviations.hints', 'info', groups.hints),
    ].filter(Boolean);
    return krtHtml`<section class="route-deviations" aria-label="${routeText('deviations')}">${
        blocks.length > 0
            ? blocks
            : krtHtml`<div class="alert alert-success"><p>${routeText('deviations.none')}</p></div>`
    }</section>`;
}
