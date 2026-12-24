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
 * The symbol that opens the starmap at a place, behind the names of the admin lists (REQ-MAP-034).
 * The map itself says which objects it shows, so a hidden object gets no symbol.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { t } from '/js/catalogue/starmap-common.js';

const MAP_URL = '/starmap';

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
 * @returns {KrtHtml} the link
 */
function symbolOf(objectId, name) {
    const label = t('mapLink').replace('{0}', () => name);
    const href = `${MAP_URL}?${new URLSearchParams({ object: objectId, tab: 'overview' })}`;
    return krtHtml`<a class="place-map" data-testid="place-map" href="${href}" aria-label="${label}" title="${label}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-starmap"/></svg></a>`;
}

/**
 * Asks the map which of the rendered objects it shows and gives those their symbol. When the map
 * does not answer, the list stands without symbols.
 *
 * @param {Element | null} root the list or row
 * @returns {Promise<void>} settles once the symbols stand
 */
export async function showMapSymbols(root) {
    const places = root
        ? Array.from(
              /** @type {NodeListOf<HTMLElement>} */ (root.querySelectorAll('[data-map-object]')),
          )
        : [];
    if (places.length === 0) return;
    const query = new URLSearchParams(places.map((place) => ['id', place.dataset.mapObject || '']));
    /** @type {string[]} */
    const shown = await krtFetch.getJson(`${MAP_URL}/shown?${query}`).catch(() => []);
    places
        .filter((place) => shown.includes(place.dataset.mapObject || ''))
        .forEach((place) =>
            krtHtml.set(
                place,
                symbolOf(place.dataset.mapObject || '', place.dataset.mapName || ''),
            ),
        );
}
