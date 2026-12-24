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

/** Renders the places of a commodity or item as one list, best price first (REQ-MAP-024). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { UPDATED } from '/js/starmap/starmap-live-rows.js';
import { objectRow, pathOf, rowItem } from '/js/starmap/starmap-rows.js';
import { pendingNotes } from '/js/starmap/starmap-search-list.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { ageText, priceText, reportText } from '/js/starmap/starmap-values.js';

/** @import { Good, PlaceOffer, ShownGood } from '/js/starmap/starmap-good.js' */
/** @import { LiveRow } from '/js/starmap/starmap-live-rows.js' */
/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { RowState } from '/js/starmap/starmap-rows.js' */
/** @import { Pending } from '/js/starmap/starmap-search-list.js' */

/** @typedef {Pending & Pick<ShownGood, 'good' | 'rows'>} OffersState */

/**
 * Lists the offers of the places the map shows.
 *
 * @param {OffersState} offers the good and its offers
 * @param {StarmapModel} model the loaded objects
 * @returns {{ object: MapObject, offer: LiveRow<PlaceOffer> }[]} the offers, best first
 */
function listedOffers({ rows }, model) {
    return rows.flatMap((offer) => {
        const object = model.objects.get(offer.row.placeId ?? '');
        return object && model.lists(object) && model.shows(object) ? [{ object, offer }] : [];
    });
}

/**
 * Says how many places trade the good.
 *
 * @param {OffersState} offers the good and its offers
 * @param {StarmapModel} model the loaded objects
 * @returns {string} such as „3 Orte kaufen Gold"
 */
export function offersHeading(offers, model) {
    const { side, name = '' } = offers.good;
    const count = listedOffers(offers, model).length;
    return count === 1
        ? mapText(`good.place.${side}`, name)
        : mapText(`good.places.${side}`, count, name);
}

/**
 * Renders what a place asks or pays, with the age of its price. An expired or unknown price is muted.
 *
 * @param {Good} good the good
 * @param {LiveRow<PlaceOffer>} offer the offer and whether its price just changed
 * @returns {KrtHtml} the value of the row
 */
function offerValue({ type }, { row: { price, reportedAt, age = 'FRESH' }, changed: [isNew] }) {
    if (price == null) {
        return krtHtml`<span class="place-list__value text-muted">${mapText('shop.unpriced')}</span>`;
    }
    const expired = age === 'EXPIRED';
    const told =
        type === 'item' && expired
            ? mapText('shop.old', ageText(reportedAt))
            : reportText(age, reportedAt);
    return krtHtml`<span class="place-list__value${expired ? ' text-muted' : ''}"><span class="place-list__price${isNew ? UPDATED : ''}">${priceText(
        price,
    )}</span><span class="place-list__sub">${told}</span></span>`;
}

/**
 * Renders the list. „No hits" stands only when every system was searched.
 *
 * @param {OffersState} offers the good, its offers and the systems that are missing
 * @param {RowState} state the loaded objects and the chosen one
 * @returns {KrtHtml} the list
 */
export function renderOffers(offers, state) {
    const { good, loading, failed } = offers;
    const rows = listedOffers(offers, state.model);
    const complete = loading.length === 0 && failed.length === 0;
    const hint = good.type === 'item' ? 'good.hint.item' : `good.hint.${good.side}`;
    return krtHtml`${pendingNotes(offers)}${
        rows.length === 0 && complete
            ? krtHtml`<p class="empty-state">${mapText('noHits')}</p>`
            : ''
    }${
        rows.length === 0
            ? ''
            : krtHtml`<p class="place-facts text-muted">${mapText(hint)}</p><ul class="place-list">${rows.map(
                  ({ object, offer }) => {
                      const row = objectRow(state, object);
                      const sub = [row.sub, ...pathOf(state.model, object)].join(' · ');
                      return rowItem(
                          { ...row, sub, value: offerValue(good, offer) },
                          state.selected,
                      );
                  },
              )}</ul>`
    }`;
}
