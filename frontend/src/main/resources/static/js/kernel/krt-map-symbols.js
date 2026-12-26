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

/**
 * The symbol that opens the starmap at a place, behind the names a script renders (REQ-MAP-034), as
 * `starmap/fragments/place-map` does for the server's. The map itself says which objects it shows,
 * so a hidden object gets no symbol.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';

const MAP_URL = '/starmap';

/**
 * How the symbols of a list lead to the map.
 *
 * @typedef {object} MapSymbol
 * @property {'overview' | 'trade' | 'shops' | 'stock'} tab the tab the place opens on
 * @property {string} label what the symbol is called, `{0}` standing for the place
 */

/**
 * Renders a name with room for its symbol.
 *
 * @param {string} name the name
 * @param {string | null | undefined} objectId the map object, or none for an unlinked row
 * @returns {KrtHtml} the markup
 */
export function mapName(name, objectId) {
    if (!objectId) return krtHtml`${name}`;
    return krtHtml`<span class="place-name">${name}<span data-map-object="${objectId}" data-map-name="${name}"></span></span>`;
}

/**
 * Renders the symbol of a place.
 *
 * @param {string} objectId the map object
 * @param {string} name the name the row shows
 * @param {MapSymbol} symbol where it leads and what it is called
 * @returns {KrtHtml} the link
 */
function symbolOf(objectId, name, { tab, label: pattern }) {
    const label = pattern.replace('{0}', () => name);
    const href = `${MAP_URL}?${new URLSearchParams({ object: objectId, tab })}`;
    return krtHtml`<a class="place-map" data-testid="place-map" href="${href}" aria-label="${label}" title="${label}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-starmap"/></svg></a>`;
}

/**
 * Asks the map which of the rendered objects it shows and gives those their symbol. When the map
 * does not answer, the list stands without symbols.
 *
 * @param {Element | null} root the list or row
 * @param {MapSymbol} symbol where the symbols lead and what they are called
 * @returns {Promise<void>} settles once the symbols stand
 */
export async function showMapSymbols(root, symbol) {
    const places = root
        ? Array.from(
              /** @type {NodeListOf<HTMLElement>} */ (root.querySelectorAll('[data-map-object]')),
          )
        : [];
    if (places.length === 0) return;
    const ids = new Set(places.map((place) => place.dataset.mapObject || ''));
    const query = new URLSearchParams([...ids].map((id) => ['id', id]));
    /** @type {string[]} */
    const shown = await krtFetch.getJson(`${MAP_URL}/shown?${query}`).catch(() => []);
    places
        .filter((place) => shown.includes(place.dataset.mapObject || ''))
        .forEach((place) =>
            krtHtml.set(
                place,
                symbolOf(place.dataset.mapObject || '', place.dataset.mapName || '', symbol),
            ),
        );
}
