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

/** The stops that keep their position when a mission route is searched for the fleet (REQ-TRADE-101). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { editStops } from '/js/traderoute/route-stops.js';
import { routeText } from '/js/traderoute/route-text.js';

/**
 * Whether a route is too long for a search around fixed stops.
 *
 * @param {ApiDto<'TradeRoute'>} route the stored route
 * @param {number} searchStops the most stops a search plans
 * @returns {boolean} whether no stop can be fixed
 */
const isTooLong = ({ stops = [] }, searchStops) => stops.length > searchStops;

/**
 * Finds the fixed stops.
 *
 * @param {ApiDto<'TradeRoute'>} route the stored route
 * @param {number} searchStops the most stops a search plans
 * @param {string[] | null} chosen the terminals the manager chose, null for those of the stored route
 * @returns {string[]} the terminals of the route whose stops keep their position
 */
export function fixedStops(route, searchStops, chosen) {
    if (isTooLong(route, searchStops)) return [];
    const fixed = editStops(route)
        .filter(({ terminalId, pinned }) => (chosen ? chosen.includes(terminalId) : pinned))
        .map(({ terminalId }) => terminalId);
    return [...new Set(fixed)];
}

/**
 * Renders a switch per stop, set for the fixed ones, and names the most stops of a search that plans
 * fewer than the stored route's request asks for (REQ-TRADE-101).
 *
 * @param {ApiDto<'MissionRouteDetail'>} stored the stored route
 * @param {number} searchStops the most stops a search plans
 * @param {string[] | null} chosen the terminals the manager chose, null for those of the stored route
 * @returns {KrtHtml} the switches, or why no stop can be fixed
 */
export function pinnedStops({ plan: route = {}, maxStops }, searchStops, chosen) {
    const long = isTooLong(route, searchStops);
    const fixed = fixedStops(route, searchStops, chosen);
    return krtHtml`<fieldset class="route-set"><legend class="form-label">${routeText(
        'mission.pins',
    )}</legend>${
        long
            ? ''
            : krtHtml`<div class="krt-toggles">${editStops(route).map(
                  ({ terminalId }, index) =>
                      krtHtml`<button type="button" class="krt-toggle" aria-pressed="${fixed.includes(terminalId)}" data-mission-pin="${terminalId}">${
                          index + 1
                      } · ${route.stops?.[index]?.terminalName}</button>`,
              )}</div>`
    }<p class="form-hint">${
        long ? routeText('mission.pins.long', searchStops) : routeText('mission.pins.hint')
    }</p>${
        (maxStops ?? 0) > searchStops
            ? krtHtml`<p class="form-hint" data-mission-cut>${routeText('cut.maxStops', searchStops)}</p>`
            : ''
    }</fieldset>`;
}
