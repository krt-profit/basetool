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

/** What a place asks or pays for a good, as the list and the area's details write it (REQ-MAP-024). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { UPDATED } from '/js/starmap/starmap-live-rows.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { priceText } from '/js/starmap/starmap-values.js';

/** @import { PlaceOffer } from '/js/starmap/starmap-good.js' */
/** @import { LiveRow } from '/js/starmap/starmap-live-rows.js' */

/**
 * Lists the prices of an offer that stand out for a moment when they change.
 *
 * @param {PlaceOffer} offer the offer
 * @returns {(number | null | undefined)[]} the price that counts and the last reported one
 */
export function offerPrices({ price, lastPrice }) {
    return [price, lastPrice];
}

/**
 * Writes the price that ranks the place. Where it is an average and not the last reported price, that
 * one stands below it, right above its age.
 *
 * @param {LiveRow<PlaceOffer>} offer an offer with a price and which of {@link offerPrices} just
 *     changed
 * @param {string} told how old the report is
 * @returns {KrtHtml} the lines
 */
export function offerPrice({ row: { price, lastPrice }, changed: [isNew, isLastNew] }, told) {
    const counts = priceText(price ?? 0);
    const last = lastPrice == null ? counts : priceText(lastPrice);
    const isAverage = last !== counts;
    return krtHtml`<span class="place-list__price${isNew ? UPDATED : ''}">${
        isAverage ? mapText('good.average', counts) : counts
    }</span>${
        isAverage
            ? krtHtml`<span class="place-list__sub${isLastNew ? UPDATED : ''}">${mapText('good.last', last)}</span>`
            : ''
    }<span class="place-list__sub">${told}</span>`;
}
