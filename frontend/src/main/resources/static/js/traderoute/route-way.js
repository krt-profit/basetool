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

/** Draws what a stop is like and the way to the next one, for the timeline and a running flight. */

import { krtHtml } from '/js/kernel/krt-html.js';
import {
    decimal,
    distance,
    duration,
    estimatedDuration,
    money,
} from '/js/traderoute/route-format.js';
import { marker } from '/js/traderoute/route-markers.js';
import { estimateText, routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'TradeRouteStop'>} Stop */
/** @typedef {ApiDto<'TradeRouteLeg'>} Leg */

/**
 * Names where a stop is.
 *
 * @param {Stop} stop the stop
 * @returns {string} the kind of place, the body and the system
 */
export function placeOfStop({ locationKind, bodyName, starSystemName }) {
    return [routeText(`kind.${locationKind}`), bodyName, starSystemName]
        .filter(Boolean)
        .join(' · ');
}

/**
 * Renders a symbol of a stop, struck through where the place lacks what it stands for and named
 * unknown where nobody knows.
 *
 * @param {string} key the text of what it stands for
 * @param {boolean | null | undefined} present whether the place has it, or nothing when unknown
 * @returns {KrtHtml} the symbol
 */
function symbol(key, present) {
    if (present === null || present === undefined) {
        return krtHtml`<span class="route-symbol text-muted">${routeText('symbol.unknown', routeText(key))}</span>`;
    }
    return present
        ? krtHtml`<span class="route-symbol">${routeText(key)}</span>`
        : krtHtml`<s class="route-symbol"><span class="visually-hidden">${routeText(
              'symbol.without',
          )} </span>${routeText(key)}</s>`;
}

/**
 * Renders what a terminal offers a ship.
 *
 * @param {ApiDto<'TerminalChoice'> | undefined} terminal the terminal, or undefined when it is not
 *     offered any more
 * @returns {KrtHtml | null} the symbols, or null without the terminal
 */
export function terminalSymbols(terminal) {
    if (!terminal) return null;
    const { refuelling, armistice, monitored, loadingModes = [] } = terminal;
    return krtHtml`<p class="route-symbols">${symbol('refuelling', refuelling)}${symbol(
        'armistice',
        armistice,
    )}${symbol('monitored', monitored)}${loadingModes.map((mode) => symbol(`mode.${mode}`, true))}</p>`;
}

/**
 * Groups the same check across a convoy and names the affected ships and goods.
 *
 * @param {Stop} stop the stop
 * @returns {KrtHtml | null} the checks or nothing when none apply
 */
function loadingChecks({ loadingAdvice, trades = [] }) {
    if (!loadingAdvice?.length) return null;
    /** @type {Map<string, Set<string>>} */
    const groups = new Map();
    for (const { concern, commodityId, shipNumber, plannedScu, wholeScu } of loadingAdvice) {
        const key = `time.check.${concern}`;
        const check =
            typeof plannedScu === 'number' && typeof wholeScu === 'number'
                ? routeText(key, decimal(plannedScu), decimal(wholeScu))
                : routeText(key);
        const ship = routeText('time.check.ship', shipNumber ?? '–');
        const name = trades.find((trade) => trade.commodityId === commodityId)?.commodityName;
        const subjects = groups.get(check) ?? new Set();
        subjects.add(name ? `${ship} · ${name}` : ship);
        groups.set(check, subjects);
    }
    return krtHtml`<ul class="route-warnings" aria-label="${routeText('warnings')}">${Array.from(
        groups,
        ([check, subjects]) =>
            krtHtml`<li><strong>${[...subjects].join(', ')}</strong><br>${check}</li>`,
    )}</ul>`;
}

/**
 * Renders how long a stop takes and what that consists of.
 *
 * @param {Stop} stop the stop
 * @returns {KrtHtml} the line
 */
export function stopTime(stop) {
    const {
        overheadSeconds = 0,
        surchargeSeconds = 0,
        loadingSeconds = 0,
        loadingModes = [],
        estimates = [],
        autoLoadFee,
    } = stop;
    const modes = loadingModes.map((mode) => routeText(`mode.${mode}`)).join(' + ');
    const parts = [
        overheadSeconds > 0 && routeText('time.overhead', duration(overheadSeconds)),
        loadingSeconds > 0 && routeText('time.loading', duration(loadingSeconds), modes),
        surchargeSeconds > 0 && routeText('time.surcharge', duration(surchargeSeconds)),
    ].filter(Boolean);
    const reasons = estimates.map(estimateText).join(', ');
    return krtHtml`<p class="trade-stop__time">${routeText(
        'time.stop',
        duration(overheadSeconds + surchargeSeconds + loadingSeconds),
    )}${parts.length > 0 ? krtHtml` <span class="text-muted">(${parts.join(' + ')})</span>` : ''} ${
        reasons ? marker('estimated', reasons) : ''
    }${
        typeof autoLoadFee === 'number'
            ? krtHtml`<br><span class="text-muted">${routeText('time.fee', money(autoLoadFee))}</span>`
            : ''
    }</p>${loadingChecks(stop)}`;
}

/**
 * Lists the systems a leg crosses.
 *
 * @param {Leg} leg the leg
 * @returns {{ from: string, to: string }[]} the crossed jump connections in their order
 */
export function crossings({ sections = [] }) {
    return sections.flatMap(({ tunnel }) =>
        tunnel ? [{ from: tunnel.fromSystemName ?? '?', to: tunnel.toSystemName ?? '?' }] : [],
    );
}

/**
 * Words how long a leg takes.
 *
 * @param {Leg} leg the leg
 * @returns {string} its duration, which is always an estimate (REQ-TRADE-009), or why it is unknown
 */
export function legTime({ seconds, gap }) {
    return gap ? routeText(`gap.${gap}`) : estimatedDuration(seconds);
}

/**
 * Says which way not to fly (REQ-TRADE-030).
 *
 * @param {Leg} leg the leg
 * @returns {string | null} the warning, or null without a detour
 */
export function detourText(leg) {
    const { detour } = leg;
    if (!detour) return null;
    const closed = (detour.closed ?? [])
        .map(
            ({ tunnel, reason }) =>
                `${tunnel?.fromSystemName} – ${tunnel?.toSystemName} (${routeText(`closed.${reason}`)})`,
        )
        .join(', ');
    const by = crossings(leg)
        .slice(0, -1)
        .map(({ to }) => to);
    const extra =
        typeof detour.extraSeconds === 'number'
            ? duration(detour.extraSeconds)
            : distance(detour.extraMetres);
    return [
        routeText('detour.not', closed),
        by.length > 0 && routeText('detour.via', by.join(', ')),
        routeText('detour.extra', extra),
    ]
        .filter(Boolean)
        .join(' ');
}
