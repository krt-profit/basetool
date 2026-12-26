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
 * Renders a switch per stop, set for the ones the stored route holds fixed.
 *
 * @param {ApiDto<'TradeRoute'>} route the stored route
 * @param {number} searchStops the most stops a search plans
 * @returns {KrtHtml} the switches, or why no stop can be fixed
 */
export function pinnedStops(route, searchStops) {
    const long = (route.stops ?? []).length > searchStops;
    return krtHtml`<fieldset class="route-set"><legend class="form-label">${routeText(
        'mission.pins',
    )}</legend>${
        long
            ? ''
            : krtHtml`<div class="krt-toggles">${editStops(route).map(
                  ({ terminalId, pinned }, index) =>
                      krtHtml`<button type="button" class="krt-toggle" aria-pressed="${pinned}" data-mission-pin="${terminalId}">${
                          index + 1
                      } · ${route.stops?.[index]?.terminalName}</button>`,
              )}</div>`
    }<p class="form-hint">${
        long ? routeText('mission.pins.long', searchStops) : routeText('mission.pins.hint')
    }</p></fieldset>`;
}

/**
 * Fixes a stop or frees it.
 *
 * @param {Element} button its switch
 */
export function togglePin(button) {
    button.setAttribute('aria-pressed', String(button.getAttribute('aria-pressed') !== 'true'));
}

/**
 * Reads the fixed stops.
 *
 * @param {ParentNode} form the form that holds the switches
 * @returns {string[]} their terminals
 */
export function readPins(form) {
    return [...form.querySelectorAll('[data-mission-pin]')]
        .filter((button) => button.getAttribute('aria-pressed') === 'true')
        .map((button) => /** @type {string} */ (button.getAttribute('data-mission-pin')));
}
