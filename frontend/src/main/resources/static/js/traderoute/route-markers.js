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

/** The markers of a route: one label shape with a tint per meaning (REQ-TRADE-077). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {'info' | 'warning' | 'danger' | 'primary' | 'muted' | 'success'} Tint */

/** @type {Record<string, Tint>} */
const TINTS = {
    estimated: 'info',
    demandUnknown: 'info',
    stale: 'warning',
    expired: 'danger',
    violates: 'warning',
    fewReports: 'muted',
    own: 'info',
    forced: 'primary',
    illegal: 'danger',
    soldOut: 'danger',
    noDemand: 'danger',
    new: 'success',
    changed: 'info',
    edited: 'primary',
    reduced: 'warning',
    inserted: 'info',
    appended: 'info',
    start: 'primary',
    end: 'primary',
};

/**
 * Renders a label.
 *
 * @param {string} text the text
 * @param {Tint} tint the tint
 * @param {string} [reason] what the label is about, as its tooltip
 * @returns {KrtHtml} the label
 */
export function label(text, tint, reason) {
    return krtHtml`<span class="chip chip--${tint}"${
        reason ? krtHtml` title="${reason}"` : ''
    }>${text}</span>`;
}

/**
 * Renders a marker by its meaning.
 *
 * @param {keyof typeof TINTS} meaning the meaning
 * @param {string} [reason] why it stands there
 * @returns {KrtHtml} the marker
 */
export function marker(meaning, reason) {
    return label(routeText(`marker.${meaning}`), TINTS[meaning], reason);
}

/**
 * Renders a marker per reason a commodity needs care for, and one for an illegal commodity.
 *
 * @param {ApiDto<'CommodityChoice'> | undefined} commodity the commodity, or undefined when it is not
 *     offered any more
 * @returns {KrtHtml[]} the markers
 */
export function commodityMarkers(commodity) {
    return [
        ...(commodity?.illegal ? [marker('illegal')] : []),
        ...(commodity?.warnings ?? []).map((reason) =>
            label(`⚠ ${routeText(`warning.${reason}`)}`, 'warning'),
        ),
    ];
}
