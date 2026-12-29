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

/** Renders one system, body or place as a row of a list on the starmap page (REQ-MAP-025). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { symbolOf } from '/js/starmap/starmap-kinds.js';
import { isEnterable, isPlace } from '/js/starmap/starmap-model.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { RowSigns } from '/js/starmap/starmap-signs.js' */

/**
 * One row of the list.
 *
 * @typedef {object} ListRow
 * @property {string} id the system or object it opens
 * @property {string} symbol the sprite symbol after `krt-map-`
 * @property {string} name the name
 * @property {string} sub the line below the name
 * @property {string | null} [tone] the planet tone of a body
 * @property {string | null} [body] which body it is, such as `STAR`, or null for a place
 * @property {number} [count] how many places it holds
 * @property {KrtHtml} [value] what stands at its end instead of the count
 * @property {Iterable<string>} [signs] the stock signs
 * @property {boolean} [about] whether it opens the details of the level on screen
 */

/**
 * Renders the symbol of a row.
 *
 * @param {ListRow} row the row
 * @returns {KrtHtml} the symbol
 */
export function rowSymbol(row) {
    const classes = row.body
        ? `map-symbol map-body map-body--${row.body.toLowerCase()}`
        : 'map-symbol';
    return krtHtml`<svg class="${classes}" aria-hidden="true"${
        row.tone ? krtHtml` data-map-tone="${row.tone}"` : ''
    }><use href="#krt-map-${row.symbol}"></use></svg>`;
}

/**
 * Renders a stock sign.
 *
 * @param {string} sign the sprite symbol after `krt-map-`
 * @returns {KrtHtml} the sign
 */
function stockSign(sign) {
    return krtHtml`<svg class="map-stock" role="img" aria-label="${mapText(
        `sign.${sign}`,
    )}"><use href="#krt-map-${sign}"></use></svg>`;
}

/**
 * Renders a row.
 *
 * @param {ListRow} row the row
 * @param {string | null} selected the chosen object
 * @returns {KrtHtml} the list item
 */
export function rowItem(row, selected) {
    const chosen = row.id === selected;
    return krtHtml`<li><button type="button" class="master-row${
        chosen ? ' is-active' : ''
    }" data-map-id="${row.id}"${row.about ? krtHtml` data-map-about` : ''}${
        chosen ? krtHtml` aria-current="true"` : ''
    }>${rowSymbol(row)}<span class="place-list__main">${row.name}<span class="place-list__sub">${
        row.sub
    }</span></span>${[...(row.signs ?? [])].map(stockSign)}${
        row.count === undefined
            ? (row.value ?? '')
            : krtHtml`<span class="place-list__value">${row.count}</span>`
    }</button></li>`;
}

/**
 * What the rows are rendered with.
 *
 * @typedef {object} RowState
 * @property {StarmapModel} model the loaded objects
 * @property {string | null} selected the chosen object
 * @property {Set<string>} [behind] the objects on the far side of the globe
 * @property {RowSigns} [signs] the stock signs
 */

/**
 * Names what an object lies on, from the nearest body to the system.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {MapObject} object the object
 * @returns {string[]} the names
 */
export function pathOf(model, object) {
    return model
        .pathTo(model.parentOf(object.id))
        .map(({ name }) => name)
        .reverse();
}

/**
 * Describes a star system as a row.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} id the star system
 * @returns {ListRow} the row
 */
export function systemRow(model, id) {
    return {
        id,
        symbol: 'system',
        name: model.systems.get(id)?.name ?? '',
        sub: mapText('body.SYSTEM'),
        count: model.placesIn(id) ?? undefined,
    };
}

/**
 * Describes a map object as a row.
 *
 * @param {RowState} state what the rows are rendered with
 * @param {MapObject} object the object
 * @returns {ListRow} the row
 */
export function objectRow({ model, behind, signs }, object) {
    const kind = isPlace(object) ? mapText(`kind.${object.kind}`) : mapText(`body.${object.body}`);
    return {
        id: object.id,
        symbol: isPlace(object) ? symbolOf(object.kind) : 'body',
        name: object.name,
        sub: [
            kind,
            ...(object.mark ? [mapText(`mark.${object.mark}`)] : []),
            ...(behind?.has(object.id) ? [mapText('behind')] : []),
        ].join(' · '),
        tone: object.tone,
        body: object.body,
        count: isEnterable(object) ? model.placesOn(object.id) : undefined,
        signs: signs?.get(object.id),
    };
}
